package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.engine.Ao3Scraper
import com.example.engine.FanFictionNetScraper
import com.example.engine.FanficChapter
import com.example.engine.FanficScraperRegistry
import com.example.engine.FanficWork
import com.example.engine.GenericTocFanficScraper
import com.example.engine.NyahFanfictionScraper
import com.example.engine.SpiritFanficsScraper
import com.example.engine.WattpadScraper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FanficScraperTest {

    @Test
    fun registry_selectsMatchingScraperByUrl() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val registry = FanficScraperRegistry.createDefault(
            context = ctx,
            fetchHtml = { "" },
            fetchRawJson = { null }
        )

        assertTrue(registry.findScraper("https://archiveofourown.org/works/12345") is Ao3Scraper)
        assertTrue(registry.findScraper("https://www.fanfiction.net/s/98765/1/") is FanFictionNetScraper)
        assertTrue(registry.findScraper("https://m.fictionpress.com/s/555/2/") is FanFictionNetScraper)
        assertTrue(registry.findScraper("https://www.spiritfanfiction.com/historia/exemplo-1") is SpiritFanficsScraper)
        assertTrue(registry.findScraper("https://fanfiction.com.br/historia/1234/Exemplo") is NyahFanfictionScraper)
        assertTrue(registry.findScraper("https://www.wattpad.com/story/777777-aventura") is WattpadScraper)
        assertTrue(registry.findScraper("https://www.royalroad.com/fiction/1000/test") is GenericTocFanficScraper)
    }

    @Test
    fun ao3Scraper_extractsAllChaptersWithFullWorkUrlAndExcludesPrefaceNotes() = runTest {
        val requestedUrls = mutableListOf<String>()
        val ao3FullHtml = """
            <html>
              <head><title>Além das Estrelas - AutorAO3 [Archive of Our Own]</title></head>
              <body>
                <div id="workskin">
                  <h2 class="title heading">Além das Estrelas</h2>
                  <h3 class="byline heading"><a rel="author" href="/users/AutorAO3">AutorAO3</a></h3>
                  <div class="preface group">
                    <div class="summary"><blockquote class="userstuff"><p>Resumo da obra que não é capítulo.</p></blockquote></div>
                    <div class="notes"><blockquote class="userstuff"><p>Notas iniciais do autor.</p></blockquote></div>
                  </div>
                  <div id="chapters">
                    <div class="chapter" id="chapter-101">
                      <h3 class="title"><a href="/works/555/chapters/101">Capítulo 1: Partida</a></h3>
                      <div class="userstuff" role="article"><p>O foguete decolou na madrugada silenciosa em direção a Marte.</p></div>
                    </div>
                    <div class="chapter" id="chapter-102">
                      <h3 class="title"><a href="/works/555/chapters/102">Capítulo 2: Órbita</a></h3>
                      <div class="userstuff" role="article"><p>Na órbita vermelha, os sensores captaram um sinal desconhecido.</p></div>
                    </div>
                  </div>
                </div>
              </body>
            </html>
        """.trimIndent()

        val scraper = Ao3Scraper { url ->
            requestedUrls.add(url)
            ao3FullHtml
        }
        val progressEvents = mutableListOf<Pair<Int, Int>>()
        val work = scraper.extractAllChapters("https://archiveofourown.org/works/555") { cur, total ->
            progressEvents.add(cur to total)
        }

        assertTrue(requestedUrls.any { it.contains("view_full_work=true") && it.contains("view_adult=true") })
        assertEquals("Além das Estrelas", work.title)
        assertEquals("AutorAO3", work.author)
        assertEquals(2, work.chapters.size)
        assertTrue(work.chapters[0].contentHtml.contains("foguete decolou"))
        assertTrue(work.chapters[1].contentHtml.contains("sinal desconhecido"))
        assertFalse(work.chapters[0].contentHtml.contains("Resumo da obra"))
        assertTrue(progressEvents.contains(2 to 2))
    }

    @Test
    fun fanFictionNetScraper_loopsSequentialChaptersWithMobileHostAndStoryContentSelector() = runTest {
        val pages = mapOf(
            "https://m.fanfiction.net/s/9001/1/" to """
                <html>
                  <head><title>Lendas do Vento Chapter 1</title></head>
                  <body>
                    <div id="profile_top">
                      <b class="xcontrast_txt">Lendas do Vento</b>
                      <a href="/u/42">EscritorFFN</a>
                    </div>
                    <select id="chap_select">
                      <option value="1">1. O Começo</option>
                      <option value="2">2. A Tempestade</option>
                      <option value="3">3. O Horizonte</option>
                    </select>
                    <div id="storycontent"><p>Conteúdo completo e limpo do primeiro capítulo da aventura.</p></div>
                  </body>
                </html>
            """.trimIndent(),
            "https://m.fanfiction.net/s/9001/2/" to """
                <html><body><div id="storycontent"><p>Conteúdo completo e detalhado do segundo capítulo sob chuva intensa.</p></div></body></html>
            """.trimIndent(),
            "https://m.fanfiction.net/s/9001/3/" to """
                <html><body><div id="storycontent"><p>Conteúdo completo do terceiro capítulo com o desfecho da jornada.</p></div></body></html>
            """.trimIndent()
        )
        val scraper = FanFictionNetScraper(
            fetchHtml = { url -> pages[url].orEmpty() },
            requestDelayMs = 0L
        )
        val progress = mutableListOf<Pair<Int, Int>>()
        val work = scraper.extractAllChapters("https://www.fanfiction.net/s/9001/1/Lendas-do-Vento") { c, t ->
            progress.add(c to t)
        }

        assertEquals("Lendas do Vento", work.title)
        assertEquals("EscritorFFN", work.author)
        assertEquals(3, work.chapters.size)
        assertEquals("1. O Começo", work.chapters[0].title)
        assertEquals("2. A Tempestade", work.chapters[1].title)
        assertEquals("3. O Horizonte", work.chapters[2].title)
        assertTrue(work.chapters[1].contentHtml.contains("segundo capítulo"))
        assertEquals(listOf(1 to 3, 2 to 3, 3 to 3), progress)
    }

    @Test
    fun spiritAndNyahScrapers_followTocLinksAndSiteSelectors() = runTest {
        val spiritPages = mapOf(
            "https://www.spiritfanfiction.com/historia/crisol-77" to """
                <html><body>
                  <h1 class="titulo">O Crisol</h1>
                  <a href="/perfil/AutorSpirit">AutorSpirit</a>
                  <div id="listagem-capitulos">
                    <a href="/historia/crisol-77/capitulo1">Cap 1</a>
                    <a href="/historia/crisol-77/capitulo2">Cap 2</a>
                  </div>
                </body></html>
            """.trimIndent(),
            "https://www.spiritfanfiction.com/historia/crisol-77/capitulo1" to """
                <html><body>
                  <h2 class="titulo-capitulo">Capítulo 1 — Despertar</h2>
                  <div class="texto-capitulo"><p>Primeiro capítulo completo extraído da plataforma Spirit Fanfics.</p></div>
                </body></html>
            """.trimIndent(),
            "https://www.spiritfanfiction.com/historia/crisol-77/capitulo2" to """
                <html><body>
                  <h2 class="titulo-capitulo">Capítulo 2 — Encontro</h2>
                  <div class="texto-capitulo"><p>Segundo capítulo completo extraído com sucesso pelo seletor.</p></div>
                </body></html>
            """.trimIndent()
        )
        val spirit = SpiritFanficsScraper(
            fetchHtml = { url -> spiritPages[url].orEmpty() },
            requestDelayMs = 0L
        ).extractAllChapters("https://www.spiritfanfiction.com/historia/crisol-77/capitulo1")

        assertEquals("O Crisol", spirit.title)
        assertEquals("AutorSpirit", spirit.author)
        assertEquals(2, spirit.chapters.size)
        assertTrue(spirit.chapters[0].contentHtml.contains("Spirit Fanfics"))

        val nyahPages = mapOf(
            "https://fanfiction.com.br/historia/888/aurora" to """
                <html><body>
                  <h1>Aurora Boreal</h1>
                  <a href="/usuario/AutorNyah">AutorNyah</a>
                  <div class="capitulos">
                    <a href="/historia/888/aurora/capitulo-1">Cap 1</a>
                    <a href="/historia/888/aurora/capitulo-2">Cap 2</a>
                  </div>
                </body></html>
            """.trimIndent(),
            "https://fanfiction.com.br/historia/888/aurora/capitulo-1" to """
                <html><body><h2>Prólogo</h2><div id="historia"><p>Texto do primeiro capítulo no Nyah! Fanfiction completo.</p></div></body></html>
            """.trimIndent(),
            "https://fanfiction.com.br/historia/888/aurora/capitulo-2" to """
                <html><body><h2>A Floresta</h2><div id="historia"><p>Texto do segundo capítulo no Nyah! Fanfiction completo.</p></div></body></html>
            """.trimIndent()
        )
        val nyah = NyahFanfictionScraper(
            fetchHtml = { url -> nyahPages[url].orEmpty() },
            requestDelayMs = 0L
        ).extractAllChapters("https://fanfiction.com.br/historia/888/aurora")

        assertEquals("Aurora Boreal", nyah.title)
        assertEquals(2, nyah.chapters.size)
        assertTrue(nyah.chapters[1].contentHtml.contains("segundo capítulo"))
    }

    @Test
    fun wattpadScraper_usesApiPartsAndFallsBackToWebViewExtractorWhenBlocked() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val apiJson = """
            {
              "id": "777",
              "title": "Sombras de Neon",
              "user": {"name": "EscritoraWP"},
              "parts": [
                {"id": "1001", "title": "Parte 1: Chuva", "url": "https://www.wattpad.com/1001-chuva"},
                {"id": "1002", "title": "Parte 2: Neon", "url": "https://www.wattpad.com/1002-neon"}
              ]
            }
        """.trimIndent()
        val wattpadApi = WattpadScraper(
            context = ctx,
            fetchHtml = { "" },
            fetchRawJson = { url ->
                when {
                    url.contains("/api/v3/stories/777") -> apiJson
                    url.contains("id=1001") -> "<pre>Primeiro capítulo completo obtido via API do Wattpad.</pre>"
                    url.contains("id=1002") -> "<pre>Segundo capítulo completo obtido via API do Wattpad.</pre>"
                    else -> null
                }
            }
        )
        val apiWork = wattpadApi.extractAllChapters("https://www.wattpad.com/story/777-sombras")
        assertEquals("Sombras de Neon", apiWork.title)
        assertEquals("EscritoraWP", apiWork.author)
        assertEquals(2, apiWork.chapters.size)
        assertTrue(apiWork.chapters[0].contentHtml.contains("Primeiro capítulo completo"))

        // Verify invisible WebView fallback is invoked when API returns null
        var webViewInvoked = false
        val wattpadFallback = WattpadScraper(
            context = ctx,
            fetchHtml = { "" },
            fetchRawJson = { null },
            webViewExtractor = { _, onProg ->
                webViewInvoked = true
                onProg(2, 2)
                FanficWork(
                    title = "Via WebView",
                    author = "AutorWV",
                    siteName = "Wattpad",
                    chapters = listOf(
                        FanficChapter(1, "Cap 1", "<pre>Texto extraído do pre.</pre>"),
                        FanficChapter(2, "Cap 2", "<pre>Texto 2 extraído do pre.</pre>")
                    )
                )
            }
        )
        val wvWork = wattpadFallback.extractAllChapters("https://www.wattpad.com/story/777-sombras")
        assertTrue(webViewInvoked)
        assertEquals(2, wvWork.chapters.size)
        assertEquals("Via WebView", wvWork.title)
    }

    @Test
    fun ao3Scraper_doesNotEmit100PercentBeforeNavigateFallback() = runTest {
        val pages = mapOf(
            "https://archiveofourown.org/works/999?view_full_work=true&view_adult=true" to """
                <html><body>
                  <div id="workskin">
                    <h2 class="title heading">Viagem</h2>
                    <div id="chapters">
                      <div class="userstuff"><p>Conteúdo inicial suficientemente longo para fallback de capítulo único.</p></div>
                    </div>
                  </div>
                </body></html>
            """.trimIndent(),
            "https://archiveofourown.org/works/999/navigate" to """
                <html><body>
                  <ol class="chapter index">
                    <li><a href="/works/999/chapters/1">Cap 1</a></li>
                    <li><a href="/works/999/chapters/2">Cap 2</a></li>
                  </ol>
                </body></html>
            """.trimIndent(),
            "https://archiveofourown.org/works/999/chapters/1?view_adult=true" to """
                <html><body><div id="chapters"><div class="userstuff" role="article"><p>Texto completo do primeiro capítulo via navigate.</p></div></div></body></html>
            """.trimIndent(),
            "https://archiveofourown.org/works/999/chapters/2?view_adult=true" to """
                <html><body><div id="chapters"><div class="userstuff" role="article"><p>Texto completo do segundo capítulo via navigate.</p></div></div></body></html>
            """.trimIndent()
        )
        val progress = mutableListOf<Pair<Int, Int>>()
        val work = Ao3Scraper { url -> pages[url].orEmpty() }
            .extractAllChapters("https://archiveofourown.org/works/999") { cur, total ->
                progress.add(cur to total)
            }

        assertEquals(2, work.chapters.size)
        assertFalse("Should not emit premature 1/1 before /navigate chapters finish", progress.contains(1 to 1))
        assertEquals(2 to 2, progress.last())
    }

    @Test
    fun roomDao_observeBooksEmitsEachImportedFanficImmediatelyAndUpdatesLocalFilePath() = runTest {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val db = androidx.room.Room.inMemoryDatabaseBuilder(ctx, com.example.data.local.LuminaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val dao = db.readerDao()
            val emissions = mutableListOf<List<String>>()
            val job = launch(kotlinx.coroutines.Dispatchers.Unconfined) {
                dao.observeBooks().collect { list ->
                    emissions.add(list.map { it.id })
                }
            }

            val fic1 = com.example.data.local.BookEntity(
                id = "web_fic_1",
                title = "Primeira Fanfic",
                author = "Autor 1",
                format = "WEB",
                collectionTag = "Fanfics",
                totalChapters = 2,
                lastReadAtMillis = 1000L
            )
            dao.upsertChapters(
                listOf(
                    com.example.data.local.ChapterEntity("web_fic_1_0", "web_fic_1", 0, "Cap 1", "Conteúdo 1"),
                    com.example.data.local.ChapterEntity("web_fic_1_1", "web_fic_1", 1, "Cap 2", "Conteúdo 2")
                )
            )
            dao.upsertBook(fic1)
            val afterFirst = dao.observeBooks().first()
            assertEquals(listOf("web_fic_1"), afterFirst.map { it.id })

            dao.updateBookLocalFilePath("web_fic_1", "/tmp/web_fic_1.epub")
            val afterEpub = dao.getBookById("web_fic_1")
            assertEquals("/tmp/web_fic_1.epub", afterEpub?.localFilePath)
            assertEquals(2, afterEpub?.totalChapters)

            val fic2 = com.example.data.local.BookEntity(
                id = "web_fic_2",
                title = "Segunda Fanfic",
                author = "Autor 2",
                format = "WEB",
                collectionTag = "Fanfics",
                totalChapters = 1,
                lastReadAtMillis = 2000L
            )
            dao.upsertBook(fic2)
            val afterSecond = dao.observeBooks().first()
            assertEquals(listOf("web_fic_2", "web_fic_1"), afterSecond.map { it.id })

            job.cancel()
        } finally {
            db.close()
        }
    }
}
