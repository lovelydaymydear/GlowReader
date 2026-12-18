package com.example

import android.media.session.PlaybackState
import com.example.engine.RecentAudioSegmentCache
import com.example.engine.TtsAudiobookManager
import com.example.engine.TtsNotificationBridge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class TtsPlaybackSyncAndPrefetchTest {

    @Test
    fun notificationState_freezesClockWhileBufferingAndAdvancesOnlyWhenSpeaking() {
        val (bufState, bufSpeed) = TtsNotificationBridge.computeMediaPlaybackState(
            isPlaying = true,
            isBuffering = true,
            keepForeground = false,
            speed = 1.5f
        )
        assertEquals(PlaybackState.STATE_BUFFERING, bufState)
        assertEquals(0f, bufSpeed, 0.0001f)

        val (transState, transSpeed) = TtsNotificationBridge.computeMediaPlaybackState(
            isPlaying = false,
            isBuffering = false,
            keepForeground = true,
            speed = 1.25f
        )
        assertEquals(PlaybackState.STATE_BUFFERING, transState)
        assertEquals(0f, transSpeed, 0.0001f)

        val (playState, playSpeed) = TtsNotificationBridge.computeMediaPlaybackState(
            isPlaying = true,
            isBuffering = false,
            keepForeground = false,
            speed = 1.5f
        )
        assertEquals(PlaybackState.STATE_PLAYING, playState)
        assertEquals(1.5f, playSpeed, 0.0001f)

        val (pauseState, pauseSpeed) = TtsNotificationBridge.computeMediaPlaybackState(
            isPlaying = false,
            isBuffering = false,
            keepForeground = false,
            speed = 1.5f
        )
        assertEquals(PlaybackState.STATE_PAUSED, pauseState)
        assertEquals(0f, pauseSpeed, 0.0001f)
    }

    @Test
    fun notificationDispatch_detectsBufferingSpeedAndTotalDurationChanges() {
        // Seed baseline sync state fields via reflection-free check against defaults/nulls
        val initialChanged = TtsNotificationBridge.shouldDispatchSync(
            playing = true,
            buffering = true,
            keepForeground = false,
            enabled = true,
            book = "Book",
            chapter = "Cap. 1",
            extra = "00:00 / 10:00",
            totalMs = 600_000L,
            speed = 1.0f
        )
        assertTrue(initialChanged)

        // Speed and totalMs deltas exceed thresholds relative to default -1 values
        assertTrue(
            TtsNotificationBridge.shouldDispatchSync(
                playing = false,
                buffering = false,
                keepForeground = false,
                enabled = true,
                book = "Book",
                chapter = "Cap. 1",
                extra = "",
                totalMs = 120_000L,
                speed = 1.5f
            )
        )
    }

    @Test
    fun bookClock_matchesContinuousBookWideElapsedAndTotal() {
        val snap = TtsAudiobookManager.BookClockSnapshot(
            bookId = "book_1",
            chapterIds = listOf("ch_0", "ch_1", "ch_2"),
            chapterWords = listOf(258, 517, 258), // ~100s, ~200s, ~100s at 1.0x
            indexById = mapOf("ch_0" to 0, "ch_1" to 1, "ch_2" to 2)
        )

        val (elAt1x, totAt1x) = TtsAudiobookManager.computeBookClockSec(
            snapshot = snap,
            activeChapterId = "ch_1",
            chElapsedSec = 40,
            chTotalSec = 200,
            speechRate = 1.0f
        )
        assertEquals(140, elAt1x)
        assertEquals(400, totAt1x)

        val (elAt2x, totAt2x) = TtsAudiobookManager.computeBookClockSec(
            snapshot = snap,
            activeChapterId = "ch_1",
            chElapsedSec = 20,
            chTotalSec = 100,
            speechRate = 2.0f
        )
        assertEquals(70, elAt2x)
        assertEquals(200, totAt2x)

        // Single chapter or missing snapshot falls back cleanly to chapter clock
        val singleSnap = TtsAudiobookManager.BookClockSnapshot(
            bookId = "book_single",
            chapterIds = listOf("only"),
            chapterWords = listOf(258),
            indexById = mapOf("only" to 0)
        )
        val (sEl, sTot) = TtsAudiobookManager.computeBookClockSec(
            snapshot = singleSnap,
            activeChapterId = "only",
            chElapsedSec = 15,
            chTotalSec = 95,
            speechRate = 1.0f
        )
        assertEquals(15, sEl)
        assertEquals(95, sTot)
    }

    @Test
    fun recentAudioCache_clearDropsPreviousVoiceSegmentsImmediately() {
        val dir: File = Files.createTempDirectory("tts_recent_clear_test").toFile()
        try {
            val cache = RecentAudioSegmentCache(dir, maxBytes = 1024L * 1024L)
            val pcm = ByteArray(1024) { (it % 127).toByte() }
            assertTrue(cache.put("voiceA|ch1|0|1|1", pcm, 20L))
            assertNotNull(cache.get("voiceA|ch1|0|1|1"))
            assertEquals(1, cache.entryCount())

            cache.clear()

            assertNull(cache.get("voiceA|ch1|0|1|1"))
            assertFalse(cache.contains("voiceA|ch1|0|1|1"))
            assertEquals(0, cache.entryCount())
            assertEquals(0L, cache.totalBytes())
        } finally {
            dir.deleteRecursively()
        }
    }
}
