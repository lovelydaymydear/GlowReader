package com.example.engine

import android.util.Log
import com.example.data.remote.DictionaryLookupResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/**
 * High-reliability multi-engine translator and dictionary fallback:
 * 1. Google Translate Web API (no key needed, instant, multi-language)
 * 2. Multi-language Wiktionary REST API for definitions, grammar and phonetics
 */
object OnlineTranslatorFallback {

    private const val TAG = "OnlineTranslator"

    private val client = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    private fun mapLanguageToCode(langName: String): String {
        val lower = langName.lowercase().trim()
        return when {
            lower.contains("portug") -> "pt"
            lower.contains("ingl") || lower.contains("engl") -> "en"
            lower.contains("espan") || lower.contains("span") -> "es"
            lower.contains("franc") || lower.contains("fren") -> "fr"
            lower.contains("alem") || lower.contains("germ") -> "de"
            lower.contains("ital") -> "it"
            lower.contains("japon") || lower.contains("japan") -> "ja"
            lower.contains("chin") -> "zh"
            lower.contains("russ") -> "ru"
            else -> "pt"
        }
    }

    /**
     * Translates arbitrary text into the target language using the chosen web engine.
     * Supported engines: AUTO, GOOGLE_WEB, MYMEMORY, LIBRETRANSLATE.
     */
    suspend fun translateText(
        text: String,
        targetLang: String,
        engine: String = "AUTO"
    ): Result<String> = withContext(Dispatchers.IO) {
        if (text.isBlank()) return@withContext Result.success("")
        val langCode = mapLanguageToCode(targetLang)
        val normEngine = engine.uppercase().trim().ifBlank { "AUTO" }

        val paragraphs = text.split("\n\n")
        val translatedParagraphs = mutableListOf<String>()

        try {
            for (paragraph in paragraphs) {
                val trimmed = paragraph.trim()
                if (trimmed.isEmpty()) {
                    translatedParagraphs.add("")
                    continue
                }

                if (trimmed.length <= 1400) {
                    translatedParagraphs.add(translateChunkWithEngine(trimmed, langCode, normEngine))
                } else {
                    val sentences = trimmed.split(Regex("(?<=[.!?])\\s+"))
                    val subBuilder = StringBuilder()
                    val batch = StringBuilder()
                    for (sentence in sentences) {
                        if (batch.length + sentence.length > 1000 && batch.isNotEmpty()) {
                            val subTr = translateChunkWithEngine(batch.toString(), langCode, normEngine)
                            if (subBuilder.isNotEmpty()) subBuilder.append(" ")
                            subBuilder.append(subTr)
                            batch.clear()
                        }
                        if (batch.isNotEmpty()) batch.append(" ")
                        batch.append(sentence)
                    }
                    if (batch.isNotEmpty()) {
                        val subTr = translateChunkWithEngine(batch.toString(), langCode, normEngine)
                        if (subBuilder.isNotEmpty()) subBuilder.append(" ")
                        subBuilder.append(subTr)
                    }
                    translatedParagraphs.add(subBuilder.toString().ifBlank { trimmed })
                }
            }

            val finalResult = translatedParagraphs.joinToString("\n\n").trim()
            if (finalResult.isNotBlank()) {
                Result.success(finalResult)
            } else {
                Result.failure(IllegalStateException("Tradução vazia."))
            }
        } catch (e: Exception) {
            Log.e(TAG, "Web translation error ($normEngine)", e)
            Result.failure(e)
        }
    }

    internal fun translatorDisplayName(engineKey: String): String = when (engineKey.uppercase().trim()) {
        "GOOGLE_WEB", "GOOGLE" -> "Google Tradutor"
        "MYMEMORY" -> "MyMemory"
        "LIBRETRANSLATE" -> "LibreTranslate"
        "AI" -> "IA Configurada"
        else -> "Automático"
    }

    private fun translateChunkWithEngine(chunk: String, targetLangCode: String, engine: String): String {
        val order = when (engine) {
            "MYMEMORY" -> listOf("MYMEMORY", "GOOGLE_WEB")
            "LIBRETRANSLATE" -> listOf("LIBRETRANSLATE", "GOOGLE_WEB")
            "GOOGLE_WEB", "GOOGLE" -> listOf("GOOGLE_WEB")
            else -> listOf("GOOGLE_WEB", "MYMEMORY", "LIBRETRANSLATE")
        }
        for (provider in order) {
            val attempt = when (provider) {
                "MYMEMORY" -> runCatching { translateWithMyMemory(chunk, targetLangCode) }.getOrNull()
                "LIBRETRANSLATE" -> runCatching { translateWithLibreTranslate(chunk, targetLangCode) }.getOrNull()
                else -> runCatching { translateSingleChunk(chunk, targetLangCode) }.getOrNull()
            }
            if (!attempt.isNullOrBlank() && !attempt.equals(chunk, ignoreCase = false)) {
                return attempt
            }
        }
        return chunk
    }

    private fun translateSingleChunk(chunk: String, targetLangCode: String): String {
        val encoded = URLEncoder.encode(chunk, "UTF-8")
        val url = "https://translate.googleapis.com/translate_a/single?client=gtx&sl=auto&tl=$targetLangCode&dt=t&q=$encoded"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Android; Mobile; rv:120.0)")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return ""
            val body = response.body?.string() ?: return ""
            val jsonArray = JSONArray(body)
            val sentences = jsonArray.optJSONArray(0) ?: return ""
            val out = StringBuilder()
            for (i in 0 until sentences.length()) {
                val item = sentences.optJSONArray(i)
                val segment = item?.optString(0)
                if (!segment.isNullOrEmpty()) {
                    out.append(segment)
                }
            }
            return out.toString().trim()
        }
    }

    private fun translateWithMyMemory(chunk: String, targetLangCode: String): String {
        val clipped = chunk.take(480)
        val encoded = URLEncoder.encode(clipped, "UTF-8")
        // MyMemory requires explicit source pair; auto-fallback to en->target when source differs.
        val sourceGuess = if (targetLangCode == "en") "pt" else "en"
        val url = "https://api.mymemory.translated.net/get?q=$encoded&langpair=$sourceGuess|$targetLangCode"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "GlowReader/2.0 (Android)")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return ""
            val body = response.body?.string() ?: return ""
            val root = JSONObject(body)
            val translated = root.optJSONObject("responseData")?.optString("translatedText").orEmpty().trim()
            return if (translated.isNotBlank() && !translated.contains("MYMEMORY WARNING", ignoreCase = true)) translated else ""
        }
    }

    private fun translateWithLibreTranslate(chunk: String, targetLangCode: String): String {
        val payload = JSONObject().apply {
            put("q", chunk.take(1200))
            put("source", "auto")
            put("target", targetLangCode)
            put("format", "text")
        }
        val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url("https://libretranslate.com/translate")
            .post(body)
            .header("User-Agent", "GlowReader/2.0 (Android)")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return ""
            val respBody = response.body?.string() ?: return ""
            return JSONObject(respBody).optString("translatedText").trim()
        }
    }

    /**
     * Looks up word definition via selected dictionary source (Dicio, Priberam, Wiktionary) + Google Translate.
     */
    suspend fun lookupDefinition(
        term: String,
        contextSentence: String,
        targetLang: String,
        dictionarySource: String = "AUTO"
    ): Result<DictionaryLookupResult> = withContext(Dispatchers.IO) {
        val cleanTerm = term.trim().take(60)
        if (cleanTerm.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Termo vazio para consulta."))
        }

        try {
            val langCode = mapLanguageToCode(targetLang)
            val translatedTerm = if (cleanTerm.split(" ").size <= 6) {
                runCatching { translateSingleChunk(cleanTerm, langCode) }.getOrNull() ?: cleanTerm
            } else {
                cleanTerm
            }

            var definitionText = ""
            var partOfSpeechText = "vocábulo"
            val singleWord = cleanTerm.split(Regex("\\s+")).firstOrNull()?.lowercase()?.trim(',', '.', ';', ':', '!', '?').orEmpty()
            val encodedWord = URLEncoder.encode(singleWord.ifBlank { cleanTerm.lowercase() }, "UTF-8")

            if ((dictionarySource == "DICIO" || dictionarySource == "AUTO") && singleWord.isNotBlank()) {
                runCatching {
                    val slug = java.text.Normalizer.normalize(singleWord, java.text.Normalizer.Form.NFD)
                        .replace(Regex("\\p{InCombiningDiacriticalMarks}+"), "")
                        .replace(Regex("[^a-z0-9-]"), "")
                    if (slug.isNotBlank()) {
                        val req = Request.Builder()
                            .url("https://www.dicio.com.br/$slug/")
                            .header("User-Agent", "Mozilla/5.0 (Android; Mobile; rv:124.0)")
                            .build()
                        client.newCall(req).execute().use { resp ->
                            if (resp.isSuccessful) {
                                val html = resp.body?.string().orEmpty()
                                val sigMatch = Regex("<p[^>]*class=\"[^\"]*significado[^\"]*\"[^>]*>([\\s\\S]*?)</p>", RegexOption.IGNORE_CASE).find(html)
                                val rawSig = sigMatch?.groupValues?.get(1).orEmpty()
                                val cleanedSig = rawSig
                                    .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
                                    .replace(Regex("<[^>]+>"), " ")
                                    .replace(Regex("\\s+"), " ")
                                    .trim()
                                if (cleanedSig.length > 12) {
                                    definitionText = "[Dicio] $cleanedSig".take(550)
                                    partOfSpeechText = Regex("<span[^>]*class=\"cl\"[^>]*>(.*?)</span>", RegexOption.IGNORE_CASE)
                                        .find(rawSig)?.groupValues?.get(1)
                                        ?.replace(Regex("<[^>]+>"), "")?.trim()?.takeIf { it.isNotBlank() }
                                        ?: partOfSpeechText
                                }
                            }
                        }
                    }
                }
            }

            if (definitionText.isBlank() && (dictionarySource == "PRIBERAM" || dictionarySource == "AUTO") && singleWord.isNotBlank()) {
                runCatching {
                    val req = Request.Builder()
                        .url("https://dicionario.priberam.org/$encodedWord")
                        .header("User-Agent", "Mozilla/5.0 (Android; Mobile; rv:124.0)")
                        .build()
                    client.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val html = resp.body?.string().orEmpty()
                            val metaDesc = Regex("<meta[^>]*name=\"description\"[^>]*content=\"([^\"]+)\"", RegexOption.IGNORE_CASE)
                                .find(html)?.groupValues?.get(1).orEmpty().trim()
                            if (metaDesc.length > 20 && !metaDesc.contains("Consulte o significado", ignoreCase = true)) {
                                definitionText = "[Priberam] $metaDesc".take(550)
                            }
                        }
                    }
                }
            }

            if (definitionText.isBlank() && dictionarySource != "GOOGLE") {
                val wiktionaryUrl = "https://pt.wiktionary.org/api/rest_v1/page/definition/$encodedWord"
                val request = Request.Builder()
                    .url(wiktionaryUrl)
                    .header("User-Agent", "GlowReader/2.0 (Android; Educational Reader)")
                    .build()

                runCatching {
                    client.newCall(request).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val body = resp.body?.string().orEmpty()
                            val root = JSONObject(body)
                            val ptDefinitions = root.optJSONArray("pt") ?: root.optJSONArray("en")
                            if (ptDefinitions != null && ptDefinitions.length() > 0) {
                                val first = ptDefinitions.getJSONObject(0)
                                partOfSpeechText = first.optString("partOfSpeech", "vocábulo")
                                val defs = first.optJSONArray("definitions")
                                if (defs != null && defs.length() > 0) {
                                    val firstDef = defs.getJSONObject(0)
                                    val cleanWiki = firstDef.optString("definition", "")
                                        .replace(Regex("<[^>]+>"), " ")
                                        .replace(Regex("\\s+"), " ")
                                        .trim()
                                    if (cleanWiki.isNotBlank()) {
                                        definitionText = "[Wikcionário] $cleanWiki"
                                    }
                                }
                            }
                        }
                    }
                }
            }

            val translatedSentence = if (contextSentence.isNotBlank() && contextSentence.length <= 320) {
                runCatching { translateSingleChunk(contextSentence, langCode) }.getOrNull()
            } else null

            if (definitionText.isBlank()) {
                definitionText = if (translatedTerm.equals(cleanTerm, ignoreCase = true)) {
                    "Termo literário no contexto do livro: \"$cleanTerm\"."
                } else {
                    "Tradução direta ($targetLang): \"$translatedTerm\"."
                }
            }

            Result.success(
                DictionaryLookupResult(
                    term = cleanTerm,
                    partOfSpeech = partOfSpeechText,
                    translation = if (!translatedTerm.equals(cleanTerm, ignoreCase = true)) translatedTerm else "",
                    definitionPt = definitionText,
                    contextMeaning = translatedSentence?.let { "No contexto da frase: \"$it\"" }
                        ?: "Significado contextual na leitura atual.",
                    exampleSentence = contextSentence.ifBlank { "Exemplo presente no capítulo atual." }
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Dictionary lookup error", e)
            Result.failure(e)
        }
    }
}
