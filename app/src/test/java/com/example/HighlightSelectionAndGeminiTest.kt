package com.example

import com.example.data.local.AiProviderOption
import com.example.data.local.GeminiApiKeyEntry
import com.example.data.local.UserAiSettings
import com.example.data.remote.GeminiReaderService
import com.example.engine.OnlineTranslatorFallback
import com.example.engine.PortuguesePhonemizer
import com.example.engine.TtsAudiobookManager
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetAddress
import java.net.ServerSocket

class HighlightSelectionAndGeminiTest {

    @Test
    fun parentheticalNormalization_keepsEachWordSingleWord() {
        val sample1 = "influenciar positivamente seu humor (e comportamento), tornando-se"
        val mapped1 = PortuguesePhonemizer.normalizePortugueseTextMapped(sample1)
        val slices1 = TtsAudiobookManager.findSpeakableWordSlices(mapped1.text)
        assertTrue("Expected non-empty word slices", slices1.isNotEmpty())
        for (slice in slices1) {
            val origStart = mapped1.mapToOriginalStart[slice.range.first]
            val origEnd = mapped1.mapToOriginalEnd[slice.range.last]
            val clamped = TtsAudiobookManager.clampToSingleWordIfNeeded(
                segmentText = sample1,
                origStartRel = origStart,
                origEndRelExcl = origEnd,
                spokenToken = slice.value
            )
            val origWord = sample1.substring(clamped.first, clamped.second)
            assertFalse(
                "Word '${slice.value}' mapped to multi-word span '$origWord'",
                origWord.contains(' ') || origWord.contains('(') || origWord.contains(')')
            )
        }
    }

    @Test
    fun longParenthetical_neverMergesIntoOneHighlight() {
        val sample2 = "ele automaticamente (i.e., sem conhecimento consciente) e seletivamente"
        val mapped2 = PortuguesePhonemizer.normalizePortugueseTextMapped(sample2)
        val slices2 = TtsAudiobookManager.findSpeakableWordSlices(mapped2.text)
        val words = slices2.map { slice ->
            val origStart = mapped2.mapToOriginalStart[slice.range.first]
            val origEnd = mapped2.mapToOriginalEnd[slice.range.last]
            val clamped = TtsAudiobookManager.clampToSingleWordIfNeeded(
                segmentText = sample2,
                origStartRel = origStart,
                origEndRelExcl = origEnd,
                spokenToken = slice.value
            )
            sample2.substring(clamped.first, clamped.second)
        }
        assertTrue("Should highlight 'automaticamente' by itself", words.contains("automaticamente"))
        assertTrue("Should highlight 'conhecimento' by itself", words.contains("conhecimento"))
        assertTrue("Should highlight 'consciente' by itself", words.contains("consciente"))
        assertTrue("Should never contain spaces in any word highlight: $words", words.none { it.contains(' ') })
    }

    @Test
    fun clampToSingleWordIfNeeded_splitsMultiWordSpan() {
        val text = "seu humor (e comportamento), tornando-se"
        val clamped = TtsAudiobookManager.clampToSingleWordIfNeeded(
            segmentText = text,
            origStartRel = 4,
            origEndRelExcl = 27,
            spokenToken = "comportamento"
        )
        assertEquals("comportamento", text.substring(clamped.first, clamped.second))
    }

    @Test
    fun translatorDisplayName_coversAllEngines() {
        assertEquals("Automático", OnlineTranslatorFallback.translatorDisplayName("AUTO"))
        assertEquals("Google Tradutor", OnlineTranslatorFallback.translatorDisplayName("GOOGLE_WEB"))
        assertEquals("MyMemory", OnlineTranslatorFallback.translatorDisplayName("MYMEMORY"))
        assertEquals("LibreTranslate", OnlineTranslatorFallback.translatorDisplayName("LIBRETRANSLATE"))
        assertEquals("IA Configurada", OnlineTranslatorFallback.translatorDisplayName("AI"))
    }

    @Test
    fun geminiModels_defaultToActive3xSeriesAndFallbackCleanlyOn404() {
        assertEquals("gemini-3.5-flash-lite", AiProviderOption.GEMINI_API.defaultModel)
        assertEquals("gemini-3.5-flash-lite", AiProviderOption.FIREBASE_GEMINI.defaultModel)

        val candidatesFromLegacy = GeminiReaderService.buildGeminiFallbackModels("models/gemini-2.5-flash")
        assertEquals("gemini-2.5-flash", candidatesFromLegacy.first())
        assertTrue(candidatesFromLegacy.contains("gemini-3.5-flash-lite"))
        assertTrue(candidatesFromLegacy.contains("gemini-3.6-flash"))
        assertEquals(candidatesFromLegacy.distinct().size, candidatesFromLegacy.size)

        assertTrue(GeminiReaderService.isGeminiModelUnavailableError(404, ""))
        assertTrue(
            GeminiReaderService.isGeminiModelUnavailableError(
                400,
                "This model models/gemini-2.5-flash is no longer available to new users."
            )
        )
        assertFalse(GeminiReaderService.isGeminiModelUnavailableError(429, "Quota exceeded"))
        assertFalse(GeminiReaderService.isGeminiModelUnavailableError(401, "API key invalid"))

        assertTrue(GeminiReaderService.isGeminiQuotaExceeded(429, ""))
        assertTrue(GeminiReaderService.isGeminiQuotaExceeded(403, """{"error":{"status":"RESOURCE_EXHAUSTED"}}"""))
        assertFalse(GeminiReaderService.isGeminiQuotaExceeded(401, "Invalid API key"))

        val activeFallbacks = GeminiReaderService.buildGeminiFallbackModels("gemini-3.5-flash-lite")
        assertFalse(activeFallbacks.contains("gemini-2.5-flash"))
        assertTrue(activeFallbacks.contains("gemini-3.8-flash-lite"))

        val suggested = GeminiReaderService.extractSuggestedGeminiModel(
            "This model models/gemini-2.5-flash is no longer available to new users. Please update your code to use models/gemini-3.5-flash-lite for the latest features."
        )
        assertEquals("gemini-3.5-flash-lite", suggested)

        val listJson = """
            {
              "models": [
                {"name": "models/gemini-2.5-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.8-flash-lite-tts", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-embedding-001", "supportedGenerationMethods": ["embedContent"]},
                {"name": "models/gemini-3.8-flash", "supportedGenerationMethods": ["generateContent"]},
                {"name": "models/gemini-3.5-flash-lite", "supportedGenerationMethods": ["generateContent"]}
              ]
            }
        """.trimIndent()
        val ranked = GeminiReaderService.parseAndRankDiscoveredGeminiModels(listJson)
        assertEquals(listOf("gemini-3.5-flash-lite", "gemini-3.8-flash", "gemini-2.5-flash"), ranked)
    }

    @Test
    fun geminiMultiKeySettings_masksAndOrdersActiveKeyFirst() {
        val k1 = GeminiApiKeyEntry("k1", "Chave Principal", "AIzaSyABCDEF1234x9A2")
        val k2 = GeminiApiKeyEntry("k2", "Chave Reserva", "AIzaSyZZZZZZ9999b7Q1")
        assertEquals("...x9A2", k1.maskedKey())
        assertEquals("...b7Q1", k2.maskedKey())

        val settings = UserAiSettings(
            provider = AiProviderOption.GEMINI_API,
            geminiApiKeys = listOf(k1, k2),
            activeGeminiKeyId = "k2"
        )
        assertEquals("k2", settings.activeGeminiEntry()?.id)
        assertEquals(k2.key, settings.apiKeyFor(AiProviderOption.GEMINI_API))
        assertEquals(listOf("k2", "k1"), settings.resolvedGeminiKeys().map { it.id })

        // Legacy fallback when only apiKeys[GEMINI_API] exists
        val legacySettings = UserAiSettings(
            provider = AiProviderOption.GEMINI_API,
            apiKeys = mapOf(AiProviderOption.GEMINI_API.name to "AIzaSyLEGACYKEY9988")
        )
        assertEquals("legacy_gemini", legacySettings.activeGeminiEntry()?.id)
        assertEquals("...9988", legacySettings.activeGeminiEntry()?.maskedKey())
        assertEquals("AIzaSyLEGACYKEY9988", legacySettings.apiKeyFor(AiProviderOption.GEMINI_API))
    }

    @Test
    fun geminiApi429Failover_switchesToReserveKeyAndFailsOnlyWhenAllExhausted() = runBlocking {
        val seenKeys = mutableListOf<String>()
        val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                runCatching {
                    val input = socket.getInputStream()
                    var headerKey = ""
                    var contentLength = 0
                    val lineBuf = java.io.ByteArrayOutputStream()
                    while (true) {
                        lineBuf.reset()
                        while (true) {
                            val b = input.read()
                            if (b < 0 || b == '\n'.code) break
                            if (b != '\r'.code) lineBuf.write(b)
                        }
                        val line = lineBuf.toString(Charsets.UTF_8.name())
                        if (line.isEmpty()) break
                        if (line.startsWith("x-goog-api-key:", ignoreCase = true)) {
                            headerKey = line.substringAfter(":").trim()
                        } else if (line.startsWith("Content-Length:", ignoreCase = true)) {
                            contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                        }
                    }
                    if (contentLength > 0) {
                        val bodyBytes = ByteArray(contentLength)
                        var read = 0
                        while (read < contentLength) {
                            val r = input.read(bodyBytes, read, contentLength - read)
                            if (r <= 0) break
                            read += r
                        }
                    }
                    seenKeys.add(headerKey)
                    val (status, jsonBody) = if (headerKey == "key-one-429" || headerKey == "key-three-429") {
                        "429 Too Many Requests" to """{"error":{"code":429,"message":"Quota exceeded","status":"RESOURCE_EXHAUSTED"}}"""
                    } else {
                        "200 OK" to """{"candidates":[{"content":{"parts":[{"text":"Conexão OK."}]}}]}"""
                    }
                    val resp = "HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${jsonBody.toByteArray().size}\r\nConnection: close\r\n\r\n$jsonBody"
                    socket.getOutputStream().write(resp.toByteArray())
                    socket.getOutputStream().flush()
                    socket.close()
                }
            }
        }
        serverThread.isDaemon = true
        serverThread.start()

        try {
            val switchedTo = mutableListOf<String>()
            val service = GeminiReaderService().apply {
                geminiBaseUrlOverride = "http://127.0.0.1:${server.localPort}"
                onGeminiActiveKeyAutoSwitched = { entry -> switchedTo.add(entry.id) }
            }

            // 1) Key 1 hits 429, auto-switches to Key 2, succeeds without surfacing an error
            val okSettings = UserAiSettings(
                provider = AiProviderOption.GEMINI_API,
                geminiApiKeys = listOf(
                    GeminiApiKeyEntry("id1", "Chave Principal", "key-one-429"),
                    GeminiApiKeyEntry("id2", "Chave Reserva", "key-two-ok")
                ),
                activeGeminiKeyId = "id1"
            )
            val successResult = service.testConnection(okSettings)
            assertTrue("Expected retry with key 2 to succeed, got $successResult", successResult.isSuccess)
            assertEquals(listOf("key-one-429", "key-two-ok"), seenKeys)
            assertEquals(listOf("id2"), switchedTo)

            // 2) All keys hit 429 -> returns quota exhausted failure
            val exhaustedSettings = UserAiSettings(
                provider = AiProviderOption.GEMINI_API,
                geminiApiKeys = listOf(
                    GeminiApiKeyEntry("id1", "Chave Principal", "key-one-429"),
                    GeminiApiKeyEntry("id3", "Chave Reserva", "key-three-429")
                ),
                activeGeminiKeyId = "id1"
            )
            val failResult = service.testConnection(exhaustedSettings)
            assertTrue("Expected failure when all keys hit 429", failResult.isFailure)
            val msg = failResult.exceptionOrNull()?.message.orEmpty()
            assertTrue("Expected 429 daily quota exhausted message, got: $msg", msg.contains("429") && msg.contains("Cota"))
        } finally {
            server.close()
        }
    }

    @Test
    fun geminiApi503HighDemand_switchesToNextAvailableModelAndExplainsSharedLoadIfAllBusy() = runBlocking {
        val seenPaths = mutableListOf<String>()
        val forceAll503 = java.util.concurrent.atomic.AtomicBoolean(false)
        val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                runCatching {
                    val input = socket.getInputStream()
                    var requestLine = ""
                    var contentLength = 0
                    val lineBuf = java.io.ByteArrayOutputStream()
                    while (true) {
                        lineBuf.reset()
                        while (true) {
                            val b = input.read()
                            if (b < 0 || b == '\n'.code) break
                            if (b != '\r'.code) lineBuf.write(b)
                        }
                        val line = lineBuf.toString(Charsets.UTF_8.name())
                        if (requestLine.isEmpty()) requestLine = line
                        if (line.isEmpty()) break
                        if (line.startsWith("Content-Length:", ignoreCase = true)) {
                            contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                        }
                    }
                    if (contentLength > 0) {
                        val bodyBytes = ByteArray(contentLength)
                        var read = 0
                        while (read < contentLength) {
                            val r = input.read(bodyBytes, read, contentLength - read)
                            if (r <= 0) break
                            read += r
                        }
                    }
                    val path = requestLine.substringAfter(" ").substringBefore(" ")
                    seenPaths.add(path)
                    val (status, jsonBody) = when {
                        path.endsWith("/models") -> {
                            "200 OK" to """{"models":[]}"""
                        }
                        forceAll503.get() -> {
                            "503 Service Unavailable" to """{"error":{"code":503,"message":"This model is currently experiencing high demand. Spikes in demand are usually temporary. Please try again later.","status":"UNAVAILABLE"}}"""
                        }
                        path.contains("gemini-3.5-flash-lite") -> {
                            "503 Service Unavailable" to """{"error":{"code":503,"message":"This model is currently experiencing high demand. Spikes in demand are usually temporary. Please try again later.","status":"UNAVAILABLE"}}"""
                        }
                        else -> {
                            "200 OK" to """{"candidates":[{"content":{"parts":[{"text":"Conexão OK."}]}}]}"""
                        }
                    }
                    val resp = "HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${jsonBody.toByteArray().size}\r\nConnection: close\r\n\r\n$jsonBody"
                    socket.getOutputStream().write(resp.toByteArray())
                    socket.getOutputStream().flush()
                    socket.close()
                }
            }
        }
        serverThread.isDaemon = true
        serverThread.start()

        try {
            val service = GeminiReaderService().apply {
                geminiBaseUrlOverride = "http://127.0.0.1:${server.localPort}"
            }
            val singleKeySettings = UserAiSettings(
                provider = AiProviderOption.GEMINI_API,
                geminiApiKeys = listOf(GeminiApiKeyEntry("id1", "Chave Única", "single-user-key")),
                activeGeminiKeyId = "id1"
            )

            // 1) Primary model returns 503 high demand -> automatically falls back to next model and succeeds
            val recovered = service.testConnection(singleKeySettings)
            assertTrue("Expected 503 failover to next model to succeed, got $recovered", recovered.isSuccess)
            assertTrue(
                "Expected at least 2 model attempts after 503, got $seenPaths",
                seenPaths.size >= 2 && seenPaths.first().contains("gemini-3.5-flash-lite")
            )

            // 2) When all models return 503 -> returns friendly congestion error reassuring user
            seenPaths.clear()
            forceAll503.set(true)
            val allBusy = service.testConnection(singleKeySettings)
            assertTrue("Expected failure when all models return 503", allBusy.isFailure)
            val errMsg = allBusy.exceptionOrNull()?.message.orEmpty()
            assertTrue("Expected friendly congestion error message, got: $errMsg", errMsg.contains("503") && errMsg.contains("sua chave"))
        } finally {
            server.close()
        }
    }

    @Test
    fun geminiApiSingleKeyPerModel429_fallsBackToAlternateModelBeforeFailing() = runBlocking {
        val seenPaths = mutableListOf<String>()
        val server = ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"))
        val serverThread = Thread {
            while (!server.isClosed) {
                val socket = runCatching { server.accept() }.getOrNull() ?: break
                runCatching {
                    val input = socket.getInputStream()
                    var requestLine = ""
                    var contentLength = 0
                    val lineBuf = java.io.ByteArrayOutputStream()
                    while (true) {
                        lineBuf.reset()
                        while (true) {
                            val b = input.read()
                            if (b < 0 || b == '\n'.code) break
                            if (b != '\r'.code) lineBuf.write(b)
                        }
                        val line = lineBuf.toString(Charsets.UTF_8.name())
                        if (requestLine.isEmpty()) requestLine = line
                        if (line.isEmpty()) break
                        if (line.startsWith("Content-Length:", ignoreCase = true)) {
                            contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
                        }
                    }
                    if (contentLength > 0) {
                        val bodyBytes = ByteArray(contentLength)
                        var read = 0
                        while (read < contentLength) {
                            val r = input.read(bodyBytes, read, contentLength - read)
                            if (r <= 0) break
                            read += r
                        }
                    }
                    val path = requestLine.substringAfter(" ").substringBefore(" ")
                    seenPaths.add(path)
                    val (status, jsonBody) = if (path.contains("gemini-2.5-flash-lite")) {
                        "200 OK" to """{"candidates":[{"content":{"parts":[{"text":"Conexão OK."}]}}]}"""
                    } else {
                        "429 Too Many Requests" to """{"error":{"code":429,"message":"Quota exceeded for model","status":"RESOURCE_EXHAUSTED"}}"""
                    }
                    val resp = "HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${jsonBody.toByteArray().size}\r\nConnection: close\r\n\r\n$jsonBody"
                    socket.getOutputStream().write(resp.toByteArray())
                    socket.getOutputStream().flush()
                    socket.close()
                }
            }
        }
        serverThread.isDaemon = true
        serverThread.start()

        try {
            val service = GeminiReaderService().apply {
                geminiBaseUrlOverride = "http://127.0.0.1:${server.localPort}"
            }
            val singleKeySettings = UserAiSettings(
                provider = AiProviderOption.GEMINI_API,
                geminiApiKeys = listOf(GeminiApiKeyEntry("id1", "Chave Única", "single-user-key")),
                activeGeminiKeyId = "id1"
            )
            val result = service.testConnection(singleKeySettings)
            assertTrue("Expected single-key per-model 429 to fall back to gemini-2.5-flash-lite, got $result", result.isSuccess)
            assertTrue("Expected gemini-2.5-flash-lite to be reached, got $seenPaths", seenPaths.any { it.contains("gemini-2.5-flash-lite") })
        } finally {
            server.close()
        }
    }
}
