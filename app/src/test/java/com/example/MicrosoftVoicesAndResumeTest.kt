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
    fun mergeWithKnownMultilingualVoices_restoresMissingRemyGiuseppeAndOthers() {
        val remoteSubset = listOf(
            MsNeuralVoice("pt-BR-FranciscaNeural", "Francisca", "pt-BR", "Português (Brasil)", "Feminina"),
            MsNeuralVoice("en-US-AndrewMultilingualNeural", "Andrew Remote", "en-US", "Inglês (EUA)", "Masculina")
        )

        val merged = MicrosoftTtsClient.mergeWithKnownMultilingualVoices(remoteSubset)
        val names = merged.map { it.shortName }.toSet()

        val expected = listOf(
            "pt-BR-FranciscaNeural",
            "pt-BR-ThalitaMultilingualNeural",
            "en-US-AvaMultilingualNeural",
            "en-US-AndrewMultilingualNeural",
            "en-US-EmmaMultilingualNeural",
            "en-US-BrianMultilingualNeural",
            "en-AU-WilliamMultilingualNeural",
            "fr-FR-RemyMultilingualNeural",
            "fr-FR-VivienneMultilingualNeural",
            "it-IT-GiuseppeMultilingualNeural",
            "de-DE-FlorianMultilingualNeural",
            "de-DE-SeraphinaMultilingualNeural",
            "ko-KR-HyunsuMultilingualNeural"
        )
        for (shortName in expected) {
            assertTrue("Expected voice $shortName to be present", shortName in names)
        }
    }

    @Test
    fun mergeWithKnownMultilingualVoices_deduplicatesCaseInsensitivelyKeepingRemote() {
        val remote = listOf(
            MsNeuralVoice(
                "fr-fr-remymultilingualneural",
                "Remy (Server)",
                "fr-FR",
                "Francês (França)",
                "Masculina"
            )
        )

        val merged = MicrosoftTtsClient.mergeWithKnownMultilingualVoices(remote)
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
