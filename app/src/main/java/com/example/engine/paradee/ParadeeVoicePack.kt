package com.example.engine.paradee

import android.content.Context
import com.example.engine.OfflineNeuralPhonemizer
import com.example.engine.VoiceCloningAnalyzer
import com.example.engine.kitten.EspeakPhonemizer
import com.squareup.moshi.JsonReader
import okio.Buffer
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin helpers for the standalone Paradee-8M ONNX synthesizer
 * (distilled from Kokoro-82M by Sahil Mahendrakar; PT-BR checkpoint by eraldohug).
 * Kept free of ONNX Runtime types so JVM unit tests can exercise config parsing,
 * IPA conversion, chunking, tokenization, and waveform post-processing directly.
 */
object ParadeeVoicePack {

    const val DEFAULT_SAMPLE_RATE = 24_000
    const val MAX_PHONEMES = 360
    const val MAX_PHONEME_TOKENS = 510 // [0] + up to 510 phoneme ids + [0] = 512 max
    const val GAP_SAMPLES = 3_600 // 0.15 s at 24 kHz

    private val SENTENCE_SPLIT_REGEX = Regex("(?<=[.!?…])\\s+")
    private val CLAUSE_SPLIT_REGEX = Regex("(?<=[,;:])\\s+")

    private val ESPEAK_E2M_TIED = listOf(
        "a^ɪ" to "I", "a^ʊ" to "W", "d^z" to "ʣ", "d^ʒ" to "ʤ",
        "e^ɪ" to "A", "o^ʊ" to "O", "ə^ʊ" to "Q", "s^s" to "S",
        "t^s" to "ʦ", "t^ʃ" to "ʧ", "ɔ^ɪ" to "Y"
    )

    // Untied sequences emitted by piper-phonemize when tie markers are absent.
    // PT-BR excludes `oʊ` ("voo" -> vˈoʊ) matching Kokoro/misaki conventions.
    private val ESPEAK_E2M_UNTIED_PT = listOf(
        "aɪ" to "I", "aʊ" to "W", "dʒ" to "ʤ",
        "eɪ" to "A", "tʃ" to "ʧ", "ɔɪ" to "Y"
    )

    private val ESPEAK_E2M_UNTIED_GENERAL = listOf(
        "aɪ" to "I", "aʊ" to "W", "dʒ" to "ʤ",
        "eɪ" to "A", "oʊ" to "O", "əʊ" to "Q",
        "tʃ" to "ʧ", "ɔɪ" to "Y"
    )

    private val IPA_FOLD = mapOf(
        "\u032a" to "", "\u0329" to "", "\u030d" to "", "\u032f" to "",
        "\u026d" to "l", "\u026b" to "l", "\u0275" to "\u00f8", "\u03b5" to "\u025b",
        "\u0005" to "", "\u0006" to "", "\u0007" to "", "\u0008" to "",
        "{" to "", "}" to "", "[" to "", "]" to "",
        "\u00bf" to "", "\u00a1" to "", "\u202f" to " ",
        "\u2009" to " ", "\t" to " ",
        "g" to "\u0261",
        "\u00e3" to "\u0250\u0303", "\u1ebd" to "e\u0303", "\u0129" to "i\u0303",
        "\u00f5" to "o\u0303", "\u0169" to "u\u0303",
        "\u00c3" to "\u0250\u0303", "\u1ebc" to "e\u0303", "\u0128" to "i\u0303",
        "\u00d5" to "o\u0303", "\u0168" to "u\u0303"
    )

    private val TOKEN_FALLBACK = mapOf(
        "g" to "\u0261",
        "\u026b" to "l", "\u0280" to "\u0281", "\u0279" to "\u027e",
        "\u0278" to "f", "\u03b2" to "b", "\u03b8" to "s", "\u00f0" to "d",
        "\u0263" to "\u0261", "\u03c7" to "\u0281", "\u0294" to ""
    )

    // espeak-ng pt-br reads lone accented vowel clauses by their diacritic name.
    private val ISOLATED_PT_QUIRKS = listOf(
        Triple("ˌɛaɡˈudʊ", "ˈɛ", "agudo"),
        Triple("ˌaɡrˈavi", "ˈa", "grave"),
        Triple("ˌɛsirku\u0303ŋflˈɛksʊ", "ˈe", "circunflexo"),
        Triple("ˌɔsirku\u0303ŋflˈɛksʊ", "ˈo", "circunflexo")
    )

    data class ParadeeConfig(
        val vocab: Map<String, Long>,
        val voices: List<String>,
        val sampleRate: Int
    )

    data class TokenizedClause(
        val tokens: LongArray,
        val textRange: IntRange
    )

    fun loadConfig(file: File): ParadeeConfig = parseConfigJson(file.readText(Charsets.UTF_8))

    fun parseConfigJson(rawJson: String): ParadeeConfig {
        val vocab = HashMap<String, Long>(256)
        val nestedVocab = HashMap<String, Long>()
        val voices = ArrayList<String>()
        var sampleRate = 0
        var samplingRate = 0

        val reader = JsonReader.of(Buffer().writeUtf8(rawJson))
        reader.isLenient = true
        reader.use { r ->
            if (r.peek() != JsonReader.Token.BEGIN_OBJECT) {
                return ParadeeConfig(vocab = emptyMap(), voices = emptyList(), sampleRate = DEFAULT_SAMPLE_RATE)
            }
            r.beginObject()
            while (r.hasNext()) {
                when (r.nextName()) {
                    "vocab" -> readVocabObject(r, vocab)
                    "model" -> {
                        if (r.peek() == JsonReader.Token.BEGIN_OBJECT) {
                            r.beginObject()
                            while (r.hasNext()) {
                                if (r.nextName() == "vocab") readVocabObject(r, nestedVocab)
                                else r.skipValue()
                            }
                            r.endObject()
                        } else r.skipValue()
                    }
                    "voices" -> readVoicesArray(r, voices)
                    "sample_rate" -> sampleRate = readIntOrZero(r)
                    "sampling_rate" -> samplingRate = readIntOrZero(r)
                    else -> r.skipValue()
                }
            }
            r.endObject()
        }

        val finalVocab = if (vocab.isNotEmpty()) vocab else nestedVocab
        val sr = sampleRate.takeIf { it in 8_000..96_000 }
            ?: samplingRate.takeIf { it in 8_000..96_000 }
            ?: DEFAULT_SAMPLE_RATE
        return ParadeeConfig(vocab = finalVocab, voices = voices, sampleRate = sr)
    }

    private fun readVocabObject(r: JsonReader, out: MutableMap<String, Long>) {
        if (r.peek() != JsonReader.Token.BEGIN_OBJECT) {
            r.skipValue()
            return
        }
        r.beginObject()
        while (r.hasNext()) {
            val k = r.nextName()
            val v = when (r.peek()) {
                JsonReader.Token.NUMBER -> runCatching { r.nextLong() }.getOrElse {
                    runCatching { r.nextDouble().toLong() }.getOrDefault(-1L)
                }
                else -> {
                    r.skipValue()
                    -1L
                }
            }
            if (v >= 0L) out[k] = v
        }
        r.endObject()
    }

    private fun readVoicesArray(r: JsonReader, out: MutableList<String>) {
        if (r.peek() != JsonReader.Token.BEGIN_ARRAY) {
            r.skipValue()
            return
        }
        r.beginArray()
        while (r.hasNext()) {
            when (r.peek()) {
                JsonReader.Token.STRING -> {
                    val name = r.nextString().trim()
                    if (name.isNotEmpty()) out.add(name)
                }
                JsonReader.Token.BEGIN_OBJECT -> {
                    var id = ""
                    var name = ""
                    r.beginObject()
                    while (r.hasNext()) {
                        when (r.nextName()) {
                            "id" -> id = if (r.peek() == JsonReader.Token.STRING) r.nextString().trim() else { r.skipValue(); "" }
                            "name" -> name = if (r.peek() == JsonReader.Token.STRING) r.nextString().trim() else { r.skipValue(); "" }
                            else -> r.skipValue()
                        }
                    }
                    r.endObject()
                    val picked = id.ifBlank { name }
                    if (picked.isNotEmpty()) out.add(picked)
                }
                else -> r.skipValue()
            }
        }
        r.endArray()
    }

    private fun readIntOrZero(r: JsonReader): Int {
        if (r.peek() != JsonReader.Token.NUMBER) {
            r.skipValue()
            return 0
        }
        return runCatching { r.nextInt() }.getOrElse {
            runCatching { r.nextDouble().toInt() }.getOrDefault(0)
        }
    }

    fun resolveVoiceIndex(config: ParadeeConfig, voiceKey: String, fallbackIndex: Int): Int {
        if (config.voices.isEmpty()) return fallbackIndex.coerceAtLeast(0)
        val cleanKey = voiceKey.trim().lowercase()
        val exact = config.voices.indexOfFirst { it.lowercase() == cleanKey }
        if (exact >= 0) return exact
        return fallbackIndex.coerceIn(0, config.voices.lastIndex)
    }

    fun espeakVoiceFor(lang: String): String {
        val norm = lang.trim().replace('_', '-').lowercase()
        return when {
            norm.startsWith("pt") -> "pt-br"
            norm == "en-gb" -> "en-gb"
            norm.startsWith("en") -> "en-us"
            norm.startsWith("es") -> "es"
            norm.startsWith("fr") -> "fr-fr"
            norm.startsWith("hi") -> "hi"
            else -> norm.substringBefore('-').ifBlank { "en-us" }
        }
    }

    fun espeakToParadeeIpa(raw: String, lang: String): String {
        var ps = raw.trim()
        if (ps.isEmpty()) return ""
        val isPt = lang.substringBefore('-').equals("pt", ignoreCase = true)
        val table = when {
            ps.contains('^') -> ESPEAK_E2M_TIED
            isPt -> ESPEAK_E2M_UNTIED_PT
            else -> ESPEAK_E2M_UNTIED_GENERAL
        }
        for ((src, dst) in table) {
            if (ps.contains(src)) ps = ps.replace(src, dst)
        }
        ps = ps.replace("^", "")
            .replace("-", "")
            .replace('«', '(')
            .replace('»', ')')
        for ((src, dst) in IPA_FOLD) {
            if (ps.contains(src)) ps = ps.replace(src, dst)
        }
        return ps.trim()
    }

    internal fun fixIsolatedPtEspeakQuirks(ipa: String, sourceText: String): String {
        var out = ipa
        for ((buggy, replacement, literalGuard) in ISOLATED_PT_QUIRKS) {
            if (out.contains(buggy) && !sourceText.contains(literalGuard, ignoreCase = true)) {
                out = out.replace(
                    Regex("(?<=^|[\\s.,!?;:…(])${Regex.escape(buggy)}(?=$|[\\s.,!?;:…)])"),
                    replacement
                )
            }
        }
        return out
    }

    /**
     * Tokenizes IPA into Paradee/Kokoro format: `[0] + phoneme_ids (<= 510) + [0]`.
     * Unlike Kitten TTS 2, Paradee does not append a separate END_TOKEN (10).
     */
    fun buildTokens(phonemes: String, vocab: Map<String, Long>): LongArray {
        if (phonemes.isBlank() || vocab.isEmpty()) return longArrayOf(0L, 0L)
        val ids = ArrayList<Long>(min(phonemes.length, MAX_PHONEME_TOKENS) + 2)
        ids.add(0L)
        var i = 0
        while (i < phonemes.length && ids.size < 1 + MAX_PHONEME_TOKENS) {
            val cp = phonemes.codePointAt(i)
            val sym = String(Character.toChars(cp))
            symbolTokenId(sym, vocab)?.let { ids.add(it) }
            i += Character.charCount(cp)
        }
        ids.add(0L)
        return ids.toLongArray()
    }

    private fun symbolTokenId(sym: String, vocab: Map<String, Long>): Long? {
        vocab[sym]?.takeIf { it >= 0L }?.let { return it }
        val mapped = TOKEN_FALLBACK[sym]
        if (!mapped.isNullOrEmpty()) {
            vocab[mapped]?.takeIf { it >= 0L }?.let { return it }
        }
        if (sym == "(" || sym == ")") {
            vocab[","]?.takeIf { it >= 0L }?.let { return it }
        }
        return null
    }

    fun prepareClausesWithEspeak(
        normalizedText: String,
        lang: String,
        context: Context?,
        vocab: Map<String, Long>,
        streaming: Boolean = false
    ): List<TokenizedClause> {
        val espeakReady = context != null && EspeakPhonemizer.ensureInitialized(context)
        val voice = espeakVoiceFor(lang)
        val isPt = lang.substringBefore('-').equals("pt", ignoreCase = true)
        return prepareClauses(
            normalizedText = normalizedText,
            vocab = vocab,
            streaming = streaming,
            phonemize = { clause ->
                if (espeakReady) {
                    val prepped = clause
                        .replace('«', '"')
                        .replace('»', '"')
                        .replace('(', ',')
                        .replace(')', ',')
                    EspeakPhonemizer.phonemize(prepped, voice)?.let { raw ->
                        val converted = espeakToParadeeIpa(raw, lang)
                        if (isPt) fixIsolatedPtEspeakQuirks(converted, clause) else converted
                    }
                } else null
            },
            fallback = { clause ->
                espeakToParadeeIpa(OfflineNeuralPhonemizer.textToIpa(clause, lang), lang)
            }
        )
    }

    internal fun prepareClauses(
        normalizedText: String,
        vocab: Map<String, Long>,
        streaming: Boolean = false,
        phonemize: (String) -> String?,
        fallback: (String) -> String
    ): List<TokenizedClause> {
        if (normalizedText.isBlank() || vocab.isEmpty()) return emptyList()
        val spans = splitSpans(normalizedText, maxChars = if (streaming) 180 else 280)
        val out = ArrayList<TokenizedClause>(spans.size)
        for (span in spans) {
            val clauseText = normalizedText.substring(span.first, span.last + 1)
            if (!clauseText.any { it.isLetterOrDigit() }) continue
            val ipa = phonemize(clauseText)?.takeIf { it.isNotBlank() } ?: fallback(clauseText)
            if (ipa.isBlank()) continue
            val wrapped = wrapPhonemes(ipa, MAX_PHONEMES)
            val totalChars = wrapped.sumOf { it.length }.coerceAtLeast(1)
            var consumed = 0
            val spanLen = span.last - span.first + 1
            for ((idx, subIpa) in wrapped.withIndex()) {
                val tokens = buildTokens(subIpa, vocab)
                if (tokens.size <= 2) {
                    consumed += subIpa.length
                    continue
                }
                val subStart = span.first + ((consumed.toDouble() / totalChars) * spanLen).roundToInt()
                    .coerceIn(0, spanLen - 1)
                consumed += subIpa.length
                val subEnd = if (idx == wrapped.lastIndex) {
                    span.last
                } else {
                    (span.first + ((consumed.toDouble() / totalChars) * spanLen).roundToInt() - 1)
                        .coerceIn(subStart, span.last)
                }
                out.add(TokenizedClause(tokens = tokens, textRange = subStart..subEnd))
            }
        }
        return out
    }

    internal fun splitSpans(text: String, maxChars: Int): List<IntRange> {
        val rawSentences = ArrayList<IntRange>()
        var start = 0
        for (m in SENTENCE_SPLIT_REGEX.findAll(text)) {
            addTrimmedSpan(text, start, m.range.first, rawSentences)
            start = m.range.last + 1
        }
        addTrimmedSpan(text, start, text.length, rawSentences)

        val out = ArrayList<IntRange>(rawSentences.size)
        for (sent in rawSentences) {
            if (sent.last - sent.first + 1 <= maxChars) {
                out.add(sent)
                continue
            }
            val slice = text.substring(sent.first, sent.last + 1)
            var subStart = 0
            val parts = ArrayList<IntRange>()
            for (m in CLAUSE_SPLIT_REGEX.findAll(slice)) {
                addTrimmedSpan(text, sent.first + subStart, sent.first + m.range.first, parts)
                subStart = m.range.last + 1
            }
            addTrimmedSpan(text, sent.first + subStart, sent.last + 1, parts)

            // Re-pack tiny comma clauses together so Paradee keeps natural prosody.
            var curStart = -1
            var curEnd = -1
            for (p in parts) {
                if (curStart < 0) {
                    curStart = p.first
                    curEnd = p.last
                } else if (p.last - curStart + 1 <= maxChars) {
                    curEnd = p.last
                } else {
                    out.addAll(hardWrapSpan(text, curStart..curEnd, maxChars))
                    curStart = p.first
                    curEnd = p.last
                }
            }
            if (curStart >= 0) {
                out.addAll(hardWrapSpan(text, curStart..curEnd, maxChars))
            }
        }
        return out
    }

    private fun hardWrapSpan(text: String, span: IntRange, maxChars: Int): List<IntRange> {
        if (span.last - span.first + 1 <= maxChars) return listOf(span)
        val out = ArrayList<IntRange>()
        var s = span.first
        while (s <= span.last) {
            val remaining = span.last - s + 1
            if (remaining <= maxChars) {
                addTrimmedSpan(text, s, span.last + 1, out)
                break
            }
            val limit = s + maxChars
            var cut = limit
            while (cut > s + maxChars / 2 && !text[cut - 1].isWhitespace()) cut--
            if (cut <= s + maxChars / 2) cut = limit
            addTrimmedSpan(text, s, cut, out)
            s = cut
            while (s <= span.last && text[s].isWhitespace()) s++
        }
        return out
    }

    private fun addTrimmedSpan(text: String, rawStart: Int, rawEndExclusive: Int, out: MutableList<IntRange>) {
        var s = rawStart
        var e = rawEndExclusive - 1
        while (s <= e && text[s].isWhitespace()) s++
        while (e >= s && text[e].isWhitespace()) e--
        if (s <= e) out.add(s..e)
    }

    internal fun wrapPhonemes(ipa: String, maxPhonemes: Int = MAX_PHONEMES): List<String> {
        var ps = ipa.trim()
        val out = ArrayList<String>()
        while (ps.length > maxPhonemes) {
            var cut = ps.lastIndexOf(' ', maxPhonemes)
            if (cut < maxPhonemes / 2) cut = maxPhonemes
            out.add(ps.substring(0, cut).trim())
            ps = ps.substring(cut).trim()
        }
        if (ps.isNotEmpty()) out.add(ps)
        return out
    }

    /** Sanitizes non-finite values, removes DC offset, and applies a 5 ms cosine edge fade. */
    fun postProcessChunk(waveform: FloatArray, sampleRate: Int = DEFAULT_SAMPLE_RATE): FloatArray {
        if (waveform.isEmpty()) return FloatArray(0)
        val cleaned = VoiceCloningAnalyzer.applyDeHarshAndDcRemoval(
            samples = waveform,
            gentleDeHarsh = false
        )
        val fadeSamples = min(((sampleRate * 5) / 1000).coerceAtLeast(16), cleaned.size / 6)
        if (fadeSamples > 1) {
            for (i in 0 until fadeSamples) {
                val w = (0.5 * (1.0 - cos((PI * i) / fadeSamples))).toFloat()
                cleaned[i] *= w
                cleaned[cleaned.lastIndex - i] *= w
            }
        }
        return cleaned
    }

    fun joinChunks(chunks: List<FloatArray>, gapSamples: Int = GAP_SAMPLES): FloatArray {
        if (chunks.isEmpty()) return FloatArray(0)
        if (chunks.size == 1) return chunks[0]
        val safeGap = gapSamples.coerceAtLeast(0)
        val total = chunks.sumOf { it.size } + safeGap * (chunks.size - 1)
        val out = FloatArray(total)
        var pos = 0
        chunks.forEachIndexed { idx, c ->
            System.arraycopy(c, 0, out, pos, c.size)
            pos += c.size
            if (idx < chunks.lastIndex) pos += safeGap
        }
        return out
    }
}
