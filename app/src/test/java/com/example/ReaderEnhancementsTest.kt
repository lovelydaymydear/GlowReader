package com.example

import com.example.data.local.AiProviderOption
import com.example.data.local.AudiobookPlayerLayout
import com.example.data.local.BookEntity
import com.example.data.local.BookmarkEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.HomeSectionType
import com.example.data.local.LibraryLayoutMode
import com.example.data.local.UserAiSettings
import com.example.engine.BookExportEngine
import com.example.engine.DocumentConversionEngine
import com.example.engine.EpisodeExportFormat
import com.example.engine.MicrosoftTtsClient
import com.example.engine.NotesExportFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReaderEnhancementsTest {

    @Test
    fun libraryLayoutModes_hasTwentyDistinctLayouts() {
        val entries = LibraryLayoutMode.entries
        assertEquals(20, entries.size)
        assertTrue(entries.all { it.labelPt.isNotBlank() && it.descriptionPt.isNotBlank() })
        assertEquals(entries.size, entries.map { it.labelPt }.toSet().size)
    }

    @Test
    fun audiobookPlayerAndHomeSections_haveFiveOptionsEach() {
        assertEquals(5, AudiobookPlayerLayout.entries.size)
        assertEquals(5, HomeSectionType.entries.size)
        assertEquals(4, NotesExportFormat.entries.size)
    }

    @Test
    fun aiSettings_defaultsToNoneAndOpenRouterIsMultiModel() {
        val defaults = UserAiSettings()
        assertEquals(AiProviderOption.NONE, defaults.provider)
        assertEquals("openrouter/auto", AiProviderOption.OPENROUTER.defaultModel)
        assertTrue(AiProviderOption.OPENROUTER.requiresApiKey)
        assertTrue(AiProviderOption.OPENROUTER.labelPt.contains("Multi-Modelos"))
    }

    @Test
    fun normalizeAndOrganizeBookText_repairsBrokenPdfAndOcrLinesAndPreservesFigures() {
        val messy = """
            42
            Este é um texto com palavra quebra-
            da no meio da linha sem ponto final
            e que continua logo abaixo

            [Figura: Gráfico de vendas 2025]

            Outro parágrafo bem formado termina aqui.
            43
        """.trimIndent()

        val cleaned = DocumentConversionEngine.normalizeAndOrganizeBookText(messy, isPdfOrOcr = true)

        assertTrue(cleaned.contains("quebrada no meio da linha sem ponto final e que continua logo abaixo"))
        assertTrue(cleaned.contains("[Figura: Gráfico de vendas 2025]"))
        assertFalse(cleaned.lines().any { it.trim() == "42" || it.trim() == "43" })
    }

    @Test
    fun extractSubchapterHeadings_detectsHierarchyLevels() {
        val text = """
            ## Introdução Geral
            Texto introdutório explicando o contexto completo da obra e suas seções.
            1.1 Primeiros Conceitos
            Detalhamento inicial sobre os conceitos básicos apresentados.
            1.1.1 Caso Prático
            Um exemplo aplicado para demonstrar o funcionamento.
        """.trimIndent()

        val headings = DocumentConversionEngine.extractSubchapterHeadings(text)
        assertTrue(headings.any { it.title.contains("Introdução Geral") && it.level == 2 })
        assertTrue(headings.any { it.title.contains("1.1 Primeiros Conceitos") && it.level == 2 })
        assertTrue(headings.any { it.title.contains("1.1.1 Caso Prático") && it.level == 3 })
    }

    @Test
    fun webExtraction_extractsMultiChaptersAndStripsBoilerplateAndCleansMetadata() {
        val ao3Html = """
            <html>
              <head><title>Estrelas Distantes - Chapter 1 - AutorTeste [Archive of Our Own]</title></head>
              <body>
                <nav>Home Fandoms Browse Search</nav>
                <select id="selected_id">
                  <option value="101">1. Prólogo</option>
                  <option value="102">2. O Despertar</option>
                  <option value="103">3. Retorno</option>
                </select>
                <div id="workskin">
                  <div class="userstuff">
                    <div class="inner">
                      <p>Primeiro parágrafo da história principal com bastante texto narrativo.</p>
                      <p>Segundo parágrafo emocionante da aventura espacial.</p>
                    </div>
                  </div>
                </div>
                <div id="comments_placeholder">Comentários dos leitores e botões de kudos</div>
              </body>
            </html>
        """.trimIndent()

        val urls = DocumentConversionEngine.extractTocChapterUrlsFromHtml(
            ao3Html,
            "https://archiveofourown.org/works/55555/chapters/101"
        )
        assertEquals(3, urls.size)
        assertTrue(urls[1].contains("/works/55555/chapters/102"))

        val mainSlice = DocumentConversionEngine.extractMainArticleHtmlSlice(
            DocumentConversionEngine.stripWebBoilerplate(ao3Html)
        )
        assertTrue(mainSlice.contains("Primeiro parágrafo da história principal"))
        assertFalse(mainSlice.contains("Comentários dos leitores"))
        assertFalse(mainSlice.contains("Home Fandoms Browse"))

        val (title, author) = DocumentConversionEngine.cleanWebTitleAndAuthor(
            rawTitle = "Estrelas Distantes - Chapter 1 - AutorTeste [Archive of Our Own]",
            rawAuthor = "",
            url = "https://archiveofourown.org/works/55555"
        )
        assertEquals("Estrelas Distantes", title)
        assertEquals("AutorTeste", author)
    }

    @Test
    fun webAttributionAndNoiseStripping_buildsCleanSiteAndAuthorHeader() {
        val html = "<html><head><meta property=\"og:site_name\" content=\"Portal Literário\"></head></html>"
        val site = DocumentConversionEngine.extractSiteNameFromHtml(html, "https://exemplo.com/artigo")
        assertEquals("Portal Literário", site)

        val header = DocumentConversionEngine.buildWebAttributionHeader(site, "Marina Costa")
        assertEquals("Publicado por Portal Literário\nPor Marina Costa", header)

        val noisyBody = """
            Este é o primeiro parágrafo real da reportagem completa.

            Leia mais sobre este assunto clicando aqui

            Este é o segundo parágrafo importante com conteúdo real.

            Deixe um comentário abaixo
        """.trimIndent()
        val stripped = DocumentConversionEngine.stripTrailingArticleNoise(noisyBody)
        assertTrue(stripped.contains("primeiro parágrafo real"))
        assertTrue(stripped.contains("segundo parágrafo importante"))
        assertFalse(stripped.contains("Leia mais"))
        assertFalse(stripped.contains("Deixe um comentário"))
    }

    @Test
    fun notesExportBuilders_formatMarkdownAndPlainTextCorrectly() {
        val hl = HighlightEntity(
            id = "h1",
            bookId = "b1",
            bookTitle = "Dom Casmurro",
            chapterIndex = 0,
            chapterTitle = "Capítulo 1",
            startOffset = 10,
            endOffset = 50,
            selectedText = "Uma noite destas, vindo da cidade",
            noteText = "Início clássico do romance.",
            colorKey = "amber"
        )
        val bm = BookmarkEntity(
            id = "bm1",
            bookId = "b1",
            chapterIndex = 2,
            charOffset = 0,
            title = "Cena da Ópera",
            snippet = "A vida é uma ópera...",
            smart = true
        )
        val md = BookExportEngine.buildNotesMarkdown(listOf(hl), listOf(bm), mapOf("b1" to "Dom Casmurro"))
        assertTrue(md.contains("## Dom Casmurro"))
        assertTrue(md.contains("Uma noite destas, vindo da cidade"))
        assertTrue(md.contains("Início clássico do romance."))
        assertTrue(md.contains("**Cena da Ópera** [IA]"))

        val txt = BookExportEngine.buildNotesPlainText(listOf(hl), listOf(bm), mapOf("b1" to "Dom Casmurro"))
        assertTrue(txt.contains("LIVRO: Dom Casmurro"))
        assertTrue(txt.contains("Nota: Início clássico do romance."))
        assertTrue(txt.contains("[Marcador Cap. 3] Cena da Ópera"))
    }

    @Test
    fun microsoftTtsClient_timestampHasNoTrailingZAndValidatesMp3Header() {
        val ts = MicrosoftTtsClient.edgeTimestamp(skewSeconds = 0L, nowMillis = 1_700_000_000_000L)
        assertTrue(ts.endsWith("GMT+0000 (Coordinated Universal Time)"))
        assertFalse(ts.endsWith("Z"))

        assertTrue(MicrosoftTtsClient.isValidMp3Header("ID3\u0003\u0000".toByteArray()))
        assertTrue(MicrosoftTtsClient.isValidMp3Header(byteArrayOf(0xFF.toByte(), 0xFB.toByte(), 0x90.toByte(), 0x00)))
        assertFalse(MicrosoftTtsClient.isValidMp3Header("<html>403 Forbidden</html>".toByteArray()))
        assertFalse(MicrosoftTtsClient.isValidMp3Header(byteArrayOf()))
    }

    @Test
    fun episodeExportBuilders_formatCombinedAndIndividualEpisodesCorrectly() {
        val book = BookEntity(
            id = "fic_1",
            title = "Crônicas da Neblina",
            author = "Autora Teste",
            format = "EPUB",
            totalChapters = 2,
            sourceUrl = "https://archiveofourown.org/works/12345"
        )
        val ch1 = ChapterEntity(
            id = "c1",
            bookId = "fic_1",
            chapterIndex = 0,
            title = "Episódio 1: O Portal",
            contentText = "Primeiro capítulo completo da história."
        )
        val ch2 = ChapterEntity(
            id = "c2",
            bookId = "fic_1",
            chapterIndex = 1,
            title = "Episódio 2: A Travessia",
            contentText = "Segundo capítulo completo da história."
        )
        val chapters = listOf(ch2, ch1) // unsorted intentionally

        val md = BookExportEngine.buildBookMarkdown(book, chapters)
        assertTrue(md.contains("# Crônicas da Neblina"))
        assertTrue(md.contains("1. Episódio 1: O Portal"))
        assertTrue(md.contains("2. Episódio 2: A Travessia"))
        assertTrue(md.indexOf("## Episódio 1: O Portal") < md.indexOf("## Episódio 2: A Travessia"))

        val txt = BookExportEngine.buildBookPlainText(book, chapters)
        assertTrue(txt.contains("001. Episódio 1: O Portal"))
        assertTrue(txt.contains("Segundo capítulo completo da história."))

        val singleHtml = BookExportEngine.buildSingleEpisodeContent(
            book = book,
            chapter = ch2,
            episodeNumber = 2,
            totalEpisodes = 2,
            format = EpisodeExportFormat.HTML
        )
        assertTrue(singleHtml.contains("<!DOCTYPE html>"))
        assertTrue(singleHtml.contains("<h1>Episódio 2: A Travessia</h1>"))
        assertTrue(singleHtml.contains("Episódio 2 de 2"))

        val indexMd = BookExportEngine.buildEpisodesIndexContent(book, chapters, EpisodeExportFormat.MARKDOWN)
        assertTrue(indexMd.contains("**Total:** 2 episódio(s)"))
        assertTrue(indexMd.contains("1. Episódio 1: O Portal"))
    }
}
