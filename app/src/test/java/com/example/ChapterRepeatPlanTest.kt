package com.example

import com.example.engine.ChapterRepeatEngine
import com.example.engine.ChapterRepeatScope
import com.example.engine.ChapterRepeatState
import com.example.engine.ChapterRepeatTransition
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ChapterRepeatPlanTest {

    private val allChapters = (0..9).toList()

    @Test
    fun offScope_fallsThroughDefault() {
        val state = ChapterRepeatState()
        assertFalse(state.isActive)
        assertNull(state.compactBadgeLabel())
        val res = ChapterRepeatEngine.resolveNextOnChapterCompleted(state, 2, allChapters)
        assertTrue(res is ChapterRepeatTransition.FallThroughDefault)
    }

    @Test
    fun currentChapter_finiteRepeat_playsExactPassesThenStops() {
        var state = ChapterRepeatState(
            scope = ChapterRepeatScope.CURRENT_CHAPTER,
            bookId = "b1",
            selectedChapterIndices = listOf(4),
            maxPasses = 3,
            currentPass = 1
        )
        assertEquals("1/3", state.compactBadgeLabel())

        // End of pass 1 -> replay chapter 4 for pass 2
        val t1 = ChapterRepeatEngine.resolveNextOnChapterCompleted(state, 4, allChapters)
        assertTrue(t1 is ChapterRepeatTransition.PlayChapter)
        t1 as ChapterRepeatTransition.PlayChapter
        assertEquals(4, t1.chapterIndex)
        assertEquals(2, t1.updatedState.currentPass)
        state = t1.updatedState

        // End of pass 2 -> replay chapter 4 for pass 3
        val t2 = ChapterRepeatEngine.resolveNextOnChapterCompleted(state, 4, allChapters)
        assertTrue(t2 is ChapterRepeatTransition.PlayChapter)
        t2 as ChapterRepeatTransition.PlayChapter
        assertEquals(4, t2.chapterIndex)
        assertEquals(3, t2.updatedState.currentPass)
        state = t2.updatedState

        // End of pass 3 -> completed all passes, resets to OFF
        val t3 = ChapterRepeatEngine.resolveNextOnChapterCompleted(state, 4, allChapters)
        assertTrue(t3 is ChapterRepeatTransition.CompletedAllPasses)
        t3 as ChapterRepeatTransition.CompletedAllPasses
        assertEquals(3, t3.completedPasses)
        assertFalse(t3.updatedState.isActive)
        assertEquals(ChapterRepeatScope.OFF, t3.updatedState.scope)
    }

    @Test
    fun currentChapter_singlePass_stopsAfterFinishingOnce() {
        val state = ChapterRepeatState(
            scope = ChapterRepeatScope.CURRENT_CHAPTER,
            bookId = "b1",
            selectedChapterIndices = listOf(1),
            maxPasses = 1,
            currentPass = 1
        )
        val res = ChapterRepeatEngine.resolveNextOnChapterCompleted(state, 1, allChapters)
        assertTrue(res is ChapterRepeatTransition.CompletedAllPasses)
        assertEquals(1, (res as ChapterRepeatTransition.CompletedAllPasses).completedPasses)
    }

    @Test
    fun currentChapter_infiniteRepeat_keepsLoopingForever() {
        var state = ChapterRepeatState(
            scope = ChapterRepeatScope.CURRENT_CHAPTER,
            bookId = "b1",
            selectedChapterIndices = listOf(2),
            maxPasses = null,
            currentPass = 1
        )
        assertEquals("∞", state.compactBadgeLabel())
        repeat(5) { expectedZeroBased ->
            val res = ChapterRepeatEngine.resolveNextOnChapterCompleted(state, 2, allChapters)
            assertTrue(res is ChapterRepeatTransition.PlayChapter)
            res as ChapterRepeatTransition.PlayChapter
            assertEquals(2, res.chapterIndex)
            assertEquals(expectedZeroBased + 2, res.updatedState.currentPass)
            state = res.updatedState
        }
    }

    @Test
    fun selectedChapters_nonContiguous_playsInOrderAndWrapsWithPassCount() {
        var state = ChapterRepeatState(
            scope = ChapterRepeatScope.SELECTED_CHAPTERS,
            bookId = "b1",
            selectedChapterIndices = listOf(6, 2, 4), // intentionally unsorted input
            maxPasses = 2,
            currentPass = 1
        )
        // Resolve normalizes order to [2, 4, 6]
        val initial = ChapterRepeatEngine.resolveInitialChapterToPlay(state, currentChapterIndex = 0, allChapters)
        assertEquals(2, initial)

        // Finish 2 -> advance to 4 (still pass 1)
        val t1 = ChapterRepeatEngine.resolveNextOnChapterCompleted(state, 2, allChapters) as ChapterRepeatTransition.PlayChapter
        assertEquals(4, t1.chapterIndex)
        assertEquals(1, t1.updatedState.currentPass)
        assertEquals(listOf(2, 4, 6), t1.updatedState.selectedChapterIndices)
        state = t1.updatedState

        // Finish 4 -> advance to 6 (still pass 1)
        val t2 = ChapterRepeatEngine.resolveNextOnChapterCompleted(state, 4, allChapters) as ChapterRepeatTransition.PlayChapter
        assertEquals(6, t2.chapterIndex)
        assertEquals(1, t2.updatedState.currentPass)
        state = t2.updatedState

        // Finish 6 -> wrap back to 2 for pass 2
        val t3 = ChapterRepeatEngine.resolveNextOnChapterCompleted(state, 6, allChapters) as ChapterRepeatTransition.PlayChapter
        assertEquals(2, t3.chapterIndex)
        assertEquals(2, t3.updatedState.currentPass)
        state = t3.updatedState

        // Finish pass 2: 2 -> 4 -> 6 -> stop
        state = (ChapterRepeatEngine.resolveNextOnChapterCompleted(state, 2, allChapters) as ChapterRepeatTransition.PlayChapter).updatedState
        state = (ChapterRepeatEngine.resolveNextOnChapterCompleted(state, 4, allChapters) as ChapterRepeatTransition.PlayChapter).updatedState
        val done = ChapterRepeatEngine.resolveNextOnChapterCompleted(state, 6, allChapters)
        assertTrue(done is ChapterRepeatTransition.CompletedAllPasses)
        assertFalse((done as ChapterRepeatTransition.CompletedAllPasses).updatedState.isActive)
    }

    @Test
    fun selectedChapters_infiniteAndOutOfQueue_recoversToFirstSelected() {
        val state = ChapterRepeatState(
            scope = ChapterRepeatScope.SELECTED_CHAPTERS,
            bookId = "b1",
            selectedChapterIndices = listOf(3, 5),
            maxPasses = null,
            currentPass = 4
        )
        assertEquals("2c·∞", state.compactBadgeLabel())

        // If user finished chapter 8 outside the [3, 5] loop, jump to 3 and reset pass=1
        val res = ChapterRepeatEngine.resolveNextOnChapterCompleted(state, 8, allChapters)
        assertTrue(res is ChapterRepeatTransition.PlayChapter)
        res as ChapterRepeatTransition.PlayChapter
        assertEquals(3, res.chapterIndex)
        assertEquals(1, res.updatedState.currentPass)
    }

    @Test
    fun peekNextPreload_respectsRepeatPlan() {
        val singleLoop = ChapterRepeatState(
            scope = ChapterRepeatScope.CURRENT_CHAPTER,
            selectedChapterIndices = listOf(2),
            maxPasses = null
        )
        // Repeating same chapter doesn't need to preload chapter 3
        assertNull(ChapterRepeatEngine.peekNextPreloadChapterIndex(singleLoop, 2, allChapters))

        val multiLoop = ChapterRepeatState(
            scope = ChapterRepeatScope.SELECTED_CHAPTERS,
            selectedChapterIndices = listOf(2, 5),
            maxPasses = 2
        )
        assertEquals(5, ChapterRepeatEngine.peekNextPreloadChapterIndex(multiLoop, 2, allChapters))
        assertEquals(2, ChapterRepeatEngine.peekNextPreloadChapterIndex(multiLoop, 5, allChapters))

        val lastPassMulti = multiLoop.copy(currentPass = 2)
        assertEquals(5, ChapterRepeatEngine.peekNextPreloadChapterIndex(lastPassMulti, 2, allChapters))
        assertNull(ChapterRepeatEngine.peekNextPreloadChapterIndex(lastPassMulti, 5, allChapters))
    }
}
