package com.example.engine

import java.io.File
import java.io.FileOutputStream
import java.net.URLDecoder
import java.net.URLEncoder

enum class DownloadResumeMode {
    PARALLEL,
    SINGLE
}

data class DownloadRangeState(
    val start: Long,
    val end: Long,
    val downloaded: Long = 0L
) {
    val length: Long get() = (end - start + 1L).coerceAtLeast(0L)
    val clampedDownloaded: Long get() = downloaded.coerceIn(0L, length)
    val isComplete: Boolean get() = length <= 0L || clampedDownloaded >= length
    val nextOffset: Long get() = start + clampedDownloaded
    val remainingBytes: Long get() = (length - clampedDownloaded).coerceAtLeast(0L)
}

/**
 * Sidecar checkpoint stored next to a `.part` file so downloads can resume accurately across
 * pauses, network drops, and full app restarts in both parallel-range and single-stream modes.
 *
 * Uses a compact UTF-8 URL-encoded key=value format so it stays dependency-free and testable
 * on the plain JVM without Android's stubbed `org.json`.
 */
data class ResumableDownloadCheckpoint(
    val canonicalUrl: String,
    val totalBytes: Long,
    val etag: String?,
    val lastModified: String?,
    val mode: DownloadResumeMode,
    val ranges: List<DownloadRangeState>,
    val singleDownloaded: Long = 0L,
    val updatedAtMs: Long = 0L
) {
    fun downloadedBytes(): Long {
        val raw = when (mode) {
            DownloadResumeMode.PARALLEL -> ranges.sumOf { it.clampedDownloaded }
            DownloadResumeMode.SINGLE -> singleDownloaded.coerceAtLeast(0L)
        }
        return if (totalBytes > 0L) raw.coerceIn(0L, totalBytes) else raw
    }

    fun fraction(): Float {
        if (totalBytes <= 0L) return 0f
        return (downloadedBytes().toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
    }

    fun isComplete(): Boolean {
        if (totalBytes <= 0L) return false
        return when (mode) {
            DownloadResumeMode.PARALLEL -> ranges.isNotEmpty() && ranges.all { it.isComplete } && downloadedBytes() == totalBytes
            DownloadResumeMode.SINGLE -> downloadedBytes() == totalBytes
        }
    }

    fun matchesServer(
        canonicalUrl: String,
        totalBytes: Long,
        etag: String?,
        lastModified: String?
    ): Boolean {
        if (this.canonicalUrl != canonicalUrl) return false
        if (totalBytes > 0L && this.totalBytes > 0L && this.totalBytes != totalBytes) return false
        if (mode == DownloadResumeMode.PARALLEL) {
            if (this.totalBytes <= 0L || totalBytes <= 0L) return false
            if (!hasContiguousRanges(ranges, this.totalBytes)) return false
        }
        val cleanSavedEtag = this.etag?.trim()?.takeIf { it.isNotEmpty() }
        val cleanServerEtag = etag?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanSavedEtag != null && cleanServerEtag != null && cleanSavedEtag != cleanServerEtag) {
            return false
        }
        if (cleanSavedEtag == null && cleanServerEtag == null) {
            val cleanSavedMod = this.lastModified?.trim()?.takeIf { it.isNotEmpty() }
            val cleanServerMod = lastModified?.trim()?.takeIf { it.isNotEmpty() }
            if (cleanSavedMod != null && cleanServerMod != null && cleanSavedMod != cleanServerMod) {
                return false
            }
        }
        return true
    }

    companion object {
        private const val FORMAT_VERSION = 1

        fun partFileForDest(dest: File): File = File(dest.parentFile, "${dest.name}.part")

        fun metaFileForPart(partFile: File): File = File(partFile.parentFile, "${partFile.name}.meta")

        fun deletePartAndMeta(dest: File) {
            val part = partFileForDest(dest)
            val meta = metaFileForPart(part)
            val tmp = File(meta.parentFile, "${meta.name}.tmp")
            runCatching { tmp.delete() }
            runCatching { meta.delete() }
            runCatching { part.delete() }
        }

        fun buildInitialParallelRanges(totalBytes: Long, connections: Int): List<DownloadRangeState> {
            if (totalBytes <= 0L) return emptyList()
            val safeConn = connections.coerceIn(1, 16)
            val chunkSize = (totalBytes + safeConn - 1L) / safeConn
            val result = ArrayList<DownloadRangeState>(safeConn)
            for (i in 0 until safeConn) {
                val start = i * chunkSize
                val end = minOf(totalBytes - 1L, start + chunkSize - 1L)
                if (start <= end) {
                    result.add(DownloadRangeState(start = start, end = end, downloaded = 0L))
                }
            }
            return result
        }

        fun hasContiguousRanges(ranges: List<DownloadRangeState>, totalBytes: Long): Boolean {
            if (ranges.isEmpty() || totalBytes <= 0L) return false
            if (ranges.first().start != 0L || ranges.last().end != totalBytes - 1L) return false
            var expectedStart = 0L
            for (r in ranges) {
                if (r.start != expectedStart || r.end < r.start) return false
                if (r.downloaded < 0L || r.downloaded > r.length) return false
                expectedStart = r.end + 1L
            }
            return expectedStart == totalBytes
        }

        fun encode(cp: ResumableDownloadCheckpoint): String {
            val sb = StringBuilder(256)
            sb.append("v=").append(FORMAT_VERSION).append('\n')
            sb.append("mode=").append(if (cp.mode == DownloadResumeMode.PARALLEL) "parallel" else "single").append('\n')
            sb.append("url=").append(enc(cp.canonicalUrl)).append('\n')
            sb.append("total=").append(cp.totalBytes).append('\n')
            if (!cp.etag.isNullOrBlank()) {
                sb.append("etag=").append(enc(cp.etag.trim())).append('\n')
            }
            if (!cp.lastModified.isNullOrBlank()) {
                sb.append("lastMod=").append(enc(cp.lastModified.trim())).append('\n')
            }
            sb.append("single=").append(cp.singleDownloaded.coerceAtLeast(0L)).append('\n')
            sb.append("updated=").append(cp.updatedAtMs).append('\n')
            for (r in cp.ranges) {
                sb.append("range=").append(r.start).append(',').append(r.end).append(',').append(r.clampedDownloaded).append('\n')
            }
            return sb.toString()
        }

        fun decode(raw: String): ResumableDownloadCheckpoint? {
            return runCatching {
                var version = -1
                var mode: DownloadResumeMode? = null
                var url: String? = null
                var total = -1L
                var etag: String? = null
                var lastMod: String? = null
                var single = 0L
                var updated = 0L
                val ranges = mutableListOf<DownloadRangeState>()
                for (line in raw.lineSequence()) {
                    val trimmed = line.trim()
                    if (trimmed.isEmpty()) continue
                    val eq = trimmed.indexOf('=')
                    if (eq <= 0) return null
                    val key = trimmed.substring(0, eq)
                    val value = trimmed.substring(eq + 1)
                    when (key) {
                        "v" -> version = value.toInt()
                        "mode" -> mode = when (value) {
                            "parallel" -> DownloadResumeMode.PARALLEL
                            "single" -> DownloadResumeMode.SINGLE
                            else -> return null
                        }
                        "url" -> url = dec(value)
                        "total" -> total = value.toLong()
                        "etag" -> etag = dec(value)
                        "lastMod" -> lastMod = dec(value)
                        "single" -> single = value.toLong().coerceAtLeast(0L)
                        "updated" -> updated = value.toLong().coerceAtLeast(0L)
                        "range" -> {
                            val parts = value.split(',')
                            if (parts.size != 3) return null
                            val start = parts[0].toLong()
                            val end = parts[1].toLong()
                            val downloaded = parts[2].toLong()
                            if (start < 0L || end < start || downloaded < 0L || downloaded > (end - start + 1L)) {
                                return null
                            }
                            ranges.add(DownloadRangeState(start, end, downloaded))
                        }
                    }
                }
                if (version != FORMAT_VERSION || mode == null || url.isNullOrBlank()) return null
                if (mode == DownloadResumeMode.PARALLEL && !hasContiguousRanges(ranges, total)) return null
                ResumableDownloadCheckpoint(
                    canonicalUrl = url,
                    totalBytes = total,
                    etag = etag,
                    lastModified = lastMod,
                    mode = mode,
                    ranges = ranges,
                    singleDownloaded = single,
                    updatedAtMs = updated
                )
            }.getOrNull()
        }

        fun saveAtomic(metaFile: File, checkpoint: ResumableDownloadCheckpoint) {
            val parent = metaFile.parentFile
            if (parent != null && !parent.exists()) parent.mkdirs()
            val tmp = File(parent, "${metaFile.name}.tmp")
            val payload = encode(checkpoint).toByteArray(Charsets.UTF_8)
            FileOutputStream(tmp).use { out ->
                out.write(payload)
                out.flush()
            }
            if (!tmp.renameTo(metaFile)) {
                tmp.copyTo(metaFile, overwrite = true)
                runCatching { tmp.delete() }
            }
        }

        fun load(metaFile: File): ResumableDownloadCheckpoint? {
            if (!metaFile.isFile || metaFile.length() <= 0L || metaFile.length() > 65_536L) return null
            val raw = runCatching { metaFile.readText(Charsets.UTF_8) }.getOrNull() ?: return null
            return decode(raw)
        }

        /**
         * Returns `(downloadedBytes, totalBytes)` when [partFile] has a valid matching checkpoint
         * with positive progress. Returns `null` if no usable partial download exists.
         */
        fun readPartialBytes(dest: File): Pair<Long, Long>? {
            val part = partFileForDest(dest)
            if (!part.isFile || part.length() <= 0L) return null
            val cp = load(metaFileForPart(part)) ?: return null
            if (cp.totalBytes <= 0L) return null
            val downloaded = when (cp.mode) {
                DownloadResumeMode.PARALLEL -> {
                    if (part.length() != cp.totalBytes) return null
                    cp.downloadedBytes()
                }
                DownloadResumeMode.SINGLE -> minOf(part.length(), cp.totalBytes)
            }
            if (downloaded <= 0L) return null
            return downloaded to cp.totalBytes
        }

        /** Parses the start offset from an HTTP `Content-Range` header (e.g. `bytes 100-199/500`). */
        fun parseContentRangeStart(header: String?): Long? {
            val raw = header?.trim() ?: return null
            if (!raw.startsWith("bytes ", ignoreCase = true)) return null
            val spec = raw.substring(6).trim()
            if (spec.startsWith("*")) return null
            val dash = spec.indexOf('-')
            if (dash <= 0) return null
            return spec.substring(0, dash).toLongOrNull()
        }

        /** Parses the total byte length from an HTTP `Content-Range` header (e.g. `bytes 100-199/500`). */
        fun parseContentRangeTotal(header: String?): Long? {
            val raw = header?.trim() ?: return null
            val slash = raw.lastIndexOf('/')
            if (slash < 0 || slash == raw.lastIndex) return null
            val tail = raw.substring(slash + 1).trim()
            if (tail == "*") return null
            return tail.toLongOrNull()?.takeIf { it > 0L }
        }

        internal fun enc(value: String): String = URLEncoder.encode(value, "UTF-8")
        internal fun dec(value: String): String = URLDecoder.decode(value, "UTF-8")
    }
}

/**
 * Snapshot of an interrupted multi-chapter offline audio download so it can be resumed after
 * pausing, closing the app, or process death without re-synthesizing completed chapters.
 */
data class ResumableBatchChapterTask(
    val bookId: String,
    val bookTitle: String,
    val remainingChapterIndices: List<Int>,
    val completedChapters: Int,
    val totalChapters: Int,
    val updatedAtMs: Long = 0L
) {
    val progressFraction: Float
        get() = if (totalChapters > 0) (completedChapters.toFloat() / totalChapters.toFloat()).coerceIn(0f, 1f) else 0f

    companion object {
        private const val FORMAT_VERSION = 1

        fun encode(task: ResumableBatchChapterTask): String {
            val sb = StringBuilder(128)
            sb.append("v=").append(FORMAT_VERSION).append('\n')
            sb.append("bookId=").append(ResumableDownloadCheckpoint.enc(task.bookId)).append('\n')
            sb.append("bookTitle=").append(ResumableDownloadCheckpoint.enc(task.bookTitle)).append('\n')
            sb.append("completed=").append(task.completedChapters.coerceAtLeast(0)).append('\n')
            sb.append("total=").append(task.totalChapters.coerceAtLeast(0)).append('\n')
            sb.append("updated=").append(task.updatedAtMs.coerceAtLeast(0L)).append('\n')
            sb.append("indices=").append(task.remainingChapterIndices.distinct().sorted().joinToString(",")).append('\n')
            return sb.toString()
        }

        fun decode(raw: String?): ResumableBatchChapterTask? {
            if (raw.isNullOrBlank()) return null
            return runCatching {
                var version = -1
                var bookId: String? = null
                var bookTitle = ""
                var completed = 0
                var total = 0
                var updated = 0L
                var indices = emptyList<Int>()
                for (line in raw.lineSequence()) {
                    val trimmed = line.trim()
                    if (trimmed.isEmpty()) continue
                    val eq = trimmed.indexOf('=')
                    if (eq <= 0) return null
                    val key = trimmed.substring(0, eq)
                    val value = trimmed.substring(eq + 1)
                    when (key) {
                        "v" -> version = value.toInt()
                        "bookId" -> bookId = ResumableDownloadCheckpoint.dec(value)
                        "bookTitle" -> bookTitle = ResumableDownloadCheckpoint.dec(value)
                        "completed" -> completed = value.toInt().coerceAtLeast(0)
                        "total" -> total = value.toInt().coerceAtLeast(0)
                        "updated" -> updated = value.toLong().coerceAtLeast(0L)
                        "indices" -> {
                            indices = if (value.isBlank()) {
                                emptyList()
                            } else {
                                value.split(',').map { it.trim().toInt() }.distinct().sorted()
                            }
                        }
                    }
                }
                if (version != FORMAT_VERSION || bookId.isNullOrBlank() || indices.isEmpty()) return null
                val safeTotal = maxOf(total, completed + indices.size)
                ResumableBatchChapterTask(
                    bookId = bookId,
                    bookTitle = bookTitle,
                    remainingChapterIndices = indices,
                    completedChapters = completed.coerceIn(0, safeTotal - indices.size),
                    totalChapters = safeTotal,
                    updatedAtMs = updated
                )
            }.getOrNull()
        }
    }
}
