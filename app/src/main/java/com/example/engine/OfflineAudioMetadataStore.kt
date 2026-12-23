package com.example.engine

import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class VoiceSignature(
    val voiceKey: String,
    val displayName: String,
    val engineLabel: String,
    val stamp: String
)

data class OfflineAudioMeta(
    val chapterId: String,
    val audioFilePath: String,
    val voiceKey: String,
    val voiceDisplayName: String,
    val engineLabel: String,
    val downloadedAtMs: Long,
    val sizeBytes: Long
)

object OfflineAudioMetadataStore {
    const val META_SUFFIX = ".meta.json"
    const val LEGACY_VOICE_SUFFIX = ".voice.txt"
    private const val DAY_MS = 24L * 60L * 60L * 1000L

    val retentionDayOptions: List<Pair<Int, String>> = listOf(
        0 to "Nunca",
        7 to "7d",
        15 to "15d",
        30 to "30d",
        60 to "60d",
        90 to "90d"
    )

    fun metaFileFor(audioFilePath: String): File = File("${audioFilePath}$META_SUFFIX")

    fun legacyVoiceFileFor(audioFilePath: String): File = File("${audioFilePath}$LEGACY_VOICE_SUFFIX")

    fun isExpired(downloadedAtMs: Long, retentionDays: Int, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (retentionDays <= 0 || downloadedAtMs <= 0L) return false
        val cutoffMs = nowMs - (retentionDays.toLong() * DAY_MS)
        return downloadedAtMs < cutoffMs
    }

    fun doesVoiceMatch(
        meta: OfflineAudioMeta?,
        currentVoiceKey: String,
        currentVoiceStamp: String? = null
    ): Boolean {
        if (meta == null) return false
        val recKey = meta.voiceKey.trim()
        val curKey = currentVoiceKey.trim()
        if (recKey.isNotEmpty() && curKey.isNotEmpty()) {
            return recKey == curKey
        }
        return !currentVoiceStamp.isNullOrBlank() && recKey == currentVoiceStamp.trim()
    }

    fun shouldUseOfflineAudio(
        hasValidWav: Boolean,
        meta: OfflineAudioMeta?,
        currentVoiceKey: String,
        preferLiveVoiceOnMismatch: Boolean
    ): Boolean {
        if (!hasValidWav) return false
        if (!preferLiveVoiceOnMismatch) return true
        return doesVoiceMatch(meta, currentVoiceKey)
    }

    fun formatRetentionLabel(retentionDays: Int): String = when {
        retentionDays <= 0 -> "Nunca expira"
        retentionDays == 1 -> "1 dia"
        else -> "$retentionDays dias"
    }

    fun formatAgeLabel(downloadedAtMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (downloadedAtMs <= 0L) return ""
        val diffMs = (nowMs - downloadedAtMs).coerceAtLeast(0L)
        val hours = diffMs / (60L * 60L * 1000L)
        val days = diffMs / DAY_MS
        return when {
            hours < 1L -> "agora"
            hours < 24L -> "há ${hours}h"
            days == 1L -> "há 1 dia"
            days < 30L -> "há $days dias"
            else -> runCatching {
                SimpleDateFormat("dd/MM", Locale.getDefault()).format(Date(downloadedAtMs))
            }.getOrDefault("há $days dias")
        }
    }

    fun formatBytesLabel(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.US, "%.0f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }

    fun formatApproxBytesLabel(bytes: Long): String = "~${formatBytesLabel(bytes)}"

    fun formatCompactDurationLabel(seconds: Int): String {
        val safe = seconds.coerceAtLeast(0)
        val hrs = safe / 3600
        val mins = (safe % 3600) / 60
        return when {
            hrs > 0 && mins > 0 -> "${hrs}h ${mins}m"
            hrs > 0 -> "${hrs}h"
            mins >= 1 -> "$mins min"
            else -> "<1 min"
        }
    }

    fun countNonWhitespaceChars(text: String): Int {
        var count = 0
        for (i in 0 until text.length) {
            if (!text[i].isWhitespace()) count++
        }
        return count
    }

    /**
     * Estimates narration duration in seconds calibrated to Portuguese TTS (~12.4 non-whitespace
     * chars/sec ≈ 14.2 raw chars/sec) plus sentence pauses (collapsing consecutive punctuation
     * like "..." or "?!" into a single pause).
     */
    fun estimateChapterAudioSeconds(
        text: String,
        speechRate: Float = 1.0f,
        sentencePauseMs: Int = 160
    ): Int {
        if (text.isBlank()) return 0
        var chars = 0
        var sentences = 0
        var prevWasTerminator = false
        for (i in 0 until text.length) {
            val ch = text[i]
            if (!ch.isWhitespace()) {
                chars++
                val isTerminator = ch == '.' || ch == '!' || ch == '?'
                if (isTerminator && !prevWasTerminator) {
                    sentences++
                }
                prevWasTerminator = isTerminator
            }
        }
        if (chars == 0) return 0
        val safeRate = if (speechRate.isFinite()) speechRate.coerceIn(0.5f, 3.0f) else 1.0f
        val speechSec = chars / (12.4f * safeRate)
        val pauseSec = (sentences * sentencePauseMs.coerceIn(0, 800)) / 1000f
        return (speechSec + pauseSec).toInt().coerceAtLeast(2)
    }

    /**
     * Estimates AAC-LC .m4a file size in bytes (64 kbps mono = 8 KB/s + ~2% MP4 overhead + ~2 KB header).
     */
    fun estimateAudioBytes(
        durationSeconds: Int,
        bitrateBps: Int = AudioExportEngine.VOICE_AAC_BITRATE
    ): Long {
        if (durationSeconds <= 0) return 0L
        val rawBytes = durationSeconds.toDouble() * (bitrateBps.coerceAtLeast(16_000) / 8.0)
        return 2_048L + (rawBytes * 1.02).toLong()
    }

    fun encodeJson(meta: OfflineAudioMeta): String = buildString {
        append('{')
        append("\"chapterId\":\"").append(escapeJson(meta.chapterId)).append("\",")
        append("\"audioFilePath\":\"").append(escapeJson(meta.audioFilePath)).append("\",")
        append("\"voiceKey\":\"").append(escapeJson(meta.voiceKey)).append("\",")
        append("\"voiceDisplayName\":\"").append(escapeJson(meta.voiceDisplayName)).append("\",")
        append("\"engineLabel\":\"").append(escapeJson(meta.engineLabel)).append("\",")
        append("\"downloadedAtMs\":").append(meta.downloadedAtMs).append(',')
        append("\"sizeBytes\":").append(meta.sizeBytes)
        append('}')
    }

    fun decodeJson(raw: String?): OfflineAudioMeta? {
        if (raw.isNullOrBlank()) return null
        val chapterId = extractJsonString(raw, "chapterId") ?: return null
        val audioFilePath = extractJsonString(raw, "audioFilePath").orEmpty()
        val voiceKey = extractJsonString(raw, "voiceKey").orEmpty()
        val voiceDisplayName = extractJsonString(raw, "voiceDisplayName").orEmpty()
        val engineLabel = extractJsonString(raw, "engineLabel").orEmpty()
        val downloadedAtMs = extractJsonLong(raw, "downloadedAtMs") ?: 0L
        val sizeBytes = extractJsonLong(raw, "sizeBytes") ?: 0L
        if (chapterId.isBlank() && audioFilePath.isBlank()) return null
        return OfflineAudioMeta(
            chapterId = chapterId,
            audioFilePath = audioFilePath,
            voiceKey = voiceKey,
            voiceDisplayName = voiceDisplayName,
            engineLabel = engineLabel,
            downloadedAtMs = downloadedAtMs,
            sizeBytes = sizeBytes
        )
    }

    fun writeMeta(meta: OfflineAudioMeta): Boolean = runCatching {
        val target = metaFileFor(meta.audioFilePath)
        target.parentFile?.mkdirs()
        val tmp = File("${target.absolutePath}.tmp")
        tmp.writeText(encodeJson(meta), Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(encodeJson(meta), Charsets.UTF_8)
            runCatching { tmp.delete() }
        }
        true
    }.getOrDefault(false)

    fun readMeta(chapterId: String, audioFilePath: String?): OfflineAudioMeta? {
        if (audioFilePath.isNullOrBlank()) return null
        val wavFile = File(audioFilePath)
        if (!wavFile.exists() || wavFile.length() <= 44L) return null
        val metaFile = metaFileFor(wavFile.absolutePath)
        if (metaFile.exists()) {
            val decoded = runCatching { decodeJson(metaFile.readText(Charsets.UTF_8)) }.getOrNull()
            if (decoded != null) {
                return decoded.copy(
                    chapterId = decoded.chapterId.ifBlank { chapterId },
                    audioFilePath = wavFile.absolutePath,
                    downloadedAtMs = decoded.downloadedAtMs.takeIf { it > 0L } ?: wavFile.lastModified(),
                    sizeBytes = decoded.sizeBytes.takeIf { it > 0L } ?: wavFile.length()
                )
            }
        }
        return inferLegacyMeta(chapterId, wavFile)
    }

    fun inferLegacyMeta(chapterId: String, wavFile: File): OfflineAudioMeta {
        val voiceFile = legacyVoiceFileFor(wavFile.absolutePath)
        val rawStamp = if (voiceFile.exists()) {
            runCatching { voiceFile.readText(Charsets.UTF_8).trim() }.getOrNull().orEmpty()
        } else ""
        val parsed = parseLegacyVoiceStamp(rawStamp)
        return OfflineAudioMeta(
            chapterId = chapterId,
            audioFilePath = wavFile.absolutePath,
            voiceKey = parsed.first,
            voiceDisplayName = parsed.second,
            engineLabel = parsed.third,
            downloadedAtMs = wavFile.lastModified().coerceAtLeast(0L),
            sizeBytes = wavFile.length().coerceAtLeast(0L)
        )
    }

    fun parseLegacyVoiceStamp(rawStamp: String): Triple<String, String, String> {
        if (rawStamp.isBlank()) {
            return Triple("", "Voz anterior", "TTS local")
        }
        val parts = rawStamp.split('|')
        return when (parts.firstOrNull()) {
            "NEURAL" -> {
                val id = parts.getOrNull(1).orEmpty()
                val label = id.substringAfter(':', id).replace('_', ' ')
                    .split(' ')
                    .filter { it.isNotBlank() }
                    .joinToString(" ") { w -> w.replaceFirstChar { it.uppercaseChar() } }
                    .ifBlank { "Voz neural" }
                val dia = parts.getOrNull(2).orEmpty()
                val precision = parts.lastOrNull()?.takeIf { it.contains("INT", ignoreCase = true) || it.contains("FP", ignoreCase = true) }
                val engine = if (id.startsWith("paradee:", ignoreCase = true)) "Paradee-8M" else "Kokoro" + (precision?.let { " $it" } ?: "")
                Triple("NEURAL|$id|$dia", label, engine)
            }
            "ONLINE" -> {
                val voiceShort = parts.getOrNull(2).orEmpty()
                val dia = parts.getOrNull(3).orEmpty()
                val pretty = prettyOnlineVoiceName(voiceShort)
                Triple("ONLINE|$voiceShort|$dia", pretty, "Online")
            }
            "ANDROID" -> {
                val voiceName = parts.getOrNull(1).orEmpty()
                val pretty = voiceName.substringBefore("-local").substringBefore("-network").ifBlank { "Voz do dispositivo" }
                Triple("ANDROID|$voiceName", pretty, "TTS local")
            }
            else -> Triple(rawStamp, "Voz personalizada", "TTS")
        }
    }

    fun prettyOnlineVoiceName(shortName: String): String {
        if (shortName.isBlank()) return "Voz online"
        val clean = shortName.trim()
        val langMatch = Regex("^([a-z]{2}-[A-Z]{2})-(.+?)(Neural|Multilingual)?$").find(clean)
        return if (langMatch != null) {
            val locale = langMatch.groupValues[1]
            val name = langMatch.groupValues[2].replace(Regex("([a-z])([A-Z])"), "$1 $2")
            "$name ($locale)"
        } else {
            clean
        }
    }

    fun deleteAudioAndSidecars(audioFilePath: String?): Long {
        if (audioFilePath.isNullOrBlank()) return 0L
        var freed = 0L
        val wav = File(audioFilePath)
        listOf(wav, metaFileFor(wav.absolutePath), legacyVoiceFileFor(wav.absolutePath)).forEach { file ->
            if (file.exists()) {
                val len = runCatching { file.length() }.getOrDefault(0L)
                if (runCatching { file.delete() }.getOrDefault(false)) {
                    freed += len
                }
            }
        }
        return freed
    }

    fun computeDirectoryBytes(dir: File): Long {
        if (!dir.exists() || !dir.isDirectory) return 0L
        var total = 0L
        dir.listFiles()?.forEach { f ->
            if (f.isFile) total += f.length().coerceAtLeast(0L)
        }
        return total
    }

    private fun escapeJson(value: String): String = buildString(value.length + 8) {
        value.forEach { ch ->
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> append(ch)
            }
        }
    }

    private fun extractJsonString(raw: String, key: String): String? {
        val pattern = "\"$key\"\\s*:\\s*\""
        val match = Regex(pattern).find(raw) ?: return null
        val sb = StringBuilder()
        var idx = match.range.last + 1
        while (idx < raw.length) {
            val ch = raw[idx]
            if (ch == '\\' && idx + 1 < raw.length) {
                val next = raw[idx + 1]
                when (next) {
                    '"' -> sb.append('"')
                    '\\' -> sb.append('\\')
                    'n' -> sb.append('\n')
                    'r' -> sb.append('\r')
                    't' -> sb.append('\t')
                    else -> sb.append(next)
                }
                idx += 2
            } else if (ch == '"') {
                return sb.toString()
            } else {
                sb.append(ch)
                idx++
            }
        }
        return null
    }

    private fun extractJsonLong(raw: String, key: String): Long? {
        val match = Regex("\"$key\"\\s*:\\s*(-?\\d+)").find(raw) ?: return null
        return match.groupValues[1].toLongOrNull()
    }
}
