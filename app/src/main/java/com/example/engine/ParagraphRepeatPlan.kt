package com.example.engine

data class ParagraphSpan(
    val index: Int,
    val startChar: Int,
    val endChar: Int,
    val text: String,
    val preview: String
)

data class ParagraphRepeatActions(
    val state: ParagraphRepeatState = ParagraphRepeatState(),
    val onConfigure: (
        chapterId: String,
        chapterIndex: Int,
        selectedIndices: List<Int>,
        maxPasses: Int?,
        isTranslatedText: Boolean,
        startPlaybackNow: Boolean
    ) -> Unit = { _, _, _, _, _, _ -> },
    val onRepeatFromSelection: (
        chapterIndex: Int,
        startOffset: Int,
        endOffset: Int,
        isTranslatedText: Boolean
    ) -> Unit = { _, _, _, _ -> },
    val onClear: () -> Unit = {}
)

data class ParagraphRepeatState(
    val isActive: Boolean = false,
    val bookId: String? = null,
    val chapterId: String? = null,
    val chapterIndex: Int = 0,
    val selectedParagraphIndices: List<Int> = emptyList(),
    val charRanges: List<IntRange> = emptyList(),
    val isTranslatedText: Boolean = false,
    val maxPasses: Int? = null,
    val currentPass: Int = 1
) {
    val hasValidSelection: Boolean
        get() = isActive && selectedParagraphIndices.isNotEmpty() && charRanges.isNotEmpty()

    fun firstStartOffset(): Int = charRanges.minOfOrNull { it.first } ?: 0

    fun formatRangeLabel(): String {
        if (selectedParagraphIndices.isEmpty()) return ""
        val first = selectedParagraphIndices.first() + 1
        val last = selectedParagraphIndices.last() + 1
        val isContiguous = selectedParagraphIndices.size == (last - first + 1)
        return when {
            selectedParagraphIndices.size == 1 -> "§$first"
            isContiguous -> "§$first–$last"
            else -> "${selectedParagraphIndices.size}§"
        }
    }

    fun compactBadgeLabel(): String? {
        if (!hasValidSelection) return null
        val passLabel = if (maxPasses == null) "∞" else "$currentPass/$maxPasses"
        return "${formatRangeLabel()}·$passLabel"
    }

    fun readableSummary(): String {
        if (!hasValidSelection) return "Repetição de parágrafos desligada"
        val passDesc = if (maxPasses == null) {
            "loop contínuo (volta $currentPass)"
        } else {
            "volta $currentPass de $maxPasses"
        }
        val first = selectedParagraphIndices.first() + 1
        val last = selectedParagraphIndices.last() + 1
        val isContiguous = selectedParagraphIndices.size == (last - first + 1)
        val targetDesc = when {
            selectedParagraphIndices.size == 1 -> "Parágrafo $first"
            isContiguous -> "Parágrafos $first–$last (${selectedParagraphIndices.size})"
            else -> "${selectedParagraphIndices.size} parágrafos selecionados"
        }
        return "$targetDesc • $passDesc"
    }
}

sealed class ParagraphRepeatTransition {
    data class ReplayParagraphs(
        val updatedState: ParagraphRepeatState
    ) : ParagraphRepeatTransition()

    data class CompletedAllPasses(
        val completedPasses: Int,
        val updatedState: ParagraphRepeatState
    ) : ParagraphRepeatTransition()

    data object FallThroughDefault : ParagraphRepeatTransition()
}

object ParagraphRepeatEngine {

    private val MULTI_NEWLINE_REGEX = Regex("\\r?\\n\\s*\\r?\\n+")
    private val SINGLE_NEWLINE_REGEX = Regex("\\r?\\n")

    fun splitChapterParagraphSpans(text: String): List<ParagraphSpan> {
        if (text.isBlank()) return emptyList()
        val multiSpans = extractSpansByDelimiter(text, MULTI_NEWLINE_REGEX)
        val rawSpans = if (multiSpans.size <= 1) {
            val lineSpans = extractSpansByDelimiter(text, SINGLE_NEWLINE_REGEX)
            if (lineSpans.size > 1) lineSpans else multiSpans
        } else {
            multiSpans
        }
        return rawSpans.mapIndexed { idx, (start, end, body) ->
            val compact = body.replace(Regex("\\s+"), " ").trim()
            val preview = if (compact.length > 96) compact.take(93).trimEnd() + "..." else compact
            ParagraphSpan(
                index = idx,
                startChar = start,
                endChar = end,
                text = body,
                preview = preview
            )
        }
    }

    private fun extractSpansByDelimiter(
        text: String,
        delimiter: Regex
    ): List<Triple<Int, Int, String>> {
        val result = mutableListOf<Triple<Int, Int, String>>()
        var cursor = 0
        for (match in delimiter.findAll(text)) {
            addTrimmedSlice(text, cursor, match.range.first, result)
            cursor = match.range.last + 1
        }
        addTrimmedSlice(text, cursor, text.length, result)
        return result
    }

    private fun addTrimmedSlice(
        text: String,
        rawStart: Int,
        rawEnd: Int,
        out: MutableList<Triple<Int, Int, String>>
    ) {
        var s = rawStart.coerceIn(0, text.length)
        var e = rawEnd.coerceIn(s, text.length)
        while (s < e && text[s].isWhitespace()) s++
        while (e > s && text[e - 1].isWhitespace()) e--
        if (e > s) {
            val body = text.substring(s, e)
            if (body.any { !it.isWhitespace() }) {
                out.add(Triple(s, e, body))
            }
        }
    }

    fun normalizeSelection(
        indices: Collection<Int>,
        totalParagraphs: Int
    ): List<Int> {
        if (totalParagraphs <= 0) return emptyList()
        return indices.asSequence()
            .filter { it in 0 until totalParagraphs }
            .distinct()
            .sorted()
            .toList()
    }

    fun findParagraphIndicesInRange(
        spans: List<ParagraphSpan>,
        startOffset: Int,
        endOffset: Int
    ): List<Int> {
        if (spans.isEmpty()) return emptyList()
        val safeStart = minOf(startOffset, endOffset).coerceAtLeast(0)
        val safeEnd = maxOf(startOffset, endOffset).coerceAtLeast(safeStart)
        val direct = if (safeEnd > safeStart) {
            spans.filter { span -> span.startChar < safeEnd && span.endChar > safeStart }
                .map { it.index }
        } else {
            emptyList()
        }
        if (direct.isNotEmpty()) return direct
        val containing = spans.firstOrNull { safeStart in it.startChar..it.endChar }
        if (containing != null) return listOf(containing.index)
        val nearest = spans.minByOrNull { span ->
            when {
                safeStart < span.startChar -> span.startChar - safeStart
                safeStart > span.endChar -> safeStart - span.endChar
                else -> 0
            }
        }
        return listOfNotNull(nearest?.index)
    }

    fun buildState(
        bookId: String?,
        chapterId: String,
        chapterIndex: Int,
        chapterText: String,
        selectedIndices: Collection<Int>,
        maxPasses: Int?,
        isTranslatedText: Boolean
    ): ParagraphRepeatState? {
        val spans = splitChapterParagraphSpans(chapterText)
        val normalized = normalizeSelection(selectedIndices, spans.size)
        if (normalized.isEmpty()) return null
        val ranges = mutableListOf<IntRange>()
        var groupStartIdx = normalized.first()
        var groupEndIdx = groupStartIdx
        for (i in 1 until normalized.size) {
            val idx = normalized[i]
            if (idx == groupEndIdx + 1) {
                groupEndIdx = idx
            } else {
                val s = spans[groupStartIdx].startChar
                val e = spans[groupEndIdx].endChar
                if (e > s) ranges.add(s until e)
                groupStartIdx = idx
                groupEndIdx = idx
            }
        }
        val lastS = spans[groupStartIdx].startChar
        val lastE = spans[groupEndIdx].endChar
        if (lastE > lastS) ranges.add(lastS until lastE)

        if (ranges.isEmpty()) return null
        return ParagraphRepeatState(
            isActive = true,
            bookId = bookId,
            chapterId = chapterId,
            chapterIndex = chapterIndex,
            selectedParagraphIndices = normalized,
            charRanges = ranges,
            isTranslatedText = isTranslatedText,
            maxPasses = maxPasses?.coerceIn(1, 99),
            currentPass = 1
        )
    }

    fun resolveNextOnPassCompleted(
        state: ParagraphRepeatState,
        finishedChapterId: String
    ): ParagraphRepeatTransition {
        if (!state.hasValidSelection || state.chapterId != finishedChapterId) {
            return ParagraphRepeatTransition.FallThroughDefault
        }
        val normalizedMax = state.maxPasses?.coerceIn(1, 99)
        val nextPass = state.currentPass.coerceAtLeast(1) + 1
        return if (normalizedMax == null || nextPass <= normalizedMax) {
            ParagraphRepeatTransition.ReplayParagraphs(
                updatedState = state.copy(
                    maxPasses = normalizedMax,
                    currentPass = nextPass
                )
            )
        } else {
            ParagraphRepeatTransition.CompletedAllPasses(
                completedPasses = normalizedMax,
                updatedState = ParagraphRepeatState()
            )
        }
    }
}
