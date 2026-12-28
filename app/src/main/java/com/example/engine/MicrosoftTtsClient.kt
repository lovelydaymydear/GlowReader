package com.example.engine

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.util.Log
import com.exemplo.edgetts.native.EdgeTtsNative
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Dispatcher
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.math.roundToInt

data class MsNeuralVoice(
    val shortName: String,
    val displayName: String,
    val locale: String,
    val languageLabelPt: String,
    val gender: String
)

data class MsWordBoundary(
    val word: String,
    val startMs: Long,
    val endMs: Long
)

data class MsSynthesisResult(
    val mp3File: File,
    val wordBoundaries: List<MsWordBoundary>
)

class MicrosoftTtsClient(private val context: Context) {

    private val appContext = context.applicationContext
    private val client = OkHttpClient.Builder()
        .dispatcher(Dispatcher().apply {
            maxRequests = 32
            maxRequestsPerHost = 12
        })
        .connectTimeout(14, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val lastPruneAtMs = java.util.concurrent.atomic.AtomicLong(0L)

    private val mp3CacheDir: File
        get() = File(appContext.cacheDir, "ms_tts_cache").apply { mkdirs() }

    private val voicesCacheFile: File
        get() = File(appContext.filesDir, "ms_voices_cache.json")

    @Volatile
    private var currentMuid: String = generateMuid()

    @Volatile
    private var hasSyncedServerClock: Boolean = false

    @Volatile
    private var lastClockSyncAttemptAtMs: Long = 0L

    private val clockSyncLock = Any()

    private val quickHttpClient by lazy {
        client.newBuilder()
            .callTimeout(5, TimeUnit.SECONDS)
            .connectTimeout(5, TimeUnit.SECONDS)
            .readTimeout(5, TimeUnit.SECONDS)
            .build()
    }

    private fun syncServerClockFromHttp(force: Boolean = false) {
        if (hasSyncedServerClock && !force) return
        val now = System.currentTimeMillis()
        if (!force && now - lastClockSyncAttemptAtMs < 15_000L) return
        synchronized(clockSyncLock) {
            val innerNow = System.currentTimeMillis()
            if (hasSyncedServerClock && !force) return
            if (force && hasSyncedServerClock && innerNow - lastClockSyncAttemptAtMs < 30_000L) return
            if (!force && innerNow - lastClockSyncAttemptAtMs < 15_000L) return
            lastClockSyncAttemptAtMs = innerNow
            runCatching {
                val req = Request.Builder()
                    .url(VOICES_LIST_URL)
                    .header("User-Agent", EDGE_USER_AGENT)
                    .header("Origin", EDGE_ORIGIN)
                    .header("Cookie", "muid=$currentMuid;")
                    .get()
                    .build()
                quickHttpClient.newCall(req).execute().use { resp ->
                    if (updateClockSkewFromResponse(resp)) {
                        hasSyncedServerClock = true
                    }
                }
            }
        }
    }

    fun loadCachedOrDefaultVoices(): List<MsNeuralVoice> {
        if (voicesCacheFile.exists()) {
            val cached = runCatching { parseVoicesJson(voicesCacheFile.readText()) }.getOrDefault(emptyList())
            if (cached.isNotEmpty()) return sortVoicesPtFirst(mergeWithKnownMultilingualVoices(cached))
        }
        return sortVoicesPtFirst(mergeWithKnownMultilingualVoices(DEFAULT_NEURAL_VOICES))
    }

    suspend fun fetchAllVoices(preferNative: Boolean = false): Result<List<MsNeuralVoice>> = withContext(Dispatchers.IO) {
        if (preferNative && EdgeTtsNative.isAvailable(loadIfNeeded = true)) {
            val nativeRes = EdgeTtsNative.safeListVoices()
            val rawJson = nativeRes.getOrNull()
            if (!rawJson.isNullOrBlank()) {
                Log.d(TAG, "nativeListVoices raw length=${rawJson.length}, prefix=${rawJson.take(120)}")
                val parsed = runCatching { parseVoicesJson(rawJson) }.getOrNull()
                if (!parsed.isNullOrEmpty()) {
                    runCatching { voicesCacheFile.writeText(rawJson) }
                    return@withContext Result.success(sortVoicesPtFirst(mergeWithKnownMultilingualVoices(parsed)))
                }
            } else {
                Log.w(TAG, "nativeListVoices skipped/failed, falling back to HTTP: ${nativeRes.exceptionOrNull()?.message}")
            }
        }

        runCatching {
            val req = Request.Builder()
                .url(VOICES_LIST_URL)
                .header("User-Agent", EDGE_USER_AGENT)
                .header("Origin", EDGE_ORIGIN)
                .header("Cookie", "muid=$currentMuid;")
                .header("Accept", "*/*")
                .header("Accept-Language", "pt-BR,pt;q=0.9,en-US;q=0.8,en;q=0.7")
                .get()
                .build()
            client.newCall(req).execute().use { resp ->
                if (updateClockSkewFromResponse(resp)) {
                    hasSyncedServerClock = true
                }
                if (!resp.isSuccessful) {
                    if (resp.code == 403) currentMuid = generateMuid()
                    error("HTTP ${resp.code} ao listar vozes Microsoft.")
                }
                val body = resp.body?.string().orEmpty()
                val parsed = parseVoicesJson(body)
                if (parsed.isEmpty()) error("Lista de vozes Microsoft vazia.")
                runCatching { voicesCacheFile.writeText(body) }
                sortVoicesPtFirst(mergeWithKnownMultilingualVoices(parsed))
            }
        }
    }

    suspend fun synthesizeSpeechToMp3WithBoundaries(
        text: String,
        voiceShortName: String,
        speechRate: Float,
        pitch: Float
    ): Result<MsSynthesisResult> = withContext(Dispatchers.IO) {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Texto vazio"))
        }

        val safeVoice = voiceShortName.trim().ifBlank { "pt-BR-FranciscaNeural" }
        val safeRate = speechRate.coerceIn(0.5f, 2.5f)
        val safePitch = pitch.coerceIn(0.6f, 1.6f)

        val cacheKey = sha256Hex("$safeVoice|$safeRate|$safePitch|$cleanText").take(32)
        val outMp3 = File(mp3CacheDir, "$cacheKey.mp3")
        val outMeta = File(mp3CacheDir, "$cacheKey.meta.json")
        if (outMp3.exists() && outMp3.length() > 128 && outMeta.exists()) {
            val validMp3 = runCatching {
                val head = ByteArray(4)
                outMp3.inputStream().use { it.read(head) }
                isValidMp3Header(head)
            }.getOrDefault(false)
            val cachedBounds = if (validMp3) {
                runCatching { decodeBoundariesJson(outMeta.readText()) }.getOrNull()
            } else {
                outMp3.delete()
                outMeta.delete()
                null
            }
            if (validMp3 && cachedBounds != null) {
                return@withContext Result.success(MsSynthesisResult(outMp3, cachedBounds))
            }
        }

        runCatching { pruneCacheIfLarge() }

        if (!hasSyncedServerClock) {
            currentCoroutineContext().ensureActive()
            syncServerClockFromHttp(force = false)
        }

        var res: Result<Pair<ByteArray, List<MsWordBoundary>>> =
            Result.failure(IllegalStateException("Falha ao conectar na voz neural Microsoft."))
        var sawAuthRejection = false
        for (attempt in 0..2) {
            currentCoroutineContext().ensureActive()
            if (attempt > 0) {
                if (sawAuthRejection) {
                    currentMuid = generateMuid()
                    syncServerClockFromHttp(force = true)
                } else if (!hasSyncedServerClock) {
                    syncServerClockFromHttp(force = false)
                }
                delay(if (attempt == 1) 180L else 420L)
            }
            val attemptTimeoutMs = when (attempt) {
                0 -> 12_000L
                1 -> 14_000L
                else -> 15_000L
            }
            val attemptRes = withTimeoutOrNull(attemptTimeoutMs) {
                executeWebSocketSynthesis(cleanText, safeVoice, safeRate, safePitch)
            } ?: Result.failure(IllegalStateException("Tempo esgotado ao conectar na voz neural Microsoft."))

            val audioBytes = attemptRes.getOrNull()?.first
            if (attemptRes.isSuccess && audioBytes != null && audioBytes.size > 128 && isValidMp3Header(audioBytes)) {
                res = attemptRes
                break
            } else {
                res = if (attemptRes.isSuccess) {
                    Result.failure(IllegalStateException("Áudio Microsoft retornou vazio ou inválido."))
                } else {
                    attemptRes
                }
                val errMsg = res.exceptionOrNull()?.message.orEmpty()
                sawAuthRejection = errMsg.contains("403")
                // Fail over faster on non-403 timeouts/errors so the downloader doesn't stall ~54s per segment.
                if (attempt == 1 && !sawAuthRejection) {
                    break
                }
            }
        }

        res.onSuccess { (bytes, boundaries) ->
            if (bytes.size <= 128 || !isValidMp3Header(bytes)) {
                return@withContext Result.failure(IllegalStateException("Áudio Microsoft retornou formato inválido ou vazio."))
            }
            val uniqueSuffix = "${System.nanoTime()}_${UUID.randomUUID().toString().take(8)}"
            val tmpMp3 = File(mp3CacheDir, "$cacheKey.$uniqueSuffix.mp3.tmp")
            val tmpMeta = File(mp3CacheDir, "$cacheKey.$uniqueSuffix.meta.json.tmp")
            tmpMp3.writeBytes(bytes)
            if (outMp3.exists()) outMp3.delete()
            if (!tmpMp3.renameTo(outMp3)) {
                outMp3.writeBytes(bytes)
                tmpMp3.delete()
            }
            runCatching {
                tmpMeta.writeText(encodeBoundariesJson(boundaries))
                if (outMeta.exists()) outMeta.delete()
                if (!tmpMeta.renameTo(outMeta)) {
                    outMeta.writeText(encodeBoundariesJson(boundaries))
                    tmpMeta.delete()
                }
            }
            return@withContext Result.success(MsSynthesisResult(outMp3, boundaries))
        }.onFailure { err ->
            return@withContext Result.failure(err)
        }
        Result.failure(IllegalStateException("Falha desconhecida no Microsoft TTS."))
    }

    fun lookupCachedWordBoundaries(
        text: String,
        voiceShortName: String,
        speechRate: Float,
        pitch: Float
    ): List<MsWordBoundary>? {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) return null
        val safeVoice = voiceShortName.trim().ifBlank { "pt-BR-FranciscaNeural" }
        val safeRate = speechRate.coerceIn(0.5f, 2.5f)
        val safePitch = pitch.coerceIn(0.6f, 1.6f)
        val cacheKey = sha256Hex("$safeVoice|$safeRate|$safePitch|$cleanText").take(32)
        val outMeta = File(mp3CacheDir, "$cacheKey.meta.json")
        if (!outMeta.exists()) return null
        return runCatching { decodeBoundariesJson(outMeta.readText()) }
            .getOrNull()
            ?.takeIf { it.isNotEmpty() }
    }

    private suspend fun executeWebSocketSynthesis(
        text: String,
        voiceShortName: String,
        speechRate: Float,
        pitch: Float
    ): Result<Pair<ByteArray, List<MsWordBoundary>>> = suspendCancellableCoroutine { cont ->
        val connId = UUID.randomUUID().toString().replace("-", "")
        val adjustedEpochSec = (System.currentTimeMillis() / 1000L) + clockSkewSeconds
        val secMsGec = computeSecMsGecToken(adjustedEpochSec)
        val wsUrl = "$WSS_BASE?TrustedClientToken=$TRUSTED_CLIENT_TOKEN" +
            "&Sec-MS-GEC=$secMsGec&Sec-MS-GEC-Version=$SEC_MS_GEC_VERSION&ConnectionId=$connId"

        val request = Request.Builder()
            .url(wsUrl)
            .header("Pragma", "no-cache")
            .header("Cache-Control", "no-cache")
            .header("Origin", EDGE_ORIGIN)
            .header("User-Agent", EDGE_USER_AGENT)
            .header("Cookie", "muid=$currentMuid;")
            .header("Accept-Encoding", "gzip, deflate, br")
            .header("Accept-Language", "en-US,en;q=0.9,pt-BR;q=0.8")
            .build()

        val audioBuffer = ByteArrayOutputStream()
        val boundaries = mutableListOf<MsWordBoundary>()
        var finished = false

        fun completeWith(result: Result<Pair<ByteArray, List<MsWordBoundary>>>) {
            if (finished) return
            finished = true
            if (cont.isActive) cont.resume(result)
        }

        val ws = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                updateClockSkewFromResponse(response)
                val ts = edgeTimestamp(clockSkewSeconds)
                val configMsg = buildString {
                    append("X-Timestamp:").append(ts).append("\r\n")
                    append("Content-Type:application/json; charset=utf-8\r\n")
                    append("Path:speech.config\r\n\r\n")
                    append("""{"context":{"synthesis":{"audio":{"metadataoptions":{"sentenceBoundaryEnabled":"false","wordBoundaryEnabled":"true"},"outputFormat":"audio-24khz-48kbitrate-mono-mp3"}}}}""")
                }
                webSocket.send(configMsg)

                val reqId = UUID.randomUUID().toString().replace("-", "")
                val ssml = buildSsml(text, voiceShortName, speechRate, pitch)
                val ssmlMsg = buildString {
                    append("X-RequestId:").append(reqId).append("\r\n")
                    append("Content-Type:application/ssml+xml\r\n")
                    append("X-Timestamp:").append(ts).append("\r\n")
                    append("Path:ssml\r\n\r\n")
                    append(ssml)
                }
                webSocket.send(ssmlMsg)
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                val sepIdx = text.indexOf("\r\n\r\n")
                val header = if (sepIdx >= 0) text.substring(0, sepIdx) else text
                val body = if (sepIdx >= 0) text.substring(sepIdx + 4) else ""

                when {
                    header.contains("Path:audio.metadata", ignoreCase = true) -> {
                        runCatching {
                            val obj = JSONObject(body)
                            val arr = obj.optJSONArray("Metadata") ?: return@runCatching
                            for (i in 0 until arr.length()) {
                                val item = arr.optJSONObject(i) ?: continue
                                if (item.optString("Type") == "WordBoundary") {
                                    val data = item.optJSONObject("Data") ?: continue
                                    val startMs = (data.optLong("Offset") / 10_000L).coerceAtLeast(0L)
                                    val durMs = (data.optLong("Duration") / 10_000L).coerceAtLeast(40L)
                                    val textObj = data.optJSONObject("text")
                                    val wordStr = textObj?.optString("Text").orEmpty()
                                    if (wordStr.isNotBlank()) {
                                        boundaries.add(
                                            MsWordBoundary(
                                                word = wordStr,
                                                startMs = startMs,
                                                endMs = startMs + durMs
                                            )
                                        )
                                    }
                                }
                            }
                        }
                    }
                    header.contains("Path:turn.end", ignoreCase = true) -> {
                        val bytes = audioBuffer.toByteArray()
                        runCatching { webSocket.close(1000, "done") }
                        completeWith(Result.success(bytes to boundaries.toList()))
                    }
                }
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (bytes.size <= 2) return
                val raw = bytes.toByteArray()
                val headerLen = ((raw[0].toInt() and 0xFF) shl 8) or (raw[1].toInt() and 0xFF)
                val dataStart = 2 + headerLen
                if (dataStart < raw.size) {
                    val header = String(raw, 2, headerLen.coerceAtMost(raw.size - 2), Charsets.UTF_8)
                    if (header.contains("Path:audio", ignoreCase = true)) {
                        audioBuffer.write(raw, dataStart, raw.size - dataStart)
                    }
                }
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                val bytes = audioBuffer.toByteArray()
                if (bytes.isNotEmpty()) {
                    completeWith(Result.success(bytes to boundaries.toList()))
                } else {
                    completeWith(Result.failure(IllegalStateException("Conexão Microsoft encerrada ($code): $reason")))
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                updateClockSkewFromResponse(response)
                val httpCode = response?.code
                Log.w(TAG, "MS TTS WebSocket failure (HTTP $httpCode): ${t.message}")
                val bytes = audioBuffer.toByteArray()
                if (bytes.isNotEmpty()) {
                    completeWith(Result.success(bytes to boundaries.toList()))
                } else {
                    val detail = when (httpCode) {
                        403 -> "Serviço Microsoft recusou a autenticação temporária (HTTP 403). Tentando reconectar..."
                        null -> t.localizedMessage ?: "Sem conexão com o serviço de voz Microsoft."
                        else -> "Erro HTTP $httpCode no serviço de voz Microsoft."
                    }
                    completeWith(Result.failure(IllegalStateException(detail)))
                }
            }
        })

        cont.invokeOnCancellation {
            runCatching { ws.cancel() }
        }
    }

    private fun pruneCacheIfLarge() {
        val now = System.currentTimeMillis()
        val prev = lastPruneAtMs.get()
        if (now - prev < 60_000L || !lastPruneAtMs.compareAndSet(prev, now)) return
        val files = mp3CacheDir.listFiles()?.toList() ?: return
        if (files.size > 260) {
            files.sortedBy { it.lastModified() }
                .take(files.size - 180)
                .forEach { it.delete() }
        }
    }

    companion object {
        private const val TAG = "MicrosoftTtsClient"
        const val TRUSTED_CLIENT_TOKEN = SecMsGecToken.TRUSTED_CLIENT_TOKEN
        private const val SEC_MS_GEC_VERSION = "2-143.0.3650.75"
        private const val EDGE_ORIGIN = "chrome-extension://jdiccldimpdaibmpdkjnbmckianbfold"
        private const val EDGE_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/143.0.0.0 Safari/537.36 Edg/143.0.0.0"
        private const val VOICES_LIST_URL =
            "https://speech.platform.bing.com/consumer/speech/synthesize/readaloud/voices/list?trustedclienttoken=$TRUSTED_CLIENT_TOKEN"
        private const val WSS_BASE =
            "wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1"

        @Volatile
        private var clockSkewSeconds: Long = 0L

        fun generateMuid(): String =
            UUID.randomUUID().toString().replace("-", "").uppercase(Locale.US)

        fun isValidMp3Header(bytes: ByteArray): Boolean {
            if (bytes.size < 3) return false
            val isId3 = bytes[0] == 'I'.code.toByte() && bytes[1] == 'D'.code.toByte() && bytes[2] == '3'.code.toByte()
            val isSync = bytes[0] == 0xFF.toByte() && (bytes[1].toInt() and 0xE0) == 0xE0
            return isId3 || isSync
        }

        private fun updateClockSkewFromResponse(response: Response?): Boolean {
            val dateHeader = response?.header("Date") ?: return false
            val serverDate = runCatching {
                SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US).apply {
                    timeZone = TimeZone.getTimeZone("UTC")
                }.parse(dateHeader)
            }.getOrNull() ?: return false
            val serverEpochSec = serverDate.time / 1000L
            val localEpochSec = System.currentTimeMillis() / 1000L
            clockSkewSeconds = serverEpochSec - localEpochSec
            return true
        }

        fun computeSecMsGecToken(unixSeconds: Long = (System.currentTimeMillis() / 1000L) + clockSkewSeconds): String =
            SecMsGecToken.generate(unixSeconds.toDouble())

        private fun sha256Hex(input: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }

        fun edgeTimestamp(skewSeconds: Long = clockSkewSeconds, nowMillis: Long = System.currentTimeMillis()): String {
            val sdf = SimpleDateFormat("EEE MMM dd yyyy HH:mm:ss 'GMT+0000 (Coordinated Universal Time)'", Locale.US)
            sdf.timeZone = TimeZone.getTimeZone("UTC")
            return sdf.format(Date(nowMillis + skewSeconds * 1000L))
        }

        fun buildSsml(
            text: String,
            voiceShortName: String,
            speechRate: Float,
            pitch: Float
        ): String {
            val localeMatch = Regex("^([a-zA-Z]{2,3}-[a-zA-Z]{2,4})").find(voiceShortName)?.groupValues?.getOrNull(1)
                ?: "pt-BR"
            val rateDeltaPct = ((speechRate - 1.0f) * 100f).roundToInt().coerceIn(-50, 150)
            val rateStr = if (rateDeltaPct >= 0) "+$rateDeltaPct%" else "$rateDeltaPct%"
            val pitchHz = ((pitch - 1.0f) * 50f).roundToInt().coerceIn(-50, 50)
            val pitchStr = if (pitchHz >= 0) "+${pitchHz}Hz" else "${pitchHz}Hz"
            val escaped = text
                .replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;")
            return "<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='$localeMatch'>" +
                "<voice name='$voiceShortName'>" +
                "<prosody pitch='$pitchStr' rate='$rateStr' volume='+0%'>$escaped</prosody>" +
                "</voice></speak>"
        }

        fun formatLanguageLabelPt(localeTag: String): String {
            val parts = localeTag.split("-")
            val lang = parts.getOrNull(0)?.lowercase().orEmpty()
            val region = parts.getOrNull(1)?.uppercase().orEmpty()
            val ptLocale = Locale("pt", "BR")
            val langName = when (lang) {
                "pt" -> "Português"
                "en" -> "Inglês"
                "es" -> "Espanhol"
                "fr" -> "Francês"
                "de" -> "Alemão"
                "it" -> "Italiano"
                "ja" -> "Japonês"
                "ko" -> "Coreano"
                "zh" -> "Chinês"
                "ru" -> "Russo"
                "ar" -> "Árabe"
                "nl" -> "Holandês"
                "pl" -> "Polonês"
                "tr" -> "Turco"
                "hi" -> "Hindi"
                "sv" -> "Sueco"
                "nb", "no" -> "Norueguês"
                "da" -> "Dinamarquês"
                "fi" -> "Finlandês"
                "el" -> "Grego"
                "he" -> "Hebraico"
                "uk" -> "Ucraniano"
                else -> Locale(lang).getDisplayLanguage(ptLocale)
                    .replaceFirstChar { it.uppercaseChar() }
                    .ifBlank { localeTag }
            }
            val countryName = if (region.isNotBlank()) {
                when (region) {
                    "BR" -> "Brasil"
                    "PT" -> "Portugal"
                    "US" -> "EUA"
                    "GB" -> "Reino Unido"
                    "AU" -> "Austrália"
                    "ES" -> "Espanha"
                    "MX" -> "México"
                    "AR" -> "Argentina"
                    "FR" -> "França"
                    "DE" -> "Alemanha"
                    "IT" -> "Itália"
                    "JP" -> "Japão"
                    "KR" -> "Coreia"
                    "CN" -> "China"
                    "TW" -> "Taiwan"
                    else -> region
                }
            } else ""
            return if (countryName.isNotBlank()) "$langName ($countryName)" else langName
        }

        private fun cleanVoiceDisplayName(shortName: String): String {
            val raw = shortName.substringAfterLast('-').removeSuffix("Neural").removeSuffix("Multilingual")
            val isMulti = shortName.contains("Multilingual", ignoreCase = true)
            return if (isMulti) "$raw (Multilíngue)" else raw
        }

        fun parseVoicesJson(jsonStr: String): List<MsNeuralVoice> {
            val arr = JSONArray(jsonStr)
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val shortName = obj.optString("ShortName").ifBlank { obj.optString("short_name") }.trim()
                    val locale = obj.optString("Locale").ifBlank { obj.optString("locale") }.trim()
                    val gender = obj.optString("Gender").ifBlank { obj.optString("gender") }.trim()
                    if (shortName.isBlank() || locale.isBlank()) continue
                    add(
                        MsNeuralVoice(
                            shortName = shortName,
                            displayName = cleanVoiceDisplayName(shortName),
                            locale = locale,
                            languageLabelPt = formatLanguageLabelPt(locale),
                            gender = when (gender.lowercase()) {
                                "female" -> "Feminina"
                                "male" -> "Masculina"
                                else -> gender
                            }
                        )
                    )
                }
            }
        }

        private fun sortVoicesPtFirst(list: List<MsNeuralVoice>): List<MsNeuralVoice> {
            return list.sortedWith(
                compareBy<MsNeuralVoice>(
                    {
                        when {
                            it.locale.equals("pt-BR", ignoreCase = true) -> 0
                            it.locale.startsWith("pt", ignoreCase = true) -> 1
                            it.locale.startsWith("en", ignoreCase = true) -> 2
                            it.locale.startsWith("es", ignoreCase = true) -> 3
                            else -> 4
                        }
                    },
                    { it.languageLabelPt },
                    { it.displayName }
                )
            )
        }

        private fun encodeBoundariesJson(list: List<MsWordBoundary>): String {
            val arr = JSONArray()
            for (b in list) {
                arr.put(
                    JSONObject().apply {
                        put("w", b.word)
                        put("s", b.startMs)
                        put("e", b.endMs)
                    }
                )
            }
            return arr.toString()
        }

        private fun decodeBoundariesJson(json: String): List<MsWordBoundary> {
            val arr = JSONArray(json)
            return buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        MsWordBoundary(
                            word = obj.optString("w"),
                            startMs = obj.optLong("s"),
                            endMs = obj.optLong("e")
                        )
                    )
                }
            }
        }

        data class DecodedMp3Pcm(
            val pcmBytes: ByteArray,
            val sampleRate: Int,
            val channels: Int
        )

        fun decodeMp3ToRawPcm(mp3File: File): DecodedMp3Pcm? {
            if (!mp3File.exists() || mp3File.length() == 0L) return null
            val extractor = MediaExtractor()
            var codec: MediaCodec? = null
            return try {
                extractor.setDataSource(mp3File.absolutePath)
                var audioTrackIdx = -1
                var format: MediaFormat? = null
                for (i in 0 until extractor.trackCount) {
                    val f = extractor.getTrackFormat(i)
                    val mime = f.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("audio/")) {
                        audioTrackIdx = i
                        format = f
                        break
                    }
                }
                if (audioTrackIdx < 0 || format == null) return null
                extractor.selectTrack(audioTrackIdx)
                val mime = format.getString(MediaFormat.KEY_MIME).orEmpty()
                var sampleRate = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 24000
                var channels = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 1

                codec = MediaCodec.createDecoderByType(mime)
                codec.configure(format, null, null, 0)
                codec.start()

                val pcmOut = ByteArrayOutputStream()
                val bufInfo = MediaCodec.BufferInfo()
                var sawInputEos = false
                var sawOutputEos = false
                var idleIterations = 0

                while (!sawOutputEos && idleIterations < 800) {
                    if (!sawInputEos) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            val sampleSize = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                            if (sampleSize < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                sawInputEos = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufInfo, 10_000L)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            idleIterations = 0
                            val outFmt = codec.outputFormat
                            if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            }
                            if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                channels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            }
                        }
                        outIdx >= 0 -> {
                            idleIterations = 0
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && bufInfo.size > 0) {
                                outBuf.position(bufInfo.offset)
                                outBuf.limit(bufInfo.offset + bufInfo.size)
                                val chunk = ByteArray(bufInfo.size)
                                outBuf.get(chunk)
                                pcmOut.write(chunk)
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                sawOutputEos = true
                            }
                        }
                        else -> idleIterations++
                    }
                }

                val pcmBytes = pcmOut.toByteArray()
                if (pcmBytes.isEmpty()) null else DecodedMp3Pcm(pcmBytes, sampleRate, channels)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to decode MP3 to raw PCM", e)
                null
            } finally {
                runCatching { codec?.stop(); codec?.release() }
                runCatching { extractor.release() }
            }
        }

        fun decodeMp3ToMonoShorts(mp3File: File, targetSampleRate: Int = 24000): ShortArray? {
            val decoded = decodeMp3ToRawPcm(mp3File) ?: return null
            val raw = decoded.pcmBytes
            val sampleCount = raw.size / 2
            if (sampleCount <= 0) return null
            val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
            val ch = decoded.channels.coerceIn(1, 2)
            val monoCount = sampleCount / ch
            if (monoCount <= 0) return null
            val mono = ShortArray(monoCount)
            if (ch == 1) {
                bb.asShortBuffer().get(mono, 0, monoCount)
            } else {
                for (i in 0 until monoCount) {
                    val l = bb.getShort(i * 4).toInt()
                    val r = bb.getShort(i * 4 + 2).toInt()
                    mono[i] = ((l + r) / 2).toShort()
                }
            }
            val srcRate = decoded.sampleRate.coerceAtLeast(8000)
            return if (srcRate == targetSampleRate) {
                mono
            } else {
                AudioExportEngine.resampleLinear(mono, srcRate, targetSampleRate)
            }
        }

        fun decodeMp3ToMono48kPcm(mp3File: File): ByteArray? {
            val outMono = decodeMp3ToMonoShorts(mp3File, 48000) ?: return null
            val outBytes = ByteArray(outMono.size * 2)
            ByteBuffer.wrap(outBytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer().put(outMono)
            return outBytes
        }

        fun decodeMp3ToWavFile(mp3File: File, wavOutFile: File): Boolean {
            val decoded = decodeMp3ToRawPcm(mp3File) ?: return false
            writeWavFile(wavOutFile, decoded.pcmBytes, decoded.sampleRate, decoded.channels)
            return true
        }

        private fun writeWavFile(dest: File, pcmBytes: ByteArray, sampleRate: Int, channels: Int) {
            val dataLen = pcmBytes.size
            val ch = channels.coerceIn(1, 2)
            val byteRate = sampleRate * ch * 2
            val blockAlign = ch * 2
            val header = ByteArray(44)
            val bb = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
            header[0] = 'R'.code.toByte(); header[1] = 'I'.code.toByte(); header[2] = 'F'.code.toByte(); header[3] = 'F'.code.toByte()
            bb.putInt(4, 36 + dataLen)
            header[8] = 'W'.code.toByte(); header[9] = 'A'.code.toByte(); header[10] = 'V'.code.toByte(); header[11] = 'E'.code.toByte()
            header[12] = 'f'.code.toByte(); header[13] = 'm'.code.toByte(); header[14] = 't'.code.toByte(); header[15] = ' '.code.toByte()
            bb.putInt(16, 16)
            bb.putShort(20, 1)
            bb.putShort(22, ch.toShort())
            bb.putInt(24, sampleRate)
            bb.putInt(28, byteRate)
            bb.putShort(32, blockAlign.toShort())
            bb.putShort(34, 16)
            header[36] = 'd'.code.toByte(); header[37] = 'a'.code.toByte(); header[38] = 't'.code.toByte(); header[39] = 'a'.code.toByte()
            bb.putInt(40, dataLen)
            FileOutputStream(dest).use { out ->
                out.write(header)
                out.write(pcmBytes)
            }
        }

        /**
         * Microsoft's public Edge `voices/list` endpoint omits several active Multilingual Neural
         * voices (e.g. Remy, Giuseppe, Vivienne, Florian, Seraphina, Thalita). Merging this list
         * guarantees they remain selectable and deduplicated after every refresh/cache load.
         */
        val KNOWN_MULTILINGUAL_VOICES = listOf(
            MsNeuralVoice("pt-BR-ThalitaMultilingualNeural", "Thalita (Multilíngue)", "pt-BR", "Português (Brasil)", "Feminina"),
            MsNeuralVoice("en-US-AvaMultilingualNeural", "Ava (Multilíngue)", "en-US", "Inglês (EUA)", "Feminina"),
            MsNeuralVoice("en-US-AndrewMultilingualNeural", "Andrew (Multilíngue)", "en-US", "Inglês (EUA)", "Masculina"),
            MsNeuralVoice("en-US-EmmaMultilingualNeural", "Emma (Multilíngue)", "en-US", "Inglês (EUA)", "Feminina"),
            MsNeuralVoice("en-US-BrianMultilingualNeural", "Brian (Multilíngue)", "en-US", "Inglês (EUA)", "Masculina"),
            MsNeuralVoice("en-AU-WilliamMultilingualNeural", "William (Multilíngue)", "en-AU", "Inglês (Austrália)", "Masculina"),
            MsNeuralVoice("fr-FR-RemyMultilingualNeural", "Remy (Multilíngue)", "fr-FR", "Francês (França)", "Masculina"),
            MsNeuralVoice("fr-FR-VivienneMultilingualNeural", "Vivienne (Multilíngue)", "fr-FR", "Francês (França)", "Feminina"),
            MsNeuralVoice("it-IT-GiuseppeMultilingualNeural", "Giuseppe (Multilíngue)", "it-IT", "Italiano (Itália)", "Masculina"),
            MsNeuralVoice("de-DE-FlorianMultilingualNeural", "Florian (Multilíngue)", "de-DE", "Alemão (Alemanha)", "Masculina"),
            MsNeuralVoice("de-DE-SeraphinaMultilingualNeural", "Seraphina (Multilíngue)", "de-DE", "Alemão (Alemanha)", "Feminina"),
            MsNeuralVoice("ko-KR-HyunsuMultilingualNeural", "Hyunsu (Multilíngue)", "ko-KR", "Coreano (Coreia)", "Masculina")
        )

        internal fun mergeWithKnownMultilingualVoices(voices: List<MsNeuralVoice>): List<MsNeuralVoice> {
            val byKey = LinkedHashMap<String, MsNeuralVoice>(voices.size + KNOWN_MULTILINGUAL_VOICES.size)
            for (v in voices) {
                byKey[v.shortName.lowercase(Locale.US)] = v
            }
            for (mv in KNOWN_MULTILINGUAL_VOICES) {
                byKey.putIfAbsent(mv.shortName.lowercase(Locale.US), mv)
            }
            return byKey.values.toList()
        }

        val DEFAULT_NEURAL_VOICES = listOf(
            MsNeuralVoice("pt-BR-FranciscaNeural", "Francisca", "pt-BR", "Português (Brasil)", "Feminina"),
            MsNeuralVoice("pt-BR-AntonioNeural", "Antonio", "pt-BR", "Português (Brasil)", "Masculina"),
            MsNeuralVoice("pt-BR-ThalitaMultilingualNeural", "Thalita (Multilíngue)", "pt-BR", "Português (Brasil)", "Feminina"),
            MsNeuralVoice("pt-PT-RaquelNeural", "Raquel", "pt-PT", "Português (Portugal)", "Feminina"),
            MsNeuralVoice("pt-PT-DuarteNeural", "Duarte", "pt-PT", "Português (Portugal)", "Masculina"),
            MsNeuralVoice("en-US-AvaMultilingualNeural", "Ava (Multilíngue)", "en-US", "Inglês (EUA)", "Feminina"),
            MsNeuralVoice("en-US-AndrewMultilingualNeural", "Andrew (Multilíngue)", "en-US", "Inglês (EUA)", "Masculina"),
            MsNeuralVoice("en-US-EmmaMultilingualNeural", "Emma (Multilíngue)", "en-US", "Inglês (EUA)", "Feminina"),
            MsNeuralVoice("en-US-BrianMultilingualNeural", "Brian (Multilíngue)", "en-US", "Inglês (EUA)", "Masculina"),
            MsNeuralVoice("en-AU-WilliamMultilingualNeural", "William (Multilíngue)", "en-AU", "Inglês (Austrália)", "Masculina"),
            MsNeuralVoice("en-US-AriaNeural", "Aria", "en-US", "Inglês (EUA)", "Feminina"),
            MsNeuralVoice("en-US-GuyNeural", "Guy", "en-US", "Inglês (EUA)", "Masculina"),
            MsNeuralVoice("en-US-JennyNeural", "Jenny", "en-US", "Inglês (EUA)", "Feminina"),
            MsNeuralVoice("en-GB-SoniaNeural", "Sonia", "en-GB", "Inglês (Reino Unido)", "Feminina"),
            MsNeuralVoice("en-GB-RyanNeural", "Ryan", "en-GB", "Inglês (Reino Unido)", "Masculina"),
            MsNeuralVoice("es-ES-ElviraNeural", "Elvira", "es-ES", "Espanhol (Espanha)", "Feminina"),
            MsNeuralVoice("es-ES-AlvaroNeural", "Alvaro", "es-ES", "Espanhol (Espanha)", "Masculina"),
            MsNeuralVoice("es-MX-DaliaNeural", "Dalia", "es-MX", "Espanhol (México)", "Feminina"),
            MsNeuralVoice("es-MX-JorgeNeural", "Jorge", "es-MX", "Espanhol (México)", "Masculina"),
            MsNeuralVoice("es-AR-ElenaNeural", "Elena", "es-AR", "Espanhol (Argentina)", "Feminina"),
            MsNeuralVoice("es-AR-TomasNeural", "Tomas", "es-AR", "Espanhol (Argentina)", "Masculina"),
            MsNeuralVoice("fr-FR-RemyMultilingualNeural", "Remy (Multilíngue)", "fr-FR", "Francês (França)", "Masculina"),
            MsNeuralVoice("fr-FR-VivienneMultilingualNeural", "Vivienne (Multilíngue)", "fr-FR", "Francês (França)", "Feminina"),
            MsNeuralVoice("fr-FR-DeniseNeural", "Denise", "fr-FR", "Francês (França)", "Feminina"),
            MsNeuralVoice("fr-FR-HenriNeural", "Henri", "fr-FR", "Francês (França)", "Masculina"),
            MsNeuralVoice("de-DE-FlorianMultilingualNeural", "Florian (Multilíngue)", "de-DE", "Alemão (Alemanha)", "Masculina"),
            MsNeuralVoice("de-DE-SeraphinaMultilingualNeural", "Seraphina (Multilíngue)", "de-DE", "Alemão (Alemanha)", "Feminina"),
            MsNeuralVoice("de-DE-KatjaNeural", "Katja", "de-DE", "Alemão (Alemanha)", "Feminina"),
            MsNeuralVoice("de-DE-ConradNeural", "Conrad", "de-DE", "Alemão (Alemanha)", "Masculina"),
            MsNeuralVoice("it-IT-GiuseppeMultilingualNeural", "Giuseppe (Multilíngue)", "it-IT", "Italiano (Itália)", "Masculina"),
            MsNeuralVoice("it-IT-ElsaNeural", "Elsa", "it-IT", "Italiano (Itália)", "Feminina"),
            MsNeuralVoice("it-IT-DiegoNeural", "Diego", "it-IT", "Italiano (Itália)", "Masculina"),
            MsNeuralVoice("ja-JP-NanamiNeural", "Nanami", "ja-JP", "Japonês (Japão)", "Feminina"),
            MsNeuralVoice("ja-JP-KeitaNeural", "Keita", "ja-JP", "Japonês (Japão)", "Masculina"),
            MsNeuralVoice("ko-KR-HyunsuMultilingualNeural", "Hyunsu (Multilíngue)", "ko-KR", "Coreano (Coreia)", "Masculina"),
            MsNeuralVoice("ko-KR-SunHiNeural", "SunHi", "ko-KR", "Coreano (Coreia)", "Feminina"),
            MsNeuralVoice("ko-KR-InJoonNeural", "InJoon", "ko-KR", "Coreano (Coreia)", "Masculina"),
            MsNeuralVoice("zh-CN-XiaoxiaoNeural", "Xiaoxiao", "zh-CN", "Chinês (China)", "Feminina"),
            MsNeuralVoice("zh-CN-YunxiNeural", "Yunxi", "zh-CN", "Chinês (China)", "Masculina")
        )
    }
}
