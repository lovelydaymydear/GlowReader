package com.example.engine

import com.example.data.local.TtsExpressiveness
import com.example.data.local.TtsVoiceQuality
import java.util.Locale

/**
 * Pure-JVM tuning and text segmentation helpers for Kyutai Pocket TTS (via sherpa-onnx).
 *
 * Pocket TTS is a compact (~100M) autoregressive flow-matching model. Passing overly long clauses
 * or leaving sherpa-onnx's high/unclamped sampling defaults causes warble/tremor, skipped middle
 * words, and premature EOS clipping of trailing syllables. Keeping clauses short and cleanly
 * punctuated, raising LSD decode steps slightly, clamping flow noise, and extending trailing
 * frames after EOS markedly stabilizes synthesis while mapping the app's Expressiveness setting
 * to a safe sampling temperature range.
 */
object PocketTtsTuning {

    const val DEFAULT_SEED = 42
    const val DEFAULT_EOS_THRESHOLD = -4.5f
    const val DEFAULT_FRAMES_AFTER_EOS = 7
    const val DEFAULT_MAX_REFERENCE_AUDIO_SEC = 12.0f

    const val SOFT_TRIM_THRESHOLD = 80
    const val SOFT_TRIM_LEAD_PAD_MS = 45
    const val SOFT_TRIM_TAIL_PAD_MS = 110

    private val CONTROL_CHARS_REGEX = Regex("[\\p{Cntrl}]+")
    private val INVISIBLE_SPACE_REGEX = Regex("[\\u200B\\u200C\\u200D\\uFEFF\\u00A0]+")
    private val STRIP_NOISE_CHARS_REGEX = Regex("[\"“”«»*_~`]+")
    private val ELLIPSIS_REGEX = Regex("(?:…|\\.{2,})")
    private val WHITESPACE_REGEX = Regex("\\s+")
    private val SPACE_BEFORE_PUNCT_REGEX = Regex("\\s+([,.;:!?])")
    private val MULTI_COMMA_REGEX = Regex(",\\s*,+")
    private val COMMA_BEFORE_TERM_REGEX = Regex(",\\s*([.;:!?])")
    private val MULTI_TERM_REGEX = Regex("([.!?])[.!?]+")
    private val LEADING_PUNCT_REGEX = Regex("^[,.;:!?\\-]+\\s*")
    private val SENTENCE_SPLIT_REGEX = Regex("(?<=[.!?])\\s+")
    private val SEMI_COLON_SPLIT_REGEX = Regex("(?<=[;:])\\s+")
    private val COMMA_SPLIT_REGEX = Regex("(?<=,)\\s+")

    fun resolveNumSteps(voiceQuality: TtsVoiceQuality): Int = when (voiceQuality) {
        TtsVoiceQuality.FAST -> 4
        TtsVoiceQuality.BALANCED -> 6
        TtsVoiceQuality.HIGH -> 10
    }

    fun resolveClauseMaxChars(voiceQuality: TtsVoiceQuality): Int = when (voiceQuality) {
        TtsVoiceQuality.FAST -> 150
        TtsVoiceQuality.BALANCED -> 130
        TtsVoiceQuality.HIGH -> 115
    }

    fun resolveSilenceScale(expressiveness: TtsExpressiveness): Float =
        (0.22f * expressiveness.silenceScaleMul).coerceIn(0.14f, 0.36f)

    /**
     * Pocket zero-shot conditioning already inherits cadence from the reference voice sample,
     * so callers should pass the user's requested [speechRate] directly without multiplying a
     * synthetic clone cadence ratio.
     */
    fun resolveEffectiveSpeed(speechRate: Float): Float =
        speechRate.takeIf { it.isFinite() }?.coerceIn(0.75f, 1.65f) ?: 1.0f

    fun resolvePauseMs(clause: String, sentencePauseMs: Int): Int {
        val base = sentencePauseMs.coerceIn(80, 800)
        val trimmed = clause.trimEnd()
        val endsSentence = trimmed.endsWith('.') || trimmed.endsWith('!') || trimmed.endsWith('?')
        return if (endsSentence) {
            base
        } else {
            (base * 0.35f).toInt().coerceIn(35, 160)
        }
    }

    fun resolveTemperatureAndNoiseClamp(expressiveness: TtsExpressiveness): Pair<Float, Float> =
        when (expressiveness) {
            TtsExpressiveness.MODERATE -> 0.25f to 1.8f
            TtsExpressiveness.DEFAULT -> 0.35f to 2.2f
            TtsExpressiveness.EXPRESSIVE -> 0.48f to 2.6f
            TtsExpressiveness.MAXIMUM -> 0.60f to 3.0f
        }

    fun resolveExtraConfig(
        expressiveness: TtsExpressiveness,
        maxReferenceAudioSec: Float = DEFAULT_MAX_REFERENCE_AUDIO_SEC,
        seed: Int? = DEFAULT_SEED
    ): Map<String, String> {
        val (temperature, noiseClamp) = resolveTemperatureAndNoiseClamp(expressiveness)
        val clampedRefSec = maxReferenceAudioSec.takeIf { it.isFinite() }?.coerceIn(2.0f, 15.0f)
            ?: DEFAULT_MAX_REFERENCE_AUDIO_SEC
        val map = LinkedHashMap<String, String>(6)
        map["temperature"] = String.format(Locale.US, "%.2f", temperature)
        map["noise_clamp"] = String.format(Locale.US, "%.2f", noiseClamp)
        map["eos_threshold"] = String.format(Locale.US, "%.2f", DEFAULT_EOS_THRESHOLD)
        map["frames_after_eos"] = DEFAULT_FRAMES_AFTER_EOS.toString()
        map["max_reference_audio_len"] = String.format(Locale.US, "%.1f", clampedRefSec)
        if (seed != null) {
            map["seed"] = seed.toString()
        }
        return map
    }

    fun sanitizeText(raw: String): String {
        if (raw.isBlank()) return ""
        var text = raw
            .replace("\u00AD", "") // soft hyphen joins wrapped PDF/EPUB words
            .replace(INVISIBLE_SPACE_REGEX, " ")
            .replace(CONTROL_CHARS_REGEX, " ")
            .replace('’', '\'')
            .replace('‘', '\'')
            .replace('—', ',')
            .replace('–', ',')
            .replace('(', ',')
            .replace(')', ',')
            .replace('[', ' ')
            .replace(']', ' ')
            .replace(STRIP_NOISE_CHARS_REGEX, "")
            .replace(ELLIPSIS_REGEX, ".")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
        text = text
            .replace(SPACE_BEFORE_PUNCT_REGEX, "$1")
            .replace(MULTI_COMMA_REGEX, ",")
            .replace(COMMA_BEFORE_TERM_REGEX, "$1")
            .replace(MULTI_TERM_REGEX, "$1")
            .replace(LEADING_PUNCT_REGEX, "")
            .replace(WHITESPACE_REGEX, " ")
            .trim()
        return if (text.any { it.isLetterOrDigit() }) text else ""
    }

    fun splitPocketClauses(text: String, voiceQuality: TtsVoiceQuality): List<String> =
        splitPocketClauses(text, resolveClauseMaxChars(voiceQuality))

    fun splitPocketClauses(text: String, maxChars: Int): List<String> {
        val limit = maxChars.coerceAtLeast(48)
        val clean = sanitizeText(text)
        if (clean.isEmpty()) return emptyList()

        val rawPieces = mutableListOf<String>()
        for (sentence in clean.split(SENTENCE_SPLIT_REGEX)) {
            val s = sentence.replace(LEADING_PUNCT_REGEX, "").trim()
            if (s.isEmpty() || !s.any { it.isLetterOrDigit() }) continue
            if (s.length <= limit) {
                rawPieces.add(s)
            } else {
                splitByPunctuationThenWords(s, limit, rawPieces)
            }
        }
        if (rawPieces.isEmpty()) return emptyList()

        // Merge tiny consecutive pieces (e.g., "Sim." + "Vamos lá.") so Pocket TTS doesn't receive
        // ultra-short 1-word fragments that are prone to premature EOS truncation.
        val merged = mutableListOf<String>()
        for (piece in rawPieces) {
            if (merged.isNotEmpty()) {
                val prev = merged.last()
                val combinedLen = prev.length + 1 + piece.length
                val isPrevTiny = prev.length < 24
                val isPieceTiny = piece.length < 18
                if (combinedLen <= limit || ((isPrevTiny || isPieceTiny) && combinedLen <= limit + 24)) {
                    merged[merged.lastIndex] = "$prev $piece"
                    continue
                }
            }
            merged.add(piece)
        }

        // Ensure every emitted clause ends with clean punctuation so the autoregressive decoder
        // closes its cadence properly without swallowing the final syllable.
        return merged.mapIndexedNotNull { idx, raw ->
            val trimmed = raw.replace(LEADING_PUNCT_REGEX, "").trim()
            if (trimmed.isEmpty() || !trimmed.any { it.isLetterOrDigit() }) return@mapIndexedNotNull null
            val last = trimmed.last()
            if (last == '.' || last == '!' || last == '?' || last == ';' || last == ':' || last == ',') {
                trimmed
            } else if (idx == merged.lastIndex) {
                "$trimmed."
            } else {
                "$trimmed,"
            }
        }
    }

    private fun splitByPunctuationThenWords(segment: String, limit: Int, out: MutableList<String>) {
        val semiParts = segment.split(SEMI_COLON_SPLIT_REGEX)
        for (semi in semiParts) {
            val s = semi.trim()
            if (s.isEmpty()) continue
            if (s.length <= limit) {
                out.add(s)
            } else {
                val commaParts = s.split(COMMA_SPLIT_REGEX)
                for (comma in commaParts) {
                    val c = comma.trim()
                    if (c.isEmpty()) continue
                    if (c.length <= limit) {
                        out.add(c)
                    } else {
                        splitByWordsBalanced(c, limit, out)
                    }
                }
            }
        }
    }

    private fun splitByWordsBalanced(segment: String, limit: Int, out: MutableList<String>) {
        val words = segment.split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return
        val totalLen = words.sumOf { it.length } + (words.size - 1)
        val bucketCount = ((totalLen + limit - 1) / limit).coerceAtLeast(1)
        val targetLen = minOf(limit, (totalLen + bucketCount - 1) / bucketCount + 8)

        val current = StringBuilder()
        for (word in words) {
            val wouldBe = if (current.isEmpty()) word.length else current.length + 1 + word.length
            if (current.isNotEmpty() && wouldBe > targetLen && current.length >= limit / 3) {
                out.add(current.toString().trim())
                current.clear()
            } else if (current.isNotEmpty() && wouldBe > limit) {
                out.add(current.toString().trim())
                current.clear()
            }
            if (current.isNotEmpty()) current.append(' ')
            current.append(word)
        }
        if (current.isNotEmpty()) {
            out.add(current.toString().trim())
        }
    }
}
