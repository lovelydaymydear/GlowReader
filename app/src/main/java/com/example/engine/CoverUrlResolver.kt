package com.example.engine

import android.graphics.Bitmap
import okhttp3.OkHttpClient
import okhttp3.Request
import org.jsoup.Jsoup
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.net.URLDecoder
import java.nio.charset.StandardCharsets
import java.util.concurrent.TimeUnit

data class SavedCoverResult(
    val coverPath: String,
    val coverColorHex: String
)

object CoverUrlResolver {

    private const val MOBILE_USER_AGENT =
        "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .followRedirects(true)
            .followSslRedirects(true)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    fun normalizeUrlInput(rawInput: String): String? {
        val trimmed = rawInput.trim()
        if (trimmed.isBlank()) return null

        val dataIdx = trimmed.indexOf("data:image/", ignoreCase = true)
        if (dataIdx >= 0) {
            return trimmed.substring(dataIdx).trim()
        }

        val httpMatch = Regex("""https?://[^\s"'<>]+""", RegexOption.IGNORE_CASE).find(trimmed)
        if (httpMatch != null) {
            return unwrapImageSearchUrl(httpMatch.value.trimEnd('.', ',', ';', ')', ']'))
        }

        if (trimmed.startsWith("//")) {
            return unwrapImageSearchUrl("https:$trimmed")
        }

        if (!trimmed.contains(" ") && trimmed.contains(".")) {
            return unwrapImageSearchUrl("https://$trimmed")
        }
        return null
    }

    fun unwrapImageSearchUrl(rawUrl: String): String {
        val cleaned = rawUrl.trim()
        if (cleaned.startsWith("data:image/", ignoreCase = true)) return cleaned
        val parsed = runCatching { URI(cleaned) }.getOrNull() ?: return cleaned
        val host = parsed.host?.lowercase().orEmpty()
        val path = parsed.path?.lowercase().orEmpty()
        val query = parsed.rawQuery ?: return cleaned
        val params = parseQueryParams(query)

        val wrappedKeys = when {
            path.contains("/imgres") -> listOf("imgurl", "url", "q")
            path == "/url" -> listOf("q", "url", "imgurl")
            host.contains("bing.") -> listOf("mediaurl", "imgurl", "url")
            host.contains("yandex.") -> listOf("img_url", "url")
            host.contains("duckduckgo.") -> listOf("u", "uddg")
            host.contains("yahoo.") -> listOf("imgurl", "rurl")
            else -> listOf("imgurl", "mediaurl", "img_url")
        }

        for (key in wrappedKeys) {
            val candidate = params[key]?.trim()
            if (!candidate.isNullOrBlank() &&
                (candidate.startsWith("http://", ignoreCase = true) ||
                    candidate.startsWith("https://", ignoreCase = true) ||
                    candidate.startsWith("data:image/", ignoreCase = true))
            ) {
                return candidate
            }
        }
        return cleaned
    }

    private fun parseQueryParams(rawQuery: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isBlank()) continue
            val eq = pair.indexOf('=')
            val key = if (eq > 0) decodeUrlComponent(pair.substring(0, eq)).lowercase() else decodeUrlComponent(pair).lowercase()
            val value = if (eq >= 0 && eq + 1 <= pair.length) decodeUrlComponent(pair.substring(eq + 1)) else ""
            if (key.isNotEmpty() && !map.containsKey(key)) {
                map[key] = value
            }
        }
        return map
    }

    private fun decodeUrlComponent(raw: String): String =
        runCatching { URLDecoder.decode(raw, StandardCharsets.UTF_8.name()) }.getOrDefault(raw)

    fun decodeDataUriBytes(dataUri: String): ByteArray? {
        if (!dataUri.startsWith("data:image/", ignoreCase = true)) return null
        val comma = dataUri.indexOf(',')
        if (comma < 0 || comma + 1 >= dataUri.length) return null
        val meta = dataUri.substring(0, comma).lowercase()
        val payload = dataUri.substring(comma + 1).trim()
        return if (meta.contains(";base64")) {
            decodeBase64Bytes(payload)
        } else {
            runCatching {
                URLDecoder.decode(payload, StandardCharsets.UTF_8.name()).toByteArray(StandardCharsets.UTF_8)
            }.getOrNull()
        }
    }

    private fun decodeBase64Bytes(input: String): ByteArray? {
        val cleaned = input.filterNot { it == '\n' || it == '\r' || it == ' ' || it == '\t' }
        if (cleaned.isEmpty()) return null
        val out = ByteArrayOutputStream((cleaned.length * 3) / 4)
        var buffer = 0
        var bits = 0
        var seenPad = false
        for (ch in cleaned) {
            if (ch == '=') {
                seenPad = true
                continue
            }
            if (seenPad) return null
            val v = when (ch) {
                in 'A'..'Z' -> ch - 'A'
                in 'a'..'z' -> ch - 'a' + 26
                in '0'..'9' -> ch - '0' + 52
                '+' -> 62
                '/' -> 63
                else -> return null
            }
            buffer = (buffer shl 6) or v
            bits += 6
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xFF)
            }
        }
        return out.toByteArray()
    }

    fun extractCoverImageCandidatesFromHtml(html: String, baseUrl: String): List<String> {
        if (html.isBlank()) return emptyList()
        val doc = runCatching { Jsoup.parse(html, baseUrl) }.getOrNull() ?: return emptyList()
        val candidates = linkedSetOf<String>()

        fun addCandidate(raw: String?) {
            val clean = raw?.trim().orEmpty()
            if (clean.isBlank()) return
            val resolved = when {
                clean.startsWith("http://", ignoreCase = true) ||
                    clean.startsWith("https://", ignoreCase = true) ||
                    clean.startsWith("data:image/", ignoreCase = true) -> clean
                clean.startsWith("//") -> "https:$clean"
                else -> runCatching { URI(baseUrl).resolve(clean).toString() }.getOrNull().orEmpty()
            }
            if (resolved.isNotBlank() &&
                !resolved.lowercase().contains("favicon") &&
                !resolved.lowercase().contains("sprite") &&
                !resolved.lowercase().contains("1x1")
            ) {
                candidates.add(unwrapImageSearchUrl(resolved))
            }
        }

        doc.select("meta[property=og:image], meta[property=og:image:secure_url], meta[name=twitter:image], meta[name=twitter:image:src]")
            .forEach { addCandidate(it.attr("content")) }
        doc.select("link[rel=image_src]").forEach { addCandidate(it.attr("href")) }
        doc.select("meta[itemprop=image]").forEach { addCandidate(it.attr("content")) }

        doc.select("img").forEach { img ->
            val alt = img.attr("alt").lowercase()
            val cls = img.attr("class").lowercase()
            val w = img.attr("width").toIntOrNull() ?: 999
            val h = img.attr("height").toIntOrNull() ?: 999
            if (w in 1..48 || h in 1..48) return@forEach
            if (cls.contains("logo") || cls.contains("icon") || alt.contains("logo")) return@forEach
            addCandidate(img.attr("abs:data-iurl"))
            addCandidate(img.attr("abs:data-src"))
            img.attr("srcset").split(',').lastOrNull()?.trim()?.split(Regex("\\s+"))?.firstOrNull()?.let { srcsetUrl ->
                addCandidate(srcsetUrl)
            }
            addCandidate(img.attr("abs:src"))
            if (candidates.size >= 10) return@forEach
        }

        return candidates.toList()
    }

    fun downloadAndSaveCover(
        coversDir: File,
        bookId: String,
        rawUrlInput: String,
        fallbackHex: String
    ): SavedCoverResult? {
        val normalized = normalizeUrlInput(rawUrlInput) ?: return null
        coversDir.mkdirs()

        val bitmap: Bitmap = decodeBitmapFromUrlOrPage(normalized, allowHtmlFallback = true) ?: return null
        return try {
            coversDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("cover_${bookId}_") || file.name == "${bookId}_cover.jpg") {
                    runCatching { file.delete() }
                }
            }
            val destFile = File(coversDir, "cover_${bookId}_${System.currentTimeMillis()}.jpg")
            FileOutputStream(destFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            val hex = extractDominantHex(bitmap, fallbackHex)
            SavedCoverResult(
                coverPath = destFile.absolutePath,
                coverColorHex = hex
            )
        } finally {
            if (!bitmap.isRecycled) bitmap.recycle()
        }
    }

    private fun executeCoverRequest(targetUrl: String, includeReferer: Boolean): okhttp3.Response? {
        val origin = runCatching {
            val uri = URI(targetUrl)
            "${uri.scheme ?: "https"}://${uri.host}"
        }.getOrNull()

        val reqBuilder = Request.Builder()
            .url(targetUrl)
            .header("User-Agent", MOBILE_USER_AGENT)
            .header("Accept", "image/webp,image/png,image/jpeg,text/html;q=0.9,*/*;q=0.8")
            .header("Accept-Language", "pt-BR,pt;q=0.9,en-US;q=0.8,en;q=0.7")
        if (includeReferer && !origin.isNullOrBlank()) {
            reqBuilder.header("Referer", "$origin/")
        }
        return runCatching { httpClient.newCall(reqBuilder.build()).execute() }.getOrNull()
    }

    private fun decodeBitmapFromUrlOrPage(targetUrl: String, allowHtmlFallback: Boolean): Bitmap? {
        if (targetUrl.startsWith("data:image/", ignoreCase = true)) {
            val bytes = decodeDataUriBytes(targetUrl) ?: return null
            if (bytes.size > 12 * 1024 * 1024) return null
            return SafeBitmapDecoder.decodeSampledBitmapFromBytes(bytes, 1024, 1024)
        }

        var response = executeCoverRequest(targetUrl, includeReferer = true) ?: return null
        if (!response.isSuccessful && (response.code == 400 || response.code == 401 || response.code == 403)) {
            response.close()
            response = executeCoverRequest(targetUrl, includeReferer = false) ?: return null
        }

        response.use { resp ->
            if (!resp.isSuccessful) return null
            val body = resp.body ?: return null
            val bytes = readLimitedBytes(body.byteStream(), maxBytes = 12 * 1024 * 1024) ?: return null
            if (bytes.isEmpty()) return null

            val contentType = resp.header("Content-Type")?.lowercase().orEmpty()
            val finalUrl = resp.request.url.toString()

            val decodedDirect = if (!contentType.contains("text/html")) {
                SafeBitmapDecoder.decodeSampledBitmapFromBytes(bytes, 1024, 1024)
            } else null

            if (decodedDirect != null) {
                return decodedDirect
            }

            if (allowHtmlFallback && (contentType.contains("text/html") || looksLikeHtml(bytes))) {
                val html = String(bytes, StandardCharsets.UTF_8)
                val htmlCandidates = extractCoverImageCandidatesFromHtml(html, finalUrl)
                for (candidate in htmlCandidates.take(5)) {
                    if (candidate == targetUrl || candidate == finalUrl) continue
                    decodeBitmapFromUrlOrPage(candidate, allowHtmlFallback = false)?.let { return it }
                }
            }
        }
        return null
    }

    private fun looksLikeHtml(bytes: ByteArray): Boolean {
        val sample = String(bytes, 0, minOf(bytes.size, 256), StandardCharsets.UTF_8).trimStart().lowercase()
        return sample.startsWith("<!doctype html") || sample.startsWith("<html") || sample.contains("<meta ")
    }

    private fun readLimitedBytes(input: java.io.InputStream, maxBytes: Int): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val read = input.read(buf)
            if (read <= 0) break
            total += read
            if (total > maxBytes) return null
            out.write(buf, 0, read)
        }
        return out.toByteArray()
    }

    private fun extractDominantHex(bitmap: Bitmap, fallbackHex: String): String {
        val w = bitmap.width.coerceAtLeast(1)
        val h = bitmap.height.coerceAtLeast(1)
        var rSum = 0L
        var gSum = 0L
        var bSum = 0L
        var count = 0L
        val stepX = maxOf(1, w / 10)
        val stepY = maxOf(1, h / 12)
        var y = 0
        while (y < h) {
            var x = 0
            while (x < w) {
                val px = bitmap.getPixel(x, y)
                val r = android.graphics.Color.red(px)
                val g = android.graphics.Color.green(px)
                val b = android.graphics.Color.blue(px)
                if (r + g + b in 35..730) {
                    rSum += r
                    gSum += g
                    bSum += b
                    count++
                }
                x += stepX
            }
            y += stepY
        }
        if (count == 0L) return fallbackHex
        val avgR = (rSum / count).toInt().coerceIn(0, 255)
        val avgG = (gSum / count).toInt().coerceIn(0, 255)
        val avgB = (bSum / count).toInt().coerceIn(0, 255)
        return String.format("#%02X%02X%02X", avgR, avgG, avgB)
    }
}
