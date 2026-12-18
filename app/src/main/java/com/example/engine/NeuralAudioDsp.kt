package com.example.engine

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Pure-Kotlin audio DSP helpers shared by offline neural synthesizers
 * (Kokoro-82M INT8, Paradee-8M, Piper VITS, Phonon, and Kitten TTS):
 * - Windowed-sinc anti-imaging/anti-aliasing resampling (with fast 2x half-band path)
 * - Cubic and linear resampling utilities
 * - DC offset / sub-rumble high-pass removal and optional INT8 de-harsh smoothing
 * - WSOLA pitch shifting & spectral tilt shaping
 * - Peak-only soft ceiling limiter
 */
object NeuralAudioDsp {

    private const val DEFAULT_SAMPLE_RATE = 24_000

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

    /**
     * Applies user pitch shifting (via WSOLA) and subtle 1st-order spectral tilt
     * cleanly without audio artifacts.
     */
    fun applyTimbreShaping(
        pcm: FloatArray,
        sampleRate: Int = DEFAULT_SAMPLE_RATE,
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
     * Windowed-sinc anti-imaging/anti-aliasing resampler (Hann-windowed) for high-fidelity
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
     * 3-tap kernel `[0.12, 0.76, 0.12]` (recommended for INT8 quantized models).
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
}
