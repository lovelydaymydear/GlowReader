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
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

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
                val w = kotlin.math.exp(-f0Dist * f0Dist).coerceAtLeast(0.05f)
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
        val shifted = if (abs(safePitch - 1.0f) < 0.03f) {
            pcm.copyOf()
        } else {
            overlapAddPitchShift(pcm, sampleRate, safePitch)
        }

        // Apply subtle 1st-order spectral tilt matching sample brightness (0.5 = neutral)
        val tiltGain = ((brightnessTilt - 0.5f) * 0.28f).coerceIn(-0.14f, 0.16f)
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
        if (len < 512) return pcm.copyOf()

        // Step 1: 4-point Catmull-Rom cubic resample to shift F0 cleanly
        val resampledLen = ((len / pitchRatio).roundToInt()).coerceAtLeast(128)
        val resampled = FloatArray(resampledLen)
        for (i in 0 until resampledLen) {
            val srcPos = i * pitchRatio
            val idx1 = srcPos.toInt().coerceIn(0, len - 1)
            val idx0 = (idx1 - 1).coerceAtLeast(0)
            val idx2 = (idx1 + 1).coerceAtMost(len - 1)
            val idx3 = (idx1 + 2).coerceAtMost(len - 1)
            val t = (srcPos - idx1).coerceIn(0f, 1f)
            val p0 = pcm[idx0]
            val p1 = pcm[idx1]
            val p2 = pcm[idx2]
            val p3 = pcm[idx3]
            val c0 = p1
            val c1 = 0.5f * (p2 - p0)
            val c2 = p0 - 2.5f * p1 + 2f * p2 - 0.5f * p3
            val c3 = 0.5f * (p3 - p0) + 1.5f * (p1 - p2)
            resampled[i] = ((c3 * t + c2) * t + c1) * t + c0
        }

        // Step 2: Phase-aligned WSOLA time-stretch back to original duration (`len`)
        var winSize = ((sampleRate * 30) / 1000).coerceIn(384, 1024)
        if (winSize % 2 != 0) winSize++
        if (resampledLen <= winSize) return pcm.copyOf()
        val outHop = winSize / 2
        val searchRadius = (winSize / 3).coerceAtLeast(64)
        val hann = FloatArray(winSize) { i ->
            (0.5 * (1.0 - cos((2.0 * PI * i) / (winSize - 1)))).toFloat()
        }
        val out = FloatArray(len)
        val norm = FloatArray(len)

        var outPos = 0
        while (outPos < len) {
            val nomIn = (((outPos.toLong() * resampledLen) / len).toInt())
                .coerceIn(0, (resampledLen - winSize).coerceAtLeast(0))

            var bestIn = nomIn
            if (outPos > 0 && outPos + outHop <= len) {
                val minCand = (nomIn - searchRadius).coerceAtLeast(0)
                val maxCand = (nomIn + searchRadius).coerceAtMost(resampledLen - winSize)
                if (maxCand > minCand) {
                    val overlapLen = minOf(outHop, len - outPos)
                    val target = FloatArray(overlapLen)
                    var targetEnergy = 0.0
                    for (m in 0 until overlapLen) {
                        val nrm = norm[outPos + m]
                        val v = if (nrm > 1e-4f) out[outPos + m] / nrm else 0f
                        target[m] = v
                        targetEnergy += v * v
                    }
                    if (targetEnergy > 1e-6) {
                        var bestScore = Double.NEGATIVE_INFINITY
                        var cand = minCand
                        while (cand <= maxCand) {
                            var dot = 0.0
                            var candEnergy = 0.0
                            var m = 0
                            while (m < overlapLen) {
                                val cv = resampled[cand + m].toDouble()
                                dot += target[m] * cv
                                candEnergy += cv * cv
                                m += 2
                            }
                            val denom = sqrt(candEnergy)
                            val score = if (denom > 1e-6) dot / denom else 0.0
                            if (score > bestScore) {
                                bestScore = score
                                bestIn = cand
                            }
                            cand += 2
                        }
                        // Fine 1-sample refinement around coarse match
                        val fineMin = (bestIn - 2).coerceAtLeast(minCand)
                        val fineMax = (bestIn + 2).coerceAtMost(maxCand)
                        for (candFine in fineMin..fineMax) {
                            var dot = 0.0
                            var candEnergy = 0.0
                            for (m in 0 until overlapLen) {
                                val cv = resampled[candFine + m].toDouble()
                                dot += target[m] * cv
                                candEnergy += cv * cv
                            }
                            val denom = sqrt(candEnergy)
                            val score = if (denom > 1e-6) dot / denom else 0.0
                            if (score > bestScore) {
                                bestScore = score
                                bestIn = candFine
                            }
                        }
                    }
                }
            }

            val count = minOf(winSize, len - outPos, resampledLen - bestIn)
            for (k in 0 until count) {
                val w = hann[k]
                out[outPos + k] += resampled[bestIn + k] * w
                norm[outPos + k] += w
            }
            outPos += outHop
        }

        for (i in out.indices) {
            out[i] = if (norm[i] > 1e-4f) (out[i] / norm[i]).coerceIn(-0.98f, 0.98f) else 0f
        }
        return out
    }

    private val HALF_BAND_2X_HALF_KERNEL: FloatArray by lazy {
        // 8-tap half-width symmetric Hann-windowed sinc evaluated at offsets (m + 0.5),
        // cutoff = 0.92 of source Nyquist to suppress near-Nyquist aliasing/hiss without ringing.
        val halfWidth = 8
        val cutoff = 0.92
        val raw = DoubleArray(halfWidth)
        var sum = 0.0
        for (m in 0 until halfWidth) {
            val dx = m + 0.5
            val sinc = sin(PI * cutoff * dx) / (PI * dx)
            val hann = 0.5 * (1.0 + cos(PI * (dx / halfWidth)))
            val w = sinc * hann
            raw[m] = w
            sum += 2.0 * w
        }
        val inv = if (abs(sum) > 1e-12) 1.0 / sum else 1.0
        FloatArray(halfWidth) { m -> (raw[m] * inv).toFloat() }
    }

    private fun safeSample(v: Float): Float = if (v.isFinite()) v else 0f

    fun resampleLinearMono(
        input: FloatArray,
        srcRate: Int,
        dstRate: Int
    ): FloatArray {
        if (input.isEmpty() || srcRate <= 0 || dstRate <= 0) return FloatArray(0)
        if (srcRate == dstRate) return FloatArray(input.size) { safeSample(input[it]) }
        val outLen = (((input.size.toLong() * dstRate) / srcRate).toInt()).coerceAtLeast(1)
        val out = FloatArray(outLen)
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val lastIdx = input.lastIndex
        for (i in 0 until outLen) {
            val pos = i * ratio
            val i0 = pos.toInt().coerceIn(0, lastIdx)
            val i1 = (i0 + 1).coerceAtMost(lastIdx)
            val frac = (pos - i0).toFloat().coerceIn(0f, 1f)
            val s0 = safeSample(input[i0])
            val s1 = safeSample(input[i1])
            out[i] = (s0 + (s1 - s0) * frac).coerceIn(-0.99f, 0.99f)
        }
        return out
    }

    fun resampleCubicMono(
        input: FloatArray,
        srcRate: Int,
        dstRate: Int
    ): FloatArray {
        if (input.isEmpty() || srcRate <= 0 || dstRate <= 0) return FloatArray(0)
        if (srcRate == dstRate) return FloatArray(input.size) { safeSample(input[it]) }
        val outLen = (((input.size.toLong() * dstRate) / srcRate).toInt()).coerceAtLeast(1)
        val out = FloatArray(outLen)
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val lastIdx = input.lastIndex
        for (i in 0 until outLen) {
            val pos = i * ratio
            val i1 = pos.toInt().coerceIn(0, lastIdx)
            val i0 = (i1 - 1).coerceAtLeast(0)
            val i2 = (i1 + 1).coerceAtMost(lastIdx)
            val i3 = (i1 + 2).coerceAtMost(lastIdx)
            val t = (pos - i1).toFloat().coerceIn(0f, 1f)
            val p0 = safeSample(input[i0])
            val p1 = safeSample(input[i1])
            val p2 = safeSample(input[i2])
            val p3 = safeSample(input[i3])
            val c0 = p1
            val c1 = 0.5f * (p2 - p0)
            val c2 = p0 - 2.5f * p1 + 2f * p2 - 0.5f * p3
            val c3 = 0.5f * (p3 - p0) + 1.5f * (p1 - p2)
            out[i] = (((c3 * t + c2) * t + c1) * t + c0).coerceIn(-0.99f, 0.99f)
        }
        return out
    }

    /**
     * Windowed-sinc anti-imaging resampler (Hann-windowed, 8-tap half-width) for high-fidelity
     * 24 kHz -> 48 kHz conversion without metallic aliasing harmonics.
     * Uses a precomputed symmetric half-band kernel for exact 2x upsampling.
     */
    fun resampleSincMono(
        input: FloatArray,
        srcRate: Int,
        dstRate: Int
    ): FloatArray {
        if (input.isEmpty() || srcRate <= 0 || dstRate <= 0) return FloatArray(0)
        if (srcRate == dstRate) return FloatArray(input.size) { safeSample(input[it]) }
        if (dstRate == srcRate * 2 && input.size >= 16) {
            return resampleSinc2xMono(input)
        }
        val outLen = (((input.size.toLong() * dstRate) / srcRate).toInt()).coerceAtLeast(1)
        val out = FloatArray(outLen)
        val ratio = srcRate.toDouble() / dstRate.toDouble()
        val cutoff = minOf(0.92, (dstRate.toDouble() / srcRate.toDouble()) * 0.92)
        val halfWidth = if (ratio > 1.0) (8.0 * ceil(ratio)).toInt().coerceIn(8, 24) else 8
        val len = input.size
        for (i in 0 until outLen) {
            val center = i * ratio
            val start = (center.toInt() - halfWidth).coerceAtLeast(0)
            val end = (center.toInt() + halfWidth).coerceAtMost(len - 1)
            var sum = 0.0
            var wSum = 0.0
            for (k in start..end) {
                val dx = center - k
                val sinc = if (abs(dx) < 1e-6) {
                    cutoff
                } else {
                    val x = PI * cutoff * dx
                    sin(x) / (PI * dx)
                }
                val normWin = (dx / halfWidth).coerceIn(-1.0, 1.0)
                val hann = 0.5 * (1.0 + cos(PI * normWin))
                val w = sinc * hann
                sum += safeSample(input[k]) * w
                wSum += w
            }
            val sample = if (abs(wSum) > 1e-9) (sum / wSum).toFloat() else 0f
            out[i] = sample.coerceIn(-0.99f, 0.99f)
        }
        return out
    }

    private fun resampleSinc2xMono(input: FloatArray): FloatArray {
        val len = input.size
        val out = FloatArray(len * 2)
        val kernel = HALF_BAND_2X_HALF_KERNEL
        val halfWidth = kernel.size
        val lastIdx = len - 1
        for (k in 0 until len) {
            out[k * 2] = safeSample(input[k]).coerceIn(-0.99f, 0.99f)
            if (k >= halfWidth - 1 && k + halfWidth <= lastIdx) {
                var acc = 0f
                for (m in 0 until halfWidth) {
                    acc += kernel[m] * (safeSample(input[k - m]) + safeSample(input[k + 1 + m]))
                }
                out[k * 2 + 1] = acc.coerceIn(-0.99f, 0.99f)
            } else {
                var acc = 0f
                var wSum = 0f
                for (m in 0 until halfWidth) {
                    val w = kernel[m]
                    val left = k - m
                    val right = k + 1 + m
                    if (left >= 0) {
                        acc += w * safeSample(input[left])
                        wSum += w
                    }
                    if (right <= lastIdx) {
                        acc += w * safeSample(input[right])
                        wSum += w
                    }
                }
                val sample = if (abs(wSum) > 1e-6f) acc / wSum else 0f
                out[k * 2 + 1] = sample.coerceIn(-0.99f, 0.99f)
            }
        }
        return out
    }

    /**
     * Sanitizes non-finite values, removes low-frequency DC offset / sub-rumble via 1st-order
     * high-pass filter, and optionally smooths upper-band quantizer grit/hiss with a symmetric
     * 3-tap kernel `[0.12, 0.76, 0.12]` (used for legacy INT8 models only).
     */
    fun applyDeHarshAndDcRemoval(
        samples: FloatArray,
        gentleDeHarsh: Boolean = true
    ): FloatArray {
        if (samples.isEmpty()) return FloatArray(0)
        if (samples.size < 8) return FloatArray(samples.size) { safeSample(samples[it]).coerceIn(-0.99f, 0.99f) }
        val dcFiltered = FloatArray(samples.size)
        var xPrev = safeSample(samples[0])
        var yPrev = 0f
        val pole = 0.995f
        for (i in samples.indices) {
            val x = safeSample(samples[i])
            val y = x - xPrev + pole * yPrev
            xPrev = x
            yPrev = if (y.isFinite()) y else 0f
            dcFiltered[i] = yPrev.coerceIn(-0.99f, 0.99f)
        }
        if (!gentleDeHarsh) return dcFiltered
        val out = FloatArray(dcFiltered.size)
        out[0] = dcFiltered[0]
        for (i in 1 until dcFiltered.lastIndex) {
            out[i] = (0.12f * dcFiltered[i - 1] + 0.76f * dcFiltered[i] + 0.12f * dcFiltered[i + 1])
                .coerceIn(-0.99f, 0.99f)
        }
        out[dcFiltered.lastIndex] = dcFiltered[dcFiltered.lastIndex]
        return out
    }

    /** Peak-only soft ceiling that prevents clipping without boosting quiet noise floors. */
    fun limitPeakOnly(samples: FloatArray, ceiling: Float = 0.94f): FloatArray {
        if (samples.isEmpty()) return samples
        var peak = 0f
        for (v in samples) {
            val a = abs(safeSample(v))
            if (a > peak) peak = a
        }
        if (peak <= ceiling) {
            return FloatArray(samples.size) { safeSample(samples[it]) }
        }
        val gain = ceiling / peak
        return FloatArray(samples.size) { (safeSample(samples[it]) * gain).coerceIn(-0.99f, 0.99f) }
    }

    /**
     * Prepares arbitrary speech audio (from WAV/MediaCodec/Mic/Kyutai prompt) for zero-shot
     * neural voice cloning:
     * 1) Anti-aliased windowed-sinc resampling to 24,000 Hz
     * 2) Energy VAD trimming of leading/trailing silence (preserving 60ms margin)
     * 3) Selecting the cleanest speech-dense window up to [maxSeconds] (default 10s)
     * 4) DC offset removal
     * 5) RMS + transient-safe peak normalization (-3 dBFS reference, soft-knee guard)
     * 6) Gentle 10ms edge fade
     */
    fun preprocessReferenceAudioForCloning(
        samples: FloatArray,
        srcRate: Int,
        targetSampleRate: Int = TARGET_SAMPLE_RATE,
        maxSeconds: Int = 10
    ): FloatArray {
        if (samples.isEmpty() || srcRate <= 0) return FloatArray(0)

        // 1. Anti-aliased resample to 24 kHz before silence detection to avoid folded harmonics
        val resampled = resampleSincMono(samples, srcRate, targetSampleRate)
        if (resampled.size < targetSampleRate / 10) return resampled

        // 2. Frame-level AC RMS VAD trim (10ms windows) — immune to DC bias in either silence or speech
        val win = (targetSampleRate / 100).coerceAtLeast(160) // 10ms
        val numFrames = resampled.size / win
        var trimmed = resampled
        if (numFrames >= 5) {
            val frameRms = FloatArray(numFrames)
            var peakRms = 0f
            for (f in 0 until numFrames) {
                val base = f * win
                var frameSum = 0.0
                for (k in 0 until win) {
                    frameSum += resampled[base + k]
                }
                val frameMean = frameSum / win
                var sumSq = 0.0
                for (k in 0 until win) {
                    val ac = resampled[base + k] - frameMean
                    sumSq += ac * ac
                }
                val r = sqrt(sumSq / win).toFloat()
                frameRms[f] = r
                if (r > peakRms) peakRms = r
            }
            val vadThresh = maxOf(0.008f, peakRms * 0.09f)
            val firstActive = frameRms.indexOfFirst { it >= vadThresh }
            val lastActive = frameRms.indexOfLast { it >= vadThresh }
            if (firstActive >= 0 && lastActive > firstActive) {
                val padSamples = (targetSampleRate * 60) / 1000 // 60ms margin
                val startSample = (firstActive * win - padSamples).coerceAtLeast(0)
                val endSample = ((lastActive + 1) * win + padSamples).coerceAtMost(resampled.size)
                if (endSample - startSample >= targetSampleRate / 4) {
                    trimmed = resampled.copyOfRange(startSample, endSample)
                }
            }
        }

        // 3. Pick the cleanest, most speech-dense window up to maxSeconds
        val safeMaxSeconds = maxSeconds.coerceIn(2, 20)
        val maxSamples = targetSampleRate * safeMaxSeconds
        if (trimmed.size > maxSamples) {
            trimmed = selectBestSpeechWindow(trimmed, targetSampleRate, safeMaxSeconds)
        }

        // 4. Remove DC offset on active trimmed speech
        var mean = 0.0
        for (s in trimmed) mean += s
        mean /= trimmed.size.toDouble().coerceAtLeast(1.0)
        val dcMean = mean.toFloat()
        for (i in trimmed.indices) {
            trimmed[i] -= dcMean
        }

        // 5. RMS + transient-safe peak normalization (-3 dBFS reference ceiling = 0.707f)
        var sumSq = 0.0
        var maxAbs = 0f
        for (v in trimmed) {
            sumSq += v * v
            val a = abs(v)
            if (a > maxAbs) maxAbs = a
        }
        val rms = sqrt(sumSq / trimmed.size.coerceAtLeast(1)).toFloat()
        if (rms > 1e-5f && maxAbs > 1e-5f) {
            val rmsGain = (0.14f / rms).coerceIn(0.25f, 8.0f)
            val peakCeilingGain = (0.707f / maxAbs).coerceIn(0.25f, 8.0f)
            if (rmsGain <= peakCeilingGain * 1.10f) {
                val gain = minOf(rmsGain, peakCeilingGain)
                for (i in trimmed.indices) {
                    trimmed[i] = (trimmed[i] * gain).coerceIn(-0.92f, 0.92f)
                }
            } else {
                // Prevent a single isolated mic tap/pop from crushing the whole recording level.
                val hist = IntArray(256)
                val invMax = 255f / maxAbs
                for (v in trimmed) {
                    val bin = (abs(v) * invMax).toInt().coerceIn(0, 255)
                    hist[bin]++
                }
                val targetCount = (trimmed.size * 0.992).toInt().coerceAtLeast(1)
                var acc = 0
                var p99Bin = 255
                for (b in 0 until 256) {
                    acc += hist[b]
                    if (acc >= targetCount) {
                        p99Bin = b
                        break
                    }
                }
                val p99Abs = ((p99Bin + 1) / 256f) * maxAbs
                val refPeak = maxOf(p99Abs, maxAbs * 0.35f)
                val gain = minOf(rmsGain, 0.707f / refPeak).coerceIn(0.25f, 8.0f)
                val knee = 0.75f
                val headroom = 0.17f
                for (i in trimmed.indices) {
                    val scaled = trimmed[i] * gain
                    val a = abs(scaled)
                    trimmed[i] = if (a <= knee) {
                        scaled
                    } else {
                        sign(scaled) * (knee + headroom * tanh(((a - knee) / headroom).toDouble()).toFloat())
                    }.coerceIn(-0.92f, 0.92f)
                }
            }
        }

        // 6. Gentle 10ms edge fade to eliminate click boundaries
        val fadeSamples = minOf((targetSampleRate * 10) / 1000, trimmed.size / 6)
        for (i in 0 until fadeSamples) {
            val w = i.toFloat() / fadeSamples.coerceAtLeast(1)
            trimmed[i] *= w
            trimmed[trimmed.lastIndex - i] *= w
        }
        return trimmed
    }

    suspend fun decodeAudioUriToMono24k(
        context: Context,
        uri: Uri
    ): Pair<FloatArray, Long>? = withContext(Dispatchers.IO) {
        // Fast path for WAV files (PCM16, PCM32, or IEEE Float 32)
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
                        if (buf.size() > 32 * 1024 * 1024) break
                    }
                    buf.toByteArray()
                } else null
            }
        }.getOrNull()

        if (directBytes != null) {
            val wav = AudioExportEngine.parseWavPcm(directBytes)
            if (wav != null && wav.samples.isNotEmpty() && wav.sampleRate > 0) {
                val mono = AudioExportEngine.downmixToMono(wav.samples, wav.channels)
                val rawFloats = FloatArray(mono.size) { i -> mono[i] / 32768f }
                val processed = preprocessReferenceAudioForCloning(rawFloats, wav.sampleRate)
                if (processed.isNotEmpty()) {
                    val durMs = (processed.size.toLong() * 1000L) / TARGET_SAMPLE_RATE
                    return@withContext processed to durMs
                }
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
            var pcmEncoding = if (trackFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                trackFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
            } else {
                AudioFormat.ENCODING_PCM_16BIT
            }
            val pcmOut = ByteArrayOutputStream(240_000)
            fun maxRawBytesFor(sr: Int, ch: Int, enc: Int): Int {
                val bps = bytesPerSampleForEncoding(enc)
                return (sr.coerceIn(8_000, 192_000).toLong() * 30L * ch.coerceIn(1, 8) * bps)
                    .coerceAtMost(36L * 1024L * 1024L)
                    .toInt()
            }
            var maxRawBytes = maxRawBytesFor(sampleRate, channels, pcmEncoding)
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
                        if (outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                        maxRawBytes = maxRawBytesFor(sampleRate, channels, pcmEncoding)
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
            val isFloat = pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT
            val bitsPerSample = when {
                isFloat -> 32
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && pcmEncoding == AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && pcmEncoding == AudioFormat.ENCODING_PCM_32BIT -> 32
                else -> 16
            }
            val monoFloats = decodePcmBytesToMonoFloats(rawBytes, channels, bitsPerSample, isFloat)
            if (monoFloats.isEmpty()) return@withContext null
            val processed = preprocessReferenceAudioForCloning(monoFloats, sampleRate)
            if (processed.isEmpty()) return@withContext null
            val durMs = (processed.size.toLong() * 1000L) / TARGET_SAMPLE_RATE
            processed to durMs
        } catch (_: Exception) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { extractor.release() }
        }
    }

    private fun bytesPerSampleForEncoding(encoding: Int): Int = when {
        encoding == AudioFormat.ENCODING_PCM_FLOAT -> 4
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && encoding == AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && encoding == AudioFormat.ENCODING_PCM_32BIT -> 4
        else -> 2
    }

    /**
     * Decodes little-endian interleaved PCM bytes (16-bit, 24-bit packed, 32-bit int, or 32-bit float)
     * into mono normalized floats in [-1, 1].
     */
    internal fun decodePcmBytesToMonoFloats(
        rawBytes: ByteArray,
        channels: Int,
        bitsPerSample: Int,
        isFloat: Boolean
    ): FloatArray {
        val ch = channels.coerceAtLeast(1)
        val bps = (bitsPerSample / 8).coerceIn(2, 4)
        val frameBytes = ch * bps
        if (rawBytes.size < frameBytes) return FloatArray(0)
        val frames = rawBytes.size / frameBytes
        return when {
            isFloat -> {
                val frameFloats = FloatArray(frames * ch)
                ByteBuffer.wrap(rawBytes, 0, frames * frameBytes).order(ByteOrder.LITTLE_ENDIAN)
                    .asFloatBuffer().get(frameFloats)
                if (ch == 1) {
                    FloatArray(frames) { i -> safeSample(frameFloats[i]).coerceIn(-1f, 1f) }
                } else {
                    FloatArray(frames) { f ->
                        var sum = 0f
                        val base = f * ch
                        for (c in 0 until ch) sum += safeSample(frameFloats[base + c])
                        (sum / ch).coerceIn(-1f, 1f)
                    }
                }
            }
            bps == 3 -> {
                FloatArray(frames) { f ->
                    var sum = 0.0
                    var pos = f * frameBytes
                    for (c in 0 until ch) {
                        val b0 = rawBytes[pos].toInt() and 0xFF
                        val b1 = rawBytes[pos + 1].toInt() and 0xFF
                        val b2 = rawBytes[pos + 2].toInt() // sign-extended
                        val sample24 = (b2 shl 16) or (b1 shl 8) or b0
                        sum += sample24 / 8388608.0
                        pos += 3
                    }
                    (sum / ch).toFloat().coerceIn(-1f, 1f)
                }
            }
            bps == 4 -> {
                val ints = IntArray(frames * ch)
                ByteBuffer.wrap(rawBytes, 0, frames * frameBytes).order(ByteOrder.LITTLE_ENDIAN)
                    .asIntBuffer().get(ints)
                FloatArray(frames) { f ->
                    var sum = 0.0
                    val base = f * ch
                    for (c in 0 until ch) sum += ints[base + c] / 2147483648.0
                    (sum / ch).toFloat().coerceIn(-1f, 1f)
                }
            }
            else -> {
                val shorts = ShortArray(frames * ch)
                ByteBuffer.wrap(rawBytes, 0, frames * frameBytes).order(ByteOrder.LITTLE_ENDIAN)
                    .asShortBuffer().get(shorts)
                val mono = AudioExportEngine.downmixToMono(shorts, ch)
                FloatArray(mono.size) { i -> mono[i] / 32768f }
            }
        }
    }

    /**
     * Selects the contiguous [maxSeconds] segment with the highest continuous, unclipped speech
     * density using 100ms AC-RMS frames (avoiding quiet intros, silence gaps, or clipped bursts).
     */
    internal fun selectBestSpeechWindow(
        samples: FloatArray,
        sampleRate: Int,
        maxSeconds: Int = 10
    ): FloatArray {
        val maxSamples = sampleRate * maxSeconds.coerceIn(2, 20)
        if (samples.size <= maxSamples) return samples
        val frameLen = (sampleRate / 10).coerceAtLeast(160) // 100ms
        val numFrames = samples.size / frameLen
        val winFrames = (maxSamples / frameLen).coerceAtLeast(1)
        if (numFrames <= winFrames) return samples.copyOf(maxSamples)

        val frameRms = FloatArray(numFrames)
        val frameClipped = BooleanArray(numFrames)
        var peakRms = 0f
        for (f in 0 until numFrames) {
            val base = f * frameLen
            var meanSum = 0.0
            for (k in 0 until frameLen) meanSum += samples[base + k]
            val mean = meanSum / frameLen
            var sumSq = 0.0
            var clips = 0
            for (k in 0 until frameLen) {
                val v = samples[base + k]
                if (abs(v) >= 0.96f) clips++
                val ac = v - mean
                sumSq += ac * ac
            }
            val r = sqrt(sumSq / frameLen).toFloat()
            frameRms[f] = r
            frameClipped[f] = clips > frameLen / 25 // >4% samples clipped
            if (r > peakRms) peakRms = r
        }
        val activeThresh = maxOf(0.010f, peakRms * 0.14f)
        val targetEnergy = (peakRms * 0.50f).coerceAtLeast(0.02f)

        val prefActive = IntArray(numFrames + 1)
        val prefMidActive = IntArray(numFrames + 1)
        val prefClipped = IntArray(numFrames + 1)
        val prefActiveRms = DoubleArray(numFrames + 1)
        for (f in 0 until numFrames) {
            val r = frameRms[f]
            val isActive = r >= activeThresh
            prefActive[f + 1] = prefActive[f] + if (isActive) 1 else 0
            prefMidActive[f + 1] = prefMidActive[f] + if (isActive && r <= peakRms * 0.92f) 1 else 0
            prefClipped[f + 1] = prefClipped[f] + if (frameClipped[f]) 1 else 0
            prefActiveRms[f + 1] = prefActiveRms[f] + if (isActive) r.toDouble() else 0.0
        }

        val maxStartFrame = numFrames - winFrames
        var bestStart = 0
        var bestScore = Double.NEGATIVE_INFINITY
        for (s in 0..maxStartFrame) {
            val e = s + winFrames
            val activeCount = prefActive[e] - prefActive[s]
            val midActiveCount = prefMidActive[e] - prefMidActive[s]
            val clippedCount = prefClipped[e] - prefClipped[s]
            val activeRmsSum = prefActiveRms[e] - prefActiveRms[s]
            val activeRatio = activeCount.toDouble() / winFrames
            val midRatio = midActiveCount.toDouble() / winFrames
            val meanActiveRms = if (activeCount > 0) activeRmsSum / activeCount else 0.0
            val energyScore = minOf(1.0, meanActiveRms / targetEnergy)
            val clipPenalty = clippedCount * 0.08
            val startRatio = if (maxStartFrame > 0) s.toDouble() / maxStartFrame else 0.5
            val edgeBonus = 0.015 * (1.0 - abs(startRatio - 0.5) * 2.0)
            val score = activeRatio * 2.2 + energyScore * 0.8 + midRatio * 0.4 - clipPenalty + edgeBonus
            if (score > bestScore) {
                bestScore = score
                bestStart = s
            }
        }
        val startSample = bestStart * frameLen
        val endSample = (startSample + maxSamples).coerceAtMost(samples.size)
        return samples.copyOfRange(startSample, endSample)
    }

    /**
     * Records up to [durationSeconds] seconds of mono PCM audio from the microphone at the cleanest
     * native hardware sample rate (preferring raw MIC over OEM VOICE_RECOGNITION DSP), then
     * preprocesses it to 24 kHz mono with anti-aliased resampling.
     * Caller MUST hold [android.Manifest.permission.RECORD_AUDIO] runtime permission before invoking.
     */
    @SuppressLint("MissingPermission")
    suspend fun recordMicSample24k(
        durationSeconds: Int = 8,
        onTickRemaining: suspend (Int) -> Unit = {}
    ): Pair<FloatArray, Long>? = withContext(Dispatchers.IO) {
        val safeSecs = durationSeconds.coerceIn(2, 12)
        val preferredSources = intArrayOf(
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.VOICE_RECOGNITION
        )
        val preferredRates = intArrayOf(48_000, 44_100, TARGET_SAMPLE_RATE, 16_000)
        var recorder: AudioRecord? = null
        var selectedRate = TARGET_SAMPLE_RATE
        try {
            outer@ for (source in preferredSources) {
                for (rate in preferredRates) {
                    val minBuf = AudioRecord.getMinBufferSize(
                        rate,
                        AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT
                    )
                    if (minBuf <= 0) continue
                    val candidate = runCatching {
                        AudioRecord(
                            source,
                            rate,
                            AudioFormat.CHANNEL_IN_MONO,
                            AudioFormat.ENCODING_PCM_16BIT,
                            minBuf * 2
                        )
                    }.getOrNull()
                    if (candidate != null && candidate.state == AudioRecord.STATE_INITIALIZED) {
                        recorder = candidate
                        selectedRate = rate
                        break@outer
                    }
                    runCatching { candidate?.release() }
                }
            }
            val activeRecorder = recorder ?: return@withContext null
            val actualRate = activeRecorder.sampleRate.takeIf { it > 0 } ?: selectedRate
            activeRecorder.startRecording()

            val targetSamples = actualRate * safeSecs
            val collected = FloatArray(targetSamples)
            val readBuf = ShortArray(2048)
            var offset = 0
            var lastTickSec = safeSecs
            withContext(Dispatchers.Main.immediate) { onTickRemaining(safeSecs) }

            while (offset < targetSamples && coroutineContext.isActive) {
                val read = activeRecorder.read(readBuf, 0, minOf(readBuf.size, targetSamples - offset))
                if (read > 0) {
                    for (i in 0 until read) {
                        collected[offset + i] = readBuf[i] / 32768f
                    }
                    offset += read
                    val rem = (((targetSamples - offset).toFloat() / actualRate) + 0.99f).toInt().coerceIn(0, safeSecs)
                    if (rem != lastTickSec) {
                        lastTickSec = rem
                        withContext(Dispatchers.Main.immediate) { onTickRemaining(rem) }
                    }
                } else {
                    break
                }
            }
            if (offset < actualRate / 2) return@withContext null
            val raw = collected.copyOf(offset)
            val processed = preprocessReferenceAudioForCloning(raw, actualRate)
            if (processed.isEmpty()) return@withContext null
            val durMs = (processed.size.toLong() * 1000L) / TARGET_SAMPLE_RATE
            processed to durMs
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
