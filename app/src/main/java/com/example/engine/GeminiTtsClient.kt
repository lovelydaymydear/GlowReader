package com.example.engine

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.TimeUnit
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

data class GeminiTtsVoice(
    val name: String,
    val label: String,
    val tone: String
)

sealed interface GeminiTtsResult {
    data class Success(
        val pcm48kMono: ByteArray,
        val rawSampleRate: Int = 24_000,
        val leadingTrimmedMs: Long = 0L
    ) : GeminiTtsResult

    data class Failure(
        val message: String,
        val isQuotaExceeded: Boolean = false,
        val isMissingKey: Boolean = false
    ) : GeminiTtsResult
}

class GeminiQuotaExceededException(message: String) : IllegalStateException(message)

/**
 * Gemini 2.5 Flash Preview TTS client using the user's own API key from AI Settings.
 * Returns 24kHz mono 16-bit PCM resampled cleanly to 48kHz mono PCM with aggressive
 * leading/trailing silence trimming so playback never pauses in dead silence.
 */
object GeminiTtsClient {

    const val MODEL_ID = "gemini-2.5-flash-preview-tts"
    const val INPUT_SAMPLE_RATE = 24_000
    const val OUTPUT_SAMPLE_RATE = 48_000

    val VOICES: List<GeminiTtsVoice> = listOf(
        GeminiTtsVoice("Kore", "Kore", "Firme e natural"),
        GeminiTtsVoice("Aoede", "Aoede", "Brilhante e expressiva"),
        GeminiTtsVoice("Zephyr", "Zephyr", "Leve e envolvente"),
        GeminiTtsVoice("Puck", "Puck", "Animada e jovial"),
        GeminiTtsVoice("Charon", "Charon", "Grave e informativa"),
        GeminiTtsVoice("Fenrir", "Fenrir", "Excitante e intensa"),
        GeminiTtsVoice("Leda", "Leda", "Jovem e suave"),
        GeminiTtsVoice("Orus", "Orus", "Firme e narrativa"),
        GeminiTtsVoice("Callirrhoe", "Callirrhoe", "Descontraída"),
        GeminiTtsVoice("Autonoe", "Autonoe", "Clara e radiante"),
        GeminiTtsVoice("Enceladus", "Enceladus", "Sussurrada e íntima"),
        GeminiTtsVoice("Iapetus", "Iapetus", "Articulada e limpa")
    )

    private val client = OkHttpClient.Builder()
        .connectTimeout(18, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(18, TimeUnit.SECONDS)
        .build()

    suspend fun synthesizeToPcm48k(
        text: String,
        apiKey: String,
        voiceName: String = "Kore",
        styleHint: String? = null
    ): GeminiTtsResult = withContext(Dispatchers.IO) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) {
            return@withContext GeminiTtsResult.Failure(
                message = "Configure sua chave gratuita da API Gemini em Definições > IA para usar as vozes expressivas.",
                isMissingKey = true
            )
        }
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return@withContext GeminiTtsResult.Failure("Trecho vazio para síntese Gemini.")
        }

        val promptText = if (!styleHint.isNullOrBlank()) {
            "Leia com tom $styleHint, sem pausas desnecessárias: $cleanText"
        } else {
            cleanText
        }

        val payload = buildRequestPayload(promptText, voiceName.ifBlank { "Kore" })
        val url = "https://generativelanguage.googleapis.com/v1beta/models/$MODEL_ID:generateContent?key=$cleanKey"
        val mediaType = "application/json; charset=utf-8".toMediaType()
        val request = Request.Builder()
            .url(url)
            .post(payload.toRequestBody(mediaType))
            .build()

        return@withContext try {
            client.newCall(request).execute().use { response ->
                val body = response.body?.string().orEmpty()
                if (response.code == 429) {
                    return@use GeminiTtsResult.Failure(
                        message = "Cota gratuita do Gemini atingida no momento (HTTP 429). Alternando para outra voz.",
                        isQuotaExceeded = true
                    )
                }
                if (response.code == 400 || response.code == 401 || response.code == 403) {
                    val apiMsg = runCatching {
                        JSONObject(body).optJSONObject("error")?.optString("message").orEmpty()
                    }.getOrDefault("")
                    return@use GeminiTtsResult.Failure(
                        message = "Chave Gemini recusada (${response.code}). ${apiMsg.take(120)}".trim(),
                        isMissingKey = response.code == 401 || response.code == 403
                    )
                }
                if (!response.isSuccessful) {
                    return@use GeminiTtsResult.Failure("Erro Gemini TTS (HTTP ${response.code}).")
                }

                val base64Audio = extractInlineAudioBase64(body)
                    ?: return@use GeminiTtsResult.Failure("A resposta do Gemini não retornou áudio.")
                val rawPcm24k = Base64.decode(base64Audio, Base64.DEFAULT)
                if (rawPcm24k.size < 4) {
                    return@use GeminiTtsResult.Failure("Áudio Gemini vazio ou inválido.")
                }

                val (trimmed24k, trimmedMs) = trimPcmSilence(rawPcm24k, INPUT_SAMPLE_RATE)
                val pcm48k = upsample24kTo48kLinear(trimmed24k)
                GeminiTtsResult.Success(
                    pcm48kMono = pcm48k,
                    rawSampleRate = INPUT_SAMPLE_RATE,
                    leadingTrimmedMs = trimmedMs
                )
            }
        } catch (e: Exception) {
            GeminiTtsResult.Failure(e.localizedMessage ?: "Falha de rede ao gerar áudio Gemini.")
        }
    }

    internal fun buildRequestPayload(promptText: String, voiceName: String): String {
        val part = JSONObject().put("text", promptText)
        val content = JSONObject().put("parts", JSONArray().put(part))
        val prebuilt = JSONObject().put("voiceName", voiceName)
        val voiceConfig = JSONObject().put("prebuiltVoiceConfig", prebuilt)
        val speechConfig = JSONObject().put("voiceConfig", voiceConfig)
        val genConfig = JSONObject()
            .put("responseModalities", JSONArray().put("AUDIO"))
            .put("speechConfig", speechConfig)
        return JSONObject()
            .put("contents", JSONArray().put(content))
            .put("generationConfig", genConfig)
            .toString()
    }

    internal fun extractInlineAudioBase64(responseJson: String): String? {
        return runCatching {
            val root = JSONObject(responseJson)
            val candidates = root.optJSONArray("candidates") ?: return@runCatching null
            for (c in 0 until candidates.length()) {
                val parts = candidates.optJSONObject(c)
                    ?.optJSONObject("content")
                    ?.optJSONArray("parts") ?: continue
                for (p in 0 until parts.length()) {
                    val inlineData = parts.optJSONObject(p)?.optJSONObject("inlineData") ?: continue
                    val data = inlineData.optString("data")
                    if (data.isNotBlank()) return@runCatching data
                }
            }
            null
        }.getOrNull()
    }

    /**
     * Aggressively trims dead leading & trailing silence from 16-bit LE mono PCM
     * while preserving a tiny 18ms onset cushion and 35ms natural tail.
     */
    internal fun trimPcmSilence(
        pcmBytes: ByteArray,
        sampleRate: Int = INPUT_SAMPLE_RATE,
        rmsThreshold: Double = 140.0,
        peakThreshold: Int = 280,
        leadPadMs: Int = 18,
        tailPadMs: Int = 35
    ): Pair<ByteArray, Long> {
        val totalSamples = pcmBytes.size / 2
        val windowSamples = (sampleRate * 5) / 1000
        if (windowSamples <= 0 || totalSamples < windowSamples * 3) {
            return pcmBytes to 0L
        }
        val numWindows = totalSamples / windowSamples

        fun isActiveWindow(w: Int): Boolean {
            val base = w * windowSamples
            var sumSq = 0.0
            var peak = 0
            for (s in 0 until windowSamples) {
                val idx = (base + s) * 2
                val lo = pcmBytes[idx].toInt() and 0xFF
                val hi = pcmBytes[idx + 1].toInt()
                val sample = ((hi shl 8) or lo).toShort().toInt()
                val a = abs(sample)
                if (a > peak) peak = a
                sumSq += sample.toDouble() * sample.toDouble()
            }
            return peak >= peakThreshold || sqrt(sumSq / windowSamples) >= rmsThreshold
        }

        val firstActive = (0 until numWindows).firstOrNull { isActiveWindow(it) } ?: return ByteArray(0) to 0L
        val lastActive = (numWindows - 1 downTo firstActive).firstOrNull { isActiveWindow(it) } ?: firstActive

        val leadPadSamples = (sampleRate * leadPadMs) / 1000
        val tailPadSamples = (sampleRate * tailPadMs) / 1000
        val startSample = (firstActive * windowSamples - leadPadSamples).coerceAtLeast(0)
        val endSample = ((lastActive + 1) * windowSamples + tailPadSamples).coerceAtMost(totalSamples)
        if (endSample <= startSample) return pcmBytes to 0L

        val startByte = startSample * 2
        val endByte = endSample * 2
        val trimmedMs = (startSample * 1000L) / sampleRate
        return pcmBytes.copyOfRange(startByte, endByte) to trimmedMs
    }

    /** Exact 2x linear upsample (24kHz -> 48kHz) matching the app's native AudioTrack rate. */
    internal fun upsample24kTo48kLinear(pcm24k: ByteArray): ByteArray {
        val inSamples = pcm24k.size / 2
        if (inSamples <= 0) return ByteArray(0)
        val out = ByteArray(inSamples * 4)
        val inBuf = ByteBuffer.wrap(pcm24k).order(ByteOrder.LITTLE_ENDIAN)
        val outBuf = ByteBuffer.wrap(out).order(ByteOrder.LITTLE_ENDIAN)
        var prev = inBuf.getShort(0).toInt()
        for (i in 0 until inSamples) {
            val cur = inBuf.getShort(i * 2).toInt()
            val mid = ((prev + cur) * 0.5f).roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
            if (i == 0) {
                outBuf.putShort(cur.toShort())
                outBuf.putShort(cur.toShort())
            } else {
                outBuf.putShort(mid)
                outBuf.putShort(cur.toShort())
            }
            prev = cur
        }
        return out
    }
}
