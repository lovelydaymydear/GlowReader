package com.example.engine.kitten

import com.example.engine.OfflineNeuralPhonemizer
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.ZipInputStream
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure-Kotlin helpers for Kitten TTS 2 Nano: vocabulary, sentence-level phoneme chunking,
 * style packs (.npz) and waveform post-processing. No ONNX Runtime or Android runtime
 * requirement so JVM unit tests can exercise the full pipeline directly.
 */
object KittenVoicePack {

    const val SAMPLE_RATE = 24_000
    const val MAX_PHONEMES = 350
    const val MAX_PHONEME_TOKENS = 509 // 1 leading pad + 509 + END_TOKEN + 1 trailing pad = 512 (ALBERT max)
    const val END_TOKEN = 10L
    const val GAP_SAMPLES = 3_600 // 0.15 s at 24 kHz
    const val STYLE_ROWS = 510
    const val STYLE_DIM = 256

    private val SENTENCE_SPLIT_REGEX = Regex("(?<=[.!?…])\\s+")
    private val WORD_REGEX = Regex("\\S+")
    private val TRAILING_PUNCT_CHARS = setOf('.', ',', '!', '?', ';', ':', '…')
    private val CLOSING_WRAP_CHARS = setOf('"', '”', '’', '\'', ')', ']', '»')

    private val ESPEAK_VOICE = mapOf(
        "pt" to "pt-br",
        "es" to "es",
        "fr" to "fr-fr",
        "it" to "it",
        "de" to "de",
        "ru" to "ru",
        "hi" to "hi"
    )

    private val FOLD = mapOf(
        "\u032a" to "", "\u0329" to "", "\u030d" to "", "\u032f" to "",
        "\u026d" to "l", "\u026b" to "l", "\u0275" to "\u00f8", "\u03b5" to "\u025b",
        "\u0005" to "", "\u0006" to "", "\u0007" to "", "\u0008" to "",
        "{" to "", "}" to "", "[" to "", "]" to "",
        "\u00bf" to "", "\u00a1" to "", "\u202f" to " ",
        "\u2009" to " ", "\t" to " ",
        // Kitten's vocab stores IPA script g (U+0261), never ASCII 'g'.
        "g" to "\u0261",
        // Kitten's vocab has no precomposed nasal vowels; it uses base vowel + combining tilde.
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

    /** Exact misaki/KittenTTS EspeakG2P mapping for tied espeak-ng IPA (`tie='^'`). */
    private val ESPEAK_E2M_TIED = listOf(
        "a^ɪ" to "I", "a^ʊ" to "W", "d^z" to "ʣ", "d^ʒ" to "ʤ",
        "e^ɪ" to "A", "o^ʊ" to "O", "ə^ʊ" to "Q", "s^s" to "S",
        "t^s" to "ʦ", "t^ʃ" to "ʧ", "ɔ^ɪ" to "Y"
    )

    /**
     * piper-phonemize calls espeak-ng without tie markers (`phonememode = 0x02`).
     * Only map sequences that espeak-ng `pt-br` actually emits as tied diphthongs/affricates.
     * Deliberately excludes untied `oʊ` (e.g. "voo" -> `vˈoʊ`, "enjoo" -> `ˌAŋʒˈoʊ`),
     * `əʊ`, `ts` (e.g. "futsal", "tsunami"), `dz`, and `ss`.
     */
    private val ESPEAK_E2M_UNTIED_PT = listOf(
        "aɪ" to "I", "aʊ" to "W", "dʒ" to "ʤ",
        "eɪ" to "A", "tʃ" to "ʧ", "ɔɪ" to "Y"
    )

    // espeak-ng reads single-word accented-vowel clauses in pt-br as their accent name
    // (e.g. "Sim, é!" -> "sˈiŋ, ˌɛaɡˈudʊ!").
    private val ISOLATED_PT_QUIRKS = listOf(
        Triple("ˌɛaɡˈudʊ", "ˈɛ", "agudo"),
        Triple("ˌaɡrˈavi", "ˈa", "grave"),
        Triple("ˌɛsirku\u0303ŋflˈɛksʊ", "ˈe", "circunflexo"),
        Triple("ˌɔsirku\u0303ŋflˈɛksʊ", "ˈo", "circunflexo")
    )

    data class WordIpa(val textRange: IntRange, val ipa: String)

    data class AlignedWord(
        val textRange: IntRange,
        val tokenRange: IntRange
    )

    data class TokenizedSentenceChunk(
        val tokens: LongArray,
        val words: List<AlignedWord>
    )

    data class TokenizedChunk(
        val tokens: LongArray,
        val wordTokenRanges: List<IntRange>
    )

    data class ProcessedChunk(
        val samples: FloatArray,
        val leadTrimSamples: Int,
        val samplesPerFrame: Int
    )

    private data class TextWord(
        val text: String,
        val globalRange: IntRange,
        val weight: Int
    )

    private data class PhonemizedSentence(
        val phonWords: List<String>,
        val textWords: List<TextWord>,
        val isExactWordMatch: Boolean
    )

    fun espeakVoiceFor(lang: String): String =
        ESPEAK_VOICE[lang.substringBefore('-').lowercase()] ?: lang.lowercase()

    fun foldIpa(ipa: String): String {
        var out = ipa
        for ((src, dst) in FOLD) {
            if (out.contains(src)) out = out.replace(src, dst)
        }
        return out.trim()
    }

    /**
     * Converts espeak-ng IPA into the exact symbol set Kitten TTS 2 learned.
     * When tie marks (`^`) are present, only tied sequences are folded (matching misaki).
     * When absent (piper-phonemize), only sequences that `pt-br` emits as tied are folded.
     */
    fun espeakToKittenIpa(raw: String): String {
        var ps = raw.trim()
        val hasTies = ps.contains('^')
        val table = if (hasTies) ESPEAK_E2M_TIED else ESPEAK_E2M_UNTIED_PT
        for ((src, dst) in table) {
            if (ps.contains(src)) ps = ps.replace(src, dst)
        }
        ps = ps.replace("^", "")
            .replace("-", "")
            .replace('«', '(')
            .replace('»', ')')
        return foldIpa(ps)
    }

    /** Fixes espeak-ng `pt-br` quirks where a lone accented letter clause is spelled as its accent name. */
    internal fun fixIsolatedPtEspeakQuirks(ipa: String, sourceText: String): String {
        var out = ipa
        for ((buggy, replacement, literalGuard) in ISOLATED_PT_QUIRKS) {
            if (out.contains(buggy) && !sourceText.contains(literalGuard, ignoreCase = true)) {
                out = out.replace(Regex("(?<=^|[\\s.,!?;:…(])${Regex.escape(buggy)}(?=$|[\\s.,!?;:…)])"), replacement)
            }
        }
        return out
    }

    /**
     * Phonemizes Portuguese text sentence-by-sentence via real espeak-ng (matching Kitten TTS 2
     * training), preserving clitic reduction ("e" -> i, "o" -> ʊ, "é" -> ɛ, "à" -> ˌaː),
     * cross-word voicing/liaison, and sentence-level stress, and packs chunks of <= [MAX_PHONEMES]
     * with aligned word token ranges for reader highlighting.
     *
     * Returns null only when espeak-ng could not be initialized.
     */
    fun prepareChunksWithEspeak(
        normalizedText: String,
        lang: String,
        context: android.content.Context,
        vocab: Map<String, Long>,
        maxPhonemes: Int = MAX_PHONEMES
    ): List<TokenizedSentenceChunk>? {
        if (!EspeakPhonemizer.ensureInitialized(context)) return null
        val voice = espeakVoiceFor(lang)
        val isPt = lang.substringBefore('-').equals("pt", ignoreCase = true)
        val locale = if (isPt) "pt-BR" else lang
        return prepareSentenceChunks(
            normalizedText = normalizedText,
            vocab = vocab,
            maxPhonemes = maxPhonemes,
            phonemizeSentence = { sentence ->
                val prepped = sentence
                    .replace('«', '“')
                    .replace('»', '”')
                    .replace('(', ',')
                    .replace(')', ',')
                EspeakPhonemizer.phonemize(prepped, voice)?.let { raw ->
                    val converted = espeakToKittenIpa(raw)
                    if (isPt) fixIsolatedPtEspeakQuirks(converted, sentence) else converted
                }
            },
            fallbackSentence = { foldIpa(OfflineNeuralPhonemizer.textToIpa(it, locale)) }
        )
    }

    /** Fallback sentence-chunk preparation using the pure-Kotlin phonemizer. */
    fun prepareFallbackChunks(
        normalizedText: String,
        lang: String,
        vocab: Map<String, Long>,
        maxPhonemes: Int = MAX_PHONEMES
    ): List<TokenizedSentenceChunk> {
        val isPt = lang.substringBefore('-').equals("pt", ignoreCase = true)
        val locale = if (isPt) "pt-BR" else lang
        return prepareSentenceChunks(
            normalizedText = normalizedText,
            vocab = vocab,
            maxPhonemes = maxPhonemes,
            phonemizeSentence = { null },
            fallbackSentence = { foldIpa(OfflineNeuralPhonemizer.textToIpa(it, locale)) }
        )
    }

    /** Pure helper: splits into sentences, phonemizes each whole sentence, packs and tokenizes chunks. */
    internal fun prepareSentenceChunks(
        normalizedText: String,
        vocab: Map<String, Long>,
        maxPhonemes: Int = MAX_PHONEMES,
        phonemizeSentence: (String) -> String?,
        fallbackSentence: (String) -> String = { foldIpa(OfflineNeuralPhonemizer.textToIpa(it, "pt-BR")) }
    ): List<TokenizedSentenceChunk> {
        if (normalizedText.isBlank()) return emptyList()
        val spans = splitSentenceSpans(normalizedText)
        val sentences = ArrayList<PhonemizedSentence>(spans.size)

        for (span in spans) {
            val sentText = normalizedText.substring(span.first, span.last + 1)
            val textWords = extractSpeakableWords(sentText, span.first)
            if (textWords.isEmpty()) continue
            val rawIpa = phonemizeSentence(sentText)
            val ipa = if (!rawIpa.isNullOrBlank()) {
                rawIpa
            } else {
                fallbackSentence(sentText)
            }
            val phonWords = WORD_REGEX.findAll(ipa).map { it.value }.toMutableList()
            if (phonWords.isEmpty()) continue

            val exact = phonWords.size == textWords.size
            if (exact) {
                for (i in phonWords.indices) {
                    if (endsWithEllipsis(textWords[i].text) && phonWords[i].lastOrNull() !in TRAILING_PUNCT_CHARS) {
                        phonWords[i] = phonWords[i] + "…"
                    }
                }
            } else if (endsWithEllipsis(sentText.trimEnd()) && phonWords.last().lastOrNull() !in TRAILING_PUNCT_CHARS) {
                phonWords[phonWords.lastIndex] = phonWords.last() + "…"
            }

            // Wrap an over-long sentence at whitespace into sub-sentences fitting maxPhonemes.
            val totalLen = phonWords.sumOf { it.length } + (phonWords.size - 1).coerceAtLeast(0)
            if (totalLen <= maxPhonemes) {
                sentences.add(PhonemizedSentence(phonWords, textWords, exact))
            } else {
                sentences.addAll(wrapPhonemizedSentence(phonWords, textWords, exact, maxPhonemes))
            }
        }

        if (sentences.isEmpty()) return emptyList()

        // Pack whole sentences into chunks of <= maxPhonemes (matching KittenTTS front_end()).
        val packed = ArrayList<List<PhonemizedSentence>>()
        val cur = ArrayList<PhonemizedSentence>()
        var curLen = 0
        for (s in sentences) {
            val sLen = s.phonWords.sumOf { it.length } + (s.phonWords.size - 1).coerceAtLeast(0)
            val needed = if (cur.isEmpty()) sLen else curLen + 1 + sLen
            if (cur.isNotEmpty() && needed > maxPhonemes) {
                packed.add(cur.toList())
                cur.clear()
                curLen = 0
            }
            if (cur.isNotEmpty()) curLen += 1
            cur.add(s)
            curLen += sLen
        }
        if (cur.isNotEmpty()) packed.add(cur.toList())

        val out = ArrayList<TokenizedSentenceChunk>(packed.size)
        for (group in packed) {
            val chunk = tokenizeSentenceGroup(group, vocab)
            if (chunk.tokens.size > 3) out.add(chunk)
        }
        return out
    }

    private fun splitSentenceSpans(text: String): List<IntRange> {
        val out = ArrayList<IntRange>()
        var start = 0
        for (m in SENTENCE_SPLIT_REGEX.findAll(text)) {
            addTrimmedSpan(text, start, m.range.first, out)
            start = m.range.last + 1
        }
        addTrimmedSpan(text, start, text.length, out)
        return out
    }

    private fun addTrimmedSpan(text: String, rawStart: Int, rawEndExclusive: Int, out: MutableList<IntRange>) {
        var s = rawStart
        var e = rawEndExclusive - 1
        while (s <= e && text[s].isWhitespace()) s++
        while (e >= s && text[e].isWhitespace()) e--
        if (s <= e) out.add(s..e)
    }

    private fun extractSpeakableWords(sentence: String, baseOffset: Int): List<TextWord> {
        val out = ArrayList<TextWord>()
        for (m in WORD_REGEX.findAll(sentence)) {
            val v = m.value
            val weight = v.count { it.isLetterOrDigit() }
            if (weight > 0) {
                out.add(TextWord(v, (baseOffset + m.range.first)..(baseOffset + m.range.last), weight))
            }
        }
        return out
    }

    private fun endsWithEllipsis(text: String): Boolean {
        var i = text.lastIndex
        while (i >= 0 && (text[i].isWhitespace() || text[i] in CLOSING_WRAP_CHARS)) i--
        return i >= 0 && text[i] == '…'
    }

    private fun wrapPhonemizedSentence(
        phonWords: List<String>,
        textWords: List<TextWord>,
        isExact: Boolean,
        maxPhonemes: Int
    ): List<PhonemizedSentence> {
        val pRanges = ArrayList<IntRange>()
        var start = 0
        var len = 0
        for (i in phonWords.indices) {
            val wLen = phonWords[i].length
            val needed = if (i == start) wLen else len + 1 + wLen
            if (i > start && needed > maxPhonemes) {
                pRanges.add(start until i)
                start = i
                len = wLen
            } else {
                len = needed
            }
        }
        pRanges.add(start until phonWords.size)

        if (isExact) {
            return pRanges.map { r ->
                PhonemizedSentence(phonWords.subList(r.first, r.last + 1), textWords.subList(r.first, r.last + 1), true)
            }
        }
        val totalPhon = phonWords.size.coerceAtLeast(1)
        val totalText = textWords.size
        var tCursor = 0
        return pRanges.mapIndexed { idx, r ->
            val tEnd = if (idx == pRanges.lastIndex) {
                totalText
            } else {
                (((r.last + 1).toDouble() / totalPhon) * totalText).roundToInt().coerceIn(tCursor, totalText)
            }
            val subText = textWords.subList(tCursor, tEnd)
            tCursor = tEnd
            PhonemizedSentence(phonWords.subList(r.first, r.last + 1), subText, false)
        }
    }

    private fun tokenizeSentenceGroup(
        group: List<PhonemizedSentence>,
        vocab: Map<String, Long>
    ): TokenizedSentenceChunk {
        val ids = ArrayList<Long>(MAX_PHONEMES + 8)
        ids.add(0L)
        val aligned = ArrayList<AlignedWord>()
        val spaceId = vocab[" "]?.takeIf { it >= 0L }
        val maxContentEnd = 1 + MAX_PHONEME_TOKENS
        var emittedAnyWord = false

        for (sent in group) {
            val wordTokRanges = ArrayList<IntRange>(sent.phonWords.size)
            val sentStart = ids.size
            for (pw in sent.phonWords) {
                if (ids.size >= maxContentEnd) {
                    wordTokRanges.add(ids.size until ids.size)
                    continue
                }
                if (emittedAnyWord && spaceId != null && ids.size + 1 < maxContentEnd) {
                    ids.add(spaceId)
                }
                val wStart = ids.size
                var i = 0
                while (i < pw.length && ids.size < maxContentEnd) {
                    val cp = pw.codePointAt(i)
                    val sym = String(Character.toChars(cp))
                    symbolTokenId(sym, vocab)?.let { ids.add(it) }
                    i += Character.charCount(cp)
                }
                wordTokRanges.add(wStart until ids.size)
                emittedAnyWord = true
            }
            val sentEnd = ids.size
            if (sent.textWords.isEmpty() || sentEnd <= sentStart) continue

            if (sent.isExactWordMatch && wordTokRanges.size == sent.textWords.size) {
                for (i in sent.textWords.indices) {
                    val r = wordTokRanges[i]
                    if (!r.isEmpty()) aligned.add(AlignedWord(sent.textWords[i].globalRange, r))
                }
            } else {
                val spanLen = sentEnd - sentStart
                val totalWeight = sent.textWords.sumOf { it.weight }.coerceAtLeast(1)
                var accWeight = 0
                var prevTok = sentStart
                for ((i, tw) in sent.textWords.withIndex()) {
                    accWeight += tw.weight
                    val nextTok = if (i == sent.textWords.lastIndex) {
                        sentEnd
                    } else {
                        (sentStart + (accWeight.toDouble() / totalWeight * spanLen).roundToInt())
                            .coerceIn(prevTok, sentEnd)
                    }
                    val endTok = max(nextTok, min(prevTok + 1, sentEnd))
                    if (endTok > prevTok) {
                        aligned.add(AlignedWord(tw.globalRange, prevTok until endTok))
                    }
                    prevTok = nextTok
                }
            }
        }

        ids.add(END_TOKEN)
        ids.add(0L)
        return TokenizedSentenceChunk(ids.toLongArray(), aligned)
    }

    /** Phonemizes each whitespace-separated word using real espeak-ng, keeping word ranges. */
    fun phonemizePtWordsWithEspeak(normalizedText: String, context: android.content.Context): List<WordIpa>? {
        if (!EspeakPhonemizer.ensureInitialized(context)) return null
        return phonemizeWords(normalizedText) { token ->
            if (token.any { it.isLetterOrDigit() }) {
                EspeakPhonemizer.phonemize(token, "pt-br")?.let { espeakToKittenIpa(it) }
            } else null
        }
    }

    /** Pure helper: phonemizes each whitespace word with [espeakToken], falling back per word. */
    internal fun phonemizeWords(normalizedText: String, espeakToken: (String) -> String?): List<WordIpa> {
        val out = ArrayList<WordIpa>()
        for (m in WORD_REGEX.findAll(normalizedText)) {
            val token = m.value
            val fromEspeak = espeakToken(token)
            val ipa = if (!fromEspeak.isNullOrBlank()) {
                fromEspeak
            } else {
                foldIpa(OfflineNeuralPhonemizer.textToIpa(token, "pt-BR"))
            }
            out.add(WordIpa(m.range, ipa))
        }
        return out
    }

    /** Fallback phonemizer (pure Kotlin) used when espeak-ng is unavailable. */
    fun phonemizePtWords(normalizedText: String): List<WordIpa> =
        phonemizeWords(normalizedText) { null }

    /** Groups whole words into chunks that fit Kitten's maximum phoneme length. */
    fun chunkWords(words: List<WordIpa>, maxPhonemes: Int = MAX_PHONEMES): List<List<WordIpa>> {
        if (words.isEmpty()) return emptyList()
        val chunks = ArrayList<List<WordIpa>>()
        val current = ArrayList<WordIpa>()
        var currentLen = 0
        for (w in words) {
            val len = w.ipa.length.coerceAtLeast(1)
            val needed = if (current.isEmpty()) len else currentLen + 1 + len
            if (current.isNotEmpty() && needed > maxPhonemes) {
                chunks.add(current.toList())
                current.clear()
                currentLen = 0
            }
            if (current.isNotEmpty()) currentLen += 1
            current.add(w)
            currentLen += len
        }
        if (current.isNotEmpty()) chunks.add(current.toList())
        return chunks
    }

    private fun symbolTokenId(sym: String, vocab: Map<String, Long>): Long? {
        val direct = vocab[sym]
        if (direct != null && direct >= 0L) return direct
        val mapped = TOKEN_FALLBACK[sym]
        if (!mapped.isNullOrEmpty()) {
            val id = vocab[mapped]
            if (id != null && id >= 0L) return id
        }
        if (sym == "(" || sym == ")") {
            val id = vocab[","]
            if (id != null && id >= 0L) return id
        }
        return null
    }

    /** Builds tokens for whole words and records each word's phoneme-token index range. */
    fun buildWordTokens(words: List<WordIpa>, vocab: Map<String, Long>): TokenizedChunk {
        val ids = ArrayList<Long>(words.sumOf { it.ipa.length } + words.size + 3)
        ids.add(0L)
        val ranges = ArrayList<IntRange>(words.size)
        val spaceId = vocab[" "]
        for ((wi, word) in words.withIndex()) {
            if (wi > 0 && spaceId != null && spaceId >= 0L) ids.add(spaceId)
            val start = ids.size
            var i = 0
            while (i < word.ipa.length) {
                val cp = word.ipa.codePointAt(i)
                val sym = String(Character.toChars(cp))
                symbolTokenId(sym, vocab)?.let { ids.add(it) }
                i += Character.charCount(cp)
            }
            ranges.add(start until ids.size)
        }
        ids.add(END_TOKEN)
        ids.add(0L)
        return TokenizedChunk(ids.toLongArray(), ranges)
    }

    fun loadVocab(file: File): Map<String, Long> {
        val root = JSONObject(file.readText())
        val out = HashMap<String, Long>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            out[k] = root.optLong(k, -1L)
        }
        return out
    }

    /** Loads every voice pack in voices_<lang>.npz: key -> flat float32 array of [510, 256]. */
    fun loadVoicePacks(file: File): Map<String, FloatArray> {
        val out = LinkedHashMap<String, FloatArray>()
        ZipInputStream(file.inputStream().buffered()).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                if (entry.isDirectory || !entry.name.endsWith(".npy")) continue
                val key = entry.name.removeSuffix(".npy").substringAfterLast('/').lowercase()
                val bytes = zip.readBytes()
                out[key] = parseNpy(bytes)
            }
        }
        return out
    }

    /** Parses a NumPy .npy v1/v2 file holding a C-order little-endian float32 array. */
    fun parseNpy(bytes: ByteArray): FloatArray {
        require(bytes.size >= 12) { "NPY muito pequeno" }
        require(bytes[0] == 0x93.toByte() && bytes[1] == 'N'.code.toByte() && bytes[2] == 'U'.code.toByte() && bytes[3] == 'M'.code.toByte() && bytes[4] == 'P'.code.toByte() && bytes[5] == 'Y'.code.toByte()) {
            "Assinatura NPY inválida"
        }
        val major = bytes[6].toInt() and 0xff
        val headerStart: Int
        val headerLen: Int
        if (major == 1) {
            headerStart = 10
            headerLen = (bytes[8].toInt() and 0xff) or ((bytes[9].toInt() and 0xff) shl 8)
        } else {
            headerStart = 12
            headerLen = ByteBuffer.wrap(bytes, 8, 4).order(ByteOrder.LITTLE_ENDIAN).int
        }
        require(headerLen > 0 && headerStart + headerLen <= bytes.size) { "Cabeçalho NPY inválido" }
        val header = String(bytes, headerStart, headerLen, Charsets.US_ASCII)
        val descr = Regex("'descr'\\s*:\\s*'([^']+)'").find(header)?.groupValues?.get(1) ?: ""
        require(descr == "<f4" || descr == "|f4" || descr == "=f4") { "Formato NPY não suportado: $descr" }
        val shapeRaw = Regex("'shape'\\s*:\\s*\\(([^)]*)\\)").find(header)?.groupValues?.get(1) ?: ""
        val dims = shapeRaw.split(',').mapNotNull { it.trim().toIntOrNull() }
        require(dims.isNotEmpty()) { "Shape NPY inválido" }
        val count = dims.fold(1) { acc, d -> acc * d }
        val dataStart = headerStart + headerLen
        require(count >= 0 && dataStart + count * 4 <= bytes.size) { "Dados NPY truncados" }
        val bb = ByteBuffer.wrap(bytes, dataStart, count * 4).order(ByteOrder.LITTLE_ENDIAN)
        val out = FloatArray(count)
        val fb = bb.asFloatBuffer()
        fb.get(out)
        return out
    }

    /** Converts normalized Portuguese text into Kitten's IPA symbols (eSpeak-like) with folds applied. */
    fun phonemizePt(text: String): String = foldIpa(OfflineNeuralPhonemizer.textToIpa(text, "pt-BR"))

    /** Cuts a phoneme string into chunks of at most [maxPhonemes], preferring spaces. */
    fun wrapPhonemes(ipa: String, maxPhonemes: Int = MAX_PHONEMES): List<String> {
        var ps = ipa.trim()
        val out = ArrayList<String>()
        while (ps.length > maxPhonemes) {
            var cut = ps.lastIndexOf(' ', maxPhonemes)
            if (cut < 0) cut = maxPhonemes
            out.add(ps.substring(0, cut).trim())
            ps = ps.substring(cut).trim()
        }
        if (ps.isNotEmpty()) out.add(ps)
        return out
    }

    /** Tokens = [0] + phoneme ids + [10, 0]; unknown symbols are dropped, parentheses become commas. */
    fun buildTokens(phonemes: String, vocab: Map<String, Long>): LongArray {
        val ids = ArrayList<Long>(phonemes.length + 4)
        ids.add(0L)
        var i = 0
        while (i < phonemes.length) {
            val cp = phonemes.codePointAt(i)
            val sym = String(Character.toChars(cp))
            val id = symbolTokenId(sym, vocab)
            if (id != null && id >= 0L) ids.add(id)
            i += Character.charCount(cp)
        }
        ids.add(END_TOKEN)
        ids.add(0L)
        return ids.toLongArray()
    }

    /** Style vector for the given token count: row index min(tokenCount - 1, 509) of the [510, 256] pack. */
    fun styleFor(pack: FloatArray, tokenCount: Int): FloatArray {
        val rows = if (pack.size >= STYLE_DIM) pack.size / STYLE_DIM else min(STYLE_ROWS, 1)
        val row = min(max(tokenCount - 1, 0), max(rows - 1, 0))
        val out = FloatArray(STYLE_DIM)
        val start = row * STYLE_DIM
        if (pack.size >= start + STYLE_DIM) {
            System.arraycopy(pack, start, out, 0, STYLE_DIM)
        } else {
            val copy = min(STYLE_DIM, max(pack.size - start, 0))
            if (copy > 0) System.arraycopy(pack, start, out, 0, copy)
        }
        return out
    }

    /**
     * Mirrors the reference post-processing: clip, cut the start pause (except on the first chunk)
     * and the end-token frames, then 5 ms linear fade-in and fade-out tapering to 0 at both edges.
     */
    fun processChunk(waveform: FloatArray, durations: LongArray, keepStart: Boolean): FloatArray =
        processChunkWithMeta(waveform, durations, keepStart).samples

    fun processChunkWithMeta(waveform: FloatArray, durations: LongArray, keepStart: Boolean): ProcessedChunk {
        if (waveform.isEmpty()) return ProcessedChunk(waveform, 0, 1)
        var w = FloatArray(waveform.size) { i -> waveform[i].let { if (it.isFinite()) it.coerceIn(-1f, 1f) else 0f } }
        val total = durations.sum().coerceAtLeast(0L).toInt()
        val spf = max(1, (w.size.toFloat() / max(total, 1)).roundToInt())
        val lead = if (keepStart) 0 else max(0, durationAt(durations, 0) - 1) * spf
        val trail = max(0, durationAt(durations, durations.size - 1) - 1) * spf
        var actualLeadTrim = 0
        if (lead + trail + spf < w.size && lead in 0 until w.size) {
            val end = if (trail > 0) w.size - trail else w.size
            if (end > lead) {
                w = w.copyOfRange(lead, end)
                actualLeadTrim = lead
            }
        }
        val fade = min(120, w.size / 8)
        if (fade > 0) {
            val denom = (fade - 1).coerceAtLeast(1).toFloat()
            for (i in 0 until fade) {
                val g = if (fade == 1) 1f else i / denom
                w[i] *= g
                w[w.lastIndex - i] *= g
            }
        }
        return ProcessedChunk(w, actualLeadTrim, spf)
    }

    private fun durationAt(durations: LongArray, index: Int): Int =
        if (index in durations.indices) durations[index].coerceIn(0L, 100_000L).toInt() else 0

    fun joinChunks(chunks: List<FloatArray>, gapSamples: Int = GAP_SAMPLES): FloatArray {
        if (chunks.isEmpty()) return FloatArray(0)
        if (chunks.size == 1) return chunks[0]
        val total = chunks.sumOf { it.size } + gapSamples * (chunks.size - 1)
        val out = FloatArray(total)
        var pos = 0
        chunks.forEachIndexed { idx, c ->
            System.arraycopy(c, 0, out, pos, c.size)
            pos += c.size
            if (idx < chunks.lastIndex) pos += gapSamples
        }
        return out
    }
}
