package com.example.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.floor

enum class AudioExportFormat(
    val extension: String,
    val mimeType: String,
    val labelPt: String
) {
    M4A("m4a", "audio/mp4", "M4A (AAC Alta Qualidade)"),
    MP3("mp3", "audio/mpeg", "MP3 (Compatível Universal)")
}

data class DecodedWavPcm(
    val samples: ShortArray,
    val sampleRate: Int,
    val channels: Int
)

/**
 * Converts one or more synthesized chapter WAV files into standard .m4a (AAC inside MP4 container
 * via Android MediaCodec + MediaMuxer) or .mp3 (MPEG-1 Layer III via pure-Kotlin Mp3Encoder),
 * writing directly to user-selected SAF destination URIs.
 */
class AudioExportEngine(private val context: Context) {

    suspend fun exportWavFilesToUri(
        wavFiles: List<File>,
        format: AudioExportFormat,
        targetUri: Uri,
        bookTitle: String,
        author: String,
        onProgress: (Float) -> Unit = {}
    ): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            if (wavFiles.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Nenhum áudio disponível para exportar."))
            }
            val invalidFile = wavFiles.firstOrNull { !isValidWavFile(it) }
            if (invalidFile != null) {
                return@withContext Result.failure(
                    IllegalStateException("Arquivo de áudio ausente, vazio ou inválido: ${invalidFile.name}")
                )
            }

            onProgress(0.05f)
            val targetRate = 44100
            val combinedPcm = mergeAndResampleWavsToMono44100(wavFiles, targetRate)
            if (combinedPcm.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Os arquivos de áudio estão vazios."))
            }
            onProgress(0.25f)

            when (format) {
                AudioExportFormat.MP3 -> {
                    context.contentResolver.openOutputStream(targetUri)?.use { out ->
                        Mp3Encoder().encodePcmStream(
                            pcmMono44100 = combinedPcm,
                            output = out,
                            id3Title = bookTitle,
                            id3Artist = author,
                            onProgress = { encProg -> onProgress(0.25f + encProg * 0.75f) }
                        )
                    } ?: return@withContext Result.failure(
                        IllegalStateException("Não foi possível abrir o arquivo MP3 para gravação.")
                    )
                }
                AudioExportFormat.M4A -> {
                    val tempM4a = File(context.cacheDir, "export_${System.nanoTime()}.m4a")
                    try {
                        encodeMono44100ToM4a(combinedPcm, targetRate, tempM4a) { encProg ->
                            onProgress(0.25f + encProg * 0.65f)
                        }
                        context.contentResolver.openOutputStream(targetUri)?.use { out ->
                            tempM4a.inputStream().use { inp -> inp.copyTo(out) }
                        } ?: return@withContext Result.failure(
                            IllegalStateException("Não foi possível abrir o arquivo M4A para gravação.")
                        )
                        onProgress(1f)
                    } finally {
                        tempM4a.delete()
                    }
                }
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Exports each selected chapter as an individual MP3 or M4A file inside the chosen SAF directory,
     * naming every file with the chapter's title (e.g., "01 - Prólogo.mp3").
     */
    suspend fun exportChaptersIndividuallyToTree(
        chapters: List<Triple<Int, String, File>>,
        format: AudioExportFormat,
        treeUri: Uri,
        bookTitle: String,
        author: String,
        onProgress: (completed: Int, total: Int, currentTitle: String) -> Unit = { _, _, _ -> }
    ): Result<Int> = withContext(Dispatchers.IO) {
        try {
            if (chapters.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Nenhum capítulo disponível para exportar."))
            }
            val treeDocId = android.provider.DocumentsContract.getTreeDocumentId(treeUri)
            val parentDocUri = android.provider.DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
            var exportedCount = 0

            chapters.forEachIndexed { idx, (chapterNum, chapterTitle, wavFile) ->
                onProgress(idx, chapters.size, chapterTitle)
                if (!isValidWavFile(wavFile)) {
                    return@withContext Result.failure(
                        IllegalStateException("Arquivo de áudio ausente, vazio ou inválido para '$chapterTitle'.")
                    )
                }
                val safeChapTitle = sanitizeAudioFileName(chapterTitle).ifBlank { "Capitulo_${chapterNum + 1}" }
                val prefix = String.format("%02d - ", idx + 1)
                val fileName = "$prefix$safeChapTitle.${format.extension}"

                val docUri = android.provider.DocumentsContract.createDocument(
                    context.contentResolver,
                    parentDocUri,
                    format.mimeType,
                    fileName
                ) ?: return@withContext Result.failure(
                    IllegalStateException("Não foi possível criar '$fileName' na pasta selecionada.")
                )

                val res = exportWavFilesToUri(
                    wavFiles = listOf(wavFile),
                    format = format,
                    targetUri = docUri,
                    bookTitle = "$chapterTitle • $bookTitle",
                    author = author
                )
                if (res.isFailure) {
                    return@withContext Result.failure(
                        res.exceptionOrNull() ?: IllegalStateException("Falha ao exportar '$fileName'.")
                    )
                }
                exportedCount++
            }
            onProgress(chapters.size, chapters.size, "")
            Result.success(exportedCount)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    private fun sanitizeAudioFileName(raw: String): String {
        return raw.replace(Regex("[\\\\/:*?\"<>|\\n\\r]+"), " ")
            .replace(Regex("\\s{2,}"), " ")
            .trim()
            .take(80)
    }

    private fun mergeAndResampleWavsToMono44100(wavFiles: List<File>, targetRate: Int): ShortArray {
        val allOut = mutableListOf<Short>()
        val silenceGapSamples = (targetRate * 0.35f).toInt()

        wavFiles.forEachIndexed { idx, file ->
            if (!file.exists()) return@forEachIndexed
            val decoded = parseWavPcm(file.readBytes()) ?: return@forEachIndexed
            val mono = downmixToMono(decoded.samples, decoded.channels)
            val resampled = resampleLinear(mono, decoded.sampleRate, targetRate)
            for (s in resampled) allOut.add(s)
            if (idx < wavFiles.lastIndex) {
                repeat(silenceGapSamples) { allOut.add(0) }
            }
        }
        return allOut.toShortArray()
    }

    private fun encodeMono44100ToM4a(
        pcmMono: ShortArray,
        sampleRate: Int,
        outFile: File,
        onProgress: (Float) -> Unit
    ) {
        val mime = MediaFormat.MIMETYPE_AUDIO_AAC
        val format = MediaFormat.createAudioFormat(mime, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 128_000)
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
        }

        val encoder = MediaCodec.createEncoderByType(mime)
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var trackIndex = -1

        try {
            encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            val bufferInfo = MediaCodec.BufferInfo()
            var sampleOffset = 0
            var inputDone = false
            var outputDone = false

            while (!outputDone) {
                if (!inputDone) {
                    val inIdx = encoder.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = encoder.getInputBuffer(inIdx) ?: continue
                        inBuf.clear()
                        if (sampleOffset >= pcmMono.size) {
                            encoder.queueInputBuffer(
                                inIdx,
                                0,
                                0,
                                (sampleOffset.toLong() * 1_000_000L) / sampleRate,
                                MediaCodec.BUFFER_FLAG_END_OF_STREAM
                            )
                            inputDone = true
                        } else {
                            val maxShorts = inBuf.remaining() / 2
                            val count = minOf(maxShorts, pcmMono.size - sampleOffset)
                            val ptsUs = (sampleOffset.toLong() * 1_000_000L) / sampleRate
                            inBuf.order(ByteOrder.LITTLE_ENDIAN)
                            for (i in 0 until count) {
                                inBuf.putShort(pcmMono[sampleOffset + i])
                            }
                            sampleOffset += count
                            encoder.queueInputBuffer(inIdx, 0, count * 2, ptsUs, 0)
                            onProgress((sampleOffset.toFloat() / pcmMono.size.coerceAtLeast(1)).coerceIn(0f, 1f))
                        }
                    }
                }

                val outIdx = encoder.dequeueOutputBuffer(bufferInfo, 10_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        if (!muxerStarted) {
                            trackIndex = muxer.addTrack(encoder.outputFormat)
                            muxer.start()
                            muxerStarted = true
                        }
                    }
                    outIdx >= 0 -> {
                        val encodedBuf = encoder.getOutputBuffer(outIdx)
                        if (encodedBuf != null && (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 && bufferInfo.size > 0 && muxerStarted) {
                            encodedBuf.position(bufferInfo.offset)
                            encodedBuf.limit(bufferInfo.offset + bufferInfo.size)
                            muxer.writeSampleData(trackIndex, encodedBuf, bufferInfo)
                        }
                        encoder.releaseOutputBuffer(outIdx, false)
                        if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }
        } finally {
            runCatching {
                if (muxerStarted) muxer?.stop()
                muxer?.release()
            }
            runCatching {
                encoder.stop()
                encoder.release()
            }
        }
    }

    companion object {
        /**
         * Fast structural check without loading the audio data: the file must be a RIFF/WAVE
         * with an fmt chunk and a non-empty data chunk fully contained in the file.
         * Detects missing, empty, truncated and incomplete WAV files.
         */
        fun isValidWavFile(file: File): Boolean {
            if (!file.isFile || file.length() <= 44L) return false
            return try {
                RandomAccessFile(file, "r").use { raf ->
                    val len = raf.length()
                    if (len < 44L) return@use false
                    val header = ByteArray(12)
                    raf.readFully(header)
                    if (String(header, 0, 4, Charsets.US_ASCII) != "RIFF" ||
                        String(header, 8, 4, Charsets.US_ASCII) != "WAVE"
                    ) return@use false
                    var pos = 12L
                    var foundFmt = false
                    while (pos + 8 <= len) {
                        raf.seek(pos)
                        val chunkHeader = ByteArray(8)
                        raf.readFully(chunkHeader)
                        val id = String(chunkHeader, 0, 4, Charsets.US_ASCII)
                        val size = ByteBuffer.wrap(chunkHeader).order(ByteOrder.LITTLE_ENDIAN)
                            .getInt(4).toLong() and 0xFFFFFFFFL
                        val bodyStart = pos + 8
                        if (id == "fmt ") {
                            if (size < 16L || bodyStart + size > len) return@use false
                            foundFmt = true
                        } else if (id == "data") {
                            return@use foundFmt && size >= 2L && bodyStart + size <= len
                        }
                        val next = bodyStart + size + (size and 1L)
                        if (next <= pos) return@use false
                        pos = next
                    }
                    false
                }
            } catch (_: Exception) {
                false
            }
        }

        fun parseWavPcm(bytes: ByteArray): DecodedWavPcm? {
            if (bytes.size < 44) return null
            if (bytes[0].toInt().toChar() != 'R' || bytes[1].toInt().toChar() != 'I' ||
                bytes[2].toInt().toChar() != 'F' || bytes[3].toInt().toChar() != 'F'
            ) return null

            var audioFormat = 1
            var channels = 1
            var sampleRate = 22050
            var bitsPerSample = 16
            var dataBytes: ByteArray? = null

            var pos = 12
            val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            while (pos + 8 <= bytes.size) {
                val id = String(bytes, pos, 4, Charsets.US_ASCII)
                val rawSize = bb.getInt(pos + 4).toLong() and 0xFFFFFFFFL
                val bodyStart = pos + 8
                val remaining = (bytes.size - bodyStart).coerceAtLeast(0).toLong()
                val clampedSize = minOf(rawSize, remaining).toInt()
                val bodyEnd = bodyStart + clampedSize
                when (id) {
                    "fmt " -> {
                        if (bodyEnd - bodyStart >= 16) {
                            var fmtTag = bb.getShort(bodyStart).toInt() and 0xFFFF
                            channels = (bb.getShort(bodyStart + 2).toInt() and 0xFFFF).coerceAtLeast(1)
                            sampleRate = bb.getInt(bodyStart + 4).coerceIn(8000, 96000)
                            bitsPerSample = (bb.getShort(bodyStart + 14).toInt() and 0xFFFF).coerceIn(8, 32)
                            if (fmtTag == 0xFFFE && bodyEnd - bodyStart >= 26) {
                                // WAVE_FORMAT_EXTENSIBLE stores the real sub-format tag in bytes 24..25
                                fmtTag = bb.getShort(bodyStart + 24).toInt() and 0xFFFF
                            }
                            audioFormat = fmtTag
                        }
                    }
                    "data" -> {
                        dataBytes = bytes.copyOfRange(bodyStart, bodyEnd)
                    }
                }
                val nextPos = bodyStart.toLong() + rawSize + (rawSize and 1L)
                if (nextPos >= bytes.size.toLong() || nextPos <= pos.toLong()) break
                pos = nextPos.toInt()
            }

            if (audioFormat != 1 && audioFormat != 3) return null
            val raw = dataBytes ?: return null
            val shorts = when (bitsPerSample) {
                8 -> ShortArray(raw.size) { i -> (((raw[i].toInt() and 0xFF) - 128) shl 8).toShort() }
                16 -> {
                    if (audioFormat != 1) return null
                    val count = raw.size / 2
                    val pcmBb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
                    ShortArray(count) { i -> pcmBb.getShort(i * 2) }
                }
                24 -> {
                    if (audioFormat != 1) return null
                    val count = raw.size / 3
                    ShortArray(count) { i ->
                        val o = i * 3
                        val lo = raw[o + 1].toInt() and 0xFF
                        val hi = raw[o + 2].toInt() shl 8
                        (hi or lo).toShort()
                    }
                }
                32 -> {
                    val count = raw.size / 4
                    val pcmBb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
                    if (audioFormat == 3) {
                        // IEEE 754 32-bit float [-1.0, 1.0]
                        ShortArray(count) { i ->
                            val f = pcmBb.getFloat(i * 4)
                            val safe = if (f.isFinite()) f.coerceIn(-1f, 1f) else 0f
                            (safe * 32767f).toInt().toShort()
                        }
                    } else {
                        // 32-bit signed integer PCM
                        ShortArray(count) { i -> (pcmBb.getInt(i * 4) shr 16).toShort() }
                    }
                }
                else -> return null
            }
            return DecodedWavPcm(shorts, sampleRate, channels)
        }

        fun downmixToMono(samples: ShortArray, channels: Int): ShortArray {
            if (channels <= 1) return samples
            val frames = samples.size / channels
            return ShortArray(frames) { f ->
                var sum = 0
                for (c in 0 until channels) {
                    sum += samples[f * channels + c].toInt()
                }
                (sum / channels).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }

        fun resampleLinear(input: ShortArray, srcRate: Int, dstRate: Int): ShortArray {
            if (input.isEmpty() || srcRate == dstRate || srcRate <= 0) return input
            val outSize = ((input.size.toLong() * dstRate) / srcRate).toInt().coerceAtLeast(1)
            val ratio = srcRate.toDouble() / dstRate.toDouble()
            return ShortArray(outSize) { i ->
                val srcPos = i * ratio
                val idx0 = floor(srcPos).toInt().coerceIn(0, input.lastIndex)
                val idx1 = (idx0 + 1).coerceIn(0, input.lastIndex)
                val frac = srcPos - idx0
                val v = input[idx0] * (1.0 - frac) + input[idx1] * frac
                v.toInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            }
        }

        /**
         * Scans a synthesized WAV file in 10ms energy buckets to locate where speech
         * actually begins and ends (trimming TTS engine leading/trailing silence padding).
         * Returns Pair(activeStartMs, activeEndMs) or null if file cannot be parsed.
         */
        fun detectActiveSpeechWindowMs(wavFile: File): Pair<Long, Long>? {
            if (!wavFile.exists() || wavFile.length() <= 44) return null
            val decoded = parseWavPcm(wavFile.readBytes()) ?: return null
            val mono = downmixToMono(decoded.samples, decoded.channels)
            if (mono.isEmpty() || decoded.sampleRate <= 0) return null

            val totalMs = ((mono.size * 1000L) / decoded.sampleRate).coerceAtLeast(100L)
            val bucketSamples = (decoded.sampleRate / 100).coerceAtLeast(32) // 10ms window
            val numBuckets = (mono.size + bucketSamples - 1) / bucketSamples
            if (numBuckets <= 2) return 0L to totalMs

            val bucketPeak = IntArray(numBuckets)
            var globalMaxPeak = 0
            for (b in 0 until numBuckets) {
                val start = b * bucketSamples
                val end = (start + bucketSamples).coerceAtMost(mono.size)
                var peak = 0
                for (i in start until end) {
                    val v = kotlin.math.abs(mono[i].toInt())
                    if (v > peak) peak = v
                }
                bucketPeak[b] = peak
                if (peak > globalMaxPeak) globalMaxPeak = peak
            }

            if (globalMaxPeak < 120) return 0L to totalMs
            val threshold = (globalMaxPeak * 0.055f).toInt().coerceIn(140, 900)

            var firstActiveBucket = 0
            while (firstActiveBucket < numBuckets && bucketPeak[firstActiveBucket] < threshold) {
                firstActiveBucket++
            }
            var lastActiveBucket = numBuckets - 1
            while (lastActiveBucket > firstActiveBucket && bucketPeak[lastActiveBucket] < threshold) {
                lastActiveBucket--
            }

            val startMs = ((firstActiveBucket * 10L) - 15L).coerceIn(0L, (totalMs - 80L).coerceAtLeast(0L))
            val endMs = (((lastActiveBucket + 1) * 10L) + 25L).coerceIn((startMs + 80L).coerceAtMost(totalMs), totalMs)
            return startMs to endMs
        }
    }
}
