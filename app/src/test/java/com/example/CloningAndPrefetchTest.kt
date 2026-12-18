package com.example

import com.example.engine.OrderedChapterPrefetchCoordinator
import com.example.engine.PrefetchEngineKind
import com.example.engine.PrefetchEngineProfile
import com.example.engine.PrefetchEngineProfiles
import com.example.engine.SynthesizedSegment
import com.example.engine.NeuralAudioDsp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.util.Collections
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class CloningAndPrefetchTest {

    private fun sine(freqHz: Float, rate: Int, seconds: Float, amp: Float = 0.25f): FloatArray {
        val n = (rate * seconds).toInt()
        return FloatArray(n) { i -> (amp * sin(2.0 * PI * freqHz * i / rate)).toFloat() }
    }

    private fun rms(samples: FloatArray, start: Int = 0, end: Int = samples.size): Float {
        if (end <= start) return 0f
        var sum = 0.0
        for (i in start until end) sum += samples[i] * samples[i]
        return sqrt(sum / (end - start)).toFloat()
    }

    @Test
    fun resampleSincMono_attenuatesAliasingBetterThanCubicWhenDownsampling48kTo24k() {
        // 18 kHz lies above the 24 kHz Nyquist (12 kHz) and aliases to 6 kHz without anti-aliasing.
        val highTone = sine(18_000f, 48_000, 0.25f, amp = 0.5f)
        val sincOut = NeuralAudioDsp.resampleSincMono(highTone, 48_000, 24_000)
        val cubicOut = NeuralAudioDsp.resampleCubicMono(highTone, 48_000, 24_000)
        val sincRms = rms(sincOut, 200, sincOut.size - 200)
        val cubicRms = rms(cubicOut, 200, cubicOut.size - 200)
        assertTrue(
            "Expected sinc anti-aliasing ($sincRms) to strongly beat cubic ($cubicRms)",
            sincRms < cubicRms * 0.25f && sincRms < 0.03f
        )

        // 220 Hz female fundamental must remain intact.
        val voiceTone = sine(220f, 48_000, 0.25f, amp = 0.5f)
        val voiceOut = NeuralAudioDsp.resampleSincMono(voiceTone, 48_000, 24_000)
        val voiceRms = rms(voiceOut, 200, voiceOut.size - 200)
        assertTrue("Expected 220 Hz tone preserved (rms=$voiceRms)", voiceRms in 0.30f..0.40f)
    }

    @Test
    fun prefetchCoordinator_tracksBufferedAheadSeparatelyFromCursorAndRespectsSkippedRange() {
        val dir = Files.createTempDirectory("prefetch_ahead_test").toFile()
        runBlocking {
            val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            try {
                val coord = OrderedChapterPrefetchCoordinator<Int>(workerScope, dir, Dispatchers.Default)
                val gate = CompletableDeferred<Unit>()
                val started = CompletableDeferred<Unit>()
                val events = Collections.synchronizedList(mutableListOf<Triple<Int, Int, Int>>())
                val profile = PrefetchEngineProfile(1, 10, 1024L * 1024L, 1024L * 1024L, 6)

                coord.startOrAdvance(
                    chapterId = "c1",
                    nextIndex = 0,
                    totalSegments = 5,
                    profile = profile,
                    sessionTag = "s1",
                    stopAtHorizon = false,
                    onProgress = { done, total, ahead -> events.add(Triple(done, total, ahead)) },
                    keyForIndex = { "s1_c1_$it" },
                    shouldContinue = { true },
                    synthesize = { idx ->
                        if (idx == 0) {
                            started.complete(Unit)
                            gate.await()
                        }
                        if (idx == 2) null else SynthesizedSegment(ByteArray(32) { idx.toByte() }, idx)
                    }
                )
                withTimeout(2000L) { started.await() }
                // Before anything completes, bufferedAhead MUST be 0 even if playback cursor advances.
                assertEquals(0, events.last().third)
                val countBeforeCursorMove = events.size
                coord.startOrAdvance(
                    chapterId = "c1",
                    nextIndex = 1,
                    totalSegments = 5,
                    profile = profile,
                    sessionTag = "s1",
                    stopAtHorizon = false,
                    onProgress = { done, total, ahead -> events.add(Triple(done, total, ahead)) },
                    keyForIndex = { "s1_c1_$it" },
                    shouldContinue = { true },
                    synthesize = { idx ->
                        if (idx == 2) null else SynthesizedSegment(ByteArray(32) { idx.toByte() }, idx)
                    }
                )
                // Cursor advance with 0 buffered ahead should not spam a misleading progress bump.
                assertTrue(events.subList(0, countBeforeCursorMove).all { it.third == 0 })

                // Wait for remaining segments (1, 2=null skipped, 3, 4) to finish.
                val deadline = System.currentTimeMillis() + 3000L
                while (System.currentTimeMillis() < deadline &&
                    !coord.isRangeBufferedOrSkipped("c1", 1, 5) { "s1_c1_$it" }
                ) {
                    delay(20L)
                }
                assertTrue(coord.isRangeBufferedOrSkipped("c1", 1, 5) { "s1_c1_$it" })
                assertFalse(coord.hasBuffered("s1_c1_2")) // skipped segment is not counted as buffered audio
                assertTrue("Expected positive bufferedAhead after synthesis", events.any { it.third >= 2 })
                assertEquals(3, events.last().third) // segments 1, 3, 4 buffered (2 skipped)

                gate.complete(Unit)
                coord.clearAll()
            } finally {
                workerScope.coroutineContext[Job]?.cancel()
                dir.deleteRecursively()
            }
        }
    }

    @Test
    fun prefetchCoordinator_takeOrAwaitBoundedWaitsForFinishingSegment() {
        val dir = Files.createTempDirectory("prefetch_bounded_await").toFile()
        runBlocking {
            val workerScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            try {
                val coord = OrderedChapterPrefetchCoordinator<Int>(workerScope, dir, Dispatchers.Default)
                val seg0Started = CompletableDeferred<Unit>()
                val seg0Gate = CompletableDeferred<Unit>()
                val seg1Started = CompletableDeferred<Unit>()
                val seg1Gate = CompletableDeferred<Unit>()
                val calls = AtomicInteger(0)
                val profile = PrefetchEngineProfile(2, 4, 1024L * 1024L, 1024L * 1024L, 4)

                coord.startOrAdvance(
                    chapterId = "c2",
                    nextIndex = 0,
                    totalSegments = 2,
                    profile = profile,
                    sessionTag = "s2",
                    stopAtHorizon = true,
                    keyForIndex = { "s2_c2_$it" },
                    shouldContinue = { true },
                    synthesize = { idx ->
                        calls.incrementAndGet()
                        if (idx == 0) {
                            seg0Started.complete(Unit)
                            seg0Gate.await()
                        } else {
                            seg1Started.complete(Unit)
                            seg1Gate.await()
                        }
                        SynthesizedSegment(ByteArray(16) { idx.toByte() }, idx)
                    }
                )
                withTimeout(2000L) { seg0Started.await(); seg1Started.await() }

                // Release seg0 quickly while takeOrAwait is waiting up to 800ms -> should reuse result.
                seg0Gate.complete(Unit)
                val reused = coord.takeOrAwait("s2_c2_0", cancelIfInFlight = true, maxAwaitIfInFlightMs = 800L)
                assertNotNull(reused)
                assertEquals(0, reused?.metadata)

                // Do NOT release seg1 -> bounded 80ms wait times out and cancels.
                val timedOut = coord.takeOrAwait("s2_c2_1", cancelIfInFlight = true, maxAwaitIfInFlightMs = 80L)
                assertNull(timedOut)

                seg1Gate.complete(Unit)
                coord.clearAll()
            } finally {
                workerScope.coroutineContext[Job]?.cancel()
                dir.deleteRecursively()
            }
        }
    }

    @Test
    fun prefetchProfiles_exposeUpdatedExternalAndIdleDefaults() {
        assertEquals(2, PrefetchEngineProfiles.maxAllowedConcurrency(PrefetchEngineKind.ANDROID_EXTERNAL_FILE))
        assertEquals(12, PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ONLINE_MICROSOFT).idlePreloadSegments)
        assertEquals(6, PrefetchEngineProfiles.forEngine(PrefetchEngineKind.NEURAL_OFFLINE).idlePreloadSegments)
        assertEquals(6, PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ANDROID_EXTERNAL_FILE).idlePreloadSegments)
        assertEquals(2, PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ANDROID_EXTERNAL_FILE).workerConcurrency)
        assertEquals(1, PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ANDROID_EXTERNAL_FILE, userThreadOverride = 1).workerConcurrency)
    }
}
