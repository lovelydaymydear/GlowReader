package com.example

import com.example.data.local.TtsExpressiveness
import com.example.data.local.TtsVoiceQuality
import com.example.engine.DownloadRangeState
import com.example.engine.DownloadResumeMode
import com.example.engine.PocketTtsTuning
import com.example.engine.ResumableBatchChapterTask
import com.example.engine.ResumableDownloadCheckpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.io.RandomAccessFile
import java.nio.file.Files

class PocketAndResumeDownloadTest {

    // --- PocketTtsTuning ---

    @Test
    fun pocketTuning_numStepsAndClauseLimits() {
        assertEquals(4, PocketTtsTuning.resolveNumSteps(TtsVoiceQuality.FAST))
        assertEquals(6, PocketTtsTuning.resolveNumSteps(TtsVoiceQuality.BALANCED))
        assertEquals(10, PocketTtsTuning.resolveNumSteps(TtsVoiceQuality.HIGH))

        assertEquals(150, PocketTtsTuning.resolveClauseMaxChars(TtsVoiceQuality.FAST))
        assertEquals(130, PocketTtsTuning.resolveClauseMaxChars(TtsVoiceQuality.BALANCED))
        assertEquals(115, PocketTtsTuning.resolveClauseMaxChars(TtsVoiceQuality.HIGH))
    }

    @Test
    fun pocketTuning_extraConfigMonotonicAndIncludesStabilityKeys() {
        val configs = listOf(
            TtsExpressiveness.MODERATE,
            TtsExpressiveness.DEFAULT,
            TtsExpressiveness.EXPRESSIVE,
            TtsExpressiveness.MAXIMUM
        ).map { PocketTtsTuning.resolveExtraConfig(it) }

        val temps = configs.map { it.getValue("temperature").toFloat() }
        val clamps = configs.map { it.getValue("noise_clamp").toFloat() }

        for (i in 1 until temps.size) {
            assertTrue("temperature should increase strictly", temps[i] > temps[i - 1])
            assertTrue("noise_clamp should increase strictly", clamps[i] > clamps[i - 1])
        }
        assertEquals(0.25f, temps.first(), 0.001f)
        assertEquals(0.60f, temps.last(), 0.001f)
        assertEquals(1.80f, clamps.first(), 0.001f)
        assertEquals(3.00f, clamps.last(), 0.001f)

        val def = configs[1]
        assertEquals("-4.50", def["eos_threshold"])
        assertEquals("7", def["frames_after_eos"])
        assertEquals("42", def["seed"])
        assertEquals("12.0", def["max_reference_audio_len"])

        val clamped = PocketTtsTuning.resolveExtraConfig(
            expressiveness = TtsExpressiveness.DEFAULT,
            maxReferenceAudioSec = 99f,
            seed = null
        )
        assertEquals("15.0", clamped["max_reference_audio_len"])
        assertFalse(clamped.containsKey("seed"))
    }

    @Test
    fun pocketTuning_effectiveSpeedClampsAndHandlesNonFinite() {
        assertEquals(0.75f, PocketTtsTuning.resolveEffectiveSpeed(0.2f), 0.0001f)
        assertEquals(1.65f, PocketTtsTuning.resolveEffectiveSpeed(2.8f), 0.0001f)
        assertEquals(1.15f, PocketTtsTuning.resolveEffectiveSpeed(1.15f), 0.0001f)
        assertEquals(1.0f, PocketTtsTuning.resolveEffectiveSpeed(Float.NaN), 0.0001f)
        assertEquals(1.0f, PocketTtsTuning.resolveEffectiveSpeed(Float.POSITIVE_INFINITY), 0.0001f)
    }

    @Test
    fun pocketTuning_sanitizeNormalizesNoiseAndRejectsPunctuationOnly() {
        val raw = "  “Olá\u00ADmundo” — teste\u200B(rápido)…  *fim*  "
        assertEquals("Olámundo, teste,rápido. fim", PocketTtsTuning.sanitizeText(raw))
        assertEquals("", PocketTtsTuning.sanitizeText("   ... — () ***  "))
        assertEquals("", PocketTtsTuning.sanitizeText(""))
    }

    @Test
    fun pocketTuning_splitClausesPreservesWordsAndTerminatesCleanly() {
        val text = "Uma noite destas, vindo da cidade para o Engenho Novo, encontrei no trem da Central " +
            "um rapaz aqui do bairro que eu conheço de vista e de chapéu; cumprimentou-me, sentou-se " +
            "ao pé de mim, falou da Lua e dos ministros, e acabou recitando-me versos sem fim"

        val clauses = PocketTtsTuning.splitPocketClauses(text, maxChars = 90)
        assertTrue("Expected multiple clauses", clauses.size >= 3)

        val validEndings = setOf('.', '!', '?', ';', ':', ',')
        clauses.forEach { clause ->
            assertTrue("Clause too long (${clause.length}): $clause", clause.length <= 90 + 24)
            assertTrue("Clause must end with punctuation: $clause", clause.last() in validEndings)
        }
        assertEquals('.', clauses.last().last())

        val inputWords = PocketTtsTuning.sanitizeText(text)
            .split(Regex("[\\s,;:.!?]+"))
            .filter { it.isNotEmpty() }
        val outputWords = clauses.joinToString(" ")
            .split(Regex("[\\s,;:.!?]+"))
            .filter { it.isNotEmpty() }
        assertEquals(inputWords, outputWords)
    }

    @Test
    fun pocketTuning_splitClausesMergesTinyFragmentsAndAddsMidComma() {
        val merged = PocketTtsTuning.splitPocketClauses("Sim. Vamos agora mesmo continuar a leitura do livro.", 120)
        assertEquals(1, merged.size)
        assertTrue(merged[0].startsWith("Sim."))

        val longNoPunct = (1..25).joinToString(" ") { "palavra$it" }
        val split = PocketTtsTuning.splitPocketClauses(longNoPunct, 70)
        assertTrue(split.size >= 3)
        assertEquals(',', split.first().last())
        assertEquals('.', split.last().last())
    }

    @Test
    fun pocketTuning_resolvePauseMsShorterForMidSentence() {
        val full = PocketTtsTuning.resolvePauseMs("Terminou a frase.", 320)
        val mid = PocketTtsTuning.resolvePauseMs("No meio da frase,", 320)
        assertEquals(320, full)
        assertTrue("Mid-sentence pause ($mid) should be shorter than full ($full)", mid < full)
        assertEquals(112, mid)
        assertEquals(80, PocketTtsTuning.resolvePauseMs("Curto!", 10))
    }

    // --- ResumableDownloadCheckpoint ---

    @Test
    fun checkpoint_parallelRangesContiguousAndRoundTrip() {
        val total = 10_000_003L
        val ranges = ResumableDownloadCheckpoint.buildInitialParallelRanges(total, 4)
        assertEquals(4, ranges.size)
        assertTrue(ResumableDownloadCheckpoint.hasContiguousRanges(ranges, total))
        assertEquals(total, ranges.sumOf { it.length })

        val updatedRanges = ranges.mapIndexed { idx, r ->
            if (idx == 0) r.copy(downloaded = r.length) else r.copy(downloaded = 1000L * (idx + 1))
        }
        val cp = ResumableDownloadCheckpoint(
            canonicalUrl = "https://huggingface.co/repo/resolve/main/model.onnx?download=true&x=1",
            totalBytes = total,
            etag = "\"abc-123/456\"",
            lastModified = "Wed, 18 Dec 2026 01:00:00 GMT",
            mode = DownloadResumeMode.PARALLEL,
            ranges = updatedRanges,
            updatedAtMs = 1766000000L
        )
        val encoded = ResumableDownloadCheckpoint.encode(cp)
        val decoded = ResumableDownloadCheckpoint.decode(encoded)
        assertEquals(cp, decoded)

        val expectedDownloaded = ranges[0].length + 2000L + 3000L + 4000L
        assertEquals(expectedDownloaded, decoded!!.downloadedBytes())
        assertFalse(decoded.isComplete())
        assertEquals(expectedDownloaded.toFloat() / total.toFloat(), decoded.fraction(), 0.0001f)

        val completed = cp.copy(ranges = ranges.map { it.copy(downloaded = it.length) })
        assertTrue(completed.isComplete())
        assertEquals(1.0f, completed.fraction(), 0.0001f)
    }

    @Test
    fun checkpoint_matchesServerValidatesIdentity() {
        val ranges = ResumableDownloadCheckpoint.buildInitialParallelRanges(1000L, 2)
        val url = "https://example.com/archive.tar.bz2"
        val cp = ResumableDownloadCheckpoint(
            canonicalUrl = url,
            totalBytes = 1000L,
            etag = "\"v1\"",
            lastModified = "Mon, 01 Dec 2026 00:00:00 GMT",
            mode = DownloadResumeMode.PARALLEL,
            ranges = ranges
        )
        assertTrue(cp.matchesServer(url, 1000L, "\"v1\"", "Mon, 01 Dec 2026 00:00:00 GMT"))
        assertTrue(cp.matchesServer(url, 1000L, null, "Tue, 02 Dec 2026 00:00:00 GMT"))
        assertFalse(cp.matchesServer(url, 2000L, "\"v1\"", null))
        assertFalse(cp.matchesServer(url, 1000L, "\"v2\"", null))
        assertFalse(cp.matchesServer("https://example.com/other.tar.bz2", 1000L, "\"v1\"", null))

        val noEtagCp = cp.copy(etag = null)
        assertTrue(noEtagCp.matchesServer(url, 1000L, null, "Mon, 01 Dec 2026 00:00:00 GMT"))
        assertFalse(noEtagCp.matchesServer(url, 1000L, null, "Tue, 02 Dec 2026 00:00:00 GMT"))
    }

    @Test
    fun checkpoint_decodeRejectsCorruptAndNonContiguous() {
        assertNull(ResumableDownloadCheckpoint.decode(""))
        assertNull(ResumableDownloadCheckpoint.decode("garbage line without equals"))
        assertNull(ResumableDownloadCheckpoint.decode("v=99\nmode=single\nurl=https://a/b\ntotal=10\n"))
        assertNull(ResumableDownloadCheckpoint.decode("v=1\nmode=bogus\nurl=https://a/b\ntotal=10\n"))
        // Gap between range 0 (0..3) and range 1 (5..9)
        assertNull(
            ResumableDownloadCheckpoint.decode(
                "v=1\nmode=parallel\nurl=https://a/b\ntotal=10\nrange=0,3,2\nrange=5,9,1\n"
            )
        )
        // Downloaded exceeds range length
        assertNull(
            ResumableDownloadCheckpoint.decode(
                "v=1\nmode=parallel\nurl=https://a/b\ntotal=10\nrange=0,9,11\n"
            )
        )
    }

    @Test
    fun checkpoint_saveAtomicAndReadPartialBytes() {
        val dir = Files.createTempDirectory("resume_cp_test").toFile()
        try {
            val dest = File(dir, "model.tar.bz2")
            val part = ResumableDownloadCheckpoint.partFileForDest(dest)
            val meta = ResumableDownloadCheckpoint.metaFileForPart(part)

            // Missing files
            assertNull(ResumableDownloadCheckpoint.readPartialBytes(dest))

            // Parallel mode requires exact pre-allocated .part length
            val ranges = listOf(
                DownloadRangeState(0, 499, 500),
                DownloadRangeState(500, 999, 250)
            )
            val parallelCp = ResumableDownloadCheckpoint(
                canonicalUrl = "https://example.com/model.tar.bz2",
                totalBytes = 1000L,
                etag = "\"e1\"",
                lastModified = null,
                mode = DownloadResumeMode.PARALLEL,
                ranges = ranges
            )
            ResumableDownloadCheckpoint.saveAtomic(meta, parallelCp)
            RandomAccessFile(part, "rw").use { it.setLength(500L) }
            assertNull(ResumableDownloadCheckpoint.readPartialBytes(dest))

            RandomAccessFile(part, "rw").use { it.setLength(1000L) }
            assertEquals(750L to 1000L, ResumableDownloadCheckpoint.readPartialBytes(dest))

            // Single mode uses actual .part length clamped to totalBytes
            val singleCp = parallelCp.copy(mode = DownloadResumeMode.SINGLE, ranges = emptyList(), singleDownloaded = 320L)
            ResumableDownloadCheckpoint.saveAtomic(meta, singleCp)
            RandomAccessFile(part, "rw").use { it.setLength(320L) }
            assertEquals(320L to 1000L, ResumableDownloadCheckpoint.readPartialBytes(dest))

            ResumableDownloadCheckpoint.deletePartAndMeta(dest)
            assertFalse(part.exists())
            assertFalse(meta.exists())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun checkpoint_parseContentRangeHeaders() {
        assertEquals(100L, ResumableDownloadCheckpoint.parseContentRangeStart("bytes 100-199/500"))
        assertEquals(500L, ResumableDownloadCheckpoint.parseContentRangeTotal("bytes 100-199/500"))
        assertEquals(0L, ResumableDownloadCheckpoint.parseContentRangeStart("BYTES 0-0/*"))
        assertNull(ResumableDownloadCheckpoint.parseContentRangeTotal("bytes 0-0/*"))
        assertNull(ResumableDownloadCheckpoint.parseContentRangeStart("bytes */500"))
        assertEquals(500L, ResumableDownloadCheckpoint.parseContentRangeTotal("bytes */500"))
        assertNull(ResumableDownloadCheckpoint.parseContentRangeStart(null))
    }

    // --- ResumableBatchChapterTask ---

    @Test
    fun batchChapterTask_roundTripAndValidation() {
        val task = ResumableBatchChapterTask(
            bookId = "book-42=abc&1",
            bookTitle = "Memórias Póstumas — 2ª Ed. (PT/BR)",
            remainingChapterIndices = listOf(12, 5, 8, 5),
            completedChapters = 4,
            totalChapters = 7,
            updatedAtMs = 1766000123L
        )
        val encoded = ResumableBatchChapterTask.encode(task)
        val decoded = ResumableBatchChapterTask.decode(encoded)
        assertNotNull(decoded)
        assertEquals("book-42=abc&1", decoded!!.bookId)
        assertEquals("Memórias Póstumas — 2ª Ed. (PT/BR)", decoded.bookTitle)
        assertEquals(listOf(5, 8, 12), decoded.remainingChapterIndices)
        assertEquals(4, decoded.completedChapters)
        assertEquals(7, decoded.totalChapters)
        assertEquals(4f / 7f, decoded.progressFraction, 0.0001f)

        // Empty indices or corrupt input returns null
        assertNull(ResumableBatchChapterTask.decode(null))
        assertNull(ResumableBatchChapterTask.decode(""))
        assertNull(ResumableBatchChapterTask.decode("bad-line"))
        val emptyIndices = ResumableBatchChapterTask.encode(task.copy(remainingChapterIndices = emptyList()))
        assertNull(ResumableBatchChapterTask.decode(emptyIndices))
    }
}
