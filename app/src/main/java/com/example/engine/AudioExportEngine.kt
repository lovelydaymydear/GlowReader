package com.example.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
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
 * Converts one or more synthesized chapter audio files (.m4a, .mp3, or .wav) into compact
 * voice-optimized .m4a (AAC-LC 24 kHz, 64 kbps mono) or .mp3 (MPEG-2 Layer III 24 kHz, 64 kbps CBR mono),
 * writing directly to user-selected SAF destination URIs.
 *
 * When source chapter(s) are already cached as .m4a (or .mp3 for single-file MP3 export),
 * this performs an instant copy / MP4 remux with zero re-encoding and zero quality loss.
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
            val invalidFile = wavFiles.firstOrNull { !isValidAudioFile(it) }
            if (invalidFile != null) {
                return@withContext Result.failure(
                    IllegalStateException("Arquivo de áudio ausente, vazio ou inválido: ${invalidFile.name}")
                )
            }

            onProgress(0.05f)

            // Fast path 1: instant copy for single cached file already in target format.
            if (wavFiles.size == 1) {
                val src = wavFiles.first()
                val ext = src.extension.lowercase()
                if (format == AudioExportFormat.M4A && (ext == "m4a" || ext == "mp4")) {
                    context.contentResolver.openOutputStream(targetUri)?.use { out ->
                        src.inputStream().use { inp -> inp.copyTo(out, bufferSize = 64 * 1024) }
                    } ?: return@withContext Result.failure(
                        IllegalStateException("Não foi possível abrir o arquivo M4A para gravação.")
                    )
                    onProgress(1f)
                    return@withContext Result.success(Unit)
                }
                if (format == AudioExportFormat.MP3 && ext == "mp3") {
                    context.contentResolver.openOutputStream(targetUri)?.use { out ->
                        src.inputStream().use { inp -> inp.copyTo(out, bufferSize = 64 * 1024) }
                    } ?: return@withContext Result.failure(
                        IllegalStateException("Não foi possível abrir o arquivo MP3 para gravação.")
                    )
                    onProgress(1f)
                    return@withContext Result.success(Unit)
                }
            }

            // Fast path 2: lossless MP4/M4A remux concatenation when all chapters are .m4a.
            if (format == AudioExportFormat.M4A && wavFiles.size > 1 &&
                wavFiles.all { it.extension.equals("m4a", ignoreCase = true) || it.extension.equals("mp4", ignoreCase = true) }
            ) {
                val tempM4a = File(context.cacheDir, "remux_${System.nanoTime()}.m4a")
                try {
                    val remuxOk = concatenateM4aFilesLossless(wavFiles, tempM4a) { p ->
                        onProgress(0.05f + p * 0.80f)
                    }
                    if (remuxOk && isValidM4aFile(tempM4a)) {
                        context.contentResolver.openOutputStream(targetUri)?.use { out ->
                            tempM4a.inputStream().use { inp -> inp.copyTo(out, bufferSize = 64 * 1024) }
                        } ?: return@withContext Result.failure(
                            IllegalStateException("Não foi possível abrir o arquivo M4A para gravação.")
                        )
                        onProgress(1f)
                        return@withContext Result.success(Unit)
                    }
                } finally {
                    tempM4a.delete()
                }
            }

            val targetRate = TARGET_VOICE_SAMPLE_RATE
            val combinedPcm = mergeAndResampleAudioToMono(wavFiles, targetRate)
            if (combinedPcm.isEmpty()) {
                return@withContext Result.failure(IllegalStateException("Os arquivos de áudio estão vazios."))
            }
            onProgress(0.25f)

            when (format) {
                AudioExportFormat.MP3 -> {
                    context.contentResolver.openOutputStream(targetUri)?.use { out ->
                        Mp3Encoder().encodePcm24kToMp364k(
                            pcmMono24000 = combinedPcm,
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
                        encodeMonoToM4a(combinedPcm, targetRate, tempM4a, VOICE_AAC_BITRATE) { encProg ->
                            onProgress(0.25f + encProg * 0.65f)
                        }
                        context.contentResolver.openOutputStream(targetUri)?.use { out ->
                            tempM4a.inputStream().use { inp -> inp.copyTo(out, bufferSize = 64 * 1024) }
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

            chapters.forEachIndexed { idx, (chapterNum, chapterTitle, audioFile) ->
                onProgress(idx, chapters.size, chapterTitle)
                if (!isValidAudioFile(audioFile)) {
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
                    wavFiles = listOf(audioFile),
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

    private fun mergeAndResampleAudioToMono(files: List<File>, targetRate: Int): ShortArray {
        val chunks = ArrayList<ShortArray>(files.size)
        var totalSamples = 0
        val silenceGapSamples = (targetRate * 0.35f).toInt()

        files.forEachIndexed { idx, file ->
            if (!file.exists()) return@forEachIndexed
            val resampled = decodeAudioFileToMonoPcm(file, targetRate) ?: return@forEachIndexed
            if (resampled.isEmpty()) return@forEachIndexed
            chunks.add(resampled)
            totalSamples += resampled.size
            if (idx < files.lastIndex) {
                totalSamples += silenceGapSamples
            }
        }
        if (totalSamples == 0) return ShortArray(0)
        val out = ShortArray(totalSamples)
        var cursor = 0
        chunks.forEachIndexed { idx, chunk ->
            System.arraycopy(chunk, 0, out, cursor, chunk.size)
            cursor += chunk.size
            if (idx < chunks.lastIndex) {
                cursor += silenceGapSamples
            }
        }
        return out
    }

    private fun encodeMonoToM4a(
        pcmMono: ShortArray,
        sampleRate: Int,
        outFile: File,
        bitrate: Int = VOICE_AAC_BITRATE,
        onProgress: (Float) -> Unit
    ) {
        val mime = MediaFormat.MIMETYPE_AUDIO_AAC
        val format = MediaFormat.createAudioFormat(mime, sampleRate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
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
        const val TARGET_VOICE_SAMPLE_RATE = 24_000
        const val VOICE_AAC_BITRATE = 64_000

        /**
         * Returns true if [file] is a valid cached/exportable audio file (.m4a, .mp3, or .wav).
         */
        fun isValidAudioFile(file: File): Boolean {
            if (!file.isFile) return false
            val ext = file.extension.lowercase()
            return when (ext) {
                "m4a", "mp4" -> isValidM4aFile(file)
                "mp3" -> isValidMp3File(file)
                else -> isValidWavFile(file)
            }
        }

        fun isValidM4aFile(file: File): Boolean {
            if (!file.isFile || file.length() < 256L) return false
            return try {
                RandomAccessFile(file, "r").use { raf ->
                    val header = ByteArray(12)
                    if (raf.read(header) < 12) return@use false
                    String(header, 4, 4, Charsets.US_ASCII) == "ftyp"
                }
            } catch (_: Exception) {
                false
            }
        }

        fun isValidMp3File(file: File): Boolean {
            if (!file.isFile || file.length() < 128L) return false
            return try {
                RandomAccessFile(file, "r").use { raf ->
                    val header = ByteArray(4)
                    if (raf.read(header) < 3) return@use false
                    val isId3 = header[0] == 'I'.code.toByte() &&
                        header[1] == 'D'.code.toByte() &&
                        header[2] == '3'.code.toByte()
                    val isSync = (header[0].toInt() and 0xFF) == 0xFF &&
                        (header[1].toInt() and 0xE0) == 0xE0
                    isId3 || isSync
                }
            } catch (_: Exception) {
                false
            }
        }

        /**
         * Fast duration reader supporting .wav headers (O(1)) and .m4a/.mp3 containers via MediaMetadataRetriever.
         */
        fun readAudioDurationSecondsFast(filePath: String): Float {
            val f = File(filePath)
            if (!f.exists() || f.length() <= 44L) return 0f
            val ext = f.extension.lowercase()
            if (ext == "wav") {
                return try {
                    RandomAccessFile(f, "r").use { raf ->
                        val header = ByteArray(44)
                        if (raf.read(header) < 44) return@use 0f
                        val riff = String(header, 0, 4, Charsets.US_ASCII)
                        val wave = String(header, 8, 4, Charsets.US_ASCII)
                        if (riff != "RIFF" || wave != "WAVE") return@use 0f
                        val byteRate = (header[28].toInt() and 0xFF) or
                            ((header[29].toInt() and 0xFF) shl 8) or
                            ((header[30].toInt() and 0xFF) shl 16) or
                            ((header[31].toInt() and 0xFF) shl 24)
                        if (byteRate <= 0) return@use 0f
                        val dataBytes = (f.length() - 44L).coerceAtLeast(0L)
                        dataBytes.toFloat() / byteRate.toFloat()
                    }
                } catch (_: Exception) {
                    0f
                }
            }
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(filePath)
                val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                    ?.toLongOrNull() ?: 0L
                if (durMs > 0L) durMs / 1000f else 0f
            } catch (_: Exception) {
                0f
            } finally {
                runCatching { retriever.release() }
            }
        }

        /**
         * Encodes a 24 kHz mono ShortArray directly to an AAC-LC .m4a file (64 kbps default)
         * using hardware-accelerated Android MediaCodec + MediaMuxer.
         */
        fun encodePcmToM4aFile(
            pcmMono: ShortArray,
            sampleRate: Int,
            outFile: File,
            bitrate: Int = VOICE_AAC_BITRATE,
            onProgress: (Float) -> Unit = {}
        ): Boolean {
            if (pcmMono.isEmpty() || sampleRate <= 0) return false
            val tmpFile = File(outFile.parentFile ?: outFile.absoluteFile.parentFile, "${outFile.name}.tmp")
            val mime = MediaFormat.MIMETYPE_AUDIO_AAC
            val format = MediaFormat.createAudioFormat(mime, sampleRate, 1).apply {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                setInteger(MediaFormat.KEY_BIT_RATE, bitrate)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 16384)
            }
            var encoder: MediaCodec? = null
            var muxer: MediaMuxer? = null
            var muxerStarted = false
            var trackIndex = -1
            return try {
                encoder = MediaCodec.createEncoderByType(mime)
                encoder.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
                encoder.start()
                tmpFile.parentFile?.mkdirs()
                muxer = MediaMuxer(tmpFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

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
                            val ptsUs = (sampleOffset.toLong() * 1_000_000L) / sampleRate
                            if (sampleOffset >= pcmMono.size) {
                                encoder.queueInputBuffer(
                                    inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                )
                                inputDone = true
                            } else {
                                val maxShorts = inBuf.remaining() / 2
                                val count = minOf(maxShorts, pcmMono.size - sampleOffset)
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
                            if (encodedBuf != null &&
                                (bufferInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) == 0 &&
                                bufferInfo.size > 0 &&
                                muxerStarted
                            ) {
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
                runCatching {
                    if (muxerStarted) muxer.stop()
                    muxer.release()
                }
                muxer = null
                runCatching {
                    encoder.stop()
                    encoder.release()
                }
                encoder = null
                if (!isValidM4aFile(tmpFile)) {
                    runCatching { tmpFile.delete() }
                    return false
                }
                if (outFile.exists()) outFile.delete()
                if (!tmpFile.renameTo(outFile)) {
                    tmpFile.copyTo(outFile, overwrite = true)
                    tmpFile.delete()
                }
                isValidM4aFile(outFile)
            } catch (_: Exception) {
                runCatching { if (muxerStarted) muxer?.stop() }
                runCatching { muxer?.release() }
                runCatching { encoder?.stop() }
                runCatching { encoder?.release() }
                runCatching { tmpFile.delete() }
                false
            }
        }

        /**
         * Losslessly concatenates multiple .m4a files with matching AAC audio format via
         * MediaExtractor + MediaMuxer (zero re-encoding, near-instant export).
         */
        fun concatenateM4aFilesLossless(
            inputs: List<File>,
            outFile: File,
            onProgress: (Float) -> Unit = {}
        ): Boolean {
            if (inputs.isEmpty()) return false
            if (inputs.size == 1) {
                inputs.first().copyTo(outFile, overwrite = true)
                onProgress(1f)
                return isValidM4aFile(outFile)
            }
            var muxer: MediaMuxer? = null
            var muxerStarted = false
            return try {
                var baseSampleRate = -1
                var baseChannels = -1
                var baseMime: String? = null
                var outTrack = -1
                var ptsOffsetUs = 0L
                val sampleBuf = ByteBuffer.allocateDirect(64 * 1024)
                val info = MediaCodec.BufferInfo()

                inputs.forEachIndexed { fileIdx, file ->
                    val extractor = MediaExtractor()
                    try {
                        extractor.setDataSource(file.absolutePath)
                        var audioTrack = -1
                        var fmt: MediaFormat? = null
                        for (t in 0 until extractor.trackCount) {
                            val tf = extractor.getTrackFormat(t)
                            val mime = tf.getString(MediaFormat.KEY_MIME).orEmpty()
                            if (mime.startsWith("audio/")) {
                                audioTrack = t
                                fmt = tf
                                break
                            }
                        }
                        if (audioTrack < 0 || fmt == null) return false
                        val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                        val sr = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else -1
                        val ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else -1
                        if (fileIdx == 0) {
                            baseMime = mime
                            baseSampleRate = sr
                            baseChannels = ch
                            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                            outTrack = muxer!!.addTrack(fmt)
                            muxer!!.start()
                            muxerStarted = true
                        } else if (mime != baseMime || sr != baseSampleRate || ch != baseChannels) {
                            return false
                        }

                        extractor.selectTrack(audioTrack)
                        var lastPtsUs = 0L
                        while (true) {
                            sampleBuf.clear()
                            val size = extractor.readSampleData(sampleBuf, 0)
                            if (size < 0) break
                            val sampleTimeUs = extractor.sampleTime.coerceAtLeast(0L)
                            lastPtsUs = maxOf(lastPtsUs, sampleTimeUs)
                            info.offset = 0
                            info.size = size
                            info.presentationTimeUs = ptsOffsetUs + sampleTimeUs
                            info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                                MediaCodec.BUFFER_FLAG_KEY_FRAME
                            } else 0
                            muxer!!.writeSampleData(outTrack, sampleBuf, info)
                            extractor.advance()
                        }
                        val trackDurUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) {
                            fmt.getLong(MediaFormat.KEY_DURATION)
                        } else {
                            lastPtsUs + 21_000L
                        }
                        ptsOffsetUs += maxOf(trackDurUs, lastPtsUs + 21_000L)
                        onProgress((fileIdx + 1).toFloat() / inputs.size)
                    } finally {
                        runCatching { extractor.release() }
                    }
                }
                true
            } catch (_: Exception) {
                false
            } finally {
                runCatching { if (muxerStarted) muxer?.stop() }
                runCatching { muxer?.release() }
            }
        }

        /**
         * Decodes .wav, .m4a, or .mp3 into a mono ShortArray resampled to [targetRate].
         */
        fun decodeAudioFileToMonoPcm(file: File, targetRate: Int = TARGET_VOICE_SAMPLE_RATE): ShortArray? {
            if (!file.exists()) return null
            if (file.extension.equals("wav", ignoreCase = true)) {
                val decoded = parseWavPcm(runCatching { file.readBytes() }.getOrNull() ?: return null) ?: return null
                val mono = downmixToMono(decoded.samples, decoded.channels)
                return resampleLinear(mono, decoded.sampleRate, targetRate)
            }
            val extractor = MediaExtractor()
            var decoder: MediaCodec? = null
            return try {
                extractor.setDataSource(file.absolutePath)
                var audioTrack = -1
                var format: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val f = extractor.getTrackFormat(i)
                    val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/")) {
                        audioTrack = i
                        format = f
                        break
                    }
                }
                if (audioTrack < 0 || format == null) return null
                val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
                var srcRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else targetRate
                var srcChannels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1

                extractor.selectTrack(audioTrack)
                decoder = MediaCodec.createDecoderByType(mime)
                decoder.configure(format, null, null, 0)
                decoder.start()

                val pcmChunks = ArrayList<ShortArray>()
                var totalFrames = 0
                val info = MediaCodec.BufferInfo()
                var inputDone = false
                var outputDone = false
                while (!outputDone) {
                    if (!inputDone) {
                        val inIdx = decoder.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = decoder.getInputBuffer(inIdx) ?: continue
                            val sampleSize = extractor.readSampleData(inBuf, 0)
                            if (sampleSize < 0) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime.coerceAtLeast(0L), 0)
                                extractor.advance()
                            }
                        }
                    }
                    val outIdx = decoder.dequeueOutputBuffer(info, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = decoder.outputFormat
                            if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) srcRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) srcChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        }
                        outIdx >= 0 -> {
                            val outBuf = decoder.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size >= 2) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                outBuf.order(ByteOrder.LITTLE_ENDIAN)
                                val shortCount = info.size / 2
                                val ch = srcChannels.coerceAtLeast(1)
                                val frameCount = shortCount / ch
                                val monoChunk = ShortArray(frameCount)
                                if (ch == 1) {
                                    for (i in 0 until frameCount) monoChunk[i] = outBuf.short
                                } else {
                                    for (i in 0 until frameCount) {
                                        var sum = 0
                                        for (c in 0 until ch) sum += outBuf.short.toInt()
                                        monoChunk[i] = (sum / ch).toShort()
                                    }
                                }
                                pcmChunks.add(monoChunk)
                                totalFrames += frameCount
                            }
                            decoder.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) outputDone = true
                        }
                    }
                }
                if (totalFrames == 0) return null
                val combined = ShortArray(totalFrames)
                var pos = 0
                for (c in pcmChunks) {
                    System.arraycopy(c, 0, combined, pos, c.size)
                    pos += c.size
                }
                resampleLinear(combined, srcRate, targetRate)
            } catch (_: Exception) {
                null
            } finally {
                runCatching { decoder?.stop() }
                runCatching { decoder?.release() }
                runCatching { extractor.release() }
            }
        }

        /**
         * Fast 2:1 anti-aliased decimation from 48 kHz mono PCM16 bytes to 24 kHz mono ShortArray.
         */
        fun downsample48kBytesTo24kShorts(pcm48kBytes: ByteArray): ShortArray {
            val total48Samples = pcm48kBytes.size / 2
            val outLen = total48Samples / 2
            if (outLen <= 0) return ShortArray(0)
            val bb = ByteBuffer.wrap(pcm48kBytes).order(ByteOrder.LITTLE_ENDIAN)
            val out = ShortArray(outLen)
            for (i in 0 until outLen) {
                val s0 = bb.getShort(i * 4).toInt()
                val s1 = bb.getShort(i * 4 + 2).toInt()
                out[i] = ((s0 + s1) / 2).toShort()
            }
            return out
        }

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
