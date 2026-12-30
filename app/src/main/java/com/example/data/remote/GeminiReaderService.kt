package com.example.data.remote

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.data.local.AiProviderOption
import com.example.data.local.GeminiApiKeyEntry
import com.example.data.local.PdfWordBox
import com.example.data.local.UserAiSettings
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.mapNotNull
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import com.squareup.moshi.JsonReader
import com.squareup.moshi.JsonWriter
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.TimeUnit

data class SmartBookmarkSuggestion(
    val title: String,
    val quoteSnippet: String,
    val reason: String
)

data class SmartChapterInsight(
    val summary: String,
    val keyPoints: List<String>,
    val themes: List<String>,
    val estimatedMinutes: Int,
    val smartBookmarks: List<SmartBookmarkSuggestion>
)

data class DictionaryLookupResult(
    val term: String,
    val partOfSpeech: String,
    val translation: String,
    val definitionPt: String,
    val contextMeaning: String,
    val exampleSentence: String
)

data class SmartIndexEntry(
    val title: String,
    val chapterIndex: Int,
    val charOffset: Int,
    val topicSummary: String,
    val chapterTitle: String = "",
    val subchapterTitle: String = "",
    val level: Int = 1
)

data class PdfAiStructuredPage(
    val cleanText: String,
    val wordBoxes: List<PdfWordBox>
)

data class AiChapterRepairResult(
    val cleanedTitle: String,
    val cleanedText: String
)

class GeminiReaderService {

    private class GeminiKeyQuotaExceededException(message: String) : Exception(message)

    @Volatile
    var userAiSettings: UserAiSettings = UserAiSettings()

    @Volatile
    var onGeminiActiveKeyAutoSwitched: ((GeminiApiKeyEntry) -> Unit)? = null

    @Volatile
    internal var geminiBaseUrlOverride: String? = null

    @Volatile
    private var resolvedGeminiFallbackTriple: Triple<Int, String, String>? = null

    private val discoveredModelsByKey = java.util.concurrent.ConcurrentHashMap<String, List<String>>()

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    private fun resolveFirebaseGeminiModelName(): String =
        userAiSettings.modelFor(AiProviderOption.FIREBASE_GEMINI)
            .trim()
            .removePrefix("models/")
            .ifBlank { DEFAULT_GEMINI_MODEL }

    private fun effectiveGeminiApiModel(requested: String, apiKey: String = ""): String {
        val clean = requested.trim().removePrefix("models/").ifBlank { DEFAULT_GEMINI_MODEL }
        val cached = resolvedGeminiFallbackTriple
        return if (cached != null &&
            cached.first == apiKey.hashCode() &&
            cached.second.equals(clean, ignoreCase = true)
        ) {
            cached.third
        } else {
            clean
        }
    }

    private fun thinkingLevelForModel(modelName: String): ThinkingLevel {
        val lower = modelName.lowercase()
        return if (lower.contains("flash-lite")) ThinkingLevel.MINIMAL else ThinkingLevel.LOW
    }

    private fun createFirebaseModel(
        modelName: String,
        responseSchema: Schema? = null
    ): GenerativeModel {
        val level = thinkingLevelForModel(modelName)
        return Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
                if (responseSchema != null) {
                    this.responseMimeType = "application/json"
                    this.responseSchema = responseSchema
                }
            }
        )
    }

    private fun smartChapterSchema(): Schema = Schema.obj(
        properties = mapOf(
            "summary" to Schema.string(description = "Resumo conciso do capítulo em português (3-5 frases)."),
            "keyPoints" to Schema.array(
                items = Schema.string(),
                description = "3 a 5 pontos-chave ou ideias principais do capítulo."
            ),
            "themes" to Schema.array(
                items = Schema.string(),
                description = "Até 4 palavras-chave ou temas centrais."
            ),
            "estimatedMinutes" to Schema.integer(description = "Tempo estimado de leitura em minutos."),
            "smartBookmarks" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Título curto da marcação inteligente"),
                        "quoteSnippet" to Schema.string(description = "Trecho literal curto do texto para localizar o ponto"),
                        "reason" to Schema.string(description = "Por que este momento é relevante")
                    )
                ),
                description = "2 a 3 marcações de página inteligentes em pontos decisivos do capítulo."
            )
        )
    )

    private fun dictionarySchema(): Schema = Schema.obj(
        properties = mapOf(
            "term" to Schema.string(description = "Termo ou expressão analisada"),
            "partOfSpeech" to Schema.string(description = "Classe gramatical em português"),
            "translation" to Schema.string(description = "Tradução direta para o idioma alvo"),
            "definitionPt" to Schema.string(description = "Definição clara em português"),
            "contextMeaning" to Schema.string(description = "Explicação do sentido no contexto da frase"),
            "exampleSentence" to Schema.string(description = "Exemplo curto de uso")
        )
    )

    private fun smartIndexSchema(): Schema = Schema.obj(
        properties = mapOf(
            "entries" to Schema.array(
                items = Schema.obj(
                    properties = mapOf(
                        "title" to Schema.string(description = "Título claro do tópico, capítulo ou subcapítulo em português"),
                        "chapterTitle" to Schema.string(description = "Nome do capítulo pai ao qual este item pertence"),
                        "subchapterTitle" to Schema.string(description = "Nome do subcapítulo ou seção interna, se houver (senão vazio)"),
                        "level" to Schema.integer(description = "Nível hierárquico: 1 para Capítulo principal, 2 para Subcapítulo, 3 para Subseção"),
                        "chapterIndex" to Schema.integer(description = "Índice 0-based do capítulo correspondente"),
                        "topicSummary" to Schema.string(description = "Resumo de 1 frase do que é tratado nesta parte")
                    )
                ),
                description = "Lista hierárquica completa contendo capítulos, títulos e subcapítulos em ordem de leitura."
            )
        )
    )

    private fun buildFirebaseCandidateModels(primaryOverride: String? = null): List<String> {
        val primary = primaryOverride
            ?.trim()
            ?.removePrefix("models/")
            ?.takeIf { it.isNotEmpty() }
            ?: resolveFirebaseGeminiModelName()
        return listOf(
            primary,
            DEFAULT_GEMINI_MODEL,
            "gemini-4-hydrogen",
            "gemini-3.8-flash-lite",
            "gemini-3.8-flash"
        ).distinctBy { it.lowercase() }
    }

    private fun isTransientFirebaseFailure(e: Throwable): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException || e is TimeoutCancellationException) {
            return true
        }
        val msg = e.message.orEmpty()
        val lower = msg.lowercase()
        if (lower.contains("app check") ||
            Regex("\\b(?:400|401|403)\\b").containsMatchIn(lower) &&
            !isGeminiQuotaExceeded(403, msg)
        ) {
            return false
        }
        if (e is ServerException) {
            return isGeminiTransientOverloadError(0, msg) ||
                isGeminiQuotaExceeded(429, msg) ||
                isGeminiModelUnavailableMessage(msg) ||
                Regex("\\b(?:429|500|502|503|504)\\b").containsMatchIn(lower)
        }
        return isGeminiTransientOverloadError(0, msg) || isGeminiModelUnavailableMessage(msg)
    }

    private fun mapAiThrowableToFriendly(t: Throwable): Exception {
        if (t is CancellationException) throw t
        val msg = t.message.orEmpty()
        return when {
            isGeminiTransientOverloadError(0, msg) || Regex("\\b50[234]\\b").containsMatchIn(msg) ->
                IllegalStateException(formatGeminiUserFriendlyError(503, msg, 1), t)
            isGeminiQuotaExceeded(429, msg) || Regex("\\b429\\b").containsMatchIn(msg) ->
                IllegalStateException(formatGeminiUserFriendlyError(429, msg, 1), t)
            t is Exception -> t
            else -> IllegalStateException(msg.ifBlank { "Erro inesperado na IA." }, t)
        }
    }

    private suspend fun <T> runFirebaseWithFailover(
        schema: Schema? = null,
        primaryOverride: String? = null,
        perAttemptTimeoutMs: Long = 30_000L,
        block: suspend (GenerativeModel) -> T
    ): T {
        val candidates = buildFirebaseCandidateModels(primaryOverride)
        var lastError: Exception? = null
        for ((idx, modelName) in candidates.withIndex()) {
            currentCoroutineContext().ensureActive()
            try {
                return withTimeout(perAttemptTimeoutMs) {
                    block(createFirebaseModel(modelName, schema))
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                Log.w(TAG, "Firebase AI model '$modelName' timed out", e)
                lastError = e
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (!isTransientFirebaseFailure(e) || idx == candidates.lastIndex) {
                    throw mapAiThrowableToFriendly(e)
                }
                Log.w(TAG, "Firebase AI model '$modelName' failed transiently; switching model", e)
                delay(250L)
            }
        }
        throw mapAiThrowableToFriendly(lastError ?: IllegalStateException("Modelo Gemini indisponível."))
    }

    private fun streamFirebaseWithFailover(prompt: String): Flow<String> = flow {
        val candidates = buildFirebaseCandidateModels()
        var lastError: Exception? = null
        for ((idx, modelName) in candidates.withIndex()) {
            currentCoroutineContext().ensureActive()
            var emittedAny = false
            try {
                createFirebaseModel(modelName).generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) {
                        emittedAny = true
                        emit(delta)
                    }
                }
                return@flow
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastError = e
                if (emittedAny || !isTransientFirebaseFailure(e) || idx == candidates.lastIndex) {
                    throw mapAiThrowableToFriendly(e)
                }
                Log.w(TAG, "Firebase AI stream '$modelName' hit transient error; switching model", e)
                delay(250L)
            }
        }
        throw mapAiThrowableToFriendly(lastError ?: IllegalStateException("Modelo Gemini indisponível."))
    }

    suspend fun testConnection(settings: UserAiSettings): Result<String> {
        return try {
            ensureProviderSelected(settings)
            val reply = if (settings.provider == AiProviderOption.FIREBASE_GEMINI) {
                val fbModel = settings.modelFor(AiProviderOption.FIREBASE_GEMINI)
                    .trim()
                    .removePrefix("models/")
                    .ifBlank { DEFAULT_GEMINI_MODEL }
                runFirebaseWithFailover(primaryOverride = fbModel, perAttemptTimeoutMs = 28_000L) { model ->
                    model.generateContent("Responda apenas: Conexão OK.").text.orEmpty()
                }
            } else {
                requestCustomProviderText(
                    settings = settings,
                    prompt = "Responda apenas: Conexão OK.",
                    expectJson = false
                )
            }
            Result.success("Conectado (${settings.provider.shortLabel} • ${settings.modelFor()}): ${reply.take(60)}")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(mapAiThrowableToFriendly(e))
        }
    }

    suspend fun analyzeSmartChapter(
        chapterTitle: String,
        chapterText: String
    ): Result<SmartChapterInsight> {
        return try {
            val truncated = chapterText.take(14_000)
            val prompt = """
                Você é um assistente literário em português. Analise o capítulo abaixo e produza JSON válido com as chaves:
                - "summary": resumo claro e envolvente em português (3-5 frases).
                - "keyPoints": array de 3 a 5 strings com pontos-chave.
                - "themes": array de até 4 strings com temas centrais.
                - "estimatedMinutes": inteiro com minutos estimados.
                - "smartBookmarks": array de 2 a 3 objetos {"title", "quoteSnippet", "reason"} com trechos literais curtos que apareçam no texto.

                Título do capítulo: $chapterTitle

                Texto:
                $truncated
            """.trimIndent()

            val settings = userAiSettings
            ensureProviderSelected(settings)
            val rawJson = if (shouldUseFirebaseDefault(settings)) {
                val response = runFirebaseWithFailover(
                    schema = smartChapterSchema(),
                    perAttemptTimeoutMs = 30_000L
                ) { model ->
                    model.generateContent(prompt)
                }
                response.text ?: error("Resposta vazia do modelo de IA.")
            } else {
                requestCustomProviderText(settings, prompt, expectJson = true)
            }

            val json = JSONObject(extractJsonObject(rawJson))
            val keyPointsArray = json.optJSONArray("keyPoints")
            val keyPoints = buildList {
                if (keyPointsArray != null) {
                    for (i in 0 until keyPointsArray.length()) {
                        add(keyPointsArray.optString(i))
                    }
                }
            }.filter { it.isNotBlank() }

            val themesArray = json.optJSONArray("themes")
            val themes = buildList {
                if (themesArray != null) {
                    for (i in 0 until themesArray.length()) {
                        add(themesArray.optString(i))
                    }
                }
            }.filter { it.isNotBlank() }

            val bookmarksArray = json.optJSONArray("smartBookmarks")
            val smartBookmarks = buildList {
                if (bookmarksArray != null) {
                    for (i in 0 until bookmarksArray.length()) {
                        val obj = bookmarksArray.optJSONObject(i) ?: continue
                        val title = obj.optString("title").trim()
                        val quote = obj.optString("quoteSnippet").trim()
                        val reason = obj.optString("reason").trim()
                        if (title.isNotBlank()) {
                            add(SmartBookmarkSuggestion(title, quote, reason))
                        }
                    }
                }
            }

            Result.success(
                SmartChapterInsight(
                    summary = json.optString("summary", "Resumo indisponível."),
                    keyPoints = keyPoints,
                    themes = themes,
                    estimatedMinutes = json.optInt("estimatedMinutes", 5).coerceAtLeast(1),
                    smartBookmarks = smartBookmarks
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Smart chapter analysis timed out", e)
            Result.failure(Exception("A análise inteligente demorou mais de 60 segundos. Tente novamente.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Smart chapter analysis failed", e)
            Result.failure(e)
        }
    }

    fun translateChapterStream(
        chapterTitle: String,
        chapterText: String,
        targetLanguage: String
    ): Flow<String> {
        val settings = userAiSettings
        if (settings.provider == AiProviderOption.NONE) {
            return flow {
                error("Nenhum provedor de IA selecionado. Escolha um provedor nas Definições.")
            }
        }

        val chunks = splitAiTranslationChunks(chapterText, maxChars = 10_000)
        return flow {
            if (chunks.isEmpty()) {
                return@flow
            }
            chunks.forEachIndexed { idx, chunk ->
                if (idx > 0) emit("\n\n")
                val headerLine = if (idx == 0) {
                    "Retorne apenas o texto traduzido (começando pelo título traduzido), sem comentários extras.\n\nTítulo: $chapterTitle\n\n"
                } else {
                    "Continue a tradução fielmente sem repetir trechos anteriores e sem comentários extras.\n\n"
                }
                val prompt = """
                    Traduza fielmente o trecho abaixo para $targetLanguage, preservando o tom literário, parágrafos e formatação natural de leitura.
                    $headerLine$chunk
                """.trimIndent()

                val chunkFlow = if (shouldUseFirebaseDefault(settings)) {
                    streamFirebaseWithFailover(prompt).catch { error ->
                        if (error is CancellationException) throw error
                        Log.e(TAG, "Chapter translation stream failed", error)
                        throw mapAiThrowableToFriendly(error)
                    }
                } else {
                    streamCustomProviderText(settings, prompt)
                }
                chunkFlow.collect { emit(it) }
            }
        }
    }

    private fun splitAiTranslationChunks(text: String, maxChars: Int): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.length <= maxChars) return listOf(trimmed)
        val paragraphs = trimmed.split(Regex("""(?:\r?\n[ \t]*){2,}"""))
        val chunks = mutableListOf<String>()
        val buf = StringBuilder()
        for (p in paragraphs) {
            val part = p.trim()
            if (part.isEmpty()) continue
            if (part.length > maxChars) {
                if (buf.isNotEmpty()) {
                    chunks.add(buf.toString().trim())
                    buf.clear()
                }
                var cursor = 0
                while (cursor < part.length) {
                    val end = (cursor + maxChars).coerceAtMost(part.length)
                    val cut = if (end < part.length) {
                        val safeBreak = part.lastIndexOf('\n', end).takeIf { it > cursor + maxChars / 2 }
                            ?: part.lastIndexOf(". ", end).takeIf { it > cursor + maxChars / 2 }?.plus(1)
                            ?: part.lastIndexOf(' ', end).takeIf { it > cursor + maxChars / 2 }
                            ?: end
                        safeBreak
                    } else end
                    chunks.add(part.substring(cursor, cut).trim())
                    cursor = cut
                }
            } else {
                val extra = if (buf.isEmpty()) part.length else part.length + 2
                if (buf.isNotEmpty() && buf.length + extra > maxChars) {
                    chunks.add(buf.toString().trim())
                    buf.clear()
                }
                if (buf.isNotEmpty()) buf.append("\n\n")
                buf.append(part)
            }
        }
        if (buf.isNotEmpty()) chunks.add(buf.toString().trim())
        return chunks
    }

    suspend fun lookupWordOrPhrase(
        term: String,
        contextSentence: String,
        targetLanguage: String
    ): Result<DictionaryLookupResult> {
        return try {
            val prompt = """
                Atue como dicionário e tradutor contextual. Responda em JSON válido com as chaves:
                "term", "partOfSpeech", "translation", "definitionPt", "contextMeaning", "exampleSentence".
                Termo selecionado: "$term"
                Frase de contexto: "$contextSentence"
                Idioma de tradução desejado: $targetLanguage
                Responda em português para definição e explicação contextual.
            """.trimIndent()

            val settings = userAiSettings
            ensureProviderSelected(settings)
            val jsonText = if (shouldUseFirebaseDefault(settings)) {
                val response = runFirebaseWithFailover(
                    schema = dictionarySchema(),
                    perAttemptTimeoutMs = 25_000L
                ) { model ->
                    model.generateContent(prompt)
                }
                response.text ?: error("Resposta vazia do dicionário de IA.")
            } else {
                requestCustomProviderText(settings, prompt, expectJson = true)
            }

            val json = JSONObject(extractJsonObject(jsonText))
            Result.success(
                DictionaryLookupResult(
                    term = json.optString("term", term),
                    partOfSpeech = json.optString("partOfSpeech", ""),
                    translation = json.optString("translation", ""),
                    definitionPt = json.optString("definitionPt", ""),
                    contextMeaning = json.optString("contextMeaning", ""),
                    exampleSentence = json.optString("exampleSentence", "")
                )
            )
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Dictionary lookup timed out", e)
            Result.failure(Exception("Consulta ao dicionário expirou. Tente novamente.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Dictionary lookup failed", e)
            Result.failure(e)
        }
    }

    suspend fun explainGrammarOrExpression(
        expression: String,
        contextSentence: String,
        targetLanguage: String = "Português"
    ): Result<String> {
        return try {
            val prompt = """
                Atue como professor prático de idiomas. Explique de forma curta, clara e direta (em $targetLanguage) a expressão ou frase abaixo:
                Expressão/frase: "$expression"
                Contexto no livro: "${contextSentence.ifBlank { expression }}"

                Inclua apenas o que for útil:
                1. Tradução natural em contexto.
                2. Estrutura gramatical, tempos verbais ou partículas importantes.
                3. Expressões idiomáticas, phrasal verbs, gírias ou falsos cognatos (se houver).
                4. Um exemplo extra curto com tradução.
                Seja conciso (máximo 140 palavras).
            """.trimIndent()

            val settings = userAiSettings
            ensureProviderSelected(settings)
            val text = if (shouldUseFirebaseDefault(settings)) {
                val response = runFirebaseWithFailover(perAttemptTimeoutMs = 25_000L) { model ->
                    model.generateContent(prompt)
                }
                response.text?.trim().orEmpty()
            } else {
                requestCustomProviderText(settings, prompt, expectJson = false).trim()
            }
            if (text.isBlank()) error("A IA retornou uma explicação vazia.")
            Result.success(text)
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("Explicação expirou. Tente novamente.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Grammar explanation failed", e)
            Result.failure(e)
        }
    }

    fun askChapterQuestionStream(
        bookTitle: String,
        chapterTitle: String,
        chapterText: String,
        history: List<Pair<String, String>>,
        question: String
    ): Flow<String> {
        val truncated = chapterText.take(14_000)
        val historyContext = if (history.isEmpty()) "" else {
            history.takeLast(6).joinToString("\n") { (role, msg) ->
                val label = if (role == "user") "Leitor" else "Assistente"
                "$label: $msg"
            }
        }
        val prompt = """
            Você é o assistente de leitura inteligente do GlowReader. Responda sempre em português claro, objetivo e útil, com base no livro/capítulo atual e no seu conhecimento geral quando o leitor pedir contexto ou pesquisa adicional.
            
            Livro: $bookTitle
            Capítulo atual: $chapterTitle
            
            Trecho de referência do capítulo:
            $truncated
            
            $historyContext
            
            Pergunta do leitor: $question
        """.trimIndent()

        val settings = userAiSettings
        if (settings.provider == AiProviderOption.NONE) {
            return flow {
                error("Nenhum provedor de IA selecionado. Escolha um provedor acima ou nas Definições.")
            }
        }
        return if (shouldUseFirebaseDefault(settings)) {
            streamFirebaseWithFailover(prompt).catch { error ->
                if (error is CancellationException) throw error
                Log.e(TAG, "Reader AI Q&A failed", error)
                throw mapAiThrowableToFriendly(error)
            }
        } else {
            streamCustomProviderText(settings, prompt)
        }
    }

    suspend fun extractTextFromPdfPageBitmap(
        bitmap: Bitmap,
        ocrLanguage: String = "Português"
    ): Result<String> {
        return try {
            val prompt = "Realize OCR de alta precisão considerando o idioma principal '$ocrLanguage'. Extraia todo o texto desta página de PDF de forma limpa e corrida em parágrafos legíveis para leitura em tela móvel (modo reflow), unindo palavras hifenizadas na quebra de linha, preservando tabelas em linhas legíveis e acentuação original. Não adicione comentários."
            val settings = userAiSettings
            ensureProviderSelected(settings)
            val extracted = if (shouldUseFirebaseDefault(settings)) {
                val response = runFirebaseWithFailover(perAttemptTimeoutMs = 35_000L) { model ->
                    model.generateContent(
                        content {
                            image(bitmap)
                            text(prompt)
                        }
                    )
                }
                response.text?.trim().orEmpty()
            } else {
                requestCustomProviderVision(settings, bitmap, prompt).trim()
            }
            if (extracted.isBlank()) {
                Result.failure(Exception("Não foi possível identificar texto nesta página."))
            } else {
                Result.success(extracted)
            }
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "PDF OCR extraction timed out", e)
            Result.failure(Exception("Extração de texto da página expirou.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "PDF OCR extraction failed", e)
            Result.failure(e)
        }
    }

    /**
     * Extracts text + normalized word/line coordinates for scanned PDF pages so highlighting and
     * synchronized TTS word highlights work even in Normal PDF view.
     */
    suspend fun extractPdfPageStructured(
        bitmap: Bitmap,
        ocrLanguage: String = "Português"
    ): Result<PdfAiStructuredPage> {
        return try {
            val prompt = """
                Realize OCR preciso desta página de PDF considerando o idioma '$ocrLanguage' (preserve rigorosamente acentuação, pontuação e palavras sem cortá-las no meio). Retorne um JSON válido com:
                - "cleanText": todo o texto da página em parágrafos legíveis na ordem de leitura (una palavras divididas por hífen na quebra de linha; se houver tabelas ou figuras relevantes, descreva-as brevemente em texto claro).
                - "lines": array de objetos representando cada linha visível da página na forma {"text": "texto exato da linha", "left": 0.08, "top": 0.12, "right": 0.90, "bottom": 0.145} com coordenadas normalizadas entre 0.0 e 1.0 relativas à imagem da página.
                Retorne apenas o JSON válido.
            """.trimIndent()
            val settings = userAiSettings
            ensureProviderSelected(settings)
            val raw = if (shouldUseFirebaseDefault(settings)) {
                runFirebaseWithFailover(perAttemptTimeoutMs = 35_000L) { model ->
                    model.generateContent(
                        content {
                            image(bitmap)
                            text(prompt)
                        }
                    ).text.orEmpty()
                }
            } else {
                requestCustomProviderVision(settings, bitmap, prompt)
            }
            val json = JSONObject(extractJsonObject(raw))
            val cleanText = json.optString("cleanText").trim()
            val linesArr = json.optJSONArray("lines")
            val wordBoxes = mutableListOf<PdfWordBox>()
            val assembledText = StringBuilder()

            if (linesArr != null && linesArr.length() > 0) {
                for (i in 0 until linesArr.length()) {
                    val obj = linesArr.optJSONObject(i) ?: continue
                    val lineText = obj.optString("text").trim()
                    if (lineText.isEmpty()) continue
                    if (assembledText.isNotEmpty()) assembledText.append("\n")
                    val lineStart = assembledText.length
                    assembledText.append(lineText)

                    val l = obj.optDouble("left", 0.08).toFloat().coerceIn(0f, 0.95f)
                    val t = obj.optDouble("top", 0.05).toFloat().coerceIn(0f, 0.98f)
                    val r = obj.optDouble("right", 0.92).toFloat().coerceIn(l + 0.02f, 1f)
                    val b = obj.optDouble("bottom", (t + 0.025f).toDouble()).toFloat().coerceIn(t + 0.008f, 1f)

                    val words = Regex("\\S+").findAll(lineText).toList()
                    val totalChars = lineText.length.coerceAtLeast(1)
                    val width = (r - l).coerceAtLeast(0.02f)
                    for (m in words) {
                        val wLeft = l + width * (m.range.first.toFloat() / totalChars)
                        val wRight = l + width * ((m.range.last + 1).toFloat() / totalChars)
                        wordBoxes.add(
                            PdfWordBox(
                                text = m.value,
                                leftNorm = wLeft,
                                topNorm = t,
                                rightNorm = wRight,
                                bottomNorm = b,
                                chapterCharStart = lineStart + m.range.first,
                                chapterCharEnd = lineStart + m.range.last + 1
                            )
                        )
                    }
                }
            }

            val finalClean = if (cleanText.isNotBlank() && assembledText.length < cleanText.length / 2) {
                cleanText
            } else {
                assembledText.toString().ifBlank { cleanText }
            }

            if (finalClean.isBlank()) {
                Result.failure(Exception("Nenhum texto identificável nesta página."))
            } else {
                Result.success(PdfAiStructuredPage(cleanText = finalClean, wordBoxes = wordBoxes))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Fallback to simple OCR text extraction if structured JSON fails
            val fallback = extractTextFromPdfPageBitmap(bitmap)
            fallback.map { txt -> PdfAiStructuredPage(cleanText = txt, wordBoxes = emptyList()) }
        }
    }

    suspend fun describeMediaForTts(bitmap: Bitmap, captionHint: String): Result<String> {
        return try {
            val prompt = buildString {
                append("Descreva de forma clara, objetiva e natural em português (2 a 4 frases) esta imagem, gráfico, diagrama ou tabela de um livro para ser lida em voz alta pelo leitor TTS.")
                if (captionHint.isNotBlank()) {
                    append(" Legenda/contexto existente: \"$captionHint\".")
                }
                append(" Se houver texto ou números na tabela/figura, mencione os principais dados.")
            }
            val settings = userAiSettings
            ensureProviderSelected(settings)
            val reply = if (shouldUseFirebaseDefault(settings)) {
                runFirebaseWithFailover(perAttemptTimeoutMs = 30_000L) { model ->
                    model.generateContent(
                        content {
                            image(bitmap)
                            text(prompt)
                        }
                    ).text?.trim().orEmpty()
                }
            } else {
                requestCustomProviderVision(settings, bitmap, prompt).trim()
            }
            if (reply.isBlank()) {
                Result.failure(Exception("Não foi possível gerar descrição da imagem."))
            } else {
                Result.success(reply)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (t: Throwable) {
            Result.failure(if (t is Exception) t else IllegalStateException(t.localizedMessage ?: "Falha ao descrever figura."))
        }
    }

    suspend fun repairReflowChapterWithAi(
        chapterTitle: String,
        chapterText: String,
        mediaPlaceholders: List<Pair<Int, String>> = emptyList()
    ): Result<String> {
        return repairAndOrganizeChapterWithAi(chapterTitle, chapterText, mediaPlaceholders)
            .map { it.cleanedText }
    }

    suspend fun repairAndOrganizeChapterWithAi(
        chapterTitle: String,
        chapterText: String,
        mediaPlaceholders: List<Pair<Int, String>> = emptyList()
    ): Result<AiChapterRepairResult> {
        return try {
            val truncated = chapterText.take(18_000)
            val mediaHint = if (mediaPlaceholders.isEmpty()) "" else {
                "\nMarcadores de objetos (mantenha EXATAMENTE os tokens [[M_0]], [[M_1]] onde aparecerem para não perder imagens/tabelas, podendo melhorar apenas o texto ao redor):\n" +
                    mediaPlaceholders.joinToString("\n") { (idx, label) -> "[[M_$idx]] -> $label" }
            }
            val prompt = """
                Você é um revisor tipográfico e editor de eBooks (EPUB/PDF/Web).
                Organize este capítulo para leitura fluida e narração contínua em voz alta (TTS):
                - Corrija palavras separadas por quebra de linha/hífen, falhas de OCR, quebras de parágrafo no meio de frases sem ponto final e espaços irregulares.
                - Remova lixo residual de página/site (números de página soltos, rodapés repetidos, links de menu) se existirem.
                - Estruture um título limpo em "cleanedTitle" e preserve/organize subcapítulos no texto usando "## Subtítulo" quando houver seções claras.
                - Separe parágrafos reais com uma única linha em branco (\n\n) e preserve integralmente a história/conteúdo sem resumir.$mediaHint
                Retorne JSON válido com as chaves: {"cleanedTitle": "...", "cleanedText": "..."}.

                Título original: $chapterTitle

                Texto:
                $truncated
            """.trimIndent()

            val settings = userAiSettings
            ensureProviderSelected(settings)
            val raw = if (shouldUseFirebaseDefault(settings)) {
                runFirebaseWithFailover(perAttemptTimeoutMs = 35_000L) { model ->
                    model.generateContent(prompt).text?.trim().orEmpty()
                }
            } else {
                requestCustomProviderText(settings, prompt, expectJson = true).trim()
            }
            if (raw.isBlank()) {
                return Result.failure(Exception("A IA não retornou texto corrigido."))
            }
            val parsed = runCatching {
                val json = JSONObject(extractJsonObject(raw))
                val cTitle = json.optString("cleanedTitle").trim().ifBlank { chapterTitle }
                val cText = json.optString("cleanedText").trim()
                if (cText.isNotBlank()) AiChapterRepairResult(cTitle, cText) else null
            }.getOrNull() ?: AiChapterRepairResult(chapterTitle, raw)

            Result.success(parsed)
        } catch (e: TimeoutCancellationException) {
            Result.failure(Exception("A organização do texto com IA expirou. Tente novamente.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun generateSmartIndex(
        bookTitle: String,
        chapters: List<com.example.data.local.ChapterEntity>
    ): Result<List<SmartIndexEntry>> {
        if (chapters.isEmpty()) return Result.success(emptyList())
        return try {
            val digest = chapters.take(28).joinToString("\n\n") { ch ->
                val headings = com.example.data.local.parseChapterHeadingsJson(ch.headingsJson)
                    .take(10)
                    .joinToString(" | ") { "[Nível ${it.level}] ${it.title}" }
                val excerpt = ch.contentText.take(650).replace("\n", " ")
                "[Cap ${ch.chapterIndex}] Título do Capítulo: ${ch.title}\nSubtítulos/Subcapítulos detectados: ${headings.ifBlank { "nenhum explícito (identifique subseções pelo texto)" }}\nTrecho: $excerpt"
            }.take(18_000)

            val prompt = """
                Crie um Índice Inteligente hierárquico e detalhado em português para o livro "$bookTitle".
                Inclua OBRIGATORIAMENTE cada capítulo com seu título completo (level=1) E também seus subcapítulos/subtópicos internos (level=2 ou 3) sempre que houver seções ou mudanças de cena/tema.
                Retorne JSON válido com chave "entries": array de objetos:
                {"title": "título da entrada", "chapterTitle": "título completo do capítulo pai", "subchapterTitle": "nome do subcapítulo/subseção se level>1 ou vazio", "level": 1|2|3, "chapterIndex": 0-based int, "topicSummary": "resumo curto em 1 frase"}.
                
                Conteúdo:
                $digest
            """.trimIndent()

            val settings = userAiSettings
            ensureProviderSelected(settings)
            val jsonText = if (shouldUseFirebaseDefault(settings)) {
                val response = runFirebaseWithFailover(
                    schema = smartIndexSchema(),
                    perAttemptTimeoutMs = 30_000L
                ) { model ->
                    model.generateContent(prompt)
                }
                response.text ?: error("Resposta vazia do índice inteligente.")
            } else {
                requestCustomProviderText(settings, prompt, expectJson = true)
            }

            val json = JSONObject(extractJsonObject(jsonText))
            val arr = json.optJSONArray("entries")
            val entries = buildList {
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val obj = arr.optJSONObject(i) ?: continue
                        val rawChIdx = obj.optInt("chapterIndex", 0)
                        val rawChapterTitle = obj.optString("chapterTitle").trim()
                        val subTitle = obj.optString("subchapterTitle").trim()
                        val rawTitle = obj.optString("title").trim().ifBlank { subTitle.ifBlank { rawChapterTitle } }
                        val level = obj.optInt("level", if (subTitle.isNotBlank()) 2 else 1).coerceIn(1, 3)
                        val summary = obj.optString("topicSummary").trim()

                        val (resolvedChIdx, resolvedChTitle, resolvedOffset) = resolveSmartIndexTarget(
                            chapters = chapters,
                            rawChapterIndex = rawChIdx,
                            entryTitle = rawTitle,
                            entryChapterTitle = rawChapterTitle,
                            subTitle = subTitle
                        )
                        val title = rawTitle.ifBlank { resolvedChTitle }
                        if (title.isNotEmpty()) {
                            add(
                                SmartIndexEntry(
                                    title = title,
                                    chapterIndex = resolvedChIdx,
                                    charOffset = resolvedOffset,
                                    topicSummary = summary,
                                    chapterTitle = resolvedChTitle,
                                    subchapterTitle = subTitle,
                                    level = level
                                )
                            )
                        }
                    }
                }
            }
            Result.success(entries)
        } catch (e: TimeoutCancellationException) {
            Log.e(TAG, "Smart index timed out", e)
            Result.failure(Exception("A geração do índice inteligente expirou.", e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Smart index failed", e)
            Result.failure(e)
        }
    }

    private fun ensureProviderSelected(settings: UserAiSettings) {
        if (settings.provider == AiProviderOption.NONE) {
            error("Nenhum provedor de IA selecionado. Escolha um provedor nas Definições.")
        }
    }

    private fun shouldUseFirebaseDefault(settings: UserAiSettings): Boolean {
        return settings.provider == AiProviderOption.FIREBASE_GEMINI
    }

    private suspend fun executeGeminiApiWithFailover(
        settings: UserAiSettings,
        requestedClean: String,
        bodyBuilder: (modelName: String) -> String,
        responseParser: (rawBody: String) -> String
    ): String {
        val baseUrl = geminiBaseUrlOverride?.trimEnd('/') ?: settings.baseUrlFor()
        val keyEntries = settings.resolvedGeminiKeys()
        if (keyEntries.isEmpty()) {
            error("Configure sua chave API para ${AiProviderOption.GEMINI_API.labelPt} nas Definições.")
        }
        val jsonMedia = "application/json; charset=utf-8".toMediaType()
        var allQuotaErrMsg: String? = null
        for ((keyIdx, keyEntry) in keyEntries.withIndex()) {
            val keyValue = keyEntry.key
            val initialPrimary = effectiveGeminiApiModel(requestedClean, keyValue)
            val fallbackList = buildGeminiFallbackModels(initialPrimary).let { list ->
                if (!initialPrimary.equals(requestedClean, ignoreCase = true) &&
                    list.none { it.equals(requestedClean, ignoreCase = true) }
                ) {
                    listOf(initialPrimary, requestedClean) + list.drop(1)
                } else {
                    list
                }
            }
            val queue = ArrayDeque(fallbackList)
            val tried = LinkedHashSet<String>()
            var discoveredFetched = false
            var firstErrMsg: String? = null
            var lastErrMsg = "Modelo Gemini indisponível."
            var quotaExceededOnKey = false
            var sawQuota429OnKey = false
            var firstQuotaMsg: String? = null
            var sawOverload503 = false
            var firstOverloadMsg: String? = null
            val overloadedCandidates = mutableListOf<String>()
            var waitedForTransient429 = false

            fun enqueueDiscoveredIfNeeded() {
                if (!discoveredFetched) {
                    discoveredFetched = true
                    discoverGeminiGenerateContentModels(baseUrl, keyValue).forEach { discovered ->
                        if (tried.none { it.equals(discovered, ignoreCase = true) } &&
                            queue.none { it.equals(discovered, ignoreCase = true) }
                        ) {
                            queue.addLast(discovered)
                        }
                    }
                }
            }

            try {
                while (queue.isNotEmpty() || !discoveredFetched) {
                    if (queue.isEmpty()) {
                        enqueueDiscoveredIfNeeded()
                        if (queue.isEmpty()) break
                    }
                    val candidateModel = queue.removeFirst()
                    if (!tried.add(candidateModel.lowercase())) continue
                    val url = "$baseUrl/models/$candidateModel:generateContent"
                    val payloadJson = bodyBuilder(candidateModel)
                    val req = Request.Builder()
                        .url(url)
                        .header("x-goog-api-key", keyValue)
                        .post(payloadJson.toRequestBody(jsonMedia))
                        .build()
                    val attempt = httpClient.newCall(req).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (resp.isSuccessful) {
                            resolvedGeminiFallbackTriple = Triple(keyValue.hashCode(), requestedClean, candidateModel)
                            Result.success(responseParser(raw))
                        } else {
                            val errMsg = "Erro Gemini API (${resp.code}): ${extractErrorMessage(raw)}"
                            when {
                                isGeminiPerModelZeroQuota(raw) -> {
                                    resolvedGeminiFallbackTriple = null
                                    if (firstErrMsg == null) firstErrMsg = errMsg
                                    lastErrMsg = errMsg
                                    null
                                }
                                isGeminiQuotaExceeded(resp.code, raw) -> {
                                    resolvedGeminiFallbackTriple = null
                                    val isTransientRpm = isGeminiRateLimitTransient(raw)
                                    if (keyEntries.size > 1 && !isTransientRpm) {
                                        Result.failure(GeminiKeyQuotaExceededException(errMsg))
                                    } else {
                                        sawQuota429OnKey = true
                                        if (firstQuotaMsg == null) firstQuotaMsg = errMsg
                                        val retryWaitMs = extractRetryDelayMillis(raw)
                                        if (!waitedForTransient429 && (retryWaitMs != null || isTransientRpm)) {
                                            waitedForTransient429 = true
                                            delay((retryWaitMs ?: 350L).coerceIn(150L, 2500L))
                                        }
                                        null
                                    }
                                }
                                isGeminiTransientOverloadError(resp.code, raw) -> {
                                    resolvedGeminiFallbackTriple = null
                                    sawOverload503 = true
                                    if (firstOverloadMsg == null) firstOverloadMsg = errMsg
                                    if (overloadedCandidates.size < 3 &&
                                        overloadedCandidates.none { it.equals(candidateModel, ignoreCase = true) }
                                    ) {
                                        overloadedCandidates.add(candidateModel)
                                    }
                                    if (queue.isNotEmpty() || !discoveredFetched) {
                                        delay(200L)
                                    }
                                    null
                                }
                                isGeminiModelUnavailableError(resp.code, raw) -> {
                                    if (firstErrMsg == null) firstErrMsg = errMsg
                                    lastErrMsg = errMsg
                                    val suggested = extractSuggestedGeminiModel(raw)
                                    if (suggested != null &&
                                        tried.none { it.equals(suggested, ignoreCase = true) } &&
                                        queue.none { it.equals(suggested, ignoreCase = true) }
                                    ) {
                                        queue.addFirst(suggested)
                                    }
                                    null
                                }
                                else -> Result.failure(IllegalStateException(errMsg))
                            }
                        }
                    }
                    if (attempt != null) {
                        val ex = attempt.exceptionOrNull()
                        if (ex is GeminiKeyQuotaExceededException) {
                            quotaExceededOnKey = true
                            allQuotaErrMsg = ex.message
                            break
                        }
                        return attempt.getOrThrow()
                    }
                }

                // One calm retry on the best non-preview overloaded model if every model returned 503/busy
                if (!quotaExceededOnKey && sawOverload503 && overloadedCandidates.isNotEmpty()) {
                    val retryTarget = overloadedCandidates.firstOrNull {
                        !it.contains("preview", ignoreCase = true) && !it.contains("-exp", ignoreCase = true)
                    } ?: overloadedCandidates.first()
                    delay(750L)
                    val retryUrl = "$baseUrl/models/$retryTarget:generateContent"
                    val retryReq = Request.Builder()
                        .url(retryUrl)
                        .header("x-goog-api-key", keyValue)
                        .post(bodyBuilder(retryTarget).toRequestBody(jsonMedia))
                        .build()
                    val retryText = httpClient.newCall(retryReq).execute().use { resp ->
                        val raw = resp.body?.string().orEmpty()
                        if (resp.isSuccessful) {
                            resolvedGeminiFallbackTriple = Triple(keyValue.hashCode(), requestedClean, retryTarget)
                            responseParser(raw)
                        } else {
                            null
                        }
                    }
                    if (retryText != null) {
                        return retryText
                    }
                }
            } catch (q: GeminiKeyQuotaExceededException) {
                quotaExceededOnKey = true
                allQuotaErrMsg = q.message
            }

            if (quotaExceededOnKey || sawQuota429OnKey) {
                allQuotaErrMsg = firstQuotaMsg ?: allQuotaErrMsg
                if (keyIdx < keyEntries.lastIndex) {
                    val nextEntry = keyEntries[keyIdx + 1]
                    resolvedGeminiFallbackTriple = null
                    onGeminiActiveKeyAutoSwitched?.invoke(nextEntry)
                    continue
                }
                error(formatGeminiUserFriendlyError(429, allQuotaErrMsg.orEmpty(), keyEntries.size))
            }
            if (sawOverload503) {
                error(formatGeminiUserFriendlyError(503, firstOverloadMsg.orEmpty(), keyEntries.size))
            }
            error(firstErrMsg ?: lastErrMsg)
        }
        error(formatGeminiUserFriendlyError(429, allQuotaErrMsg.orEmpty(), keyEntries.size))
    }

    private suspend fun executeCustomHttpWithOverloadRetry(
        providerLabel: String,
        reqBuilder: Request.Builder
    ): String {
        for (attempt in 0..1) {
            val req = reqBuilder.build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (resp.isSuccessful) return raw
                val msg = extractErrorMessage(raw)
                val isOverload = resp.code in listOf(429, 502, 503, 504, 529) ||
                    isGeminiTransientOverloadError(resp.code, raw)
                if (isOverload && attempt == 0) {
                    delay(750L)
                    return@use
                }
                if (isGeminiTransientOverloadError(resp.code, raw)) {
                    error("Servidor do provedor $providerLabel temporariamente ocupado (Erro ${resp.code} — alta demanda global, não é problema com a sua chave). Aguarde alguns segundos e tente novamente.")
                }
                error("Erro $providerLabel (${resp.code}): $msg")
            }
        }
        error("Falha temporária ao contatar $providerLabel.")
    }

    private suspend fun requestCustomProviderText(
        settings: UserAiSettings,
        prompt: String,
        expectJson: Boolean
    ): String = withContext(Dispatchers.IO) {
        ensureProviderSelected(settings)
        val provider = settings.provider
        val apiKey = settings.apiKeyFor()
        if (provider.requiresApiKey && apiKey.isBlank()) {
            error("Configure sua chave API para ${provider.labelPt} nas Definições.")
        }
        val model = settings.modelFor()
        val jsonMedia = "application/json; charset=utf-8".toMediaType()

        when (provider) {
            AiProviderOption.GEMINI_API -> {
                val requestedClean = model.trim().removePrefix("models/").ifBlank { DEFAULT_GEMINI_MODEL }
                executeGeminiApiWithFailover(
                    settings = settings,
                    requestedClean = requestedClean,
                    bodyBuilder = { buildGeminiTextRequestBodyJson(prompt = prompt, expectJson = expectJson) },
                    responseParser = { raw -> extractGeminiCandidateText(raw) }
                )
            }

            AiProviderOption.ANTHROPIC -> {
                val url = "${settings.baseUrlFor()}/messages"
                val bodyObj = JSONObject().apply {
                    put("model", model)
                    put("max_tokens", 2048)
                    put("messages", JSONArray().put(
                        JSONObject().put("role", "user").put("content", prompt)
                    ))
                }
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", "2023-06-01")
                    .post(bodyObj.toString().toRequestBody(jsonMedia))
                val raw = executeCustomHttpWithOverloadRetry("Anthropic", reqBuilder)
                val obj = JSONObject(raw)
                val contentArr = obj.optJSONArray("content")
                buildString {
                    if (contentArr != null) {
                        for (i in 0 until contentArr.length()) {
                            val block = contentArr.optJSONObject(i) ?: continue
                            if (block.optString("type") == "text") {
                                append(block.optString("text"))
                            }
                        }
                    }
                }
            }

            AiProviderOption.OPENAI,
            AiProviderOption.OPENROUTER,
            AiProviderOption.GROQ,
            AiProviderOption.CUSTOM_OPENAI -> {
                val url = "${settings.baseUrlFor()}/chat/completions"
                val bodyObj = JSONObject().apply {
                    put("model", model)
                    put("messages", JSONArray().put(
                        JSONObject().put("role", "user").put("content", prompt)
                    ))
                    if (expectJson && provider != AiProviderOption.CUSTOM_OPENAI) {
                        put("response_format", JSONObject().put("type", "json_object"))
                    }
                }
                val reqBuilder = Request.Builder()
                    .url(url)
                    .post(bodyObj.toString().toRequestBody(jsonMedia))
                if (apiKey.isNotBlank()) {
                    reqBuilder.header("Authorization", "Bearer $apiKey")
                }
                if (provider == AiProviderOption.OPENROUTER) {
                    reqBuilder.header("X-Title", "GlowReader")
                    reqBuilder.header("HTTP-Referer", "https://glowreader.app")
                }
                val raw = executeCustomHttpWithOverloadRetry(provider.shortLabel, reqBuilder)
                val obj = JSONObject(raw)
                obj.optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    .orEmpty()
            }

            AiProviderOption.NONE,
            AiProviderOption.FIREBASE_GEMINI -> ""
        }
    }

    private suspend fun requestCustomProviderVision(
        settings: UserAiSettings,
        bitmap: Bitmap,
        prompt: String
    ): String = withContext(Dispatchers.IO) {
        ensureProviderSelected(settings)
        val provider = settings.provider
        val apiKey = settings.apiKeyFor()
        if (provider.requiresApiKey && apiKey.isBlank()) {
            error("Configure sua chave API para ${provider.labelPt} nas Definições.")
        }
        val b64 = bitmapToJpegBase64(bitmap)
        val model = settings.modelFor()
        val jsonMedia = "application/json; charset=utf-8".toMediaType()

        when (provider) {
            AiProviderOption.GEMINI_API -> {
                val requestedClean = model.trim().removePrefix("models/").ifBlank { DEFAULT_GEMINI_MODEL }
                val parts = JSONArray()
                    .put(JSONObject().put("inlineData", JSONObject().apply {
                        put("mimeType", "image/jpeg")
                        put("data", b64)
                    }))
                    .put(JSONObject().put("text", prompt))
                val visionPayload = JSONObject().put(
                    "contents",
                    JSONArray().put(JSONObject().put("parts", parts))
                ).toString()
                executeGeminiApiWithFailover(
                    settings = settings,
                    requestedClean = requestedClean,
                    bodyBuilder = { visionPayload },
                    responseParser = { raw -> extractGeminiCandidateText(raw) }
                )
            }

            AiProviderOption.ANTHROPIC -> {
                val url = "${settings.baseUrlFor()}/messages"
                val contentBlocks = JSONArray()
                    .put(JSONObject().apply {
                        put("type", "image")
                        put("source", JSONObject().apply {
                            put("type", "base64")
                            put("media_type", "image/jpeg")
                            put("data", b64)
                        })
                    })
                    .put(JSONObject().apply {
                        put("type", "text")
                        put("text", prompt)
                    })
                val bodyObj = JSONObject().apply {
                    put("model", model)
                    put("max_tokens", 2048)
                    put("messages", JSONArray().put(
                        JSONObject().put("role", "user").put("content", contentBlocks)
                    ))
                }
                val reqBuilder = Request.Builder()
                    .url(url)
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", "2023-06-01")
                    .post(bodyObj.toString().toRequestBody(jsonMedia))
                val raw = executeCustomHttpWithOverloadRetry("Anthropic", reqBuilder)
                JSONObject(raw).optJSONArray("content")
                    ?.optJSONObject(0)
                    ?.optString("text")
                    .orEmpty()
            }

            AiProviderOption.OPENAI,
            AiProviderOption.OPENROUTER,
            AiProviderOption.CUSTOM_OPENAI -> {
                val url = "${settings.baseUrlFor()}/chat/completions"
                val contentBlocks = JSONArray()
                    .put(JSONObject().apply {
                        put("type", "text")
                        put("text", prompt)
                    })
                    .put(JSONObject().apply {
                        put("type", "image_url")
                        put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64"))
                    })
                val bodyObj = JSONObject().apply {
                    put("model", model)
                    put("messages", JSONArray().put(
                        JSONObject().put("role", "user").put("content", contentBlocks)
                    ))
                }
                val reqBuilder = Request.Builder()
                    .url(url)
                    .post(bodyObj.toString().toRequestBody(jsonMedia))
                if (apiKey.isNotBlank()) {
                    reqBuilder.header("Authorization", "Bearer $apiKey")
                }
                if (provider == AiProviderOption.OPENROUTER) {
                    reqBuilder.header("X-Title", "GlowReader")
                    reqBuilder.header("HTTP-Referer", "https://glowreader.app")
                }
                val raw = executeCustomHttpWithOverloadRetry(provider.shortLabel, reqBuilder)
                JSONObject(raw).optJSONArray("choices")
                    ?.optJSONObject(0)
                    ?.optJSONObject("message")
                    ?.optString("content")
                    .orEmpty()
            }

            AiProviderOption.GROQ -> {
                if (model.contains("vision", ignoreCase = true) || model.contains("llama-4", ignoreCase = true)) {
                    val url = "${settings.baseUrlFor()}/chat/completions"
                    val contentBlocks = JSONArray()
                        .put(JSONObject().put("type", "text").put("text", prompt))
                        .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$b64")))
                    val bodyObj = JSONObject().apply {
                        put("model", model)
                        put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", contentBlocks)))
                    }
                    val reqBuilder = Request.Builder()
                        .url(url)
                        .header("Authorization", "Bearer $apiKey")
                        .post(bodyObj.toString().toRequestBody(jsonMedia))
                    val raw = executeCustomHttpWithOverloadRetry("Groq", reqBuilder)
                    JSONObject(raw).optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")?.optString("content").orEmpty()
                } else {
                    runFirebaseWithFailover(perAttemptTimeoutMs = 30_000L) { fbModel ->
                        fbModel.generateContent(content { image(bitmap); text(prompt) }).text.orEmpty()
                    }
                }
            }

            AiProviderOption.NONE,
            AiProviderOption.FIREBASE_GEMINI -> ""
        }
    }

    private fun streamCustomProviderText(
        settings: UserAiSettings,
        prompt: String
    ): Flow<String> = flow {
        ensureProviderSelected(settings)
        val provider = settings.provider
        val apiKey = settings.apiKeyFor()
        if (provider.requiresApiKey && apiKey.isBlank()) {
            error("Configure sua chave API para ${provider.labelPt} nas Definições.")
        }
        val model = settings.modelFor()
        val jsonMedia = "application/json; charset=utf-8".toMediaType()

        if (provider == AiProviderOption.GEMINI_API) {
            val baseUrl = geminiBaseUrlOverride?.trimEnd('/') ?: settings.baseUrlFor()
            val requestedClean = model.trim().removePrefix("models/").ifBlank { DEFAULT_GEMINI_MODEL }
            val keyEntries = settings.resolvedGeminiKeys()
            if (keyEntries.isEmpty()) {
                error("Configure sua chave API para ${provider.labelPt} nas Definições.")
            }
            var allQuotaErrMsg: String? = null
            for ((keyIdx, keyEntry) in keyEntries.withIndex()) {
                val keyValue = keyEntry.key
                val initialPrimary = effectiveGeminiApiModel(requestedClean, keyValue)
                val fallbackList = buildGeminiFallbackModels(initialPrimary).let { list ->
                    if (!initialPrimary.equals(requestedClean, ignoreCase = true) &&
                        list.none { it.equals(requestedClean, ignoreCase = true) }
                    ) {
                        listOf(initialPrimary, requestedClean) + list.drop(1)
                    } else {
                        list
                    }
                }
                val queue = ArrayDeque(fallbackList)
                val tried = LinkedHashSet<String>()
                var discoveredFetched = false
                var firstErrMsg: String? = null
                var lastErrMsg = "Modelo Gemini indisponível."
                var completed = false
                var quotaExceededOnKey = false
                var sawQuota429OnKey = false
                var firstQuotaMsg: String? = null
                var sawOverload503 = false
                var firstOverloadMsg: String? = null
                val overloadedCandidates = mutableListOf<String>()
                var waitedForTransient429 = false
                var emittedAnyChunk = false
                try {
                    while (queue.isNotEmpty() || !discoveredFetched) {
                        if (queue.isEmpty()) {
                            discoveredFetched = true
                            discoverGeminiGenerateContentModels(baseUrl, keyValue).forEach { discovered ->
                                if (tried.none { it.equals(discovered, ignoreCase = true) } &&
                                    queue.none { it.equals(discovered, ignoreCase = true) }
                                ) {
                                    queue.addLast(discovered)
                                }
                            }
                            if (queue.isEmpty()) break
                        }
                        val candidateModel = queue.removeFirst()
                        if (!tried.add(candidateModel.lowercase())) continue
                        val url = "$baseUrl/models/$candidateModel:streamGenerateContent?alt=sse"
                        val bodyObj = JSONObject().apply {
                            put("contents", JSONArray().put(
                                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                            ))
                        }
                        val req = Request.Builder()
                            .url(url)
                            .header("x-goog-api-key", keyValue)
                            .post(bodyObj.toString().toRequestBody(jsonMedia))
                            .build()
                        var retryNextModel = false
                        httpClient.newCall(req).execute().use { resp ->
                            if (!resp.isSuccessful) {
                                val errBody = resp.body?.string().orEmpty()
                                val errMsg = "Erro ${provider.shortLabel} (${resp.code}): ${extractErrorMessage(errBody)}"
                                when {
                                    isGeminiPerModelZeroQuota(errBody) && !emittedAnyChunk -> {
                                        resolvedGeminiFallbackTriple = null
                                        if (firstErrMsg == null) firstErrMsg = errMsg
                                        lastErrMsg = errMsg
                                        retryNextModel = true
                                        return@use
                                    }
                                    isGeminiQuotaExceeded(resp.code, errBody) && !emittedAnyChunk -> {
                                        resolvedGeminiFallbackTriple = null
                                        val isTransientRpm = isGeminiRateLimitTransient(errBody)
                                        if (keyEntries.size > 1 && !isTransientRpm) {
                                            quotaExceededOnKey = true
                                            allQuotaErrMsg = errMsg
                                            return@use
                                        } else {
                                            sawQuota429OnKey = true
                                            if (firstQuotaMsg == null) firstQuotaMsg = errMsg
                                            val retryWaitMs = extractRetryDelayMillis(errBody)
                                            if (!waitedForTransient429 && (retryWaitMs != null || isTransientRpm)) {
                                                waitedForTransient429 = true
                                                delay((retryWaitMs ?: 350L).coerceIn(150L, 2500L))
                                            }
                                            retryNextModel = true
                                            return@use
                                        }
                                    }
                                    isGeminiTransientOverloadError(resp.code, errBody) && !emittedAnyChunk -> {
                                        resolvedGeminiFallbackTriple = null
                                        sawOverload503 = true
                                        if (firstOverloadMsg == null) firstOverloadMsg = errMsg
                                        if (overloadedCandidates.size < 3 &&
                                            overloadedCandidates.none { it.equals(candidateModel, ignoreCase = true) }
                                        ) {
                                            overloadedCandidates.add(candidateModel)
                                        }
                                        retryNextModel = true
                                        return@use
                                    }
                                    isGeminiModelUnavailableError(resp.code, errBody) -> {
                                        if (firstErrMsg == null) firstErrMsg = errMsg
                                        lastErrMsg = errMsg
                                        val suggested = extractSuggestedGeminiModel(errBody)
                                        if (suggested != null &&
                                            tried.none { it.equals(suggested, ignoreCase = true) } &&
                                            queue.none { it.equals(suggested, ignoreCase = true) }
                                        ) {
                                            queue.addFirst(suggested)
                                        }
                                        retryNextModel = true
                                        return@use
                                    }
                                    else -> error(errMsg)
                                }
                            }
                            resolvedGeminiFallbackTriple = Triple(keyValue.hashCode(), requestedClean, candidateModel)
                            val source = resp.body?.source() ?: error("Stream vazio do provedor.")
                            while (!source.exhausted()) {
                                val line = source.readUtf8Line() ?: break
                                if (!line.startsWith("data:")) continue
                                val payload = line.removePrefix("data:").trim()
                                if (payload.isEmpty() || payload == "[DONE]") continue
                                val chunkText = runCatching {
                                    JSONObject(payload).optJSONArray("candidates")
                                        ?.optJSONObject(0)
                                        ?.optJSONObject("content")
                                        ?.optJSONArray("parts")
                                        ?.optJSONObject(0)
                                        ?.optString("text")
                                        .orEmpty()
                                }.getOrDefault("")
                                if (chunkText.isNotEmpty()) {
                                    emittedAnyChunk = true
                                    emit(chunkText)
                                }
                            }
                            completed = true
                        }
                        if (quotaExceededOnKey) break
                        if (completed) return@flow
                        if (!retryNextModel) break
                        if (sawOverload503 && (queue.isNotEmpty() || !discoveredFetched)) {
                            delay(200L)
                        }
                    }

                    // One calm retry on the best non-preview overloaded model if every model returned 503/busy
                    if (!completed && !quotaExceededOnKey && !emittedAnyChunk && sawOverload503 && overloadedCandidates.isNotEmpty()) {
                        val retryTarget = overloadedCandidates.firstOrNull {
                            !it.contains("preview", ignoreCase = true) && !it.contains("-exp", ignoreCase = true)
                        } ?: overloadedCandidates.first()
                        delay(750L)
                        val retryUrl = "$baseUrl/models/$retryTarget:streamGenerateContent?alt=sse"
                        val bodyObj = JSONObject().apply {
                            put("contents", JSONArray().put(
                                JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))
                            ))
                        }
                        val retryReq = Request.Builder()
                            .url(retryUrl)
                            .header("x-goog-api-key", keyValue)
                            .post(bodyObj.toString().toRequestBody(jsonMedia))
                            .build()
                        httpClient.newCall(retryReq).execute().use { resp ->
                            if (resp.isSuccessful) {
                                resolvedGeminiFallbackTriple = Triple(keyValue.hashCode(), requestedClean, retryTarget)
                                val source = resp.body?.source() ?: error("Stream vazio do provedor.")
                                while (!source.exhausted()) {
                                    val line = source.readUtf8Line() ?: break
                                    if (!line.startsWith("data:")) continue
                                    val payload = line.removePrefix("data:").trim()
                                    if (payload.isEmpty() || payload == "[DONE]") continue
                                    val chunkText = runCatching {
                                        JSONObject(payload).optJSONArray("candidates")
                                            ?.optJSONObject(0)
                                            ?.optJSONObject("content")
                                            ?.optJSONArray("parts")
                                            ?.optJSONObject(0)
                                            ?.optString("text")
                                            .orEmpty()
                                    }.getOrDefault("")
                                    if (chunkText.isNotEmpty()) {
                                        emittedAnyChunk = true
                                        emit(chunkText)
                                    }
                                }
                                completed = true
                            }
                        }
                        if (completed) return@flow
                    }
                } catch (q: GeminiKeyQuotaExceededException) {
                    if (!emittedAnyChunk) {
                        quotaExceededOnKey = true
                        allQuotaErrMsg = q.message
                    } else {
                        throw q
                    }
                }
                if (quotaExceededOnKey || sawQuota429OnKey) {
                    allQuotaErrMsg = firstQuotaMsg ?: allQuotaErrMsg
                    if (keyIdx < keyEntries.lastIndex) {
                        val nextEntry = keyEntries[keyIdx + 1]
                        resolvedGeminiFallbackTriple = null
                        onGeminiActiveKeyAutoSwitched?.invoke(nextEntry)
                        continue
                    }
                    error(formatGeminiUserFriendlyError(429, allQuotaErrMsg.orEmpty(), keyEntries.size))
                }
                if (sawOverload503) {
                    error(formatGeminiUserFriendlyError(503, firstOverloadMsg.orEmpty(), keyEntries.size))
                }
                if (!completed) error(firstErrMsg ?: lastErrMsg)
            }
            error(formatGeminiUserFriendlyError(429, allQuotaErrMsg.orEmpty(), keyEntries.size))
        }

        val reqBuilder = when (provider) {
            AiProviderOption.GEMINI_API -> error("Unreachable")
            AiProviderOption.ANTHROPIC -> {
                val url = "${settings.baseUrlFor()}/messages"
                val bodyObj = JSONObject().apply {
                    put("model", model)
                    put("max_tokens", 4096)
                    put("stream", true)
                    put("messages", JSONArray().put(
                        JSONObject().put("role", "user").put("content", prompt)
                    ))
                }
                Request.Builder()
                    .url(url)
                    .header("x-api-key", apiKey)
                    .header("anthropic-version", "2023-06-01")
                    .post(bodyObj.toString().toRequestBody(jsonMedia))
            }
            else -> {
                val url = "${settings.baseUrlFor()}/chat/completions"
                val bodyObj = JSONObject().apply {
                    put("model", model)
                    put("stream", true)
                    put("messages", JSONArray().put(
                        JSONObject().put("role", "user").put("content", prompt)
                    ))
                }
                Request.Builder()
                    .url(url)
                    .post(bodyObj.toString().toRequestBody(jsonMedia))
                    .apply {
                        if (apiKey.isNotBlank()) header("Authorization", "Bearer $apiKey")
                        if (provider == AiProviderOption.OPENROUTER) {
                            header("X-Title", "GlowReader")
                            header("HTTP-Referer", "https://glowreader.app")
                        }
                    }
            }
        }

        for (attempt in 0..1) {
            var shouldRetry = false
            httpClient.newCall(reqBuilder.build()).execute().use { resp ->
                if (!resp.isSuccessful) {
                    val errBody = resp.body?.string().orEmpty()
                    val isOverload = resp.code in listOf(429, 502, 503, 504, 529) ||
                        isGeminiTransientOverloadError(resp.code, errBody)
                    if (isOverload && attempt == 0) {
                        shouldRetry = true
                        return@use
                    }
                    if (isGeminiTransientOverloadError(resp.code, errBody)) {
                        error("Servidor do provedor ${provider.shortLabel} temporariamente ocupado (Erro ${resp.code} — alta demanda global, não é problema com a sua chave). Aguarde alguns segundos e tente novamente.")
                    }
                    error("Erro ${provider.shortLabel} (${resp.code}): ${extractErrorMessage(errBody)}")
                }
                val source = resp.body?.source() ?: error("Stream vazio do provedor.")
                while (!source.exhausted()) {
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val payload = line.removePrefix("data:").trim()
                    if (payload.isEmpty() || payload == "[DONE]") continue
                val chunkText = runCatching {
                    val obj = JSONObject(payload)
                    when (provider) {
                        AiProviderOption.GEMINI_API -> {
                            obj.optJSONArray("candidates")
                                ?.optJSONObject(0)
                                ?.optJSONObject("content")
                                ?.optJSONArray("parts")
                                ?.optJSONObject(0)
                                ?.optString("text")
                                .orEmpty()
                        }
                        AiProviderOption.ANTHROPIC -> {
                            if (obj.optString("type") == "content_block_delta") {
                                obj.optJSONObject("delta")?.optString("text").orEmpty()
                            } else ""
                        }
                        else -> {
                            obj.optJSONArray("choices")
                                ?.optJSONObject(0)
                                ?.optJSONObject("delta")
                                ?.optString("content")
                                .orEmpty()
                        }
                    }
                }.getOrDefault("")
                if (chunkText.isNotEmpty()) {
                    emit(chunkText)
                }
            }
                return@flow
            }
            if (!shouldRetry) break
            delay(750L)
        }
    }.flowOn(Dispatchers.IO)

    private fun bitmapToJpegBase64(bitmap: Bitmap): String {
        val baos = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 86, baos)
        return Base64.encodeToString(baos.toByteArray(), Base64.NO_WRAP)
    }

    private fun extractJsonObject(raw: String): String {
        val trimmed = raw.trim()
        if (trimmed.startsWith("{") && trimmed.endsWith("}")) return trimmed
        val fenced = Regex("```(?:json)?\\s*([\\s\\S]*?)```", RegexOption.IGNORE_CASE).find(trimmed)
        if (fenced != null) {
            val inner = fenced.groupValues[1].trim()
            if (inner.startsWith("{")) return inner
        }
        val first = trimmed.indexOf('{')
        val last = trimmed.lastIndexOf('}')
        return if (first in 0 until last) trimmed.substring(first, last + 1) else trimmed
    }

    private fun buildGeminiTextRequestBodyJson(prompt: String, expectJson: Boolean): String {
        val buf = Buffer()
        JsonWriter.of(buf).use { w ->
            w.beginObject()
            w.name("contents").beginArray()
            w.beginObject()
            w.name("parts").beginArray()
            w.beginObject()
            w.name("text").value(prompt)
            w.endObject()
            w.endArray()
            w.endObject()
            w.endArray()
            if (expectJson) {
                w.name("generationConfig").beginObject()
                w.name("responseMimeType").value("application/json")
                w.endObject()
            }
            w.endObject()
        }
        return buf.readUtf8()
    }

    private fun extractGeminiCandidateText(raw: String): String {
        if (raw.isBlank()) return ""
        return runCatching {
            val reader = JsonReader.of(Buffer().writeUtf8(raw)).apply { isLenient = true }
            reader.use { r ->
                if (r.peek() != JsonReader.Token.BEGIN_OBJECT) return@runCatching ""
                r.beginObject()
                while (r.hasNext()) {
                    if (r.nextName() == "candidates" && r.peek() == JsonReader.Token.BEGIN_ARRAY) {
                        r.beginArray()
                        if (r.hasNext() && r.peek() == JsonReader.Token.BEGIN_OBJECT) {
                            r.beginObject()
                            while (r.hasNext()) {
                                if (r.nextName() == "content" && r.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                    r.beginObject()
                                    while (r.hasNext()) {
                                        if (r.nextName() == "parts" && r.peek() == JsonReader.Token.BEGIN_ARRAY) {
                                            r.beginArray()
                                            while (r.hasNext()) {
                                                if (r.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                                    r.beginObject()
                                                    while (r.hasNext()) {
                                                        if (r.nextName() == "text" && r.peek() == JsonReader.Token.STRING) {
                                                            return@runCatching r.nextString()
                                                        } else {
                                                            r.skipValue()
                                                        }
                                                    }
                                                    r.endObject()
                                                } else {
                                                    r.skipValue()
                                                }
                                            }
                                            r.endArray()
                                        } else {
                                            r.skipValue()
                                        }
                                    }
                                    r.endObject()
                                } else {
                                    r.skipValue()
                                }
                            }
                            r.endObject()
                        }
                    } else {
                        r.skipValue()
                    }
                }
                ""
            }
        }.getOrDefault("")
    }

    private fun extractErrorMessage(raw: String): String {
        if (raw.isBlank()) return "resposta vazia."
        return runCatching {
            val reader = JsonReader.of(Buffer().writeUtf8(raw)).apply { isLenient = true }
            var nestedMsg: String? = null
            var topMsg: String? = null
            reader.use { r ->
                if (r.peek() == JsonReader.Token.BEGIN_OBJECT) {
                    r.beginObject()
                    while (r.hasNext()) {
                        when (r.nextName()) {
                            "error" -> if (r.peek() == JsonReader.Token.BEGIN_OBJECT) {
                                r.beginObject()
                                while (r.hasNext()) {
                                    if (r.nextName() == "message" && r.peek() == JsonReader.Token.STRING) {
                                        nestedMsg = r.nextString()
                                    } else {
                                        r.skipValue()
                                    }
                                }
                                r.endObject()
                            } else {
                                r.skipValue()
                            }
                            "message" -> if (r.peek() == JsonReader.Token.STRING) {
                                topMsg = r.nextString()
                            } else {
                                r.skipValue()
                            }
                            else -> r.skipValue()
                        }
                    }
                    r.endObject()
                }
            }
            nestedMsg?.takeIf { it.isNotBlank() }
                ?: topMsg?.takeIf { it.isNotBlank() }
                ?: raw.take(180)
        }.getOrDefault(raw.take(180))
    }

    private fun discoverGeminiGenerateContentModels(baseUrl: String, apiKey: String): List<String> {
        val cacheKey = "${baseUrl.trimEnd('/')}:${apiKey.hashCode()}"
        discoveredModelsByKey[cacheKey]?.let { return it }
        val req = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/models")
            .header("x-goog-api-key", apiKey)
            .get()
            .build()
        val discovered = httpClient.newCall(req).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (isGeminiQuotaExceeded(resp.code, raw)) {
                throw GeminiKeyQuotaExceededException("Erro Gemini API (${resp.code}): ${extractErrorMessage(raw)}")
            }
            if (!resp.isSuccessful) emptyList()
            else parseAndRankDiscoveredGeminiModels(raw)
        }
        if (discovered.isNotEmpty()) {
            discoveredModelsByKey[cacheKey] = discovered
        }
        return discovered
    }

    companion object {
        private const val TAG = "GeminiReaderService"
        const val DEFAULT_GEMINI_MODEL = "gemini-3.5-flash-lite"

        fun buildGeminiFallbackModels(requestedModel: String): List<String> {
            val primary = requestedModel.trim().removePrefix("models/").ifBlank { DEFAULT_GEMINI_MODEL }
            val candidates = listOf(
                primary,
                DEFAULT_GEMINI_MODEL,
                "gemini-3.8-flash-lite",
                "gemini-3.8-flash",
                "gemini-3.6-flash",
                "gemini-helium",
                "gemini-2.5-flash-lite",
                "gemini-3-flash-preview"
            )
            return candidates.distinctBy { it.lowercase() }
        }

        fun extractSuggestedGeminiModel(rawBody: String): String? {
            if (rawBody.isBlank()) return null
            val match = Regex(
                """(?:use|try|switch to|update.*?to)\s+(?:models/)?(gemini-[a-z0-9._-]+)""",
                RegexOption.IGNORE_CASE
            ).find(rawBody) ?: Regex(
                """models/(gemini-[a-z0-9._-]+)""",
                RegexOption.IGNORE_CASE
            ).findAll(rawBody).lastOrNull()
            return match?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
        }

        fun parseAndRankDiscoveredGeminiModels(rawJson: String): List<String> {
            if (rawJson.isBlank()) return emptyList()
            val excludedFragments = listOf(
                "-tts", "embedding", "imagen", "veo", "aqa",
                "robotics", "native-audio", "dialog", "computer-use", "deep-research"
            )
            val modelObjects = mutableListOf<String>()
            val modelsKeyIdx = rawJson.indexOf("\"models\"")
            val arrayStart = if (modelsKeyIdx >= 0) rawJson.indexOf('[', modelsKeyIdx) else rawJson.indexOf('[')
            if (arrayStart >= 0) {
                var inStr = false
                var escaped = false
                var objDepth = 0
                var objStart = -1
                for (i in (arrayStart + 1) until rawJson.length) {
                    val ch = rawJson[i]
                    if (escaped) {
                        escaped = false
                        continue
                    }
                    if (ch == '\\' && inStr) {
                        escaped = true
                        continue
                    }
                    if (ch == '"') {
                        inStr = !inStr
                        continue
                    }
                    if (inStr) continue
                    when (ch) {
                        '{' -> {
                            if (objDepth == 0) objStart = i
                            objDepth++
                        }
                        '}' -> {
                            if (objDepth > 0) objDepth--
                            if (objDepth == 0 && objStart >= 0) {
                                modelObjects.add(rawJson.substring(objStart, i + 1))
                                objStart = -1
                            }
                        }
                        ']' -> if (objDepth == 0) break
                    }
                }
            }
            val nameRegex = Regex(""""name"\s*:\s*"([^"]+)"""")
            val methodsRegex = Regex(""""supportedGenerationMethods"\s*:\s*\[([^\]]*)\]""")
            val usable = buildList {
                for (objStr in modelObjects) {
                    val rawName = nameRegex.find(objStr)?.groupValues?.getOrNull(1)
                        ?.trim()?.removePrefix("models/") ?: continue
                    if (!rawName.startsWith("gemini-", ignoreCase = true)) continue
                    val lowerName = rawName.lowercase()
                    if (excludedFragments.any { lowerName.contains(it) }) continue
                    val methodsBlock = methodsRegex.find(objStr)?.groupValues?.getOrNull(1).orEmpty()
                    if (!methodsBlock.contains("\"generateContent\"", ignoreCase = true)) continue
                    add(rawName)
                }
            }.distinctBy { it.lowercase() }

            fun rank(id: String): Int {
                val l = id.lowercase()
                val isPreview = l.contains("preview") || l.contains("-exp")
                return when {
                    l == "gemini-3.5-flash-lite" -> 0
                    l == "gemini-helium" -> 1
                    l == "gemini-3.8-flash-lite" -> 2
                    l == "gemini-3.8-flash" -> 3
                    l == "gemini-3.6-flash" -> 4
                    !isPreview && l.startsWith("gemini-3") && l.contains("flash-lite") -> 5
                    !isPreview && l.startsWith("gemini-3") && l.contains("flash") -> 5
                    !isPreview && l.startsWith("gemini-3") -> 6
                    l == "gemini-2.5-flash-lite" -> 7
                    !isPreview && l.contains("flash") && !l.contains("2.5-flash") && !l.contains("2.0") && !l.contains("1.5") -> 8
                    !isPreview && l.contains("pro") && !l.contains("2.5") && !l.contains("1.5") -> 9
                    !isPreview && l.contains("2.5-flash-lite") -> 10
                    isPreview && l.contains("flash") -> 14
                    isPreview -> 16
                    else -> 20
                }
            }
            return usable.sortedBy(::rank)
        }

        fun isGeminiQuotaExceeded(httpCode: Int, rawBody: String): Boolean {
            if (httpCode == 429) return true
            val lower = rawBody.lowercase()
            return httpCode in listOf(403, 429) && (
                lower.contains("resource_exhausted") ||
                    lower.contains("quota exceeded") ||
                    lower.contains("rate limit")
                )
        }

        fun isGeminiPerModelZeroQuota(rawBody: String): Boolean {
            val lower = rawBody.lowercase()
            return lower.contains("limit: 0") ||
                lower.contains("limit=0") ||
                lower.contains("\"quotavalue\": \"0\"")
        }

        fun isGeminiRateLimitTransient(rawBody: String): Boolean {
            val lower = rawBody.lowercase()
            return lower.contains("perminute") ||
                lower.contains("per minute") ||
                lower.contains("requests per minute") ||
                lower.contains("please retry in") ||
                lower.contains("rpm") ||
                (lower.contains("rate limit") && !lower.contains("quota exceeded"))
        }

        fun extractRetryDelayMillis(rawBody: String): Long? {
            if (rawBody.isBlank()) return null
            val match = Regex("""(?:retryDelay["']?\s*:\s*["']|retry in\s+)(\d+(?:\.\d+)?)s""", RegexOption.IGNORE_CASE)
                .find(rawBody)
            val sec = match?.groupValues?.getOrNull(1)?.toDoubleOrNull() ?: return null
            if (sec <= 0.0 || sec > 5.0) return null
            return (sec * 1000.0).toLong().coerceIn(150L, 4500L)
        }

        fun isGeminiTransientOverloadError(httpCode: Int, rawBody: String): Boolean {
            if (httpCode in listOf(500, 502, 503, 504, 529)) return true
            val lower = rawBody.lowercase()
            return lower.contains("high demand") ||
                lower.contains("experiencing high demand") ||
                lower.contains("overloaded") ||
                lower.contains("temporarily unavailable") ||
                lower.contains("service unavailable") ||
                lower.contains("try again later") ||
                lower.contains("\"status\":\"unavailable\"") ||
                lower.contains("\"status\": \"unavailable\"") ||
                (lower.contains("unavailable") && !lower.contains("no longer available")) ||
                lower.contains("capacity") ||
                lower.contains("server is busy")
        }

        fun formatGeminiUserFriendlyError(httpCode: Int, rawMessage: String, keyCount: Int = 1): String {
            return if (isGeminiTransientOverloadError(httpCode, rawMessage)) {
                val codeLabel = if (httpCode > 0) httpCode else 503
                "Servidor do Google Gemini temporariamente congestionado (Erro $codeLabel — tráfego global alto nos servidores do modelo, não é outra pessoa usando sua chave). O app tentou alternar de modelo automaticamente; aguarde alguns segundos e tente novamente."
            } else {
                "Cota de uso atingida (HTTP 429) em todas as $keyCount chave(s) Gemini salvas. Esse limite é da conta gratuita/por minuto do Google no modelo atual (não indica chave compartilhada) — aguarde 1 minuto, selecione outro modelo ou adicione uma chave reserva nas Definições."
            }
        }

        fun isGeminiModelUnavailableError(httpCode: Int, rawBody: String): Boolean {
            if (httpCode == 404) return true
            return isGeminiModelUnavailableMessage(rawBody)
        }

        fun isGeminiModelUnavailableMessage(message: String): Boolean {
            if (message.isBlank()) return false
            val lower = message.lowercase()
            return lower.contains("no longer available") ||
                lower.contains("is not found for api version") ||
                lower.contains("not supported for generatecontent") ||
                lower.contains("model not found") ||
                lower.contains("deprecated")
        }

        private fun normalizeForIndexMatch(raw: String): String {
            if (raw.isBlank()) return ""
            val nfd = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFD)
            return nfd
                .replace(Regex("\\p{M}+"), "")
                .lowercase()
                .replace(Regex("[^\\p{L}\\p{N}]+"), " ")
                .trim()
        }

        fun resolveSmartIndexTarget(
            chapters: List<com.example.data.local.ChapterEntity>,
            rawChapterIndex: Int,
            entryTitle: String,
            entryChapterTitle: String,
            subTitle: String = ""
        ): Triple<Int, String, Int> {
            if (chapters.isEmpty()) return Triple(0, entryChapterTitle.ifBlank { entryTitle }, 0)

            val candidateByIndex = chapters.firstOrNull { it.chapterIndex == rawChapterIndex }
                ?: chapters.getOrNull(rawChapterIndex.coerceIn(0, chapters.lastIndex))
                ?: chapters.first()

            val normEntryCh = normalizeForIndexMatch(entryChapterTitle)
            val normEntryTitle = normalizeForIndexMatch(entryTitle)

            fun findHeadingOffset(ch: com.example.data.local.ChapterEntity): Int? {
                val headings = com.example.data.local.parseChapterHeadingsJson(ch.headingsJson)
                val queries = listOf(subTitle, entryTitle).filter { it.isNotBlank() }
                for (q in queries) {
                    val normQ = normalizeForIndexMatch(q)
                    headings.firstOrNull {
                        it.title.equals(q, ignoreCase = true) ||
                            (normQ.length >= 3 && normalizeForIndexMatch(it.title) == normQ)
                    }?.let { return it.charOffset.coerceIn(0, ch.contentText.length) }
                }
                for (q in queries) {
                    val trimmed = q.trim()
                    if (trimmed.length >= 4) {
                        val pos = ch.contentText.indexOf(trimmed, ignoreCase = true)
                        if (pos >= 0) return pos
                    }
                }
                return null
            }

            fun matchesChapter(ch: com.example.data.local.ChapterEntity): Boolean {
                val normCh = normalizeForIndexMatch(ch.title)
                if (normCh.isEmpty()) return false
                if (normEntryCh.isNotEmpty() &&
                    (normCh == normEntryCh ||
                        (normEntryCh.length >= 4 && (normCh.contains(normEntryCh) || normEntryCh.contains(normCh))))
                ) {
                    return true
                }
                if (normEntryTitle.length >= 4 &&
                    (normCh == normEntryTitle || normCh.contains(normEntryTitle) || normEntryTitle.contains(normCh))
                ) {
                    return true
                }
                return false
            }

            val resolvedChapter = if (matchesChapter(candidateByIndex)) {
                candidateByIndex
            } else {
                chapters.firstOrNull { matchesChapter(it) }
                    ?: chapters.firstOrNull { ch ->
                        val queries = listOf(subTitle, entryTitle).filter { it.trim().length >= 4 }
                        val headings = com.example.data.local.parseChapterHeadingsJson(ch.headingsJson)
                        queries.any { q ->
                            val nq = normalizeForIndexMatch(q)
                            headings.any { normalizeForIndexMatch(it.title) == nq }
                        }
                    }
                    ?: chapters.firstOrNull { ch ->
                        val q = subTitle.ifBlank { entryTitle }.trim()
                        q.length >= 6 && ch.contentText.indexOf(q, ignoreCase = true) >= 0
                    }
                    ?: candidateByIndex
            }

            val offset = if (subTitle.isNotBlank() || normalizeForIndexMatch(resolvedChapter.title) != normEntryTitle) {
                findHeadingOffset(resolvedChapter) ?: 0
            } else {
                0
            }
            return Triple(resolvedChapter.chapterIndex, resolvedChapter.title, offset)
        }
    }
}
