package com.example.engine

import android.util.Log
import com.example.data.remote.DictionaryLookupResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dispatcher
import okhttp3.FormBody
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class DetailedTranslationResult(
    val text: String,
    val engineKey: String,
    val totalTranslatableSegments: Int,
    val failedSegments: Int,
    val lastErrorMessage: String? = null
) {
    val isComplete: Boolean get() = failedSegments == 0
}

internal data class SegmentedDocument(
    val segments: List<String>,
    val separators: List<String>,
    val leadingWhitespace: String,
    val trailingWhitespace: String
) {
    fun reassemble(translatedSegments: List<String>): String {
        if (segments.isEmpty()) return ""
        val sb = StringBuilder(leadingWhitespace)
        for (i in segments.indices) {
            if (i > 0) {
                sb.append(separators.getOrElse(i - 1) { "\n\n" })
            }
            sb.append(translatedSegments.getOrElse(i) { segments[i] })
        }
        sb.append(trailingWhitespace)
        return sb.toString().trim()
    }
}

/**
 * High-reliability, strictly independent multi-engine web translator and dictionary fallback:
 * - GOOGLE_WEB: Google Translate POST API only (fast batching, zero URL truncation).
 * - MYMEMORY: MyMemory API only (smart source-language detection, full chunking <= 420 chars).
 * - LIBRETRANSLATE: LibreTranslate API only (full chunking <= 1400 chars, clear API errors).
 * - AUTO: Tries engines in order (Google -> MyMemory -> LibreTranslate) per batch/segment.
 *
 * Choosing a specific engine never silently calls another engine.
 */
object OnlineTranslatorFallback {

    private const val TAG = "OnlineTranslator"
    private const val GOOGLE_BATCH_MAX_CHARS = 3_600
    private const val GOOGLE_SINGLE_MAX_CHARS = 3_800
    private const val MYMEMORY_MAX_CHARS = 420
    private const val LIBRE_MAX_CHARS = 1_400

    private val defaultDispatcher = Dispatcher().apply {
        maxRequests = 16
        maxRequestsPerHost = 6
    }

    private val defaultClient: OkHttpClient = OkHttpClient.Builder()
        .dispatcher(defaultDispatcher)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .callTimeout(22, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    @Volatile
    internal var clientOverrideForTests: OkHttpClient? = null

    @Volatile
    internal var googleEndpointOverrideForTests: String? = null

    @Volatile
    internal var myMemoryEndpointOverrideForTests: String? = null

    @Volatile
    internal var libreEndpointOverrideForTests: String? = null

    private fun activeClient(): OkHttpClient = clientOverrideForTests ?: defaultClient

    private fun mapLanguageToCode(langName: String): String {
        val lower = langName.lowercase().trim()
        return when {
            lower == "pt" || lower.contains("portug") -> "pt"
            lower == "en" || lower.contains("ingl") || lower.contains("engl") -> "en"
            lower == "es" || lower.contains("espan") || lower.contains("span") -> "es"
            lower == "fr" || lower.contains("franc") || lower.contains("fren") -> "fr"
            lower == "de" || lower.contains("alem") || lower.contains("germ") -> "de"
            lower == "it" || lower.contains("ital") -> "it"
            lower == "ja" || lower.contains("japon") || lower.contains("japan") -> "ja"
            lower == "zh" || lower.contains("chin") -> "zh"
            lower == "ru" || lower.contains("russ") -> "ru"
            lower == "ko" || lower.contains("core") || lower.contains("korean") -> "ko"
            else -> "pt"
        }
    }

    internal fun translatorDisplayName(engineKey: String): String = when (engineKey.uppercase().trim()) {
        "GOOGLE_WEB", "GOOGLE" -> "Google Tradutor"
        "MYMEMORY" -> "MyMemory"
        "LIBRETRANSLATE" -> "LibreTranslate"
        "AI" -> "IA Configurada"
        else -> "Automático"
    }

    internal fun normalizeEngineKey(engine: String): String = when (engine.uppercase().trim()) {
        "GOOGLE", "GOOGLE_WEB" -> "GOOGLE_WEB"
        "MYMEMORY" -> "MYMEMORY"
        "LIBRETRANSLATE" -> "LIBRETRANSLATE"
        "AI" -> "AI"
        else -> "AUTO"
    }

    /**
     * Strictly independent provider list: picking Google/MyMemory/LibreTranslate never falls back
     * to a different provider. Only AUTO chains multiple providers.
     */
    internal fun providerOrderForEngine(engine: String): List<String> = when (normalizeEngineKey(engine)) {
        "GOOGLE_WEB" -> listOf("GOOGLE_WEB")
        "MYMEMORY" -> listOf("MYMEMORY")
        "LIBRETRANSLATE" -> listOf("LIBRETRANSLATE")
        else -> listOf("GOOGLE_WEB", "MYMEMORY", "LIBRETRANSLATE")
    }

    private fun batchMaxCharsForProvider(provider: String): Int = when (provider) {
        "MYMEMORY" -> MYMEMORY_MAX_CHARS
        "LIBRETRANSLATE" -> LIBRE_MAX_CHARS
        else -> GOOGLE_BATCH_MAX_CHARS
    }

    private fun singleMaxCharsForProvider(provider: String): Int = when (provider) {
        "MYMEMORY" -> MYMEMORY_MAX_CHARS
        "LIBRETRANSLATE" -> LIBRE_MAX_CHARS
        else -> GOOGLE_SINGLE_MAX_CHARS
    }

    private fun concurrencyForEngine(engine: String): Int = when (normalizeEngineKey(engine)) {
        "MYMEMORY" -> 2
        "LIBRETRANSLATE" -> 2
        else -> 4
    }

    /**
     * Translates arbitrary text into the target language using the chosen web engine.
     * Kept for callers expecting `Result<String>`. Fails if no translatable segments succeed.
     */
    suspend fun translateText(
        text: String,
        targetLang: String,
        engine: String = "AUTO"
    ): Result<String> {
        val detailed = translateTextDetailed(text, targetLang, engine)
        return detailed.map { it.text }
    }

    /**
     * Translates full text with paragraph preservation, smart batching, bounded concurrency,
     * instant cancellation, retry on transient failures, and exact reporting of any segments
     * that could not be translated.
     */
    suspend fun translateTextDetailed(
        text: String,
        targetLang: String,
        engine: String = "AUTO"
    ): Result<DetailedTranslationResult> = withContext(Dispatchers.IO) {
        if (text.isBlank()) {
            return@withContext Result.success(
                DetailedTranslationResult(
                    text = "",
                    engineKey = normalizeEngineKey(engine),
                    totalTranslatableSegments = 0,
                    failedSegments = 0
                )
            )
        }

        val targetLangCode = mapLanguageToCode(targetLang)
        val normEngine = normalizeEngineKey(engine)
        val providers = providerOrderForEngine(normEngine)
        val doc = segmentDocument(text)
        if (doc.segments.isEmpty()) {
            return@withContext Result.success(
                DetailedTranslationResult(
                    text = text.trim(),
                    engineKey = normEngine,
                    totalTranslatableSegments = 0,
                    failedSegments = 0
                )
            )
        }

        val detectedSourceLang = detectSourceLanguageCode(text, targetLangCode)
        val primaryProvider = providers.first()
        val batchLimit = batchMaxCharsForProvider(primaryProvider)

        val translatedOut = Array(doc.segments.size) { doc.segments[it] }
        val dedupCache = ConcurrentHashMap<String, String>()
        val translatableIndices = mutableListOf<Int>()

        for (i in doc.segments.indices) {
            if (isTranslatableSegment(doc.segments[i])) {
                translatableIndices.add(i)
            }
        }

        if (translatableIndices.isEmpty()) {
            return@withContext Result.success(
                DetailedTranslationResult(
                    text = doc.reassemble(translatedOut.toList()),
                    engineKey = normEngine,
                    totalTranslatableSegments = 0,
                    failedSegments = 0
                )
            )
        }

        // Only batch distinct single-line segments so newline-delimited responses map 1-to-1 cleanly.
        val uniqueByText = LinkedHashMap<String, MutableList<Int>>()
        for (idx in translatableIndices) {
            uniqueByText.getOrPut(doc.segments[idx]) { mutableListOf() }.add(idx)
        }

        val batchableEntries = mutableListOf<Pair<String, List<Int>>>()
        val standaloneEntries = mutableListOf<Pair<String, List<Int>>>()
        val singleLimit = singleMaxCharsForProvider(primaryProvider)

        for ((segText, indices) in uniqueByText) {
            if (!segText.contains('\n') && segText.length < batchLimit) {
                batchableEntries.add(segText to indices)
            } else if (segText.length <= singleLimit && !segText.contains('\n')) {
                batchableEntries.add(segText to indices)
            } else {
                standaloneEntries.add(segText to indices)
            }
        }

        val batches = buildParagraphBatches(batchableEntries, batchLimit)
        val semaphore = Semaphore(concurrencyForEngine(normEngine))
        val failedSegmentCount = AtomicInteger(0)
        val succeededSegmentCount = AtomicInteger(0)
        val lastError = AtomicReference<String?>(null)

        try {
            coroutineScope {
                val batchJobs = batches.map { batch ->
                    async {
                        currentCoroutineContext().ensureActive()
                        semaphore.withPermit {
                            val results = translateBatchWithProviders(
                                batchTexts = batch.map { it.first },
                                targetLangCode = targetLangCode,
                                detectedSourceLang = detectedSourceLang,
                                providers = providers
                            ) { errMsg -> lastError.set(errMsg) }

                            batch.forEachIndexed { localIdx, (src, indices) ->
                                val tr = results[localIdx]
                                if (tr != null) {
                                    dedupCache[src] = tr
                                    indices.forEach { translatedOut[it] = tr }
                                    succeededSegmentCount.addAndGet(indices.size)
                                } else {
                                    failedSegmentCount.addAndGet(indices.size)
                                }
                            }
                        }
                    }
                }

                val standaloneJobs = standaloneEntries.map { (src, indices) ->
                    async {
                        currentCoroutineContext().ensureActive()
                        semaphore.withPermit {
                            val tr = translateLongSegmentWithProviders(
                                segment = src,
                                targetLangCode = targetLangCode,
                                detectedSourceLang = detectedSourceLang,
                                providers = providers
                            ) { errMsg -> lastError.set(errMsg) }
                            if (tr != null) {
                                dedupCache[src] = tr
                                indices.forEach { translatedOut[it] = tr }
                                succeededSegmentCount.addAndGet(indices.size)
                            } else {
                                failedSegmentCount.addAndGet(indices.size)
                            }
                        }
                    }
                }

                batchJobs.awaitAll()
                standaloneJobs.awaitAll()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Translation error ($normEngine)", e)
            return@withContext Result.failure(e)
        }

        val succeeded = succeededSegmentCount.get()
        val failed = failedSegmentCount.get()
        val capturedError = lastError.get()
        if (succeeded == 0) {
            val engineLabel = translatorDisplayName(normEngine)
            val detail = capturedError?.takeIf { it.isNotBlank() } ?: "sem resposta válida"
            return@withContext Result.failure(
                IOException("Falha no $engineLabel ($detail). Tente novamente ou escolha outro motor.")
            )
        }

        val finalText = doc.reassemble(translatedOut.toList())
        if (finalText.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Tradução vazia."))
        }

        Result.success(
            DetailedTranslationResult(
                text = finalText,
                engineKey = normEngine,
                totalTranslatableSegments = translatableIndices.size,
                failedSegments = failed,
                lastErrorMessage = if (failed > 0) capturedError else null
            )
        )
    }

    /**
     * Heuristic used to detect previously saved broken translations where most of the chapter
     * remained identical to the original untranslated text.
     */
    internal fun looksMostlyUntranslated(original: String, translated: String?): Boolean {
        if (translated.isNullOrBlank()) return true
        val normOrig = normalizeForComparison(original)
        val normTrans = normalizeForComparison(translated)
        if (normOrig.length < 120) return false
        if (normOrig == normTrans) return true
        val origParas = original.split(Regex("""\r?\n+""")).map { normalizeForComparison(it) }.filter { it.length >= 25 }
        val transParas = translated.split(Regex("""\r?\n+""")).map { normalizeForComparison(it) }.filter { it.length >= 25 }
        if (origParas.size < 3 || transParas.isEmpty()) return false
        val transSet = transParas.toHashSet()
        val unchanged = origParas.count { it in transSet }
        return unchanged.toFloat() / origParas.size.toFloat() >= 0.75f
    }

    private fun normalizeForComparison(s: String): String =
        s.lowercase().replace(Regex("""\s+"""), " ").trim()

    internal fun segmentDocument(text: String): SegmentedDocument {
        val leadingLen = text.indexOfFirst { !it.isWhitespace() }.let { if (it < 0) text.length else it }
        val trailingStart = text.indexOfLast { !it.isWhitespace() }.let { if (it < 0) 0 else it + 1 }
        if (leadingLen >= trailingStart) {
            return SegmentedDocument(emptyList(), emptyList(), "", "")
        }
        val body = text.substring(leadingLen, trailingStart)
        val hasDoubleBreak = Regex("""\r?\n[ \t]*\r?\n""").containsMatchIn(body)
        val sepRegex = if (hasDoubleBreak) {
            Regex("""(?:\r?\n[ \t]*){2,}""")
        } else {
            Regex("""\r?\n""")
        }

        val segments = mutableListOf<String>()
        val separators = mutableListOf<String>()
        var cursor = 0
        for (match in sepRegex.findAll(body)) {
            val slice = body.substring(cursor, match.range.first).trim()
            if (slice.isNotEmpty()) {
                if (segments.isNotEmpty()) separators.add(match.value)
                segments.add(slice)
            }
            cursor = match.range.last + 1
        }
        val tail = body.substring(cursor).trim()
        if (tail.isNotEmpty()) {
            if (segments.isNotEmpty()) separators.add(if (hasDoubleBreak) "\n\n" else "\n")
            segments.add(tail)
        }
        // Keep separators count strictly = segments.size - 1
        while (separators.size > (segments.size - 1).coerceAtLeast(0)) {
            separators.removeAt(separators.lastIndex)
        }
        return SegmentedDocument(
            segments = segments,
            separators = separators,
            leadingWhitespace = "",
            trailingWhitespace = ""
        )
    }

    internal fun isTranslatableSegment(text: String): Boolean {
        if (text.isBlank()) return false
        return text.any { it.isLetter() }
    }

    internal fun buildParagraphBatches(
        entries: List<Pair<String, List<Int>>>,
        maxChars: Int
    ): List<List<Pair<String, List<Int>>>> {
        if (entries.isEmpty()) return emptyList()
        val batches = mutableListOf<List<Pair<String, List<Int>>>>()
        var current = mutableListOf<Pair<String, List<Int>>>()
        var currentLen = 0
        for (entry in entries) {
            val len = entry.first.length
            val addLen = if (current.isEmpty()) len else len + 1 // +1 for "\n"
            if (current.isNotEmpty() && currentLen + addLen > maxChars) {
                batches.add(current)
                current = mutableListOf()
                currentLen = 0
            }
            current.add(entry)
            currentLen += if (current.size == 1) len else len + 1
        }
        if (current.isNotEmpty()) batches.add(current)
        return batches
    }

    internal fun splitOversizedParagraph(text: String, maxChars: Int): List<String> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return emptyList()
        if (trimmed.length <= maxChars) return listOf(trimmed)

        val chunks = mutableListOf<String>()
        val sentenceRegex = Regex("""(?<=[.!?。！？；;])\s+|(?<=[。！？])""")
        val sentences = trimmed.split(sentenceRegex).map { it.trim() }.filter { it.isNotEmpty() }

        var buffer = StringBuilder()
        fun flush() {
            if (buffer.isNotEmpty()) {
                chunks.add(buffer.toString().trim())
                buffer = StringBuilder()
            }
        }

        for (sentence in sentences) {
            if (sentence.length > maxChars) {
                flush()
                chunks.addAll(splitByWhitespaceOrHardLimit(sentence, maxChars))
            } else if (buffer.isNotEmpty() && buffer.length + 1 + sentence.length > maxChars) {
                flush()
                buffer.append(sentence)
            } else {
                if (buffer.isNotEmpty()) buffer.append(' ')
                buffer.append(sentence)
            }
        }
        flush()
        return chunks
    }

    private fun splitByWhitespaceOrHardLimit(text: String, maxChars: Int): List<String> {
        val out = mutableListOf<String>()
        var remaining = text.trim()
        while (remaining.length > maxChars) {
            val window = remaining.substring(0, maxChars)
            val breakIdx = maxOf(
                window.lastIndexOf('\n'),
                window.lastIndexOf(", "),
                window.lastIndexOf("; "),
                window.lastIndexOf(' ')
            )
            val splitAt = if (breakIdx >= maxChars / 3) breakIdx + 1 else maxChars
            val part = remaining.substring(0, splitAt).trim()
            if (part.isNotEmpty()) out.add(part)
            remaining = remaining.substring(splitAt).trim()
        }
        if (remaining.isNotEmpty()) out.add(remaining)
        return out
    }

    /**
     * Lightweight source-language detector so engines that require an explicit source language
     * (like MyMemory) work accurately for books in English, Portuguese, Spanish, French, German,
     * Italian, Japanese, Chinese, Korean, or Russian without calling Google.
     */
    internal fun detectSourceLanguageCode(sample: String, targetLangCode: String): String {
        val snippet = sample.take(2_500)
        var hiraganaKatakana = 0
        var cjk = 0
        var hangul = 0
        var cyrillic = 0
        for (ch in snippet) {
            when (ch.code) {
                in 0x3040..0x30FF -> hiraganaKatakana++
                in 0x4E00..0x9FFF -> cjk++
                in 0xAC00..0xD7AF -> hangul++
                in 0x0400..0x04FF -> cyrillic++
            }
        }
        if (hiraganaKatakana >= 5) return "ja"
        if (hangul >= 5) return "ko"
        if (cjk >= 8) return "zh"
        if (cyrillic >= 8) return "ru"

        val words = Regex("""[\p{L}']+""").findAll(snippet.lowercase()).map { it.value }.toList()
        if (words.isEmpty()) return if (targetLangCode == "en") "pt" else "en"

        val scores = mapOf(
            "en" to countHits(words, setOf("the", "and", "that", "with", "for", "was", "were", "have", "from", "this", "not", "but", "his", "her", "she", "you", "they", "would", "could", "said")),
            "pt" to countHits(words, setOf("que", "não", "nao", "para", "com", "uma", "por", "mais", "como", "mas", "dos", "das", "seu", "sua", "você", "voce", "está", "esta", "isso", "pelo", "pela")),
            "es" to countHits(words, setOf("que", "los", "las", "para", "con", "una", "por", "más", "mas", "como", "pero", "del", "sus", "está", "esta", "esto", "muy", "también", "tambien", "sobre", "había")),
            "fr" to countHits(words, setOf("les", "des", "une", "que", "pour", "dans", "pas", "sur", "plus", "avec", "est", "sont", "mais", "tout", "elle", "vous", "nous", "cette", "leur", "aux")),
            "de" to countHits(words, setOf("der", "die", "das", "und", "ist", "nicht", "ein", "eine", "mit", "sich", "auf", "für", "von", "den", "dem", "war", "auch", "wie", "aber", "nach")),
            "it" to countHits(words, setOf("che", "non", "per", "una", "con", "del", "della", "sono", "come", "mais", "anche", "questo", "quello", "della", "degli", "nelle", "aveva", "suo", "sua", "più"))
        )

        val best = scores.maxByOrNull { it.value }
        return if (best != null && best.value >= 2) {
            best.key
        } else {
            if (targetLangCode == "en") "pt" else "en"
        }
    }

    private fun countHits(words: List<String>, stopwords: Set<String>): Int =
        words.count { it in stopwords }

    private suspend fun translateBatchWithProviders(
        batchTexts: List<String>,
        targetLangCode: String,
        detectedSourceLang: String,
        providers: List<String>,
        onError: (String) -> Unit
    ): List<String?> {
        if (batchTexts.isEmpty()) return emptyList()
        if (batchTexts.size == 1) {
            val single = translateSingleChunkWithProviders(
                chunk = batchTexts.first(),
                targetLangCode = targetLangCode,
                detectedSourceLang = detectedSourceLang,
                providers = providers,
                onError = onError
            )
            return listOf(single)
        }

        val joined = batchTexts.joinToString("\n")
        for (provider in providers) {
            currentCoroutineContext().ensureActive()
            val maxChars = batchMaxCharsForProvider(provider)
            if (joined.length > maxChars) continue
            val batchAttempt = runProviderWithRetry(
                provider = provider,
                chunk = joined,
                targetLangCode = targetLangCode,
                detectedSourceLang = detectedSourceLang,
                onError = onError
            )
            if (batchAttempt != null) {
                val splitLines = batchAttempt.split('\n').map { it.trim() }
                if (splitLines.size == batchTexts.size && splitLines.all { it.isNotEmpty() }) {
                    return splitLines
                }
                Log.w(TAG, "Batch line mismatch ($provider): expected=${batchTexts.size}, got=${splitLines.size}; falling back to per-paragraph.")
            }
        }

        // Line-count mismatch or batch failure: translate each paragraph individually in parallel
        // so ZERO paragraphs are ever dropped or left untranslated.
        return coroutineScope {
            batchTexts.map { item ->
                async {
                    translateSingleChunkWithProviders(
                        chunk = item,
                        targetLangCode = targetLangCode,
                        detectedSourceLang = detectedSourceLang,
                        providers = providers,
                        onError = onError
                    )
                }
            }.awaitAll()
        }
    }

    private suspend fun translateLongSegmentWithProviders(
        segment: String,
        targetLangCode: String,
        detectedSourceLang: String,
        providers: List<String>,
        onError: (String) -> Unit
    ): String? {
        if (!segment.contains('\n')) {
            val maxChars = singleMaxCharsForProvider(providers.first())
            val chunks = splitOversizedParagraph(segment, maxChars)
            val translatedChunks = ArrayList<String>(chunks.size)
            for (chunk in chunks) {
                currentCoroutineContext().ensureActive()
                val res = translateSingleChunkWithProviders(
                    chunk = chunk,
                    targetLangCode = targetLangCode,
                    detectedSourceLang = detectedSourceLang,
                    providers = providers,
                    onError = onError
                ) ?: return null
                translatedChunks.add(res)
            }
            return translatedChunks.joinToString(" ").trim()
        }

        val innerLines = segment.split('\n')
        val outLines = ArrayList<String>(innerLines.size)
        var anySucceeded = false
        for (rawLine in innerLines) {
            currentCoroutineContext().ensureActive()
            val trimmed = rawLine.trim()
            if (!isTranslatableSegment(trimmed)) {
                outLines.add(rawLine)
                continue
            }
            val maxChars = singleMaxCharsForProvider(providers.first())
            val parts = splitOversizedParagraph(trimmed, maxChars)
            val trParts = mutableListOf<String>()
            var lineOk = true
            for (part in parts) {
                val res = translateSingleChunkWithProviders(
                    chunk = part,
                    targetLangCode = targetLangCode,
                    detectedSourceLang = detectedSourceLang,
                    providers = providers,
                    onError = onError
                )
                if (res == null) {
                    lineOk = false
                    break
                }
                trParts.add(res)
            }
            if (!lineOk) return null
            anySucceeded = true
            outLines.add(trParts.joinToString(" "))
        }
        return if (anySucceeded) outLines.joinToString("\n") else segment
    }

    private suspend fun translateSingleChunkWithProviders(
        chunk: String,
        targetLangCode: String,
        detectedSourceLang: String,
        providers: List<String>,
        onError: (String) -> Unit
    ): String? {
        val trimmed = chunk.trim()
        if (trimmed.isEmpty()) return ""
        if (!isTranslatableSegment(trimmed)) return trimmed

        for (provider in providers) {
            currentCoroutineContext().ensureActive()
            val maxChars = singleMaxCharsForProvider(provider)
            val parts = if (trimmed.length <= maxChars) listOf(trimmed) else splitOversizedParagraph(trimmed, maxChars)
            val translatedParts = mutableListOf<String>()
            var allOk = true
            for (part in parts) {
                val res = runProviderWithRetry(
                    provider = provider,
                    chunk = part,
                    targetLangCode = targetLangCode,
                    detectedSourceLang = detectedSourceLang,
                    onError = onError
                )
                if (res == null) {
                    allOk = false
                    break
                }
                translatedParts.add(res)
            }
            if (allOk && translatedParts.isNotEmpty()) {
                return translatedParts.joinToString(" ").trim()
            }
        }
        return null
    }

    private suspend fun runProviderWithRetry(
        provider: String,
        chunk: String,
        targetLangCode: String,
        detectedSourceLang: String,
        onError: (String) -> Unit
    ): String? {
        val maxAttempts = 2
        for (attempt in 1..maxAttempts) {
            currentCoroutineContext().ensureActive()
            val outcome = try {
                when (provider) {
                    "MYMEMORY" -> translateWithMyMemory(chunk, detectedSourceLang, targetLangCode)
                    "LIBRETRANSLATE" -> translateWithLibreTranslate(chunk, targetLangCode)
                    else -> translateWithGooglePost(chunk, targetLangCode)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ProviderOutcome.Failure(e.localizedMessage ?: "erro de ligação", retryable = true)
            }

            when (outcome) {
                is ProviderOutcome.Success -> return outcome.text
                is ProviderOutcome.Failure -> {
                    onError(outcome.message)
                    if (!outcome.retryable || attempt >= maxAttempts) {
                        Log.w(TAG, "$provider failed (attempt $attempt/$maxAttempts): ${outcome.message}")
                        return null
                    }
                    delay(outcome.retryAfterMs ?: (350L * attempt))
                }
            }
        }
        return null
    }

    private sealed class ProviderOutcome {
        data class Success(val text: String) : ProviderOutcome()
        data class Failure(
            val message: String,
            val retryable: Boolean,
            val retryAfterMs: Long? = null
        ) : ProviderOutcome()
    }

    private suspend fun executeCancellable(request: Request): Response {
        val call = activeClient().newCall(request)
        return suspendCancellableCoroutine { cont ->
            cont.invokeOnCancellation {
                call.cancel()
            }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (cont.isActive) cont.resumeWithException(e)
                }

                override fun onResponse(call: Call, response: Response) {
                    if (cont.isActive) {
                        cont.resume(response)
                    } else {
                        response.close()
                    }
                }
            })
        }
    }

    /**
     * Uses HTTP POST form-urlencoded so long batches never hit GET URL length limits.
     */
    private suspend fun translateWithGooglePost(chunk: String, targetLangCode: String): ProviderOutcome {
        val endpoint = googleEndpointOverrideForTests
            ?: "https://translate.googleapis.com/translate_a/single"
        val formBody = FormBody.Builder()
            .add("client", "gtx")
            .add("sl", "auto")
            .add("tl", targetLangCode)
            .add("dt", "t")
            .add("q", chunk)
            .build()
        val request = Request.Builder()
            .url(endpoint)
            .post(formBody)
            .header("User-Agent", "Mozilla/5.0 (Android; Mobile; rv:124.0)")
            .build()

        executeCancellable(request).use { response ->
            if (!response.isSuccessful) {
                val retryAfter = response.header("Retry-After")?.toLongOrNull()?.times(1000L)?.coerceIn(400L, 4000L)
                val retryable = response.code == 429 || response.code >= 500
                return ProviderOutcome.Failure("HTTP ${response.code}", retryable = retryable, retryAfterMs = retryAfter)
            }
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return ProviderOutcome.Failure("resposta vazia", retryable = true)
            val jsonArray = JSONArray(body)
            val sentences = jsonArray.optJSONArray(0)
                ?: return ProviderOutcome.Failure("formato inesperado", retryable = false)
            val out = StringBuilder()
            for (i in 0 until sentences.length()) {
                val item = sentences.optJSONArray(i)
                val segment = item?.optString(0)
                if (!segment.isNullOrEmpty()) {
                    out.append(segment)
                }
            }
            val result = out.toString().trim()
            return if (result.isNotEmpty()) {
                ProviderOutcome.Success(result)
            } else {
                ProviderOutcome.Failure("tradução vazia", retryable = true)
            }
        }
    }

    private suspend fun translateWithMyMemory(
        chunk: String,
        detectedSourceLang: String,
        targetLangCode: String
    ): ProviderOutcome {
        val baseUrl = myMemoryEndpointOverrideForTests ?: "https://api.mymemory.translated.net/get"
        val sourcePair = if (detectedSourceLang.equals(targetLangCode, ignoreCase = true)) {
            if (targetLangCode == "en") "pt" else "en"
        } else {
            detectedSourceLang
        }
        val encoded = URLEncoder.encode(chunk, "UTF-8")
        val url = "$baseUrl?q=$encoded&langpair=$sourcePair|$targetLangCode"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "GlowReader/2.0 (Android)")
            .build()

        executeCancellable(request).use { response ->
            if (!response.isSuccessful) {
                val retryable = response.code == 429 || response.code >= 500
                return ProviderOutcome.Failure("HTTP ${response.code}", retryable = retryable)
            }
            val body = response.body?.string().orEmpty()
            if (body.isBlank()) return ProviderOutcome.Failure("resposta vazia", retryable = true)
            val root = JSONObject(body)
            val status = root.optInt("responseStatus", 200)
            val details = root.optString("responseDetails").trim()
            val translated = root.optJSONObject("responseData")?.optString("translatedText").orEmpty().trim()
            if (translated.contains("MYMEMORY WARNING", ignoreCase = true) || status == 429) {
                return ProviderOutcome.Failure("limite diário atingido", retryable = false)
            }
            if (status >= 400 && translated.isBlank()) {
                return ProviderOutcome.Failure(details.ifBlank { "HTTP $status" }, retryable = status >= 500)
            }
            return if (translated.isNotBlank()) {
                ProviderOutcome.Success(translated)
            } else {
                ProviderOutcome.Failure(details.ifBlank { "tradução vazia" }, retryable = true)
            }
        }
    }

    private suspend fun translateWithLibreTranslate(
        chunk: String,
        targetLangCode: String
    ): ProviderOutcome {
        val endpoint = libreEndpointOverrideForTests ?: "https://libretranslate.com/translate"
        val payload = JSONObject().apply {
            put("q", chunk)
            put("source", "auto")
            put("target", targetLangCode)
            put("format", "text")
        }
        val body = payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType())
        val request = Request.Builder()
            .url(endpoint)
            .post(body)
            .header("User-Agent", "GlowReader/2.0 (Android)")
            .build()

        executeCancellable(request).use { response ->
            val respBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val apiErr = runCatching { JSONObject(respBody).optString("error") }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                val message = when {
                    apiErr?.contains("key", ignoreCase = true) == true -> "requer chave API no servidor"
                    apiErr != null -> apiErr.take(80)
                    else -> "HTTP ${response.code}"
                }
                val retryable = response.code == 429 || response.code >= 500
                return ProviderOutcome.Failure(message, retryable = retryable)
            }
            if (respBody.isBlank()) return ProviderOutcome.Failure("resposta vazia", retryable = true)
            val translated = JSONObject(respBody).optString("translatedText").trim()
            return if (translated.isNotBlank()) {
                ProviderOutcome.Success(translated)
            } else {
                ProviderOutcome.Failure("tradução vazia", retryable = true)
            }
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
                (translateWithGooglePost(cleanTerm, langCode) as? ProviderOutcome.Success)?.text ?: cleanTerm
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
                        executeCancellable(req).use { resp ->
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
                    executeCancellable(req).use { resp ->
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
                    executeCancellable(request).use { resp ->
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
                (runCatching { translateWithGooglePost(contextSentence, langCode) }.getOrNull() as? ProviderOutcome.Success)?.text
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
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Dictionary lookup error", e)
            Result.failure(e)
        }
    }
}
