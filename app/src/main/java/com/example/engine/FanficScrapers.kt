package com.example.engine

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.content.Context
import android.os.Build
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.net.URI

data class FanficChapter(
    val number: Int,
    val title: String,
    val contentHtml: String,
    val sourceUrl: String = ""
)

data class FanficWork(
    val title: String,
    val author: String,
    val coverUrl: String? = null,
    val siteName: String = "",
    val chapters: List<FanficChapter>
)

interface FanficScraper {
    fun canHandle(url: String): Boolean
    suspend fun extractAllChapters(
        url: String,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): FanficWork
}

object FanficScraperHelper {
    private val junkSelectors = listOf(
        "script", "style", "noscript", "svg", "iframe", "form", "button", "select",
        "nav", "footer", "aside", "header",
        ".comments", "#comments", "#comments_placeholder", ".kudos", ".feedback",
        ".share", ".sharing", ".social", ".sidebar", ".navbar", ".breadcrumb",
        ".advert", ".adsense", ".ad-slot", ".ad-container", ".related-posts",
        ".pagination", ".pager", ".chapter-nav", ".actions", ".landmark"
    )

    fun cleanElementHtml(element: Element?): String {
        if (element == null) return ""
        val copy = element.clone()
        junkSelectors.forEach { sel -> copy.select(sel).remove() }
        copy.select("h3.landmark, h3.heading.landmark").remove()
        return copy.html().trim()
    }

    fun selectFirstMeaningfulHtml(doc: Document, selectors: List<String>): String {
        for (sel in selectors) {
            val el = doc.selectFirst(sel) ?: continue
            val cleaned = cleanElementHtml(el)
            val plainLen = Jsoup.parseBodyFragment(cleaned).text().trim().length
            if (plainLen >= 30) return cleaned
        }
        return ""
    }

    fun extractMetaContent(doc: Document, names: List<String>): String {
        for (name in names) {
            val byProp = doc.selectFirst("meta[property=\"$name\"]")?.attr("content")?.trim()
            if (!byProp.isNullOrBlank()) return byProp
            val byName = doc.selectFirst("meta[name=\"$name\"]")?.attr("content")?.trim()
            if (!byName.isNullOrBlank()) return byName
        }
        return ""
    }

    fun resolveAbsUrl(baseUrl: String, candidate: String?): String? {
        val raw = candidate?.trim()?.takeIf { it.isNotBlank() && !it.startsWith("javascript:", true) } ?: return null
        return runCatching { URI(baseUrl).resolve(raw).toString() }.getOrNull()
    }

    fun canonicalDedupUrl(url: String): String =
        DocumentConversionEngine.canonicalUrlForDedup(url)

    fun extractDefaultTitleAndAuthor(doc: Document, url: String): Pair<String, String> {
        val rawTitle = doc.selectFirst("h1.title, h2.title, h1.entry-title, h1")?.text()?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: extractMetaContent(doc, listOf("og:title")).takeIf { it.isNotBlank() }
            ?: doc.title()
        val rawAuthor = doc.selectFirst("a[rel=author], .author-name, .byline, a[href*=/u/], a[href*=/perfil/]")
            ?.text()?.trim()?.takeIf { it.isNotBlank() }
            ?: extractMetaContent(doc, listOf("author", "dc.creator"))
        return DocumentConversionEngine.cleanWebTitleAndAuthor(rawTitle, rawAuthor, url)
    }
}

class Ao3Scraper(
    private val fetchHtml: suspend (String) -> String
) : FanficScraper {

    override fun canHandle(url: String): Boolean {
        val low = url.lowercase()
        return low.contains("archiveofourown.org") &&
            (low.contains("/works/") || low.contains("/chapters/"))
    }

    override suspend fun extractAllChapters(
        url: String,
        onProgress: (Int, Int) -> Unit
    ): FanficWork {
        onProgress(0, 1)
        val normalized = normalizeWorkUrl(url)
        val fullWorkUrl = if (normalized.contains("/works/")) {
            val workId = Regex("/works/(\\d+)").find(normalized)?.groupValues?.getOrNull(1)
            if (workId != null) {
                "https://archiveofourown.org/works/$workId?view_full_work=true&view_adult=true"
            } else normalized
        } else {
            // Chapter-only URL: load first to discover parent /works/{id}
            val chHtml = fetchHtml(ensureViewAdult(normalized))
            val chDoc = Jsoup.parse(chHtml, normalized)
            val workHref = chDoc.selectFirst("a[href*=\"/works/\"]")?.absUrl("href")
            val workId = workHref?.let { Regex("/works/(\\d+)").find(it)?.groupValues?.getOrNull(1) }
            if (workId != null) {
                "https://archiveofourown.org/works/$workId?view_full_work=true&view_adult=true"
            } else {
                ensureViewAdult(normalized)
            }
        }

        val html = fetchHtml(fullWorkUrl)
        val doc = Jsoup.parse(html, fullWorkUrl)

        val titleEl = doc.selectFirst("#workskin h2.title.heading, h2.title.heading")
        val rawTitle = titleEl?.text()?.trim().orEmpty().ifBlank { doc.title() }
        val authors = doc.select("#workskin a[rel=author], .byline a[rel=author]")
            .map { it.text().trim() }
            .filter { it.isNotBlank() }
            .distinct()
            .joinToString(", ")
        val (cleanTitle, cleanAuthor) = DocumentConversionEngine.cleanWebTitleAndAuthor(
            rawTitle = rawTitle,
            rawAuthor = authors,
            url = fullWorkUrl
        )
        val coverUrl = FanficScraperHelper.resolveAbsUrl(
            fullWorkUrl,
            FanficScraperHelper.extractMetaContent(doc, listOf("og:image", "twitter:image"))
        )

        val chapters = mutableListOf<FanficChapter>()
        val chapterDivs = doc.select("#chapters > div.chapter, #chapters div.chapter")
            .distinctBy { it.id().ifBlank { it.hashCode().toString() } }

        if (chapterDivs.isNotEmpty()) {
            val total = chapterDivs.size
            chapterDivs.forEachIndexed { idx, chDiv ->
                val chTitle = chDiv.selectFirst("h3.title")?.text()?.trim()
                    ?.takeIf { it.isNotBlank() }
                    ?: "Capítulo ${idx + 1}"
                val userstuffEls = chDiv.select("div.userstuff[role=article], .userstuff")
                    .filter { el ->
                        el.parents().none { parent ->
                            parent.hasClass("preface") ||
                                parent.hasClass("notes") ||
                                parent.hasClass("summary") ||
                                parent.hasClass("end")
                        }
                    }
                val contentHtml = userstuffEls.joinToString("\n") {
                    FanficScraperHelper.cleanElementHtml(it)
                }.trim()

                if (contentHtml.isNotBlank()) {
                    val chId = chDiv.id().removePrefix("chapter-").takeIf { it.all(Char::isDigit) }
                    val workId = Regex("/works/(\\d+)").find(fullWorkUrl)?.groupValues?.getOrNull(1)
                    val chSourceUrl = if (workId != null && !chId.isNullOrBlank()) {
                        "https://archiveofourown.org/works/$workId/chapters/$chId?view_adult=true"
                    } else fullWorkUrl
                    chapters.add(
                        FanficChapter(
                            number = idx + 1,
                            title = chTitle,
                            contentHtml = contentHtml,
                            sourceUrl = chSourceUrl
                        )
                    )
                }
                onProgress(idx + 1, total)
            }
        }

        // Single-chapter or /navigate fallback when chapter divs are missing/single
        if (chapters.size <= 1) {
            val workId = Regex("/works/(\\d+)").find(fullWorkUrl)?.groupValues?.getOrNull(1)
            if (workId != null) {
                val navHtml = runCatching {
                    fetchHtml("https://archiveofourown.org/works/$workId/navigate")
                }.getOrNull()
                if (!navHtml.isNullOrBlank()) {
                    val navDoc = Jsoup.parse(navHtml, fullWorkUrl)
                    val links = navDoc.select("ol.chapter.index li a[href*=/chapters/]")
                        .mapNotNull { a ->
                            val href = FanficScraperHelper.resolveAbsUrl(fullWorkUrl, a.attr("href"))
                            if (href != null) a.text().trim() to ensureViewAdult(href) else null
                        }
                        .distinctBy { FanficScraperHelper.canonicalDedupUrl(it.second) }
                    if (links.size > 1) {
                        chapters.clear()
                        links.forEachIndexed { idx, (navTitle, chUrl) ->
                            runCatching {
                                val chHtml = fetchHtml(chUrl)
                                val chDoc = Jsoup.parse(chHtml, chUrl)
                                val bodyEls = chDoc.select("#chapters .userstuff, div.userstuff[role=article]")
                                    .filter { el ->
                                        el.parents().none { p ->
                                            p.hasClass("preface") || p.hasClass("notes") || p.hasClass("summary")
                                        }
                                    }
                                val bodyHtml = bodyEls.joinToString("\n") {
                                    FanficScraperHelper.cleanElementHtml(it)
                                }.trim()
                                if (bodyHtml.isNotBlank()) {
                                    chapters.add(
                                        FanficChapter(
                                            number = chapters.size + 1,
                                            title = navTitle.ifBlank { "Capítulo ${chapters.size + 1}" },
                                            contentHtml = bodyHtml,
                                            sourceUrl = chUrl
                                        )
                                    )
                                }
                            }
                            onProgress(idx + 1, links.size)
                        }
                    }
                }
            }
        }

        // Single-chapter work fallback (#chapters .userstuff)
        if (chapters.isEmpty()) {
            val singleBlocks = doc.select("#chapters .userstuff, #workskin .userstuff")
                .filter { el ->
                    el.parents().none { parent ->
                        parent.hasClass("preface") ||
                            parent.hasClass("notes") ||
                            parent.hasClass("summary")
                    }
                }
            val singleHtml = singleBlocks.joinToString("\n") {
                FanficScraperHelper.cleanElementHtml(it)
            }.trim()
            if (singleHtml.isNotBlank()) {
                chapters.add(
                    FanficChapter(
                        number = 1,
                        title = cleanTitle.ifBlank { "Capítulo 1" },
                        contentHtml = singleHtml,
                        sourceUrl = fullWorkUrl
                    )
                )
                onProgress(1, 1)
            }
        }

        return FanficWork(
            title = cleanTitle.ifBlank { "Fanfic AO3" },
            author = cleanAuthor.ifBlank { "Archive of Our Own" },
            coverUrl = coverUrl,
            siteName = "Archive of Our Own",
            chapters = chapters
        )
    }

    private fun normalizeWorkUrl(url: String): String =
        if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"

    private fun ensureViewAdult(url: String): String =
        if (url.contains("view_adult=")) url
        else url + (if ('?' in url) "&" else "?") + "view_adult=true"
}

class FanFictionNetScraper(
    private val fetchHtml: suspend (String) -> String,
    private val requestDelayMs: Long = 1500L
) : FanficScraper {

    override fun canHandle(url: String): Boolean {
        val low = url.lowercase()
        return (low.contains("fanfiction.net") || low.contains("fictionpress.com")) &&
            low.contains("/s/")
    }

    override suspend fun extractAllChapters(
        url: String,
        onProgress: (Int, Int) -> Unit
    ): FanficWork {
        val storyId = Regex("/s/(\\d+)").find(url)?.groupValues?.getOrNull(1)
            ?: throw IllegalArgumentException("Link do FanFiction.net inválido (ID não encontrado).")
        val baseHost = if (url.contains("fictionpress.com", ignoreCase = true)) {
            "m.fictionpress.com"
        } else {
            "m.fanfiction.net"
        }
        val siteName = if (baseHost.contains("fictionpress")) "FictionPress" else "FanFiction.Net"

        val firstUrl = "https://$baseHost/s/$storyId/1/"
        val firstHtml = fetchHtml(firstUrl)
        val firstDoc = Jsoup.parse(firstHtml, firstUrl)

        val rawTitle = firstDoc.selectFirst("#profile_top b.xcontrast_txt, #content b, h1")?.text()?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: firstDoc.title()
        val rawAuthor = firstDoc.selectFirst("#profile_top a[href^=/u/], a[href^=/u/]")?.text()?.trim().orEmpty()
        val (cleanTitle, cleanAuthor) = DocumentConversionEngine.cleanWebTitleAndAuthor(
            rawTitle = rawTitle,
            rawAuthor = rawAuthor,
            url = firstUrl
        )
        val coverUrl = FanficScraperHelper.resolveAbsUrl(
            firstUrl,
            firstDoc.selectFirst("img.cimage")?.attr("src")
                ?: FanficScraperHelper.extractMetaContent(firstDoc, listOf("og:image"))
        )

        val options = firstDoc.select("#chap_select option, select[name=chapter] option, select#jump option")
            .mapNotNull { opt ->
                val num = opt.attr("value").trim().toIntOrNull() ?: return@mapNotNull null
                num to opt.text().trim()
            }
            .distinctBy { it.first }
            .sortedBy { it.first }

        val chapterEntries = if (options.isNotEmpty()) {
            options
        } else {
            listOf(1 to cleanTitle.ifBlank { "Capítulo 1" })
        }

        val total = chapterEntries.size
        val chapters = mutableListOf<FanficChapter>()

        for ((index, entry) in chapterEntries.withIndex()) {
            val (capNum, optTitle) = entry
            val chUrl = "https://$baseHost/s/$storyId/$capNum/"
            val chDoc = if (capNum == 1) {
                firstDoc
            } else {
                if (requestDelayMs > 0) delay(requestDelayMs)
                runCatching { Jsoup.parse(fetchHtml(chUrl), chUrl) }.getOrNull()
            }

            if (chDoc != null) {
                val contentHtml = FanficScraperHelper.selectFirstMeaningfulHtml(
                    chDoc,
                    listOf("#storycontent", "#storytextp", "#storytext", "div.storytextp", "article")
                )
                if (contentHtml.isNotBlank()) {
                    val resolvedTitle = optTitle.ifBlank { "Capítulo $capNum" }
                    chapters.add(
                        FanficChapter(
                            number = capNum,
                            title = resolvedTitle,
                            contentHtml = contentHtml,
                            sourceUrl = chUrl
                        )
                    )
                }
            }
            onProgress(index + 1, total)
        }

        return FanficWork(
            title = cleanTitle.ifBlank { "Fanfic $siteName" },
            author = cleanAuthor.ifBlank { siteName },
            coverUrl = coverUrl,
            siteName = siteName,
            chapters = chapters
        )
    }
}

class SpiritFanficsScraper(
    private val fetchHtml: suspend (String) -> String,
    private val requestDelayMs: Long = 350L
) : FanficScraper {

    override fun canHandle(url: String): Boolean {
        val low = url.lowercase()
        return low.contains("spiritfanfiction.com") || low.contains("spiritfanfics.com")
    }

    override suspend fun extractAllChapters(
        url: String,
        onProgress: (Int, Int) -> Unit
    ): FanficWork {
        onProgress(0, 1)
        val storyMainUrl = url.replace(Regex("/capitulo[^/?#]*$", RegexOption.IGNORE_CASE), "")
            .trimEnd('/')
        val mainHtml = fetchHtml(storyMainUrl)
        val mainDoc = Jsoup.parse(mainHtml, storyMainUrl)

        val rawTitle = mainDoc.selectFirst("h1.titulo, h1[itemprop=name], h1")?.text()?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: FanficScraperHelper.extractMetaContent(mainDoc, listOf("og:title")).ifBlank { mainDoc.title() }
        val rawAuthor = mainDoc.selectFirst("a[href*=/perfil/], span[itemprop=author], .autor a")
            ?.text()?.trim().orEmpty()
        val (cleanTitle, cleanAuthor) = DocumentConversionEngine.cleanWebTitleAndAuthor(
            rawTitle = rawTitle,
            rawAuthor = rawAuthor,
            url = storyMainUrl
        )
        val coverUrl = FanficScraperHelper.resolveAbsUrl(
            storyMainUrl,
            mainDoc.selectFirst("img.imagemCapa, img.capa")?.attr("src")
                ?: FanficScraperHelper.extractMetaContent(mainDoc, listOf("og:image"))
        )

        val tocLinks = mainDoc.select("#listagem-capitulos a, .listagem-capitulos a, .capitulos a, a[href*=/capitulo]")
            .mapNotNull { a ->
                val abs = FanficScraperHelper.resolveAbsUrl(storyMainUrl, a.attr("href")) ?: return@mapNotNull null
                if (!abs.contains("/capitulo", ignoreCase = true)) return@mapNotNull null
                if (abs.contains("#")) abs.substringBefore("#") else abs
            }
            .distinctBy { FanficScraperHelper.canonicalDedupUrl(it) }

        val targetLinks = if (tocLinks.isNotEmpty()) tocLinks else listOf(url)
        val total = targetLinks.size
        val chapters = mutableListOf<FanficChapter>()

        targetLinks.forEachIndexed { idx, chUrl ->
            if (idx > 0 && requestDelayMs > 0) delay(requestDelayMs)
            runCatching {
                val chHtml = if (FanficScraperHelper.canonicalDedupUrl(chUrl) == FanficScraperHelper.canonicalDedupUrl(storyMainUrl)) {
                    mainHtml
                } else {
                    fetchHtml(chUrl)
                }
                val chDoc = Jsoup.parse(chHtml, chUrl)
                val contentHtml = FanficScraperHelper.selectFirstMeaningfulHtml(
                    chDoc,
                    listOf(".texto-capitulo", "#texto-capitulo", ".texto-hist", "div[itemprop=articleBody]", "article")
                )
                if (contentHtml.isNotBlank()) {
                    val chTitle = chDoc.selectFirst("h2.titulo, h1.titulo, .titulo-capitulo, h2, h1")
                        ?.text()?.trim()?.takeIf { it.isNotBlank() && !it.equals(cleanTitle, true) }
                        ?: "Capítulo ${chapters.size + 1}"
                    chapters.add(
                        FanficChapter(
                            number = chapters.size + 1,
                            title = chTitle,
                            contentHtml = contentHtml,
                            sourceUrl = chUrl
                        )
                    )
                }
            }
            onProgress(idx + 1, total)
        }

        return FanficWork(
            title = cleanTitle.ifBlank { "Spirit Fanfics" },
            author = cleanAuthor.ifBlank { "Spirit Fanfics" },
            coverUrl = coverUrl,
            siteName = "Spirit Fanfics",
            chapters = chapters
        )
    }
}

class NyahFanfictionScraper(
    private val fetchHtml: suspend (String) -> String,
    private val requestDelayMs: Long = 350L
) : FanficScraper {

    override fun canHandle(url: String): Boolean {
        val low = url.lowercase()
        return low.contains("fanfiction.com.br")
    }

    override suspend fun extractAllChapters(
        url: String,
        onProgress: (Int, Int) -> Unit
    ): FanficWork {
        onProgress(0, 1)
        val storyMainUrl = url.replace(Regex("/capitulo[^/?#]*$", RegexOption.IGNORE_CASE), "")
            .trimEnd('/')
        val mainHtml = fetchHtml(storyMainUrl)
        val mainDoc = Jsoup.parse(mainHtml, storyMainUrl)

        val rawTitle = mainDoc.selectFirst("h1, .titulo, meta[property=og:title]")?.let { el ->
            if (el.tagName() == "meta") el.attr("content") else el.text()
        }?.trim().orEmpty().ifBlank { mainDoc.title() }
        val rawAuthor = mainDoc.selectFirst("a[href*=/usuario/], a[href*=/perfil/], .autor a")
            ?.text()?.trim().orEmpty()
            .ifBlank { FanficScraperHelper.extractMetaContent(mainDoc, listOf("author")) }
        val (cleanTitle, cleanAuthor) = DocumentConversionEngine.cleanWebTitleAndAuthor(
            rawTitle = rawTitle,
            rawAuthor = rawAuthor,
            url = storyMainUrl
        )
        val coverUrl = FanficScraperHelper.resolveAbsUrl(
            storyMainUrl,
            FanficScraperHelper.extractMetaContent(mainDoc, listOf("og:image"))
        )

        val tocLinks = buildList {
            mainDoc.select(".capitulos a, #capitulos a, .chapter-list a, ul.list-group a[href*=/historia/], a[href*=/capitulo]")
                .forEach { a ->
                    val abs = FanficScraperHelper.resolveAbsUrl(storyMainUrl, a.attr("href"))?.substringBefore('#')
                    if (!abs.isNullOrBlank()) add(abs)
                }
            mainDoc.select("select#capitulo option, select[name=capitulo] option").forEach { opt ->
                val v = opt.attr("value").trim()
                if (v.startsWith("http") || v.startsWith("/")) {
                    FanficScraperHelper.resolveAbsUrl(storyMainUrl, v)?.let { add(it) }
                } else if (v.all(Char::isDigit) && v.isNotEmpty()) {
                    add("$storyMainUrl/capitulo-$v")
                }
            }
        }.distinctBy { FanficScraperHelper.canonicalDedupUrl(it) }

        val targetLinks = if (tocLinks.isNotEmpty()) tocLinks else listOf(url)
        val total = targetLinks.size
        val chapters = mutableListOf<FanficChapter>()

        targetLinks.forEachIndexed { idx, chUrl ->
            if (idx > 0 && requestDelayMs > 0) delay(requestDelayMs)
            runCatching {
                val chHtml = if (FanficScraperHelper.canonicalDedupUrl(chUrl) == FanficScraperHelper.canonicalDedupUrl(storyMainUrl)) {
                    mainHtml
                } else {
                    fetchHtml(chUrl)
                }
                val chDoc = Jsoup.parse(chHtml, chUrl)
                val contentHtml = FanficScraperHelper.selectFirstMeaningfulHtml(
                    chDoc,
                    listOf("#historia", ".historia", "#storytext", ".chapter-content", "article")
                )
                if (contentHtml.isNotBlank()) {
                    val chTitle = chDoc.selectFirst("h2, .titulo-capitulo, h1")
                        ?.text()?.trim()?.takeIf { it.isNotBlank() && !it.equals(cleanTitle, true) }
                        ?: "Capítulo ${chapters.size + 1}"
                    chapters.add(
                        FanficChapter(
                            number = chapters.size + 1,
                            title = chTitle,
                            contentHtml = contentHtml,
                            sourceUrl = chUrl
                        )
                    )
                }
            }
            onProgress(idx + 1, total)
        }

        return FanficWork(
            title = cleanTitle.ifBlank { "Nyah! Fanfiction" },
            author = cleanAuthor.ifBlank { "Nyah! Fanfiction" },
            coverUrl = coverUrl,
            siteName = "Nyah! Fanfiction",
            chapters = chapters
        )
    }
}

class WattpadScraper(
    private val context: Context,
    private val fetchHtml: suspend (String) -> String,
    private val fetchRawJson: suspend (String) -> String?,
    private val webViewExtractor: (suspend (String, (Int, Int) -> Unit) -> FanficWork?)? = null
) : FanficScraper {

    override fun canHandle(url: String): Boolean =
        url.contains("wattpad.com", ignoreCase = true)

    override suspend fun extractAllChapters(
        url: String,
        onProgress: (Int, Int) -> Unit
    ): FanficWork {
        // 1. Try fast Wattpad v3/v2 JSON API first
        val apiWork = runCatching { extractViaApi(url, onProgress) }.getOrNull()
        if (apiWork != null && apiWork.chapters.isNotEmpty()) {
            return apiWork
        }

        // 2. Invisible WebView DOM traversal fallback (ul.table-of-contents a -> pre)
        val wvWork = runCatching {
            webViewExtractor?.invoke(url, onProgress)
                ?: extractViaInvisibleWebView(url, onProgress)
        }.getOrNull()
        if (wvWork != null && wvWork.chapters.isNotEmpty()) {
            return wvWork
        }

        // 3. Static HTML fallback
        val html = fetchHtml(url)
        val doc = Jsoup.parse(html, url)
        val (title, author) = FanficScraperHelper.extractDefaultTitleAndAuthor(doc, url)
        val contentHtml = FanficScraperHelper.selectFirstMeaningfulHtml(
            doc,
            listOf("pre", ".part-content pre", "main pre", ".panel-reading", "article")
        )
        val chs = if (contentHtml.isNotBlank()) {
            listOf(FanficChapter(1, title.ifBlank { "Capítulo 1" }, contentHtml, url))
        } else emptyList()
        onProgress(1, 1)
        return FanficWork(
            title = title.ifBlank { "Wattpad" },
            author = author.ifBlank { "Wattpad" },
            coverUrl = FanficScraperHelper.extractMetaContent(doc, listOf("og:image")).takeIf { it.isNotBlank() },
            siteName = "Wattpad",
            chapters = chs
        )
    }

    private suspend fun resolveStoryId(url: String): String? {
        Regex("wattpad\\.com/story/(\\d+)").find(url)?.groupValues?.getOrNull(1)?.let { return it }
        val partId = Regex("wattpad\\.com/(\\d+)(?:-|$|\\?)").find(url)?.groupValues?.getOrNull(1)
        if (partId != null) {
            val partJson = fetchRawJson("https://www.wattpad.com/api/v3/parts/$partId?fields=id,title,story(id)")
            if (!partJson.isNullOrBlank()) {
                val sid = runCatching { JSONObject(partJson).optJSONObject("story")?.optString("id") }.getOrNull()
                if (!sid.isNullOrBlank()) return sid
            }
            val html = runCatching { fetchHtml(url) }.getOrNull().orEmpty()
            Regex("wattpad\\.com/story/(\\d+)").find(html)?.groupValues?.getOrNull(1)?.let { return it }
        }
        return null
    }

    private suspend fun extractViaApi(
        url: String,
        onProgress: (Int, Int) -> Unit
    ): FanficWork? {
        val storyId = resolveStoryId(url) ?: return null
        val jsonRaw = fetchRawJson(
            "https://www.wattpad.com/api/v3/stories/$storyId?fields=id,title,cover,url,user(name,username),parts(id,title,url)"
        ) ?: return null
        val storyObj = runCatching { JSONObject(jsonRaw) }.getOrNull() ?: return null
        val title = storyObj.optString("title").trim().ifBlank { "Fanfic Wattpad" }
        val userObj = storyObj.optJSONObject("user")
        val author = userObj?.optString("name")?.takeIf { it.isNotBlank() }
            ?: userObj?.optString("username")?.takeIf { it.isNotBlank() }
            ?: "Autor Wattpad"
        val coverUrl = storyObj.optString("cover").takeIf { it.isNotBlank() }
        val partsArr = storyObj.optJSONArray("parts") ?: return null
        val total = minOf(partsArr.length(), 200)
        if (total == 0) return null

        val chapters = mutableListOf<FanficChapter>()
        for (i in 0 until total) {
            val part = partsArr.optJSONObject(i) ?: continue
            val partId = part.optString("id").ifBlank { part.optLong("id").takeIf { it > 0 }?.toString() }
                ?: continue
            val partTitle = part.optString("title").trim().ifBlank { "Capítulo ${i + 1}" }
            val partUrl = part.optString("url").ifBlank { "https://www.wattpad.com/$partId" }

            val partHtml = fetchRawJson("https://www.wattpad.com/apiv2/storytext?id=$partId")
                ?: runCatching { fetchHtml(partUrl) }.getOrNull()
            if (!partHtml.isNullOrBlank()) {
                val doc = Jsoup.parse(partHtml, partUrl)
                val cleanHtml = FanficScraperHelper.selectFirstMeaningfulHtml(
                    doc,
                    listOf("pre", "body")
                ).ifBlank { partHtml }
                chapters.add(
                    FanficChapter(
                        number = chapters.size + 1,
                        title = partTitle,
                        contentHtml = cleanHtml,
                        sourceUrl = partUrl
                    )
                )
            }
            onProgress(i + 1, total)
        }
        if (chapters.isEmpty()) return null
        return FanficWork(
            title = title,
            author = author,
            coverUrl = coverUrl,
            siteName = "Wattpad",
            chapters = chapters
        )
    }

    @SuppressLint("SetJavaScriptEnabled")
    private suspend fun extractViaInvisibleWebView(
        url: String,
        onProgress: (Int, Int) -> Unit
    ): FanficWork? = withContext(Dispatchers.Main) {
        val webView = runCatching { WebView(context) }.getOrNull() ?: return@withContext null
        var rendererGone = false
        var webViewDestroyed = false
        fun destroyScraperWebView(rendererAlreadyGone: Boolean) {
            if (webViewDestroyed) return
            webViewDestroyed = true
            runCatching {
                if (!rendererAlreadyGone) {
                    webView.stopLoading()
                    webView.onPause()
                    webView.loadUrl("about:blank")
                    webView.clearHistory()
                }
                webView.webViewClient = WebViewClient()
                (webView.parent as? ViewGroup)?.removeView(webView)
                webView.removeAllViews()
                webView.destroy()
            }
        }
        try {
            webView.visibility = View.GONE
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                webView.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                webView.settings.safeBrowsingEnabled = false
            }
            webView.settings.apply {
                javaScriptEnabled = true
                domStorageEnabled = true
                databaseEnabled = false
                setGeolocationEnabled(false)
                loadsImagesAutomatically = false
                blockNetworkImage = true
                allowFileAccess = false
                allowContentAccess = false
                mediaPlaybackRequiresUserGesture = true
                cacheMode = WebSettings.LOAD_NO_CACHE
                userAgentString =
                    "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36"
            }
            runCatching { CookieManager.getInstance().setAcceptCookie(true) }

            suspend fun loadAndWait(targetUrl: String) {
                if (rendererGone || webViewDestroyed) return
                val finished = CompletableDeferred<Unit>()
                webView.webViewClient = object : WebViewClient() {
                    override fun onPageFinished(view: WebView?, loadedUrl: String?) {
                        if (!finished.isCompleted) finished.complete(Unit)
                    }

                    override fun onReceivedError(
                        view: WebView?,
                        request: WebResourceRequest?,
                        error: WebResourceError?
                    ) {
                        if (request?.isForMainFrame == true && !finished.isCompleted) {
                            finished.complete(Unit)
                        }
                    }

                    @TargetApi(Build.VERSION_CODES.O)
                    override fun onRenderProcessGone(
                        view: WebView?,
                        detail: RenderProcessGoneDetail?
                    ): Boolean {
                        Log.w(
                            "WattpadScraper",
                            "Invisible WebView renderer process gone (didCrash=${detail?.didCrash()})"
                        )
                        rendererGone = true
                        if (!finished.isCompleted) finished.complete(Unit)
                        destroyScraperWebView(rendererAlreadyGone = true)
                        return true
                    }
                }
                runCatching {
                    webView.loadUrl(targetUrl)
                }.onFailure {
                    if (!finished.isCompleted) finished.complete(Unit)
                }
                withTimeoutOrNull(12_000L) { finished.await() }
            }

            suspend fun evalJs(script: String): String {
                if (rendererGone || webViewDestroyed) return ""
                val res = CompletableDeferred<String>()
                runCatching {
                    webView.evaluateJavascript(script) { raw ->
                        val cleaned = if (raw == null || raw == "null") "" else {
                            runCatching { JSONArray("[$raw]").getString(0) }.getOrDefault(raw)
                        }
                        if (!res.isCompleted) res.complete(cleaned)
                    }
                }.onFailure {
                    if (!res.isCompleted) res.complete("")
                }
                return withTimeoutOrNull(4_000L) { res.await() }.orEmpty()
            }

            loadAndWait(url)
            if (rendererGone) return@withContext null

            // Wait for dynamic TOC rendering (ul.table-of-contents a)
            var tocJson = ""
            repeat(12) {
                if (rendererGone) return@repeat
                val check = evalJs(
                    """
                    (function(){
                      var anchors = document.querySelectorAll('ul.table-of-contents a, .table-of-contents a, .story-parts ul a');
                      if (!anchors || anchors.length === 0) return '';
                      var out = [];
                      for (var i=0; i<anchors.length; i++){
                        var a = anchors[i];
                        if (a.href) out.push({title: (a.innerText || '').trim(), url: a.href});
                      }
                      var titleEl = document.querySelector('h1, .story-info__title');
                      var authorEl = document.querySelector('.author-info__username a, .author-info a, a[href*="/user/"]');
                      var coverEl = document.querySelector('img.cover__img, meta[property="og:image"]');
                      var cover = coverEl ? (coverEl.src || coverEl.content || '') : '';
                      return JSON.stringify({
                        title: titleEl ? titleEl.innerText.trim() : document.title,
                        author: authorEl ? authorEl.innerText.trim() : '',
                        cover: cover,
                        toc: out
                      });
                    })();
                    """.trimIndent()
                )
                if (check.startsWith("{")) {
                    tocJson = check
                    return@repeat
                }
                delay(500L)
            }
            if (rendererGone) return@withContext null

            val metaObj = runCatching { JSONObject(tocJson) }.getOrNull() ?: return@withContext null
            val storyTitle = metaObj.optString("title").trim().ifBlank { "Fanfic Wattpad" }
            val storyAuthor = metaObj.optString("author").trim().ifBlank { "Wattpad" }
            val storyCover = metaObj.optString("cover").takeIf { it.isNotBlank() }
            val tocArr = metaObj.optJSONArray("toc") ?: return@withContext null
            val total = minOf(tocArr.length(), 150)
            if (total == 0) return@withContext null

            val chapters = mutableListOf<FanficChapter>()
            var webViewChapterLoads = 0
            for (i in 0 until total) {
                val item = tocArr.optJSONObject(i) ?: continue
                val chTitle = item.optString("title").trim().ifBlank { "Capítulo ${i + 1}" }
                val chUrl = item.optString("url").trim().takeIf { it.isNotBlank() } ?: continue

                // Prefer lightweight HTTP API/HTML per chapter once TOC is resolved to minimize renderer memory pressure
                var preHtml = withContext(Dispatchers.IO) {
                    val partId = extractWattpadPartIdFromUrl(chUrl)
                    val apiRaw = if (partId != null) {
                        runCatching {
                            fetchRawJson("https://www.wattpad.com/apiv2/storytext?id=$partId")
                        }.getOrNull()
                    } else null
                    val rawCandidate = apiRaw?.takeIf { it.length > 40 }
                        ?: runCatching { fetchHtml(chUrl) }.getOrNull()
                    if (rawCandidate.isNullOrBlank()) {
                        ""
                    } else {
                        val doc = Jsoup.parse(rawCandidate, chUrl)
                        FanficScraperHelper.selectFirstMeaningfulHtml(
                            doc,
                            listOf("main pre", ".part-content pre", "pre", ".panel-reading", "body")
                        )
                    }
                }

                if (preHtml.isBlank() && !rendererGone && !webViewDestroyed) {
                    loadAndWait(chUrl)
                    if (!rendererGone && !webViewDestroyed) {
                        webViewChapterLoads++
                        repeat(12) {
                            if (rendererGone || webViewDestroyed) return@repeat
                            val extracted = evalJs(
                                """
                                (function(){
                                  var pres = document.querySelectorAll('main pre, .part-content pre, pre, .panel-reading p');
                                  if (!pres || pres.length === 0) return '';
                                  var buf = '';
                                  for (var i=0; i<pres.length; i++){
                                    buf += pres[i].outerHTML + '\n';
                                  }
                                  return buf.trim();
                                })();
                                """.trimIndent()
                            )
                            if (extracted.length > 40) {
                                preHtml = extracted
                                return@repeat
                            }
                            delay(450L)
                        }
                        if (webViewChapterLoads % 8 == 0 && !rendererGone && !webViewDestroyed) {
                            runCatching {
                                webView.clearHistory()
                                webView.clearCache(false)
                            }
                        }
                    }
                }

                if (preHtml.isNotBlank()) {
                    chapters.add(
                        FanficChapter(
                            number = chapters.size + 1,
                            title = chTitle,
                            contentHtml = preHtml,
                            sourceUrl = chUrl
                        )
                    )
                }
                onProgress(i + 1, total)
            }
            if (chapters.isEmpty()) null
            else FanficWork(
                title = storyTitle,
                author = storyAuthor,
                coverUrl = storyCover,
                siteName = "Wattpad",
                chapters = chapters
            )
        } finally {
            destroyScraperWebView(rendererAlreadyGone = rendererGone)
        }
    }
}

internal fun extractWattpadPartIdFromUrl(url: String): String? {
    val clean = url.trim()
    if (!clean.contains("wattpad.com", ignoreCase = true)) return null
    val match = Regex("wattpad\\.com/(?:story/\\d+/)?(\\d+)(?:-|/|$|\\?)").find(clean)
    return match?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
}

class GenericTocFanficScraper(
    private val fetchHtml: suspend (String) -> String,
    private val requestDelayMs: Long = 200L
) : FanficScraper {

    override fun canHandle(url: String): Boolean = true

    override suspend fun extractAllChapters(
        url: String,
        onProgress: (Int, Int) -> Unit
    ): FanficWork {
        onProgress(0, 1)
        val initialHtml = fetchHtml(url)
        val doc = Jsoup.parse(initialHtml, url)
        val (cleanTitle, cleanAuthor) = FanficScraperHelper.extractDefaultTitleAndAuthor(doc, url)
        val siteName = DocumentConversionEngine.extractSiteNameFromHtml(initialHtml, url)
        val coverUrl = FanficScraperHelper.resolveAbsUrl(
            url,
            FanficScraperHelper.extractMetaContent(doc, listOf("og:image", "twitter:image"))
        )

        val tocLinks = collectTocLinks(initialHtml, doc, url)
        val chapters = mutableListOf<FanficChapter>()

        if (tocLinks.size >= 2) {
            val capped = tocLinks.take(160)
            capped.forEachIndexed { idx, chUrl ->
                if (idx > 0 && requestDelayMs > 0) delay(requestDelayMs)
                runCatching {
                    val chHtml = if (FanficScraperHelper.canonicalDedupUrl(chUrl) == FanficScraperHelper.canonicalDedupUrl(url)) {
                        initialHtml
                    } else {
                        fetchHtml(chUrl)
                    }
                    val chDoc = Jsoup.parse(chHtml, chUrl)
                    val contentHtml = extractCleanChapterHtml(chDoc)
                    if (contentHtml.isNotBlank()) {
                        val chTitle = chDoc.selectFirst("h1, h2, .chapter-title")?.text()?.trim()
                            ?.takeIf { it.isNotBlank() && !it.equals(cleanTitle, true) }
                            ?: "Capítulo ${chapters.size + 1}"
                        chapters.add(
                            FanficChapter(
                                number = chapters.size + 1,
                                title = chTitle,
                                contentHtml = contentHtml,
                                sourceUrl = chUrl
                            )
                        )
                    }
                }
                onProgress(idx + 1, capped.size)
            }
        } else {
            // Try rel="next" serial chain
            val nextUrlFirst = extractNextLink(doc, url)
            if (nextUrlFirst != null &&
                FanficScraperHelper.canonicalDedupUrl(nextUrlFirst) != FanficScraperHelper.canonicalDedupUrl(url)
            ) {
                val visited = mutableSetOf(FanficScraperHelper.canonicalDedupUrl(url))
                val firstContent = extractCleanChapterHtml(doc)
                if (firstContent.isNotBlank()) {
                    val t1 = doc.selectFirst("h1, h2")?.text()?.trim()?.ifBlank { null } ?: "Capítulo 1"
                    chapters.add(FanficChapter(1, t1, firstContent, url))
                }
                var cursor: String? = nextUrlFirst
                while (cursor != null && chapters.size < 120 &&
                    visited.add(FanficScraperHelper.canonicalDedupUrl(cursor))
                ) {
                    if (requestDelayMs > 0) delay(requestDelayMs)
                    val pageHtml = runCatching { fetchHtml(cursor!!) }.getOrNull() ?: break
                    val pageDoc = Jsoup.parse(pageHtml, cursor)
                    val body = extractCleanChapterHtml(pageDoc)
                    if (body.isNotBlank()) {
                        val title = pageDoc.selectFirst("h1, h2")?.text()?.trim()
                            ?.takeIf { it.isNotBlank() && !it.equals(cleanTitle, true) }
                            ?: "Capítulo ${chapters.size + 1}"
                        chapters.add(FanficChapter(chapters.size + 1, title, body, cursor))
                    }
                    onProgress(chapters.size, (chapters.size + 1).coerceAtLeast(2))
                    cursor = extractNextLink(pageDoc, cursor)
                }
            }
        }

        if (chapters.isEmpty()) {
            val single = extractCleanChapterHtml(doc)
            if (single.isNotBlank()) {
                chapters.add(
                    FanficChapter(
                        number = 1,
                        title = cleanTitle.ifBlank { "Capítulo 1" },
                        contentHtml = single,
                        sourceUrl = url
                    )
                )
            }
            onProgress(1, 1)
        }

        return FanficWork(
            title = cleanTitle.ifBlank { siteName },
            author = cleanAuthor.ifBlank { siteName },
            coverUrl = coverUrl,
            siteName = siteName,
            chapters = chapters
        )
    }

    private suspend fun collectTocLinks(html: String, doc: Document, baseUrl: String): List<String> {
        val urls = linkedSetOf<String>()
        val seen = mutableSetOf<String>()
        fun add(raw: String?) {
            val clean = raw?.substringBefore('#')?.trim()?.takeIf { it.isNotBlank() } ?: return
            if (seen.add(FanficScraperHelper.canonicalDedupUrl(clean))) {
                urls.add(clean)
            }
        }

        // RoyalRoad window.chapters JSON
        Regex("window\\.chapters\\s*=\\s*(\\[[\\s\\S]*?\\]);", RegexOption.IGNORE_CASE).find(html)?.let { m ->
            runCatching {
                val arr = JSONArray(m.groupValues[1])
                for (i in 0 until arr.length()) {
                    val u = arr.optJSONObject(i)?.optString("url")
                    add(FanficScraperHelper.resolveAbsUrl(baseUrl, u))
                }
            }
            if (urls.size >= 2) return urls.toList()
        }

        // ScribbleHub multi-page TOC
        if (baseUrl.contains("scribblehub.com/series/", ignoreCase = true)) {
            val base = baseUrl.substringBefore('?')
            for (page in 1..4) {
                val tocHtml = runCatching { fetchHtml("$base?toc=$page") }.getOrNull() ?: break
                val tocDoc = Jsoup.parse(tocHtml, base)
                val before = urls.size
                tocDoc.select("ol.toc_ol a, .toc_w a, a[href*=/read/]").forEach { a ->
                    add(FanficScraperHelper.resolveAbsUrl(base, a.attr("href")))
                }
                if (urls.size == before) break
            }
            if (urls.size >= 2) return urls.toList()
        }

        // General TOC container selectors
        doc.select(
            "ul.table-of-contents a, .table-of-contents a, .chapter-list a, " +
                "#chapters-list a, .chapters a, .toc a, .capitulos a, .listagem-capitulos a, #chapters td a"
        ).forEach { a ->
            add(FanficScraperHelper.resolveAbsUrl(baseUrl, a.attr("href")))
        }
        if (urls.size >= 2) return urls.toList()

        // Fallback URL regex inside DocumentConversionEngine
        DocumentConversionEngine.extractTocChapterUrlsFromHtml(html, baseUrl).forEach { add(it) }
        return urls.toList()
    }

    private fun extractNextLink(doc: Document, baseUrl: String): String? {
        doc.selectFirst("a[rel=next]")?.attr("href")?.let {
            return FanficScraperHelper.resolveAbsUrl(baseUrl, it)?.substringBefore('#')
        }
        val nextTextRegex = Regex("^(?:pr[oó]ximo(?:\\s+cap[ií]tulo)?|cap[ií]tulo\\s+seguinte|next(?:\\s+chapter)?|seguinte)\\s*[→»>]?$", RegexOption.IGNORE_CASE)
        doc.select("a[href]").firstOrNull { a ->
            nextTextRegex.matches(a.text().trim())
        }?.attr("href")?.let {
            return FanficScraperHelper.resolveAbsUrl(baseUrl, it)?.substringBefore('#')
        }
        return null
    }

    private fun extractCleanChapterHtml(doc: Document): String {
        val preferred = FanficScraperHelper.selectFirstMeaningfulHtml(
            doc,
            listOf(
                ".chapter-inner",
                ".chp_raw",
                "#chapter-content",
                ".reading-content",
                ".entry-content",
                ".post-content",
                ".article-content",
                ".article-body",
                ".story-content",
                ".mw-parser-output",
                "article",
                "main"
            )
        )
        if (preferred.isNotBlank()) return preferred

        // Density fallback on <p>-heavy containers
        val bestDiv = doc.select("div, section")
            .take(50)
            .mapNotNull { el ->
                val pLen = el.select("p").sumOf { it.text().trim().length }
                val linkCount = el.select("a").size
                val score = pLen - linkCount * 40
                if (pLen >= 180) el to score else null
            }
            .maxByOrNull { it.second }
            ?.first
        return FanficScraperHelper.cleanElementHtml(bestDiv)
    }
}

class FanficScraperRegistry(
    private val scrapers: List<FanficScraper>
) {
    fun findScraper(url: String): FanficScraper =
        scrapers.firstOrNull { it.canHandle(url) } ?: scrapers.last()

    suspend fun extractAllChapters(
        url: String,
        onProgress: (current: Int, total: Int) -> Unit = { _, _ -> }
    ): FanficWork = findScraper(url).extractAllChapters(url, onProgress)

    companion object {
        fun createDefault(
            context: Context,
            fetchHtml: suspend (String) -> String,
            fetchRawJson: suspend (String) -> String?
        ): FanficScraperRegistry = FanficScraperRegistry(
            listOf(
                Ao3Scraper(fetchHtml),
                FanFictionNetScraper(fetchHtml),
                SpiritFanficsScraper(fetchHtml),
                NyahFanfictionScraper(fetchHtml),
                WattpadScraper(context, fetchHtml, fetchRawJson),
                GenericTocFanficScraper(fetchHtml)
            )
        )
    }
}
