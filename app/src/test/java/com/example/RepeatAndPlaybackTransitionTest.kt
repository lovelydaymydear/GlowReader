package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.engine.ParagraphRepeatEngine
import com.example.engine.SegmentRange
import com.example.engine.TtsAudiobookManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class RepeatAndPlaybackTransitionTest {

    @After
    fun tearDown() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        TtsAudiobookManager.getInstance(ctx).stopPlaybackAndClearTrack()
    }

    @Test
    fun expandRestrictedRanges_whileMidExcerpt_unlocksFullChapterWithoutResettingToZero() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val manager = TtsAudiobookManager.getInstance(ctx)
        manager.stopPlaybackAndClearTrack()

        val chapterText = "Primeiro paragrafo de abertura.\n\n" +
            "Segundo paragrafo repetido pelo usuario.\n\n" +
            "Terceiro paragrafo seguinte que precisa tocar.\n\n" +
            "Quarto paragrafo final do capitulo."
        val spans = ParagraphRepeatEngine.splitChapterParagraphSpans(chapterText)
        assertEquals(4, spans.size)
        val restricted = listOf(spans[1].startChar until spans[1].endChar)

        var completedCount = 0
        manager.togglePlayPause(
            chapterId = "ch_exp_1",
            chapterText = chapterText,
            offlineAudioPath = null,
            wordTimingsJson = null,
            startCharOffset = spans[1].startChar,
            restrictedCharRanges = restricted,
            forceStart = true,
            onChapterCompleted = { completedCount++ }
        )
        assertEquals(1, manager.state.value.totalSegments)

        val expanded = manager.expandRestrictedRangesToFullChapter(expectedChapterId = "ch_exp_1")
        assertTrue(expanded)
        assertEquals(0, completedCount)
        assertEquals(4, manager.state.value.totalSegments)
        assertEquals(1, manager.state.value.currentSegmentIndex)
        val activeRange = manager.state.value.activeSegmentRange
        assertNotNull(activeRange)
        assertEquals(spans[1].startChar, activeRange!!.first)
        assertTrue(manager.state.value.currentProgressFraction < 1f)
    }

    @Test
    fun expandRestrictedRanges_afterFinitePassesComplete_positionsAtNextParagraphInSameChapter() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val manager = TtsAudiobookManager.getInstance(ctx)
        manager.stopPlaybackAndClearTrack()

        val chapterText = "Um.\n\nDois.\n\nTres.\n\nQuatro."
        val spans = ParagraphRepeatEngine.splitChapterParagraphSpans(chapterText)
        assertEquals(4, spans.size)
        val repeatedRange = spans[1].startChar until spans[1].endChar

        var chapterCompleted = false
        manager.togglePlayPause(
            chapterId = "ch_fin_1",
            chapterText = chapterText,
            offlineAudioPath = null,
            wordTimingsJson = null,
            startCharOffset = spans[1].startChar,
            restrictedCharRanges = listOf(repeatedRange),
            forceStart = true,
            onChapterCompleted = { chapterCompleted = true }
        )

        val expanded = manager.expandRestrictedRangesToFullChapter(
            expectedChapterId = "ch_fin_1",
            completedEndOffset = repeatedRange.last + 1
        )
        assertTrue(expanded)
        assertFalse(chapterCompleted)
        assertEquals(4, manager.state.value.totalSegments)
        assertEquals(2, manager.state.value.currentSegmentIndex)
        val activeRange = manager.state.value.activeSegmentRange
        assertNotNull(activeRange)
        assertEquals(spans[2].startChar, activeRange!!.first)
    }

    @Test
    fun expandRestrictedRanges_whenFinalParagraphCompleted_marksChapterEndWithoutAdvanceTrigger() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val manager = TtsAudiobookManager.getInstance(ctx)
        manager.stopPlaybackAndClearTrack()

        val chapterText = "Abertura.\n\nMeio.\n\nConclusao."
        val spans = ParagraphRepeatEngine.splitChapterParagraphSpans(chapterText)
        val lastRange = spans.last().startChar until spans.last().endChar

        var chapterCompleted = false
        manager.togglePlayPause(
            chapterId = "ch_end_1",
            chapterText = chapterText,
            offlineAudioPath = null,
            wordTimingsJson = null,
            startCharOffset = spans.last().startChar,
            restrictedCharRanges = listOf(lastRange),
            forceStart = true,
            onChapterCompleted = { chapterCompleted = true }
        )

        val expanded = manager.expandRestrictedRangesToFullChapter(
            expectedChapterId = "ch_end_1",
            completedEndOffset = lastRange.last + 1
        )
        assertTrue(expanded)
        assertFalse(chapterCompleted)
        assertEquals(3, manager.state.value.totalSegments)
        assertEquals(1f, manager.state.value.currentProgressFraction, 0.001f)
        assertNull(manager.state.value.activeSegmentRange)
    }

    @Test
    fun expandRestrictedRanges_inBilingualMode_expandsFullAlignedSegments() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val manager = TtsAudiobookManager.getInstance(ctx)
        manager.stopPlaybackAndClearTrack()

        val originalText = "First sentence.\n\nSecond repeated sentence.\n\nThird continuation sentence."
        val translatedText = "Primeira frase.\n\nSegunda frase repetida.\n\nTerceira frase seguinte."
        val spans = ParagraphRepeatEngine.splitChapterParagraphSpans(originalText)
        assertEquals(3, spans.size)
        val restricted = listOf(spans[1].startChar until spans[1].endChar)

        var chapterCompleted = false
        manager.togglePlayBilingual(
            chapterId = "ch_bil_1",
            originalText = originalText,
            translatedText = translatedText,
            startCharOffset = spans[1].startChar,
            restrictedCharRanges = restricted,
            forceStart = true,
            onChapterCompleted = { chapterCompleted = true }
        )
        assertTrue(manager.isBilingualPlaybackActive)
        assertEquals(1, manager.state.value.totalSegments)

        val expanded = manager.expandRestrictedRangesToFullChapter(expectedChapterId = "ch_bil_1")
        assertTrue(expanded)
        assertFalse(chapterCompleted)
        assertTrue(manager.isBilingualPlaybackActive)
        assertEquals(3, manager.state.value.totalSegments)
        assertEquals(1, manager.state.value.currentSegmentIndex)
        assertEquals(spans[1].startChar, manager.state.value.activeSegmentRange?.first)
    }

    @Test
    fun nonContiguousRestrictedRanges_assignsMonotonicSegmentIndicesAndSkipsForward() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val manager = TtsAudiobookManager.getInstance(ctx)
        manager.stopPlaybackAndClearTrack()

        val chapterText = "Um.\n\nDois.\n\nTres."
        val spans = ParagraphRepeatEngine.splitChapterParagraphSpans(chapterText)
        val nonContiguous = listOf(
            spans[0].startChar until spans[0].endChar,
            spans[2].startChar until spans[2].endChar
        )

        manager.togglePlayPause(
            chapterId = "ch_multi_1",
            chapterText = chapterText,
            offlineAudioPath = null,
            wordTimingsJson = null,
            startCharOffset = spans[0].startChar,
            restrictedCharRanges = nonContiguous,
            forceStart = true
        )
        assertEquals(2, manager.state.value.totalSegments)
        manager.skipSegment(1)
        assertEquals(1, manager.state.value.currentSegmentIndex)
        assertEquals(spans[2].startChar, manager.state.value.activeSegmentRange?.first)
    }

    @Test
    fun alignTranslatedSegmentsToOriginal_preservesAllTranslationsWithoutDriftOrTailLoss() {
        val orig3 = listOf(
            SegmentRange(0, 0, 10, "One."),
            SegmentRange(1, 12, 22, "Two."),
            SegmentRange(2, 24, 34, "Three.")
        )
        val trans5 = listOf(
            SegmentRange(0, 0, 8, "Um."),
            SegmentRange(1, 9, 17, "Um b."),
            SegmentRange(2, 18, 25, "Dois."),
            SegmentRange(3, 26, 33, "Tres."),
            SegmentRange(4, 34, 42, "Fim.")
        )
        val alignedMore = TtsAudiobookManager.alignTranslatedSegmentsToOriginal(orig3, trans5)
        assertEquals(3, alignedMore.size)
        val combined = alignedMore.joinToString(" ") { it.text }
        assertTrue("Final translation tail must not be dropped", combined.contains("Fim."))
        assertTrue(combined.contains("Um."))
        assertEquals(listOf(0, 1, 2), alignedMore.map { it.index })

        val alignedFewer = TtsAudiobookManager.alignTranslatedSegmentsToOriginal(trans5, orig3)
        assertEquals(5, alignedFewer.size)
        assertTrue(alignedFewer.first().text.contains("One."))
        assertTrue(alignedFewer.last().text.contains("Three."))
        assertEquals((0..4).toList(), alignedFewer.map { it.index })
    }

    @Test
    fun switchParagraphRepeat_fromFirstToSecondParagraph_replacesRangeImmediately() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val manager = TtsAudiobookManager.getInstance(ctx)
        manager.stopPlaybackAndClearTrack()

        val chapterText = "Primeiro paragrafo.\n\n" +
            "Segundo paragrafo diferente.\n\n" +
            "Terceiro paragrafo final."
        val spans = ParagraphRepeatEngine.splitChapterParagraphSpans(chapterText)
        assertEquals(3, spans.size)
        val rangeA = listOf(spans[0].startChar until spans[0].endChar)
        val rangeB = listOf(spans[2].startChar until spans[2].endChar)

        manager.togglePlayPause(
            chapterId = "ch_sw_1",
            chapterText = chapterText,
            offlineAudioPath = null,
            wordTimingsJson = null,
            startCharOffset = spans[0].startChar,
            restrictedCharRanges = rangeA,
            forceStart = true
        )
        assertTrue(manager.hasRestrictedCharRanges())
        assertEquals(1, manager.state.value.totalSegments)
        assertEquals(spans[0].startChar, manager.state.value.activeSegmentRange?.first)

        // Switch active repeat to paragraph C (index 2)
        manager.togglePlayPause(
            chapterId = "ch_sw_1",
            chapterText = chapterText,
            offlineAudioPath = null,
            wordTimingsJson = null,
            startCharOffset = spans[2].startChar,
            restrictedCharRanges = rangeB,
            forceStart = true
        )
        assertTrue(manager.hasRestrictedCharRanges())
        assertEquals(1, manager.state.value.totalSegments)
        assertEquals(0, manager.state.value.currentSegmentIndex)
        assertEquals(spans[2].startChar, manager.state.value.activeSegmentRange?.first)

        // Clearing repeat unlocks full chapter and allows skipSegment to advance normally
        val expanded = manager.expandRestrictedRangesToFullChapter(expectedChapterId = "ch_sw_1")
        assertTrue(expanded)
        assertFalse(manager.hasRestrictedCharRanges())
        assertEquals(3, manager.state.value.totalSegments)
        assertEquals(2, manager.state.value.currentSegmentIndex)
        manager.skipSegment(-1)
        assertEquals(1, manager.state.value.currentSegmentIndex)
        assertEquals(spans[1].startChar, manager.state.value.activeSegmentRange?.first)
    }

    @Test
    fun applyRestrictedRangesWhilePaused_replacesFirstParagraphWithNewRule_andExpandAllowsSkipForward() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val manager = TtsAudiobookManager.getInstance(ctx)
        manager.stopPlaybackAndClearTrack()

        val chapterText = "Um.\n\nDois.\n\nTres.\n\nQuatro."
        val spans = ParagraphRepeatEngine.splitChapterParagraphSpans(chapterText)
        assertEquals(4, spans.size)
        val rangeA = listOf(spans[0].startChar until spans[0].endChar)
        val rangeB = listOf(spans[1].startChar until spans[1].endChar)

        manager.togglePlayPause(
            chapterId = "ch_pause_sw",
            chapterText = chapterText,
            offlineAudioPath = null,
            wordTimingsJson = null,
            startCharOffset = spans[0].startChar,
            restrictedCharRanges = rangeA,
            forceStart = true
        )
        manager.pausePlayback()
        assertFalse(manager.state.value.isPlaying)
        assertEquals(spans[0].startChar, manager.state.value.activeSegmentRange?.first)

        val updated = manager.applyRestrictedRangesWhilePaused(
            chapterId = "ch_pause_sw",
            chapterText = chapterText,
            restrictedCharRanges = rangeB
        )
        assertTrue(updated)
        assertTrue(manager.hasRestrictedCharRanges())
        assertEquals(1, manager.state.value.totalSegments)
        assertEquals(spans[1].startChar, manager.state.value.activeSegmentRange?.first)

        val expanded = manager.expandRestrictedRangesToFullChapter(expectedChapterId = "ch_pause_sw")
        assertTrue(expanded)
        assertFalse(manager.hasRestrictedCharRanges())
        assertEquals(4, manager.state.value.totalSegments)
        assertEquals(1, manager.state.value.currentSegmentIndex)

        manager.skipSegment(1)
        assertEquals(2, manager.state.value.currentSegmentIndex)
        assertEquals(spans[2].startChar, manager.state.value.activeSegmentRange?.first)
    }

    @Test
    fun togglePlayPause_withChangedRestrictedRangeAndZeroOffset_replacesPreviousSlice() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val manager = TtsAudiobookManager.getInstance(ctx)
        manager.stopPlaybackAndClearTrack()

        val chapterText = "Primeiro.\n\nSegundo.\n\nTerceiro."
        val spans = ParagraphRepeatEngine.splitChapterParagraphSpans(chapterText)
        assertEquals(3, spans.size)
        val rangeA = listOf(spans[0].startChar until spans[0].endChar)
        val rangeB = listOf(spans[1].startChar until spans[1].endChar)

        manager.togglePlayPause(
            chapterId = "ch_zero_sw",
            chapterText = chapterText,
            offlineAudioPath = null,
            wordTimingsJson = null,
            startCharOffset = spans[0].startChar,
            restrictedCharRanges = rangeA,
            forceStart = true
        )
        assertEquals(spans[0].startChar, manager.state.value.activeSegmentRange?.first)

        manager.togglePlayPause(
            chapterId = "ch_zero_sw",
            chapterText = chapterText,
            offlineAudioPath = null,
            wordTimingsJson = null,
            startCharOffset = 0,
            restrictedCharRanges = rangeB,
            forceStart = false
        )
        assertEquals(1, manager.state.value.totalSegments)
        assertEquals(spans[1].startChar, manager.state.value.activeSegmentRange?.first)
    }
}

