package com.example

import com.example.engine.DownloadRangeState
import com.example.engine.DownloadResumeMode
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
