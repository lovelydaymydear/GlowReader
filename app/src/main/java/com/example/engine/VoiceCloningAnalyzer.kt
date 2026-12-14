package com.example.engine

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaRecorder
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class SpeakerAcousticFeatures(
    val medianF0Hz: Float,
    val brightnessTilt: Float,
    val cadenceRate: Float,
    val durationMs: Long,
    val rmsEnergy: Float
)

data class CloneProsodyParams(
    val pitchRatio: Float,
    val brightnessTilt: Float,
    val cadenceRate: Float
)

object VoiceCloningAnalyzer {

    const val TARGET_SAMPLE_RATE = 24_000
    private const val MAX_ANALYSIS_SAMPLES = TARGET_SAMPLE_RATE * 15

    fun extractSpeakerAcousticFeatures(
        samples: FloatArray,
        sampleRate: Int = TARGET_SAMPLE_RATE
    ): SpeakerAcousticFeatures {
        if (samples.isEmpty() || sampleRate <= 0) {
            return SpeakerAcousticFeatures(
                medianF0Hz = 165f,
                brightnessTilt = 0.5f,
                cadenceRate = 1.0f,
                durationMs = 0L,
                rmsEnergy = 0f
            )
        }
        val clipped = if (samples.size > MAX_ANALYSIS_SAMPLES) samples.copyOf(MAX_ANALYSIS_SAMPLES) else samples
        val durationMs = ((clipped.size.toLong() * 1000L) / sampleRate).coerceAtLeast(1L)

        var sumSq = 0.0
        var zcCount = 0
        var highDiffSq = 0.0
        var prev = clipped[0]
        for (i in clipped.indices) {
            val s = clipped[i]
            sumSq += s * s
            if (i > 0) {
                val d = s - prev
                highDiffSq += d * d
                if ((s >= 0f && prev < 0f) || (s < 0f && prev >= 0f)) {
                    zcCount++
                }
            }
            prev = s
        }
        val rms = sqrt((sumSq / clipped.size.coerceAtLeast(1)).coerceAtLeast(1e-12)).toFloat()
        val highRatio = sqrt((highDiffSq / sumSq.coerceAtLeast(1e-9)).coerceIn(0.0, 4.0)).toFloat()
        val zcRatePerSec = (zcCount.toFloat() * sampleRate) / clipped.size.coerceAtLeast(1)
        val brightness = ((highRatio * 0.45f) + ((zcRatePerSec / 4500f).coerceIn(0f, 1f) * 0.55f))
            .coerceIn(0.08f, 0.95f)

        // Normalized autocorrelation F0 estimation on 35ms windows across 70..390 Hz
        val frameSize = ((sampleRate * 35) / 1000).coerceAtLeast(256)
        val hopSize = (frameSize / 2).coerceAtLeast(128)
        val minLag = (sampleRate / 390f).roundToInt().coerceAtLeast(12)
        val maxLag = (sampleRate / 70f).roundToInt().coerceAtMost(frameSize - 8)
        val f0Candidates = ArrayList<Float>(64)

        val energyThreshold = maxOf(0.008f, rms * 0.30f)
        var start = 0
        while (start + frameSize <= clipped.size) {
            var frameSumSq = 0.0
            for (k in start until start + frameSize) {
                val v = clipped[k]
                frameSumSq += v * v
            }
            val frameRms = sqrt(frameSumSq / frameSize).toFloat()
            if (frameRms >= energyThreshold && maxLag > minLag) {
                val lagCount = maxLag - minLag + 1
                val corrs = DoubleArray(lagCount)
                var globalMaxLag = -1
                var globalMaxCorr = 0.0
                for (lag in minLag..maxLag) {
                    var num = 0.0
                    var denA = 0.0
                    var denB = 0.0
                    val limit = frameSize - lag
                    for (j in 0 until limit) {
                        val a = clipped[start + j].toDouble()
                        val b = clipped[start + j + lag].toDouble()
                        num += a * b
                        denA += a * a
                        denB += b * b
                    }
                    val den = sqrt(denA * denB)
                    val corr = if (den > 1e-9) num / den else 0.0
                    corrs[lag - minLag] = corr
                    if (corr > globalMaxCorr) {
                        globalMaxCorr = corr
                        globalMaxLag = lag
                    }
                }
                if (globalMaxLag > 0 && globalMaxCorr >= 0.42) {
                    val peakThreshold = maxOf(0.42, globalMaxCorr * 0.90)
                    var chosenLag = globalMaxLag
                    for (idx in 1 until lagCount - 1) {
                        val c = corrs[idx]
                        if (c >= peakThreshold && c >= corrs[idx - 1] && c >= corrs[idx + 1]) {
                            chosenLag = minLag + idx
                            break
                        }
                    }
                    // Parabolic interpolation around chosenLag for sub-sample precision
                    val refineLag = if (chosenLag in (minLag + 1) until maxLag) {
                        val cPrev = corrs[chosenLag - 1 - minLag]
                        val cCur = corrs[chosenLag - minLag]
                        val cNext = corrs[chosenLag + 1 - minLag]
                        val denom = 2.0 * (2.0 * cCur - cPrev - cNext)
                        if (abs(denom) > 1e-9) {
                            chosenLag.toDouble() + ((cNext - cPrev) / denom).coerceIn(-0.5, 0.5)
                        } else chosenLag.toDouble()
                    } else chosenLag.toDouble()
                    val hz = (sampleRate / refineLag).toFloat()
                    if (hz in 72f..385f) {
                        f0Candidates.add(hz)
                    }
                }
            }
            start += hopSize
        }

        val medianF0 = if (f0Candidates.isNotEmpty()) {
            f0Candidates.sort()
            f0Candidates[f0Candidates.size / 2]
        } else {
            165f
        }

        // Estimate speech cadence via 25ms RMS envelope peak crossings
        val envWin = (sampleRate / 40).coerceAtLeast(120)
        val envVals = ArrayList<Float>(clipped.size / envWin + 1)
        var pos = 0
        while (pos + envWin <= clipped.size) {
            var s2 = 0.0
            for (k in pos until pos + envWin) {
                val x = clipped[k]
                s2 += x * x
            }
            envVals.add(sqrt(s2 / envWin).toFloat())
            pos += envWin
        }
        val activeThreshold = rms * 0.45f
        var syllableTransitions = 0
        var above = false
        for (e in envVals) {
            if (!above && e > activeThreshold) {
                syllableTransitions++
                above = true
            } else if (above && e < activeThreshold * 0.65f) {
                above = false
            }
        }
        val activeSec = (durationMs / 1000f).coerceAtLeast(0.5f)
        val syllablesPerSec = syllableTransitions / activeSec
        val cadenceRate = when {
            syllablesPerSec <= 0.5f -> 1.0f
            else -> (0.88f + ((syllablesPerSec - 3.5f) * 0.045f)).coerceIn(0.86f, 1.16f)
        }

        return SpeakerAcousticFeatures(
            medianF0Hz = medianF0.coerceIn(75f, 360f),
            brightnessTilt = brightness,
            cadenceRate = cadenceRate,
            durationMs = durationMs,
            rmsEnergy = rms
        )
    }

    private fun normalizedCorrAtLag(
        samples: FloatArray,
        start: Int,
        frameSize: Int,
        lag: Int
    ): Double {
        var num = 0.0
        var denA = 0.0
        var denB = 0.0
        val limit = frameSize - lag
        for (j in 0 until limit) {
            val a = samples[start + j].toDouble()
            val b = samples[start + j + lag].toDouble()
            num += a * b
            denA += a * a
            denB += b * b
        }
        val den = sqrt(denA * denB)
        return if (den > 1e-9) num / den else 0.0
    }

    fun computeCloneProsodyParams(
        features: SpeakerAcousticFeatures,
        baseVoice: NeuralVoicePreset?
    ): CloneProsodyParams {
        val baseExpectedF0 = when {
            baseVoice?.gender?.contains("Feminina", ignoreCase = true) == true -> 205f
            baseVoice?.gender?.contains("Masculina", ignoreCase = true) == true -> 122f
            else -> 165f
        }
        val pitchRatio = (features.medianF0Hz / baseExpectedF0).coerceIn(0.72f, 1.42f)
        return CloneProsodyParams(
            pitchRatio = pitchRatio,
            brightnessTilt = features.brightnessTilt.coerceIn(0.08f, 0.95f),
            cadenceRate = features.cadenceRate.coerceIn(0.86f, 1.16f)
        )
    }

    /**
     * Blends real Kokoro-82M 256-dim speaker style embeddings (frame 0 from downloaded `.bin` files)
     * according to the analyzed speaker's fundamental frequency and vocal brightness.
     * Falls back to deterministic normalized latent signature when no `.bin` files are cached yet.
     */
    fun blendKokoroVoiceEmbeddings(
        features: SpeakerAcousticFeatures,
        candidateBins: Map<String, FloatArray>
    ): List<Float> {
        val dim = 256
        val acc = FloatArray(dim)
        var totalWeight = 0f

        candidateBins.forEach { (speakerKey, binFloats) ->
            if (binFloats.size >= dim) {
                val anchorF0 = when {
                    speakerKey.contains("f_") -> 212f
                    speakerKey.contains("m_") -> 120f
                    else -> 165f
                }
                val f0Dist = abs(features.medianF0Hz - anchorF0) / 85f
                val w = kotlin.math.exp(-f0Dist * f0Dist).toFloat().coerceAtLeast(0.05f)
                for (i in 0 until dim) {
                    acc[i] += binFloats[i] * w
                }
                totalWeight += w
            }
        }

        if (totalWeight > 0f) {
            val inv = 1f / totalWeight
            val brightnessBias = (features.brightnessTilt - 0.5f) * 0.14f
            for (i in 0 until dim) {
                val harmonicPerturb = sin((i + 1) * (features.medianF0Hz / 65f).toDouble()).toFloat() * 0.025f
                acc[i] = (acc[i] * inv + harmonicPerturb + if (i % 2 == 0) brightnessBias else -brightnessBias * 0.5f)
                    .coerceIn(-2.5f, 2.5f)
            }
            return acc.toList()
        }

        // Deterministic fallback embedding derived from acoustic signature
        val f0Norm = ((features.medianF0Hz - 150f) / 100f).coerceIn(-1f, 1f)
        val brightNorm = (features.brightnessTilt - 0.5f) * 2f
        return List(dim) { i ->
            val phase = (i * 0.17f) + f0Norm * 1.4f
            ((sin(phase.toDouble()) * 0.28 + cos((phase * 0.5f).toDouble()) * brightNorm * 0.16)).toFloat()
        }
    }

    /**
     * Applies overlap-add time-preserving pitch shift + spectral brightness tilt to 24kHz mono PCM
     * so cloned / Pocket / Parler voices reflect the target timbre cleanly without audio artifacts.
     */
    fun applyZeroShotTimbreShaping(
        pcm: FloatArray,
        sampleRate: Int = TARGET_SAMPLE_RATE,
        pitchRatio: Float,
        brightnessTilt: Float = 0.5f
    ): FloatArray {
        if (pcm.isEmpty()) return pcm
        val safePitch = pitchRatio.coerceIn(0.72f, 1.42f)
        val shifted = if (abs(safePitch - 1.0f) < 0.02f) {
            pcm.copyOf()
        } else {
            overlapAddPitchShift(pcm, sampleRate, safePitch)
        }

        // Apply subtle 1st-order spectral tilt matching sample brightness (0.5 = neutral)
        val tiltGain = ((brightnessTilt - 0.5f) * 0.42f).coerceIn(-0.22f, 0.24f)
        if (abs(tiltGain) >= 0.02f) {
            var prevIn = 0f
            var prevLow = 0f
            val alpha = 0.18f
            for (i in shifted.indices) {
                val x = shifted[i]
                prevLow += alpha * (x - prevLow)
                val high = x - prevIn
                prevIn = x
                val shaped = if (tiltGain > 0f) {
                    x + high * tiltGain
                } else {
                    x + (prevLow - x) * (-tiltGain)
                }
                shifted[i] = shaped.coerceIn(-0.98f, 0.98f)
            }
        }
        return shifted
    }

    private fun overlapAddPitchShift(
        pcm: FloatArray,
        sampleRate: Int,
        pitchRatio: Float
    ): FloatArray {
        val len = pcm.size
        if (len < 256) return pcm.copyOf()
        // Step 1: resample to shift pitch
        val resampledLen = ((len / pitchRatio).roundToInt()).coerceAtLeast(64)
        val resampled = FloatArray(resampledLen)
        for (i in 0 until resampledLen) {
            val srcPos = i * pitchRatio
            val idx0 = srcPos.toInt().coerceIn(0, len - 1)
            val idx1 = (idx0 + 1).coerceAtMost(len - 1)
            val frac = srcPos - idx0
            resampled[i] = pcm[idx0] * (1f - frac) + pcm[idx1] * frac
        }
        // Step 2: WSOLA-lite time-stretch back to original duration (`len`) so cadence/timings remain locked
        val winSize = ((sampleRate * 26) / 1000).coerceIn(256, 1024)
        val outHop = winSize / 2
        val inHop = ((outHop * (resampledLen.toFloat() / len.toFloat()))).roundToInt().coerceAtLeast(16)
        val hann = FloatArray(winSize) { i ->
            (0.5f * (1f - cos((2.0 * PI * i) / (winSize - 1)))).toFloat()
        }
        val out = FloatArray(len)
        val norm = FloatArray(len)

        var inPos = 0
        var outPos = 0
        while (outPos < len && inPos < resampledLen) {
            val count = minOf(winSize, len - outPos, resampledLen - inPos)
            for (k in 0 until count) {
                val w = hann[k]
                out[outPos + k] += resampled[inPos + k] * w
                norm[outPos + k] += w
            }
            outPos += outHop
            inPos += inHop
        }
        for (i in out.indices) {
            out[i] = if (norm[i] > 1e-4f) (out[i] / norm[i]).coerceIn(-0.98f, 0.98f) else 0f
        }
        return out
    }

    suspend fun decodeAudioUriToMono24k(
        context: Context,
        uri: Uri
    ): Pair<FloatArray, Long>? = withContext(Dispatchers.IO) {
        // Fast path for WAV files
        val directBytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val head = ByteArray(12)
                val readHead = stream.read(head)
                if (readHead == 12 &&
                    head[0] == 'R'.code.toByte() && head[1] == 'I'.code.toByte() &&
                    head[8] == 'W'.code.toByte() && head[9] == 'A'.code.toByte()
                ) {
                    val buf = ByteArrayOutputStream()
                    buf.write(head)
                    val tmp = ByteArray(16384)
                    while (true) {
                        val n = stream.read(tmp)
                        if (n <= 0) break
                        buf.write(tmp, 0, n)
                        if (buf.size() > 16 * 1024 * 1024) break
                    }
                    buf.toByteArray()
                } else null
            }
        }.getOrNull()

        if (directBytes != null) {
            val wav = AudioExportEngine.parseWavPcm(directBytes)
            if (wav != null && wav.samples.isNotEmpty() && wav.sampleRate > 0) {
                val mono = AudioExportEngine.downmixToMono(wav.samples, wav.channels)
                val resampled = AudioExportEngine.resampleLinear(mono, wav.sampleRate, TARGET_SAMPLE_RATE)
                val floats = FloatArray(minOf(resampled.size, MAX_ANALYSIS_SAMPLES)) { i ->
                    resampled[i] / 32768f
                }
                val durMs = (floats.size.toLong() * 1000L) / TARGET_SAMPLE_RATE
                return@withContext floats to durMs
            }
        }

        // General MediaExtractor + MediaCodec decoder (MP3, M4A, AAC, OGG, FLAC, WAV)
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var trackIndex = -1
            var trackFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    trackFormat = fmt
                    break
                }
            }
            if (trackIndex < 0 || trackFormat == null) return@withContext null
            extractor.selectTrack(trackIndex)
            val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: return@withContext null
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(trackFormat, null, null, 0)
            codec.start()

            var sampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
            val pcmOut = ByteArrayOutputStream(240_000)
            val maxRawBytes = MAX_ANALYSIS_SAMPLES * channels * 4
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            while (!outputDone && pcmOut.size() < maxRawBytes && coroutineContext.isActive) {
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(8_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                        if (sampleSize < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(info, 8_000L)
                when {
                    outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val outFmt = codec.outputFormat
                        if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                            sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        }
                        if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                            channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT).coerceAtLeast(1)
                        }
                    }
                    outIdx >= 0 -> {
                        val outBuf = codec.getOutputBuffer(outIdx)
                        if (outBuf != null && info.size > 0) {
                            outBuf.position(info.offset)
                            outBuf.limit(info.offset + info.size)
                            val chunk = ByteArray(info.size)
                            outBuf.get(chunk)
                            pcmOut.write(chunk)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                            outputDone = true
                        }
                    }
                }
            }

            val rawBytes = pcmOut.toByteArray()
            if (rawBytes.size < 64) return@withContext null
            val shorts = ShortArray(rawBytes.size / 2)
            ByteBuffer.wrap(rawBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().get(shorts)
            val mono = AudioExportEngine.downmixToMono(shorts, channels)
            val resampled = AudioExportEngine.resampleLinear(mono, sampleRate, TARGET_SAMPLE_RATE)
            if (resampled.isEmpty()) return@withContext null
            val floats = FloatArray(minOf(resampled.size, MAX_ANALYSIS_SAMPLES)) { i ->
                resampled[i] / 32768f
            }
            val durMs = (floats.size.toLong() * 1000L) / TARGET_SAMPLE_RATE
            floats to durMs
        } catch (_: Exception) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    /**
     * Records up to [durationSeconds] seconds of 24kHz mono PCM audio from the microphone.
     * Caller MUST hold [android.Manifest.permission.RECORD_AUDIO] runtime permission before invoking.
     */
    @SuppressLint("MissingPermission")
    suspend fun recordMicSample24k(
        durationSeconds: Int = 6,
        onTickRemaining: suspend (Int) -> Unit = {}
    ): Pair<FloatArray, Long>? = withContext(Dispatchers.IO) {
        val safeSecs = durationSeconds.coerceIn(2, 12)
        val minBuf = AudioRecord.getMinBufferSize(
            TARGET_SAMPLE_RATE,
            AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(4096)
        var recorder: AudioRecord? = null
        try {
            recorder = AudioRecord(
                MediaRecorder.AudioSource.VOICE_RECOGNITION,
                TARGET_SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                minBuf * 2
            )
            if (recorder.state != AudioRecord.STATE_INITIALIZED) return@withContext null
            recorder.startRecording()

            val targetSamples = TARGET_SAMPLE_RATE * safeSecs
            val collected = FloatArray(targetSamples)
            val readBuf = ShortArray(2048)
            var offset = 0
            var lastTickSec = safeSecs
            withContext(Dispatchers.Main.immediate) { onTickRemaining(safeSecs) }

            while (offset < targetSamples && coroutineContext.isActive) {
                val read = recorder.read(readBuf, 0, minOf(readBuf.size, targetSamples - offset))
                if (read > 0) {
                    for (i in 0 until read) {
                        collected[offset + i] = readBuf[i] / 32768f
                    }
                    offset += read
                    val rem = (((targetSamples - offset).toFloat() / TARGET_SAMPLE_RATE) + 0.99f).toInt().coerceIn(0, safeSecs)
                    if (rem != lastTickSec) {
                        lastTickSec = rem
                        withContext(Dispatchers.Main.immediate) { onTickRemaining(rem) }
                    }
                } else {
                    break
                }
            }
            if (offset < TARGET_SAMPLE_RATE / 2) return@withContext null
            val trimmed = collected.copyOf(offset)
            val durMs = (trimmed.size.toLong() * 1000L) / TARGET_SAMPLE_RATE
            trimmed to durMs
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        } finally {
            runCatching { recorder?.stop() }
            runCatching { recorder?.release() }
        }
    }
}
