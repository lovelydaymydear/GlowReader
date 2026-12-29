package com.example

import com.example.engine.OnlineTranslatorFallback
import kotlinx.coroutines.test.runTest
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.util.Collections

@RunWith(RobolectricTestRunner::class)
class OnlineTranslatorIndependenceAndBatchTest {

    @After
    fun tearDown() {
        OnlineTranslatorFallback.clientOverrideForTests = null
        OnlineTranslatorFallback.googleEndpointOverrideForTests = null
        OnlineTranslatorFallback.myMemoryEndpointOverrideForTests = null
        OnlineTranslatorFallback.libreEndpointOverrideForTests = null
    }

    private fun fakeClient(handler: (Request, String) -> Response): OkHttpClient {
        return OkHttpClient.Builder()
            .addInterceptor(Interceptor { chain ->
                val req = chain.request()
                val bodyStr = req.body?.let { body ->
                    val buf = Buffer()
                    body.writeTo(buf)
                    buf.readUtf8()
                }.orEmpty()
                handler(req, bodyStr)
            })
            .build()
    }

    private fun jsonResponse(request: Request, code: Int, json: String): Response =
        Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message(if (code in 200..299) "OK" else "Error")
            .body(json.toResponseBody("application/json; charset=utf-8".toMediaType()))
            .build()

    private fun googleResponseBody(translated: String): String {
        val seg = JSONArray().put(translated).put("orig")
        val inner = JSONArray().put(seg)
        return JSONArray().put(inner).toString()
    }

    @Test
    fun providerOrderForEngine_isStrictlyIndependent() {
        assertEquals(listOf("GOOGLE_WEB"), OnlineTranslatorFallback.providerOrderForEngine("GOOGLE_WEB"))
        assertEquals(listOf("GOOGLE_WEB"), OnlineTranslatorFallback.providerOrderForEngine("GOOGLE"))
        assertEquals(listOf("MYMEMORY"), OnlineTranslatorFallback.providerOrderForEngine("MYMEMORY"))
        assertEquals(listOf("LIBRETRANSLATE"), OnlineTranslatorFallback.providerOrderForEngine("LIBRETRANSLATE"))
        assertEquals(
            listOf("GOOGLE_WEB", "MYMEMORY", "LIBRETRANSLATE"),
            OnlineTranslatorFallback.providerOrderForEngine("AUTO")
        )
    }

    @Test
    fun myMemoryFailure_neverCallsGoogleOrLibre() = runTest {
        val calledHosts = Collections.synchronizedList(mutableListOf<String>())
        OnlineTranslatorFallback.clientOverrideForTests = fakeClient { req, _ ->
            calledHosts.add(req.url.host)
            jsonResponse(req, 500, """{"responseStatus":500,"responseDetails":"fail"}""")
        }

        val res = OnlineTranslatorFallback.translateTextDetailed(
            text = "Hello world from chapter one.",
            targetLang = "Português",
            engine = "MYMEMORY"
        )

        assertTrue("Expected failure when MyMemory fails", res.isFailure)
        assertTrue(calledHosts.isNotEmpty())
        assertTrue(
            "MYMEMORY must never call Google or LibreTranslate, called=$calledHosts",
            calledHosts.all { it.contains("mymemory") }
        )
    }

    @Test
    fun libreTranslateFailure_neverCallsGoogleOrMyMemory() = runTest {
        val calledHosts = Collections.synchronizedList(mutableListOf<String>())
        OnlineTranslatorFallback.clientOverrideForTests = fakeClient { req, _ ->
            calledHosts.add(req.url.host)
            jsonResponse(req, 400, """{"error":"Get an API key at libretranslate.com"}""")
        }

        val res = OnlineTranslatorFallback.translateTextDetailed(
            text = "The sky was calm above the harbor.",
            targetLang = "Português",
            engine = "LIBRETRANSLATE"
        )

        assertTrue(res.isFailure)
        assertTrue(
            "LIBRETRANSLATE error must mention API key requirement: ${res.exceptionOrNull()?.message}",
            res.exceptionOrNull()?.message?.contains("chave API", ignoreCase = true) == true
        )
        assertTrue(
            "LIBRETRANSLATE must never call Google or MyMemory, called=$calledHosts",
            calledHosts.all { it.contains("libretranslate") }
        )
    }

    @Test
    fun googleUsesPostAndBatchesMultipleParagraphsIntoSingleRequest() = runTest {
        val requestMethods = Collections.synchronizedList(mutableListOf<String>())
        OnlineTranslatorFallback.clientOverrideForTests = fakeClient { req, body ->
            requestMethods.add(req.method)
            val qEncoded = body.split('&').firstOrNull { it.startsWith("q=") }?.removePrefix("q=").orEmpty()
            val q = java.net.URLDecoder.decode(qEncoded, "UTF-8")
            val tr = q.split('\n').joinToString("\n") { "[PT] $it" }
            jsonResponse(req, 200, googleResponseBody(tr))
        }

        val text = listOf(
            "First paragraph in English.",
            "Second paragraph in English.",
            "Third paragraph in English.",
            "Fourth paragraph in English."
        ).joinToString("\n\n")

        val res = OnlineTranslatorFallback.translateTextDetailed(text, "Português", "GOOGLE_WEB")
        assertTrue(res.isSuccess)
        val detailed = res.getOrThrow()
        assertTrue(detailed.isComplete)
        assertEquals("Should batch all 4 short paragraphs into 1 POST request", 1, requestMethods.size)
        assertEquals("POST", requestMethods.first())
        assertTrue(detailed.text.contains("[PT] First paragraph in English."))
        assertTrue(detailed.text.contains("[PT] Fourth paragraph in English."))
    }

    @Test
    fun googleBatchMismatch_fallsBackPerParagraphWithoutDroppingText() = runTest {
        OnlineTranslatorFallback.clientOverrideForTests = fakeClient { req, body ->
            val qEncoded = body.split('&').firstOrNull { it.startsWith("q=") }?.removePrefix("q=").orEmpty()
            val q = java.net.URLDecoder.decode(qEncoded, "UTF-8")
            if (q.contains('\n')) {
                // Simulate Google collapsing two lines into one in batch mode
                jsonResponse(req, 200, googleResponseBody("MERGED_SINGLE_LINE"))
            } else {
                jsonResponse(req, 200, googleResponseBody("[OK] $q"))
            }
        }

        val text = "Alpha line.\n\nBeta line.\n\nGamma line."
        val res = OnlineTranslatorFallback.translateTextDetailed(text, "Português", "GOOGLE_WEB")
        assertTrue(res.isSuccess)
        val out = res.getOrThrow().text
        assertEquals("[OK] Alpha line.\n\n[OK] Beta line.\n\n[OK] Gamma line.", out)
    }

    @Test
    fun myMemoryChunksLongParagraphWithoutTruncation() = runTest {
        val seenChunks = Collections.synchronizedList(mutableListOf<String>())
        OnlineTranslatorFallback.clientOverrideForTests = fakeClient { req, _ ->
            val q = req.url.queryParameter("q").orEmpty()
            seenChunks.add(q)
            val body = JSONObject()
                .put("responseStatus", 200)
                .put("responseData", JSONObject().put("translatedText", "T($q)"))
                .toString()
            jsonResponse(req, 200, body)
        }

        val longSentence = (1..30).joinToString(" ") { "Sentence number $it is part of a very long book paragraph." }
        assertTrue(longSentence.length > 1200)

        val res = OnlineTranslatorFallback.translateTextDetailed(longSentence, "Português", "MYMEMORY")
        assertTrue(res.isSuccess)
        assertTrue("Should split long paragraph into >= 3 chunks", seenChunks.size >= 3)
        assertTrue("No chunk should exceed MyMemory limit", seenChunks.all { it.length <= 420 })
        assertTrue("Last sentence must not be truncated", res.getOrThrow().text.contains("Sentence number 30"))
    }

    @Test
    fun autoModeFallsBackToMyMemoryWhenGoogleFails() = runTest {
        val calledHosts = Collections.synchronizedList(mutableListOf<String>())
        OnlineTranslatorFallback.clientOverrideForTests = fakeClient { req, _ ->
            calledHosts.add(req.url.host)
            if (req.url.host.contains("googleapis")) {
                jsonResponse(req, 429, """{}""")
            } else {
                val q = req.url.queryParameter("q").orEmpty()
                val body = JSONObject()
                    .put("responseStatus", 200)
                    .put("responseData", JSONObject().put("translatedText", "MM:$q"))
                    .toString()
                jsonResponse(req, 200, body)
            }
        }

        val res = OnlineTranslatorFallback.translateTextDetailed("The morning was bright.", "Português", "AUTO")
        assertTrue(res.isSuccess)
        assertEquals("MM:The morning was bright.", res.getOrThrow().text)
        assertTrue(calledHosts.any { it.contains("googleapis") })
        assertTrue(calledHosts.any { it.contains("mymemory") })
    }

    @Test
    fun detectSourceLanguage_identifiesMultipleLanguages() {
        assertEquals("en", OnlineTranslatorFallback.detectSourceLanguageCode("The boy was walking with his mother and said that he would return.", "pt"))
        assertEquals("es", OnlineTranslatorFallback.detectSourceLanguageCode("Los niños estaban en la casa con una señora muy amable pero también había silencio.", "pt"))
        assertEquals("fr", OnlineTranslatorFallback.detectSourceLanguageCode("Les fleurs sont dans le jardin pour elle mais nous avons une autre idée.", "pt"))
        assertEquals("de", OnlineTranslatorFallback.detectSourceLanguageCode("Der Mann und die Frau war nicht in dem Haus mit ein paar Freunden.", "pt"))
        assertEquals("ja", OnlineTranslatorFallback.detectSourceLanguageCode("彼は静かな朝に本を読んでいました。", "pt"))
        assertEquals("ru", OnlineTranslatorFallback.detectSourceLanguageCode("Он читал интересную книгу утром у окна.", "pt"))
    }

    @Test
    fun looksMostlyUntranslated_detectsBrokenIdenticalChapters() {
        val orig = (1..6).joinToString("\n\n") { "This is paragraph number $it with plenty of original English words." }
        assertTrue(OnlineTranslatorFallback.looksMostlyUntranslated(orig, orig))
        val trans = (1..6).joinToString("\n\n") { "Este é o parágrafo número $it traduzido completamente para português." }
        assertFalse(OnlineTranslatorFallback.looksMostlyUntranslated(orig, trans))
    }

    @Test
    fun segmentDocument_preservesSingleAndDoubleLineBreakModes() {
        val singleDoc = OnlineTranslatorFallback.segmentDocument("Line A\nLine B\nLine C")
        assertEquals(listOf("Line A", "Line B", "Line C"), singleDoc.segments)
        assertEquals("A\nB\nC", singleDoc.reassemble(listOf("A", "B", "C")))

        val doubleDoc = OnlineTranslatorFallback.segmentDocument("Para 1\n\nPara 2\n\nPara 3")
        assertEquals(listOf("Para 1", "Para 2", "Para 3"), doubleDoc.segments)
        assertEquals("P1\n\nP2\n\nP3", doubleDoc.reassemble(listOf("P1", "P2", "P3")))
    }
}
