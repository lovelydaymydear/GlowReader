package com.example.engine

import com.example.data.local.VocabCardEntity
import kotlin.math.max
import kotlin.math.roundToInt

enum class BilingualPhaseKind {
    ORIGINAL,
    TRANSLATION
}

data class BilingualCycleStep(
    val phase: BilingualPhaseKind,
    val speedFactor: Float = 1.0f,
    val labelPt: String
)

enum class BilingualCyclePattern(
    val id: String,
    val shortLabel: String,
    val descriptionPt: String,
    val steps: List<BilingualCycleStep>
) {
    ORIG_TRANS(
        id = "ORIG_TRANS",
        shortLabel = "Orig → Trad",
        descriptionPt = "Ouve o trecho original e logo em seguida a tradução.",
        steps = listOf(
            BilingualCycleStep(BilingualPhaseKind.ORIGINAL, 1.0f, "Original"),
            BilingualCycleStep(BilingualPhaseKind.TRANSLATION, 1.0f, "Tradução")
        )
    ),
    ORIG_TRANS_ORIG(
        id = "ORIG_TRANS_ORIG",
        shortLabel = "Orig → Trad → Orig",
        descriptionPt = "Ouve no idioma original, entende com a tradução e reforça no original.",
        steps = listOf(
            BilingualCycleStep(BilingualPhaseKind.ORIGINAL, 1.0f, "Original"),
            BilingualCycleStep(BilingualPhaseKind.TRANSLATION, 1.0f, "Tradução"),
            BilingualCycleStep(BilingualPhaseKind.ORIGINAL, 1.0f, "Reforço")
        )
    ),
    ORIG_SLOW_NORMAL(
        id = "ORIG_SLOW_NORMAL",
        shortLabel = "Orig 0,8x → 1,0x",
        descriptionPt = "Imersão pura: ouve devagar primeiro e depois em velocidade natural.",
        steps = listOf(
            BilingualCycleStep(BilingualPhaseKind.ORIGINAL, 0.8f, "Original 0,8x"),
            BilingualCycleStep(BilingualPhaseKind.ORIGINAL, 1.0f, "Original 1,0x")
        )
    ),
    TRANS_ORIG(
        id = "TRANS_ORIG",
        shortLabel = "Trad → Orig",
        descriptionPt = "Prepara o sentido na tradução antes de ouvir o original.",
        steps = listOf(
            BilingualCycleStep(BilingualPhaseKind.TRANSLATION, 1.0f, "Tradução"),
            BilingualCycleStep(BilingualPhaseKind.ORIGINAL, 1.0f, "Original")
        )
    );

    companion object {
        fun fromId(raw: String?): BilingualCyclePattern =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: ORIG_TRANS
    }
}

enum class VocabStatus(val id: String, val labelPt: String) {
    LEARNING("LEARNING", "Aprendendo"),
    REVIEWING("REVIEWING", "Revisando"),
    MASTERED("MASTERED", "Dominada");

    companion object {
        fun fromId(raw: String?): VocabStatus =
            entries.firstOrNull { it.id.equals(raw, ignoreCase = true) } ?: LEARNING
    }
}

enum class SrsRating(val labelPt: String, val quality: Int) {
    AGAIN("Errei", 1),
    HARD("Difícil", 3),
    GOOD("Bom", 4),
    EASY("Fácil", 5)
}

data class SrsScheduleResult(
    val nextEaseFactor: Float,
    val nextIntervalDays: Int,
    val nextRepetitions: Int,
    val nextStatus: VocabStatus,
    val nextDueAtMillis: Long
)

object LanguageLearningEngine {
    const val MILLIS_PER_DAY = 86_400_000L

    /**
     * SM-2 spaced repetition scheduling tuned for reading-based vocabulary review.
     */
    fun computeNextReview(
        card: VocabCardEntity,
        rating: SrsRating,
        nowMillis: Long = System.currentTimeMillis()
    ): SrsScheduleResult {
        val currentEase = card.easeFactor.coerceIn(1.3f, 3.2f)
        val currentInterval = card.intervalDays.coerceAtLeast(0)
        val currentReps = card.repetitions.coerceAtLeast(0)

        return when (rating) {
            SrsRating.AGAIN -> {
                val ease = max(1.3f, currentEase - 0.2f)
                SrsScheduleResult(
                    nextEaseFactor = ease,
                    nextIntervalDays = 1,
                    nextRepetitions = 0,
                    nextStatus = VocabStatus.LEARNING,
                    // Short 10-minute retry in the same day so missed cards return quickly.
                    nextDueAtMillis = nowMillis + 10L * 60_000L
                )
            }
            SrsRating.HARD -> {
                val ease = max(1.3f, currentEase - 0.15f)
                val interval = when {
                    currentReps == 0 -> 1
                    currentInterval <= 1 -> 2
                    else -> max(currentInterval + 1, (currentInterval * 1.2f).roundToInt())
                }
                val reps = currentReps + 1
                SrsScheduleResult(
                    nextEaseFactor = ease,
                    nextIntervalDays = interval,
                    nextRepetitions = reps,
                    nextStatus = if (interval >= 21) VocabStatus.MASTERED else VocabStatus.REVIEWING,
                    nextDueAtMillis = nowMillis + interval * MILLIS_PER_DAY
                )
            }
            SrsRating.GOOD -> {
                val interval = when (currentReps) {
                    0 -> 1
                    1 -> 3
                    else -> max(currentInterval + 1, (currentInterval * currentEase).roundToInt())
                }
                val reps = currentReps + 1
                SrsScheduleResult(
                    nextEaseFactor = currentEase,
                    nextIntervalDays = interval,
                    nextRepetitions = reps,
                    nextStatus = if (interval >= 21) VocabStatus.MASTERED else VocabStatus.REVIEWING,
                    nextDueAtMillis = nowMillis + interval * MILLIS_PER_DAY
                )
            }
            SrsRating.EASY -> {
                val ease = (currentEase + 0.15f).coerceAtMost(3.2f)
                val interval = when (currentReps) {
                    0 -> 4
                    1 -> 7
                    else -> max(currentInterval + 2, (currentInterval * ease * 1.25f).roundToInt())
                }
                val reps = currentReps + 1
                SrsScheduleResult(
                    nextEaseFactor = ease,
                    nextIntervalDays = interval,
                    nextRepetitions = reps,
                    nextStatus = if (interval >= 14) VocabStatus.MASTERED else VocabStatus.REVIEWING,
                    nextDueAtMillis = nowMillis + interval * MILLIS_PER_DAY
                )
            }
        }
    }

    fun applyReview(
        card: VocabCardEntity,
        rating: SrsRating,
        nowMillis: Long = System.currentTimeMillis()
    ): VocabCardEntity {
        val next = computeNextReview(card, rating, nowMillis)
        return card.copy(
            easeFactor = next.nextEaseFactor,
            intervalDays = next.nextIntervalDays,
            repetitions = next.nextRepetitions,
            status = next.nextStatus.id,
            dueAtMillis = next.nextDueAtMillis,
            lastReviewedAtMillis = nowMillis
        )
    }

    fun formatIntervalLabel(days: Int, isAgainRetry: Boolean = false): String = when {
        isAgainRetry -> "10 min"
        days <= 0 -> "Hoje"
        days == 1 -> "1 dia"
        days < 7 -> "$days dias"
        days < 30 -> {
            val weeks = (days / 7.0).roundToInt().coerceAtLeast(1)
            if (weeks == 1) "1 sem" else "$weeks sem"
        }
        else -> {
            val months = (days / 30.0).roundToInt().coerceAtLeast(1)
            if (months == 1) "1 mês" else "$months meses"
        }
    }

    fun expandBilingualCycleSteps(
        pattern: BilingualCyclePattern,
        sentenceRepeatCount: Int,
        hasTranslation: Boolean
    ): List<BilingualCycleStep> {
        val repeats = sentenceRepeatCount.coerceIn(1, 5)
        val rawSteps = pattern.steps.filter { hasTranslation || it.phase == BilingualPhaseKind.ORIGINAL }
        val baseSteps = rawSteps.ifEmpty {
            listOf(BilingualCycleStep(BilingualPhaseKind.ORIGINAL, 1.0f, "Original"))
        }
        return buildList(baseSteps.size * repeats) {
            repeat(repeats) {
                addAll(baseSteps)
            }
        }
    }

    fun exportCardsToAnkiTsv(cards: List<VocabCardEntity>): String = buildString {
        appendLine("#separator:tab")
        appendLine("#html:false")
        cards.forEach { card ->
            val fields = listOf(
                card.term,
                card.translation,
                card.contextSentence,
                card.grammarNote,
                card.sourceBookTitle.orEmpty()
            ).map { cleanTsvField(it) }
            appendLine(fields.joinToString("\t"))
        }
    }

    fun exportCardsToCsv(cards: List<VocabCardEntity>): String = buildString {
        appendLine("Termo,Tradução,Frase de Contexto,Nota Gramatical,Idioma,Livro,Status,Intervalo (dias)")
        cards.forEach { card ->
            val row = listOf(
                card.term,
                card.translation,
                card.contextSentence,
                card.grammarNote,
                card.language,
                card.sourceBookTitle.orEmpty(),
                VocabStatus.fromId(card.status).labelPt,
                card.intervalDays.toString()
            ).map { escapeCsvField(it) }
            appendLine(row.joinToString(","))
        }
    }

    private fun cleanTsvField(raw: String): String =
        raw.replace("\t", " ").replace(Regex("[\\r\\n]+"), " ").trim()

    private fun escapeCsvField(raw: String): String {
        val cleaned = raw.replace("\r\n", " ").replace('\n', ' ').replace('\r', ' ').trim()
        return if (cleaned.contains(',') || cleaned.contains('"')) {
            "\"${cleaned.replace("\"", "\"\"")}\""
        } else {
            cleaned
        }
    }

    fun countOccurrencesInText(text: String, term: String): Int {
        val needle = term.trim()
        if (text.isBlank() || needle.isBlank()) return 0
        val regex = Regex("(?<!\\p{L})${Regex.escape(needle)}(?!\\p{L})", RegexOption.IGNORE_CASE)
        return regex.findAll(text).count()
    }

    fun findSentenceRangeAtOffset(text: String, startOffset: Int, endOffset: Int = startOffset): IntRange? {
        if (text.isBlank()) return null
        val safeStart = startOffset.coerceIn(0, text.lastIndex)
        val safeEnd = endOffset.coerceIn(safeStart, text.length)
        var s = safeStart
        while (s > 0) {
            val ch = text[s - 1]
            if (ch == '\n' || ch == '.' || ch == '!' || ch == '?' || ch == '。' || ch == '！' || ch == '？') {
                break
            }
            s--
        }
        while (s < text.length && text[s].isWhitespace()) s++

        var e = safeEnd.coerceAtLeast(s)
        while (e < text.length) {
            val ch = text[e]
            e++
            if (ch == '.' || ch == '!' || ch == '?' || ch == '\n' || ch == '。' || ch == '！' || ch == '？') {
                break
            }
        }
        while (e > s && text[e - 1].isWhitespace()) e--
        return if (e > s) s until e else null
    }

    fun extractSentenceAroundRange(text: String, startOffset: Int, endOffset: Int = startOffset): String {
        val range = findSentenceRangeAtOffset(text, startOffset, endOffset) ?: return ""
        return text.substring(range.first, (range.last + 1).coerceAtMost(text.length)).trim()
    }

    fun buildReviewAudioScript(cards: List<VocabCardEntity>): String = buildString {
        cards.forEachIndexed { idx, card ->
            append(card.term.trim())
            if (card.translation.isNotBlank()) {
                append(". Significa: ")
                append(card.translation.trim())
            }
            if (card.contextSentence.isNotBlank()) {
                append(". Exemplo: ")
                append(card.contextSentence.trim())
            }
            if (idx < cards.lastIndex) append("\n\n")
        }
    }
}
