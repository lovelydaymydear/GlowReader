package com.example.engine

import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

internal data class CachedPcmSegment(
    val pcmBytes: ByteArray,
    val leadingTrimmedMs: Long
)

/**
 * Bounded on-device LRU disk cache for recently synthesized 48 kHz mono 16-bit PCM segments.
 *
 * Unlike [SpillableSegmentCache] (which discards a segment as soon as it is consumed and is
 * cleared on chapter switches), this cache survives pauses, stops, and chapter transitions so
 * replaying a recently read chapter starts immediately without re-synthesizing.
 *
 * Pure Kotlin/JVM (no Android imports) so it can be unit-tested directly.
 */
internal class RecentAudioSegmentCache(
    private val cacheDir: File,
    private val maxBytes: Long = DEFAULT_MAX_BYTES
) {
    private val lock = Any()
    private val trackedSizes = LinkedHashMap<String, EntryMeta>()
    private var initialized = false
    private var currentBytes: Long = 0L
    private var accessSeq: Long = 0L

    private data class EntryMeta(
        val file: File,
        val sizeBytes: Long,
        var lastAccess: Long
    )

    fun get(key: String): CachedPcmSegment? {
        if (maxBytes <= HEADER_BYTES + MIN_PCM_BYTES || key.isBlank()) return null
        val fileName = fileNameForKey(key)
        val file = synchronized(lock) {
            ensureInitializedLocked()
            val meta = trackedSizes[fileName] ?: return null
            if (!meta.file.isFile) {
                removeMetaLocked(fileName)
                return null
            }
            meta.lastAccess = nextSeqLocked()
            meta.file
        }

        val raw = runCatching { file.readBytes() }.getOrNull()
        val parsed = raw?.let { decode(it) }
        if (parsed == null) {
            synchronized(lock) {
                removeMetaLocked(fileName)
                runCatching { file.delete() }
            }
            return null
        }
        runCatching { file.setLastModified(System.currentTimeMillis()) }
        return parsed
    }

    fun put(key: String, pcmBytes: ByteArray, leadingTrimmedMs: Long): Boolean {
        if (key.isBlank() || pcmBytes.size < MIN_PCM_BYTES) return false
        val totalLen = HEADER_BYTES.toLong() + pcmBytes.size.toLong()
        if (totalLen > maxBytes) return false

        val fileName = fileNameForKey(key)
        val encoded = encode(pcmBytes, leadingTrimmedMs)

        return synchronized(lock) {
            ensureInitializedLocked()
            if (!cacheDir.exists() && !cacheDir.mkdirs()) return@synchronized false
            val target = File(cacheDir, fileName)
            val tmp = File(cacheDir, "$fileName.${System.nanoTime()}.tmp")
            val wrote = runCatching {
                tmp.writeBytes(encoded)
                if (target.exists() && !target.delete()) {
                    // On POSIX renameTo overwrites atomically; continue if delete failed.
                }
                if (!tmp.renameTo(target)) {
                    tmp.copyTo(target, overwrite = true)
                    tmp.delete()
                }
                true
            }.getOrElse {
                runCatching { tmp.delete() }
                false
            }
            if (!wrote || !target.isFile) return@synchronized false

            removeMetaLocked(fileName)
            val size = encoded.size.toLong()
            trackedSizes[fileName] = EntryMeta(target, size, nextSeqLocked())
            currentBytes += size
            evictIfNeededLocked(protectFileName = fileName)
            true
        }
    }

    fun contains(key: String): Boolean {
        if (key.isBlank()) return false
        val fileName = fileNameForKey(key)
        return synchronized(lock) {
            ensureInitializedLocked()
            val meta = trackedSizes[fileName] ?: return@synchronized false
            meta.file.isFile
        }
    }

    fun totalBytes(): Long = synchronized(lock) {
        ensureInitializedLocked()
        currentBytes
    }

    fun entryCount(): Int = synchronized(lock) {
        ensureInitializedLocked()
        trackedSizes.size
    }

    fun clear() {
        synchronized(lock) {
            trackedSizes.values.forEach { runCatching { it.file.delete() } }
            trackedSizes.clear()
            currentBytes = 0L
            initialized = true
        }
        runCatching {
            if (cacheDir.exists()) {
                cacheDir.listFiles()?.forEach { file ->
                    if (file.isFile && (file.name.endsWith(FILE_SUFFIX) || file.name.endsWith(".tmp"))) {
                        runCatching { file.delete() }
                    }
                }
            }
        }
    }

    private fun ensureInitializedLocked() {
        if (initialized) return
        initialized = true
        trackedSizes.clear()
        currentBytes = 0L
        if (!cacheDir.isDirectory) return
        val files = cacheDir.listFiles()?.toList().orEmpty()
        for (file in files) {
            if (!file.isFile) continue
            if (file.name.endsWith(".tmp")) {
                runCatching { file.delete() }
                continue
            }
            if (!file.name.endsWith(FILE_SUFFIX)) continue
            val len = file.length()
            if (len < HEADER_BYTES + MIN_PCM_BYTES) {
                runCatching { file.delete() }
                continue
            }
            trackedSizes[file.name] = EntryMeta(file, len, file.lastModified())
            currentBytes += len
        }
        evictIfNeededLocked(protectFileName = null)
    }

    private fun evictIfNeededLocked(protectFileName: String?) {
        while (currentBytes > maxBytes) {
            var oldestKey: String? = null
            var oldestSeq = Long.MAX_VALUE
            for ((name, meta) in trackedSizes) {
                if (name == protectFileName) continue
                if (meta.lastAccess < oldestSeq) {
                    oldestSeq = meta.lastAccess
                    oldestKey = name
                }
            }
            val victim = oldestKey ?: break
            val meta = trackedSizes.remove(victim) ?: break
            currentBytes = (currentBytes - meta.sizeBytes).coerceAtLeast(0L)
            runCatching { meta.file.delete() }
        }
    }

    private fun removeMetaLocked(fileName: String) {
        val prev = trackedSizes.remove(fileName) ?: return
        currentBytes = (currentBytes - prev.sizeBytes).coerceAtLeast(0L)
    }

    private fun nextSeqLocked(): Long {
        val now = System.currentTimeMillis()
        accessSeq = if (now > accessSeq) now else accessSeq + 1L
        return accessSeq
    }

    private fun encode(pcmBytes: ByteArray, leadingTrimmedMs: Long): ByteArray {
        val out = ByteArray(HEADER_BYTES + pcmBytes.size)
        val bb = ByteBuffer.wrap(out).order(ByteOrder.BIG_ENDIAN)
        bb.putInt(MAGIC)
        bb.putLong(leadingTrimmedMs)
        System.arraycopy(pcmBytes, 0, out, HEADER_BYTES, pcmBytes.size)
        return out
    }

    private fun decode(raw: ByteArray): CachedPcmSegment? {
        if (raw.size < HEADER_BYTES + MIN_PCM_BYTES) return null
        val bb = ByteBuffer.wrap(raw, 0, HEADER_BYTES).order(ByteOrder.BIG_ENDIAN)
        if (bb.int != MAGIC) return null
        val leadMs = bb.long
        val pcmLen = raw.size - HEADER_BYTES
        if (pcmLen < MIN_PCM_BYTES || (pcmLen and 1) != 0) return null
        return CachedPcmSegment(
            pcmBytes = raw.copyOfRange(HEADER_BYTES, raw.size),
            leadingTrimmedMs = leadMs
        )
    }

    private fun fileNameForKey(key: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(32 + FILE_SUFFIX.length)
        for (i in 0 until 16) {
            val b = digest[i].toInt() and 0xFF
            sb.append(HEX_CHARS[b ushr 4])
            sb.append(HEX_CHARS[b and 0x0F])
        }
        sb.append(FILE_SUFFIX)
        return sb.toString()
    }

    companion object {
        const val DEFAULT_MAX_BYTES: Long = 128L * 1024L * 1024L
        private const val MAGIC: Int = 0x5250434D // "RPCM"
        private const val HEADER_BYTES: Int = 12
        private const val MIN_PCM_BYTES: Int = 64
        private const val FILE_SUFFIX: String = ".rpcm"
        private val HEX_CHARS = "0123456789abcdef".toCharArray()
    }
}
