package com.example.engine

enum class ChapterRepeatScope {
    OFF,
    CURRENT_CHAPTER,
    SELECTED_CHAPTERS
}

data class ChapterRepeatActions(
    val state: ChapterRepeatState = ChapterRepeatState(),
    val onConfigure: (
        scope: ChapterRepeatScope,
        selectedIndices: List<Int>,
        maxPasses: Int?,
        startPlaybackNow: Boolean,
        currentDisplayChapterIndex: Int?
    ) -> Unit = { _, _, _, _, _ -> },
    val onClear: () -> Unit = {}
)

data class ChapterRepeatState(
    val scope: ChapterRepeatScope = ChapterRepeatScope.OFF,
    val bookId: String? = null,
    val selectedChapterIndices: List<Int> = emptyList(),
    /**
     * Total number of times to play the selected chapter(s).
     * Null means infinite loop (repeat continuously until stopped).
     * When >= 1, plays that many full passes (e.g., 1 = once, 2 = twice) and stops.
     */
    val maxPasses: Int? = null,
    val currentPass: Int = 1
) {
    val isActive: Boolean
        get() = scope != ChapterRepeatScope.OFF &&
            (scope == ChapterRepeatScope.CURRENT_CHAPTER || selectedChapterIndices.isNotEmpty())

    fun compactBadgeLabel(): String? {
        if (!isActive) return null
        val passLabel = if (maxPasses == null) "∞" else "$currentPass/$maxPasses"
        return when (scope) {
            ChapterRepeatScope.OFF -> null
            ChapterRepeatScope.CURRENT_CHAPTER -> passLabel
            ChapterRepeatScope.SELECTED_CHAPTERS -> {
                val count = selectedChapterIndices.size
                if (count <= 1) passLabel else "${count}c·$passLabel"
            }
        }
    }

    fun readableSummary(): String {
        if (!isActive) return "Repetição desligada"
        val passDesc = if (maxPasses == null) {
            "loop infinito (volta $currentPass)"
        } else {
            "volta $currentPass de $maxPasses"
        }
        return when (scope) {
            ChapterRepeatScope.OFF -> "Repetição desligada"
            ChapterRepeatScope.CURRENT_CHAPTER -> "Repetir capítulo atual • $passDesc"
            ChapterRepeatScope.SELECTED_CHAPTERS -> {
                val count = selectedChapterIndices.size
                val targetLabel = if (count == 1) "1 capítulo" else "$count capítulos"
                "$targetLabel • $passDesc"
            }
        }
    }
}

sealed class ChapterRepeatTransition {
    data class PlayChapter(
        val chapterIndex: Int,
        val updatedState: ChapterRepeatState
    ) : ChapterRepeatTransition()

    data class CompletedAllPasses(
        val completedPasses: Int,
        val updatedState: ChapterRepeatState
    ) : ChapterRepeatTransition()

    data object FallThroughDefault : ChapterRepeatTransition()
}

object ChapterRepeatEngine {

    fun normalizeSelection(
        indices: Collection<Int>,
        validIndices: Collection<Int>
    ): List<Int> {
        val validSet = validIndices.toHashSet()
        return indices.asSequence()
            .filter { it in validSet }
            .distinct()
            .sorted()
            .toList()
    }

    fun resolveNextOnChapterCompleted(
        state: ChapterRepeatState,
        finishedChapterIndex: Int,
        allChapterIndices: List<Int>
    ): ChapterRepeatTransition {
        if (state.scope == ChapterRepeatScope.OFF) {
            return ChapterRepeatTransition.FallThroughDefault
        }
        val normalizedMax = state.maxPasses?.coerceIn(1, 99)

        return when (state.scope) {
            ChapterRepeatScope.OFF -> ChapterRepeatTransition.FallThroughDefault

            ChapterRepeatScope.CURRENT_CHAPTER -> {
                val pinnedIdx = state.selectedChapterIndices.firstOrNull()
                val samePinnedChapter = pinnedIdx == null || pinnedIdx == finishedChapterIndex
                val effectiveCurrentPass = if (samePinnedChapter) state.currentPass.coerceAtLeast(1) else 1
                val nextPass = effectiveCurrentPass + 1
                if (normalizedMax == null || nextPass <= normalizedMax) {
                    ChapterRepeatTransition.PlayChapter(
                        chapterIndex = finishedChapterIndex,
                        updatedState = state.copy(
                            selectedChapterIndices = listOf(finishedChapterIndex),
                            maxPasses = normalizedMax,
                            currentPass = nextPass
                        )
                    )
                } else {
                    ChapterRepeatTransition.CompletedAllPasses(
                        completedPasses = normalizedMax,
                        updatedState = ChapterRepeatState()
                    )
                }
            }

            ChapterRepeatScope.SELECTED_CHAPTERS -> {
                val queue = normalizeSelection(state.selectedChapterIndices, allChapterIndices)
                if (queue.isEmpty()) {
                    return ChapterRepeatTransition.FallThroughDefault
                }
                val pos = queue.indexOf(finishedChapterIndex)
                if (pos in 0 until queue.lastIndex) {
                    val nextChapterInPass = queue[pos + 1]
                    return ChapterRepeatTransition.PlayChapter(
                        chapterIndex = nextChapterInPass,
                        updatedState = state.copy(
                            selectedChapterIndices = queue,
                            maxPasses = normalizedMax,
                            currentPass = state.currentPass.coerceAtLeast(1)
                        )
                    )
                }
                if (pos == queue.lastIndex) {
                    val nextPass = state.currentPass.coerceAtLeast(1) + 1
                    return if (normalizedMax == null || nextPass <= normalizedMax) {
                        ChapterRepeatTransition.PlayChapter(
                            chapterIndex = queue.first(),
                            updatedState = state.copy(
                                selectedChapterIndices = queue,
                                maxPasses = normalizedMax,
                                currentPass = nextPass
                            )
                        )
                    } else {
                        ChapterRepeatTransition.CompletedAllPasses(
                            completedPasses = normalizedMax,
                            updatedState = ChapterRepeatState()
                        )
                    }
                }
                // User finished a chapter outside the selected repeat queue: jump to start of pass 1.
                ChapterRepeatTransition.PlayChapter(
                    chapterIndex = queue.first(),
                    updatedState = state.copy(
                        selectedChapterIndices = queue,
                        maxPasses = normalizedMax,
                        currentPass = 1
                    )
                )
            }
        }
    }

    fun peekNextPreloadChapterIndex(
        state: ChapterRepeatState,
        currentChapterIndex: Int,
        allChapterIndices: List<Int>
    ): Int? {
        if (!state.isActive) {
            val pos = allChapterIndices.indexOf(currentChapterIndex)
            return if (pos in 0 until allChapterIndices.lastIndex) allChapterIndices[pos + 1] else null
        }
        return when (val transition = resolveNextOnChapterCompleted(state, currentChapterIndex, allChapterIndices)) {
            is ChapterRepeatTransition.PlayChapter -> {
                if (transition.chapterIndex == currentChapterIndex) null else transition.chapterIndex
            }
            is ChapterRepeatTransition.CompletedAllPasses -> null
            ChapterRepeatTransition.FallThroughDefault -> {
                val pos = allChapterIndices.indexOf(currentChapterIndex)
                if (pos in 0 until allChapterIndices.lastIndex) allChapterIndices[pos + 1] else null
            }
        }
    }

    fun resolveInitialChapterToPlay(
        state: ChapterRepeatState,
        currentChapterIndex: Int,
        allChapterIndices: List<Int>
    ): Int {
        if (state.scope != ChapterRepeatScope.SELECTED_CHAPTERS) return currentChapterIndex
        val queue = normalizeSelection(state.selectedChapterIndices, allChapterIndices)
        if (queue.isEmpty()) return currentChapterIndex
        return if (currentChapterIndex in queue) currentChapterIndex else queue.first()
    }
}
