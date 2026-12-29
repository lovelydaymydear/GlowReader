package com.example

import com.example.engine.MicrosoftTtsClient
import com.example.engine.MsNeuralVoice
import com.example.engine.TtsAudiobookManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MicrosoftVoicesAndResumeTest {

    @Test
    fun mergeWithKnownMultilingualVoices_includesOnlyTrueLiveMultilingualVoicesAndDropsRedirectedFromCache() {
        val staleCache = listOf(
            MsNeuralVoice("pt-BR-FranciscaNeural", "Francisca", "pt-BR", "Português (Brasil)", "Feminina"),
            MsNeuralVoice("en-US-AndrewMultilingualNeural", "Andrew Remote", "en-US", "Inglês (EUA)", "Masculina"),
            MsNeuralVoice("pt-BR-ThalitaMultilingualNeural", "Thalita", "pt-BR", "Português (Brasil)", "Feminina"),
            MsNeuralVoice("fr-FR-RemyMultilingualNeural", "Remy", "fr-FR", "Francês (França)", "Masculina"),
            MsNeuralVoice("fr-FR-VivienneMultilingualNeural", "Vivienne", "fr-FR", "Francês (França)", "Feminina"),
            MsNeuralVoice("it-IT-GiuseppeMultilingualNeural", "Giuseppe", "it-IT", "Italiano (Itália)", "Masculina"),
            MsNeuralVoice("de-DE-FlorianMultilingualNeural", "Florian", "de-DE", "Alemão (Alemanha)", "Masculina"),
            MsNeuralVoice("de-DE-SeraphinaMultilingualNeural", "Seraphina", "de-DE", "Alemão (Alemanha)", "Feminina")
        )

        val merged = MicrosoftTtsClient.mergeWithKnownMultilingualVoices(staleCache, dropRedirected = true)
        val names = merged.map { it.shortName }.toSet()

        val expectedPresent = listOf(
            "pt-BR-FranciscaNeural",
            "en-US-AvaMultilingualNeural",
            "en-US-AndrewMultilingualNeural",
            "en-US-EmmaMultilingualNeural",
            "en-US-BrianMultilingualNeural",
            "en-AU-WilliamMultilingualNeural",
            "ko-KR-HyunsuMultilingualNeural"
        )
        for (shortName in expectedPresent) {
            assertTrue("Expected live voice $shortName to be present", shortName in names)
        }

        val expectedRemoved = listOf(
            "pt-BR-ThalitaMultilingualNeural",
            "fr-FR-RemyMultilingualNeural",
            "fr-FR-VivienneMultilingualNeural",
            "it-IT-GiuseppeMultilingualNeural",
            "de-DE-FlorianMultilingualNeural",
            "de-DE-SeraphinaMultilingualNeural"
        )
        for (shortName in expectedRemoved) {
            assertFalse("Expected redirected voice $shortName to be removed from cache", shortName in names)
        }
    }

    @Test
    fun mergeWithKnownMultilingualVoices_preservesAndDeduplicatesVoicesReturnedByLiveServer() {
        val remote = listOf(
            MsNeuralVoice(
                "fr-fr-remymultilingualneural",
                "Remy (Server)",
                "fr-FR",
                "Francês (França)",
                "Masculina"
            ),
            MsNeuralVoice(
                "fr-FR-RemyMultilingualNeural",
                "Remy Duplicate",
                "fr-FR",
                "Francês (França)",
                "Masculina"
            )
        )

        val merged = MicrosoftTtsClient.mergeWithKnownMultilingualVoices(remote, dropRedirected = false)
        val remyEntries = merged.filter { it.shortName.equals("fr-FR-RemyMultilingualNeural", ignoreCase = true) }

        assertEquals(1, remyEntries.size)
        assertEquals("Remy (Server)", remyEntries.first().displayName)
    }

    @Test
    fun formatLanguageLabelPt_formatsAustraliaLabel() {
        assertEquals("Inglês (Austrália)", MicrosoftTtsClient.formatLanguageLabelPt("en-AU"))
    }

    @Test
    fun shouldResumeAtCurrentSegment_handlesMissingActiveRangeWhenProgressed() {
        assertTrue(
            TtsAudiobookManager.shouldResumeAtCurrentSegment(
                segmentCount = 10,
                currentSegmentIndex = 4,
                hasActiveSegmentRange = false
            )
        )
        assertTrue(
            TtsAudiobookManager.shouldResumeAtCurrentSegment(
                segmentCount = 10,
                currentSegmentIndex = 0,
                hasActiveSegmentRange = true
            )
        )
        assertFalse(
            TtsAudiobookManager.shouldResumeAtCurrentSegment(
                segmentCount = 10,
                currentSegmentIndex = 0,
                hasActiveSegmentRange = false
            )
        )
        assertFalse(
            TtsAudiobookManager.shouldResumeAtCurrentSegment(
                segmentCount = 0,
                currentSegmentIndex = 0,
                hasActiveSegmentRange = true
            )
        )
        assertFalse(
            TtsAudiobookManager.shouldResumeAtCurrentSegment(
                segmentCount = 5,
                currentSegmentIndex = 5,
                hasActiveSegmentRange = true
            )
        )
    }

    @Test
    fun resolveResumeCharOffset_prioritizesMatchingPendingResumeThenActiveThenSegment() {
        assertEquals(
            1250,
            TtsAudiobookManager.resolveResumeCharOffset(
                activeChapterId = "ch_2",
                pendingResumeChapterId = "ch_2",
                pendingResumeCharOffset = 1250,
                activeRangeStart = 300,
                fallbackSegmentStart = 100
            )
        )
        assertEquals(
            300,
            TtsAudiobookManager.resolveResumeCharOffset(
                activeChapterId = "ch_2",
                pendingResumeChapterId = "ch_1",
                pendingResumeCharOffset = 1250,
                activeRangeStart = 300,
                fallbackSegmentStart = 100
            )
        )
        assertEquals(
            100,
            TtsAudiobookManager.resolveResumeCharOffset(
                activeChapterId = "ch_2",
                pendingResumeChapterId = null,
                pendingResumeCharOffset = null,
                activeRangeStart = null,
                fallbackSegmentStart = 100
            )
        )
        assertEquals(
            0,
            TtsAudiobookManager.resolveResumeCharOffset(
                activeChapterId = "ch_2",
                pendingResumeChapterId = null,
                pendingResumeCharOffset = null,
                activeRangeStart = null,
                fallbackSegmentStart = null
            )
        )
    }
}
