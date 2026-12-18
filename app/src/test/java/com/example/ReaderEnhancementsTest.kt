package com.example

import com.example.data.local.AiProviderOption
import com.example.data.local.AudiobookPlayerLayout
import com.example.data.local.BookEntity
import com.example.data.local.BookmarkEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.HomeSectionType
import com.example.data.local.LibraryLayoutMode
import com.example.data.local.PdfWordBox
import com.example.data.local.ReaderPreferences
import com.example.data.local.UserAiSettings
import com.example.data.remote.GeminiReaderService
import com.example.engine.AudioPlaybackUiState
import com.example.engine.BookExportEngine
import com.example.engine.DocumentConversionEngine
import com.example.engine.EpisodeExportFormat
import com.example.engine.MicrosoftTtsClient
import com.example.engine.MsWordBoundary
import com.example.engine.NotesAudioUiState
import com.example.engine.NotesExportFormat
import com.example.engine.OcrPdfEngine
import com.example.engine.OrderedChapterPrefetchCoordinator
import com.example.engine.PrefetchEngineKind
import com.example.engine.PrefetchEngineProfile
import com.example.engine.PrefetchEngineProfiles
import com.example.engine.SegmentRange
import com.example.engine.SpillableSegmentCache
import com.example.engine.SynthesizedSegment
import com.example.engine.TtsAudiobookManager
import com.example.ui.PendingScrollTarget
import com.example.ui.components.adjustJustifiedSpanBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test
    fun resolveSmartIndexTarget_correctsWrongAiChapterIndexUsingTitleAndContent() {
        val ch0 = ChapterEntity(
            id = "c0",
            bookId = "b1",
            chapterIndex = 0,
            title = "Prólogo: A Partida",
            contentText = "Texto introdutório da viagem inicial pelo vale nevado."
        )
        val ch1Text = "Parágrafo de abertura antes da descoberta.\n\nO Salão dos Espelhos\nLúcia entrou devagar no salão iluminado."
        val expectedOffset = ch1Text.indexOf("O Salão dos Espelhos")
        val ch1 = ChapterEntity(
            id = "c1",
            bookId = "b1",
            chapterIndex = 1,
            title = "Capítulo 2: A Torre Antiga",
            contentText = ch1Text,
            headingsJson = "[{\"title\":\"O Salão dos Espelhos\",\"charOffset\":$expectedOffset,\"level\":2}]"
        )
        val ch2 = ChapterEntity(
            id = "c2",
            bookId = "b1",
            chapterIndex = 2,
            title = "Capítulo 3: O Retorno",
            contentText = "Voltando para casa ao amanhecer."
        )

        // Simula IA retornando chapterIndex errado (0 ou 2) para conteúdo que pertence ao capítulo 1
        val (resolvedIdx, resolvedTitle, resolvedOffset) = GeminiReaderService.resolveSmartIndexTarget(
            chapters = listOf(ch0, ch1, ch2),
            rawChapterIndex = 2,
            entryTitle = "O Salão dos Espelhos",
            entryChapterTitle = "Capítulo 2: A Torre Antiga",
            subTitle = "O Salão dos Espelhos"
        )

        assertEquals(1, resolvedIdx)
        assertEquals("Capítulo 2: A Torre Antiga", resolvedTitle)
        assertEquals(expectedOffset, resolvedOffset)
    }

    @Test
    fun stoppedPlaybackStates_andPendingScrollTarget_preserveCleanDefaults() {
        val stoppedAudio = AudioPlaybackUiState()
        val stoppedNotes = NotesAudioUiState()
        assertFalse(stoppedAudio.isPlaying)
        assertNull(stoppedAudio.activeChapterId)
        assertEquals(0, stoppedAudio.totalSegments)
        assertFalse(stoppedAudio.isOfflineAudioMode)
        assertFalse(stoppedNotes.isActive)

        val target = PendingScrollTarget(chapterIndex = 4, charOffset = 180, ratio = 0.25f)
        assertEquals(4, target.chapterIndex)
        assertEquals(180, target.charOffset)
        assertEquals(0.25f, target.ratio, 0.0001f)
    }

    @Test
    fun normalizeAndOrganizeBookText_stripsGlowArtifactsAndPreservesParagraphs() {
        val contaminated = """
            [glow]Capítulo 1[/glow]: A Chegada
            Era uma [glow=cyan]noite escura[/glow] e chuvosa [[GLOW_HL_1]] na cidade antiga.
            [/glow]Outro trecho limpo sem marcadores.
        """.trimIndent()

        val cleaned = DocumentConversionEngine.normalizeAndOrganizeBookText(contaminated, isPdfOrOcr = false)
        assertFalse(cleaned.contains("[glow", ignoreCase = true))
        assertFalse(cleaned.contains("[/glow", ignoreCase = true))
        assertFalse(cleaned.contains("[[GLOW_", ignoreCase = true))
        assertTrue(cleaned.contains("Capítulo 1: A Chegada"))
        assertTrue(cleaned.contains("noite escura"))
    }

    @Test
    fun readerPreferences_andOcrEngine_exposeExpectedDefaultsAndLanguages() {
        val prefs = ReaderPreferences()
        assertTrue(prefs.pdfNaturalScrollVertical)
        assertEquals("Português", prefs.ocrLanguage)
        assertEquals("AUTO", prefs.preferredTranslatorEngine)
        assertEquals("AUTO", prefs.preferredDictionarySource)

        assertTrue(OcrPdfEngine.supportedLanguages.containsAll(listOf("Português", "Inglês", "Espanhol", "Francês")))

        val customGemini = UserAiSettings(
            provider = AiProviderOption.FIREBASE_GEMINI,
            modelOverrides = mapOf(AiProviderOption.FIREBASE_GEMINI.name to "gemini-2.5-pro")
        )
        assertEquals("gemini-2.5-pro", customGemini.modelFor(AiProviderOption.FIREBASE_GEMINI))
    }

    @Test
    fun decompressPalmDocLz77Static_decodesLiteralsAndOverlappingBackReferencesSafely() {
        // Literal "ab" (count byte 2, 'a', 'b') + LZ77 back-reference (distance=1, length=6) -> "abbbbbbb"
        // Distance=1, length-3=3 => combined = (1 shl 3) or 3 = 11 -> 0x80, 0x0B
        val compressed = byteArrayOf(
            0x02, 'a'.code.toByte(), 'b'.code.toByte(),
            0x80.toByte(), 0x0B
        )
        val decoded = DocumentConversionEngine.decompressPalmDocLz77Static(compressed)
        assertEquals("abbbbbbb", decoded.toString(Charsets.UTF_8))
    }

    @Test
    fun stripBlockLinear_handlesMassiveHtmlWithoutRegexStackOverflow() {
        val hugeComment = "A".repeat(450_000)
        val hugeScript = "var x = 'y';".repeat(25_000)
        val html = "<html><head><style>body{margin:0}</style><script>$hugeScript</script></head>" +
            "<body><!--$hugeComment--><p>Texto preservado do capítulo</p></body></html>"

        val stripped = DocumentConversionEngine.stripWebBoilerplate(html)
        assertTrue(stripped.contains("Texto preservado do capítulo"))
        assertFalse(stripped.contains("hugeComment"))
        assertFalse(stripped.contains("var x ="))
    }

    @Test
    fun pdfLayoutExtractor_extractsPageTextAndSkipsImageBinaryStreams() {
        val fakePdf = """
            %PDF-1.4
            1 0 obj
            << /Type /Catalog /Pages 2 0 R >>
            endobj
            2 0 obj
            << /Type /Pages /Kids [3 0 R] /Count 1 >>
            endobj
            3 0 obj
            << /Type /Page /Parent 2 0 R /MediaBox [0 0 595 842] /Contents 4 0 R >>
            endobj
            4 0 obj
            << /Length 44 >>
            stream
            BT /F1 12 Tf 72 720 Td (Capitulo Grande PDF) Tj ET
            endstream
            endobj
            5 0 obj
            << /Type /XObject /Subtype /Image /Filter /DCTDecode /Length 64 >>
            stream
            FAKE_BINARY_IMAGE_STREAM_SHOULD_NOT_BE_PARSED_AS_TEXT
            endstream
            endobj
            %%EOF
        """.trimIndent().toByteArray(Charsets.ISO_8859_1)

        val pages = com.example.engine.PdfLayoutExtractor.extractPages(fakePdf, maxPages = 10)
        assertEquals(1, pages.size)
        assertTrue(pages[0].cleanText.contains("Capitulo Grande PDF"))
        assertFalse(pages[0].cleanText.contains("FAKE_BINARY_IMAGE_STREAM"))
    }

    @Test
    fun mapMsBoundariesToSegmentTimings_alignsHyphenatedWordsAndSubtractsLeadingTrim() {
        val text = "O guarda-chuva é — maravilhoso!"
        val seg = SegmentRange(index = 0, startChar = 100, endChar = 100 + text.length, text = text)
        val boundaries = listOf(
            MsWordBoundary(word = "O", startMs = 200L, endMs = 300L),
            MsWordBoundary(word = "guarda", startMs = 320L, endMs = 540L),
            MsWordBoundary(word = "chuva", startMs = 550L, endMs = 800L),
            MsWordBoundary(word = "é", startMs = 820L, endMs = 910L),
            MsWordBoundary(word = "maravilhoso", startMs = 1020L, endMs = 1470L)
        )

        val timings = TtsAudiobookManager.mapMsBoundariesToSegmentTimings(
            segment = seg,
            boundaries = boundaries,
            leadingTrimmedMs = 150L,
            fallbackTotalMs = 1400L
        )

        assertEquals(5, timings.size)
        assertEquals(50L, timings[0].startMs) // "O" -> 200 - 150
        assertEquals(170L, timings[1].startMs) // "guarda-chuva" -> 320 - 150
        assertEquals(650L, timings[1].endMs) // (550 + 250) - 150
        assertEquals(670L, timings[2].startMs) // "é" -> 820 - 150
        assertEquals(870L, timings[4].startMs) // "maravilhoso!" -> 1020 - 150
        assertEquals(100 + text.indexOf("guarda-chuva"), timings[1].startChar)
        assertEquals(100 + text.indexOf("maravilhoso!"), timings[4].startChar)
        for (i in 1 until timings.size) {
            assertTrue("Timestamps must be strictly increasing", timings[i].startMs > timings[i - 1].startMs)
        }
    }

    @Test
    fun buildAcousticPcmWordTimings_holdsThroughCommaPauseAndAlignsSecondBurst() {
        val sampleRate = 48000
        val totalMs = 1600
        val totalSamples = (sampleRate * totalMs) / 1000
        val pcm = ByteArray(totalSamples * 2)
        val bb = java.nio.ByteBuffer.wrap(pcm).order(java.nio.ByteOrder.LITTLE_ENDIAN)

        for (i in 0 until totalSamples) {
            val ms = (i * 1000) / sampleRate
            val inBurst1 = ms in 100 until 600
            val inBurst2 = ms in 1000 until 1500
            val sample: Short = if (inBurst1 || inBurst2) {
                if ((i / 60) % 2 == 0) 9000 else -9000
            } else 0
            bb.putShort(i * 2, sample)
        }

        val text = "Olá mundo, tudo bem?"
        val seg = SegmentRange(index = 0, startChar = 10, endChar = 10 + text.length, text = text)
        val timings = TtsAudiobookManager.buildAcousticPcmWordTimings(seg, pcm, sampleRate)

        assertEquals(4, timings.size)
        // "Olá" begins near Burst 1 onset (~100ms), not at 0ms silence
        assertTrue("First word start=${timings[0].startMs}", timings[0].startMs in 80L..140L)
        // "tudo" after comma must wait until Burst 2 onset (~1000ms) instead of drifting into the pause
        assertTrue("Post-comma word start=${timings[2].startMs}", timings[2].startMs in 960L..1060L)
        // Final word stays within Burst 2 (~1500ms) and does not drift into trailing silence
        assertTrue("Last word end=${timings[3].endMs}", timings[3].endMs <= 1550L)
    }

    @Test
    fun epubCompatibility_parsesUrlEncodedBackslashWindows1252AndNcxFromTempZip() {
        val tempEpub = java.io.File.createTempFile("pdf_converted_", ".epub")
        try {
            val containerXml = "\uFEFF<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
                "<container version=\"1.0\" xmlns=\"urn:oasis:names:tc:opendocument:xmlns:container\">\n" +
                "  <rootfiles><rootfile full-path=\"OEBPS\\content.opf\" media-type=\"application/oebps-package+xml\"/></rootfiles>\n" +
                "</container>"

            val opfXml = """
                <?xml version="1.0" encoding="utf-8"?>
                <package xmlns="http://www.idpf.org/2007/opf" version="3.0">
                  <metadata xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Manual T&amp;eacute;cnico PDF</dc:title>
                    <dc:creator>Conversor Calibre</dc:creator>
                    <meta name="generator" content="calibre pdftohtml 2.0"/>
                    <meta property="rendition:layout">pre-paginated</meta>
                  </metadata>
                  <manifest>
                    <item id="ncx" href="toc.ncx" media-type="application/x-dtbncx+xml"/>
                    <item id="p1" href="Cap%201%20-%20Intro.htm" media-type="text/html"/>
                    <item id="p2" href="page_2.svg" media-type="image/svg+xml"/>
                    <item id="p3" href="scan_3.jpg" media-type="image/jpeg"/>
                  </manifest>
                  <spine toc="ncx">
                    <itemref idref="p1"/>
                    <itemref idref="p2"/>
                    <itemref idref="p3"/>
                  </spine>
                </package>
            """.trimIndent()

            val ncxXml = """
                <ncx xmlns="http://www.daisy.org/z3986/2005/ncx/">
                  <navMap>
                    <navPoint id="n1"><navLabel><text>Introdução PDF</text></navLabel><content src="Cap%201%20-%20Intro.htm"/></navPoint>
                  </navMap>
                </ncx>
            """.trimIndent()

            val win1252Html = "<html><head><meta charset=\"windows-1252\"></head>" +
                "<body><p>Atenção: edição convertida com coração e ação!</p></body></html>"

            java.util.zip.ZipOutputStream(java.io.FileOutputStream(tempEpub)).use { zos ->
                fun add(name: String, bytes: ByteArray) {
                    zos.putNextEntry(java.util.zip.ZipEntry(name))
                    zos.write(bytes)
                    zos.closeEntry()
                }
                add("META-INF/container.xml", containerXml.toByteArray(Charsets.UTF_8))
                add("OEBPS/content.opf", opfXml.toByteArray(Charsets.UTF_8))
                add("OEBPS/toc.ncx", ncxXml.toByteArray(Charsets.UTF_8))
                add("OEBPS/Cap 1 - Intro.htm", win1252Html.toByteArray(java.nio.charset.Charset.forName("windows-1252")))
                add("OEBPS/page_2.svg", "<svg><text>Página dois em SVG</text></svg>".toByteArray(Charsets.UTF_8))
                add("OEBPS/scan_3.jpg", byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte()))
            }

            com.example.engine.EpubArchiveAdapter.open(tempEpub).use { archive ->
                val container = archive.readText("META-INF/container.xml")
                val rawOpfPath = com.example.engine.parseContainerOpfPathRobust(container)!!
                val opfPath = archive.resolveActualPath(rawOpfPath)!!
                assertEquals("OEBPS/content.opf", opfPath)

                val opfMeta = com.example.engine.parseOpfMetadataRobust(archive.readText(opfPath))
                assertTrue(opfMeta.isPrePaginated)
                assertEquals("Conversor Calibre", opfMeta.author)
                assertEquals(3, opfMeta.spineHrefs.size)
                assertTrue(opfMeta.spineImageHrefs.contains("scan_3.jpg"))

                val p1Actual = archive.resolveActualPath("OEBPS/" + opfMeta.spineHrefs[0])!!
                val decoded = archive.readText(p1Actual)
                assertTrue(decoded.contains("Atenção: edição convertida com coração e ação!"))
                assertFalse(decoded.contains("\uFFFD"))

                val ncxEntries = com.example.engine.parseTocEntriesRobust(
                    archive.readText("OEBPS/" + opfMeta.tocNcxHref!!),
                    tocDir = "OEBPS/",
                    isNavHtml = false
                )
                assertEquals(1, ncxEntries.size)
                assertEquals("Introdução PDF", ncxEntries[0].label)

                assertTrue(
                    com.example.engine.isLikelyPdfConvertedEpub(
                        opfMeta = opfMeta,
                        resolvedSpinePaths = listOf(p1Actual, "OEBPS/page_2.svg", "OEBPS/scan_3.jpg"),
                        sampleHtmlSnippets = listOf(decoded)
                    )
                )
            }
        } finally {
            tempEpub.delete()
        }
    }

    @Test
    fun epubCompatibility_normalizesPdfHtmlSlicesFragmentsAndCoalescesPages() {
        val rawHtml = """
            <div class="pf w0 h0" style="background-image: url('bg/page1.png');">
              <div class="t">Palavra<span class="_ _0"></span>separada</div>
              <svg><text>Linha um</text><text>Linha dois</text></svg>
            </div>
        """.trimIndent()
        val pre = com.example.engine.normalizePdfConvertedHtmlPrePass(rawHtml)
        assertFalse(pre.contains("class=\"_ _0\""))
        assertTrue(pre.contains("<img src=\"bg/page1.png\""))
        assertTrue(pre.contains("</text>\n<br/>\n"))

        val filler = "Texto longo de exemplo para testar a divisão monolítica de PDF convertido em ePub. ".repeat(140)
        val monoHtml = "<html><body>" +
            "<h1 id=\"sec1\">Parte 1</h1><p>$filler</p>" +
            "<h1 id=\"sec2\">Parte 2</h1><p>$filler</p>" +
            "<h1 id=\"sec3\">Parte 3</h1><p>$filler</p>" +
            "</body></html>"
        val sliced = com.example.engine.sliceHtmlByFragmentAnchors(
            monoHtml,
            listOf(
                com.example.engine.EpubTocEntry("book.html", "sec1", "Parte 1"),
                com.example.engine.EpubTocEntry("book.html", "sec2", "Parte 2"),
                com.example.engine.EpubTocEntry("book.html", "sec3", "Parte 3")
            )
        )
        assertEquals(3, sliced.size)
        assertEquals("Parte 2", sliced[1].first)
        assertTrue(sliced[1].second.contains("id=\"sec2\""))

        val rawPages = listOf(
            "Minha Obra Rara\nCapítulo 1\nEsta frase foi interrom-\n1",
            "Minha Obra Rara\npida na troca de página e continua\n2",
            "Minha Obra Rara\nsem ponto final até terminar aqui.\n3",
            "Minha Obra Rara\nCapítulo 2\nOutro capítulo começa agora.\n4"
        )
        val noise = com.example.engine.detectRepeatingPdfHeadersFooters(rawPages)
        assertTrue("Minha Obra Rara" in noise)
        val cleanedTexts = rawPages.map { com.example.engine.stripRunningHeaderFooterFromText(it, noise) }
        assertFalse(cleanedTexts[0].startsWith("Minha Obra Rara"))

        val coalesced = com.example.engine.coalescePdfEpubPages(
            bookId = "b_pdf",
            pages = listOf(
                com.example.engine.ParsedEpubPageRaw(0, "p1.html", "", "Capítulo 1", "Esta frase foi interrom-", emptyList(), emptyList()),
                com.example.engine.ParsedEpubPageRaw(1, "p2.html", "", null, "pida na troca de página e continua", emptyList(), emptyList()),
                com.example.engine.ParsedEpubPageRaw(2, "p3.html", "", null, "sem ponto final até terminar aqui.", emptyList(), emptyList()),
                com.example.engine.ParsedEpubPageRaw(3, "p4.html", "", "Capítulo 2", "Outro capítulo começa agora.", emptyList(), emptyList())
            ),
            maxMergedChars = 18_000,
            shouldCoalesce = true
        )
        assertEquals(2, coalesced.size)
        assertEquals("Capítulo 1", coalesced[0].title)
        assertTrue(coalesced[0].contentText.contains("interrompida na troca de página e continua sem ponto final"))
        assertEquals("Capítulo 2", coalesced[1].title)
    }

    @Test
    fun buildSafeHeadingSpans_preventsOverlappingParagraphStylesOnSameLine() {
        val text = "Título Principal Subtítulo\nCorpo do parágrafo.\nSeção 1.1\nOutro texto."
        val headings = listOf(
            com.example.data.local.ChapterHeading("Título Principal", charOffset = 0, level = 1),
            com.example.data.local.ChapterHeading("Subtítulo", charOffset = 17, level = 2), // overlaps same line 0..26!
            com.example.data.local.ChapterHeading("Meio", charOffset = 33, level = 3), // mid-line offset on line 27..47
            com.example.data.local.ChapterHeading("Seção 1.1", charOffset = 48, level = 2)
        )

        val spans = com.example.ui.screens.buildSafeHeadingSpans(text, headings)
        // Two non-overlapping spans (0..26 and 33..47, or 48..57): strictly disjoint and strictly increasing!
        assertTrue(spans.size >= 2)
        for (i in 1 until spans.size) {
            assertTrue(
                "Heading span ${spans[i]} must start strictly after previous end ${spans[i - 1].end}",
                spans[i].start >= spans[i - 1].end
            )
        }
        // Only line-start spans apply ParagraphStyle
        val midLine = spans.firstOrNull { it.start == 33 }
        if (midLine != null) {
            assertFalse(midLine.applyParagraphStyle)
        }
        assertTrue(spans.first().applyParagraphStyle)
    }

    @Test
    fun continuousReaderRows_flattensLargeConvertedChaptersAndMapsPositionsAccurately() {
        val longPara = "Parágrafo de livro convertido do PDF com conteúdo extenso e formatado corretamente.\n\n".repeat(45)
        val mediaLabel = "[Figura 1: Diagrama do capítulo]"
        val fullText = "${longPara}$mediaLabel\n\nTexto após imagem."
        val mediaBlock = com.example.data.local.ChapterMediaBlock(
            id = "m_0",
            type = com.example.data.local.ChapterMediaType.IMAGE,
            anchorCharStart = longPara.length,
            anchorCharEnd = longPara.length + mediaLabel.length,
            caption = "Diagrama do capítulo"
        )
        val chapters = listOf(
            com.example.data.local.ChapterEntity(
                id = "bk_0",
                bookId = "bk",
                chapterIndex = 0,
                title = "Capítulo 1",
                contentText = fullText
            ),
            com.example.data.local.ChapterEntity(
                id = "bk_1",
                bookId = "bk",
                chapterIndex = 1,
                title = "Capítulo 2",
                contentText = "Segundo capítulo curto."
            )
        )

        val rows = com.example.ui.screens.buildContinuousReaderRows(
            chapters = chapters,
            showTranslatedChapter = false,
            maxTextChunkChars = 1000,
            mediaProvider = { ch -> if (ch.id == "bk_0") listOf(mediaBlock) else emptyList() }
        )

        val keys = rows.map { it.stableKey }
        assertEquals("All continuous row keys must be unique", keys.distinct().size, keys.size)
        assertTrue("Long chapter must be split into multiple TextChunks", rows.count { it is com.example.ui.screens.ContinuousReaderRow.TextChunk } >= 3)
        assertEquals(1, rows.count { it is com.example.ui.screens.ContinuousReaderRow.MediaBlockRow })

        val mediaRowIdx = com.example.ui.screens.findContinuousRowIndexForChapter(rows, chapterIndex = 0, charOffset = longPara.length + 2)
        assertTrue(rows[mediaRowIdx] is com.example.ui.screens.ContinuousReaderRow.MediaBlockRow)

        val ch1AudioIdx = com.example.ui.screens.findContinuousRowIndexForAudio(rows, chapterId = "bk_1", audioCharOffset = 5)
        assertTrue(ch1AudioIdx >= 0)
        assertEquals(1, rows[ch1AudioIdx].chapter.chapterIndex)

        assertEquals(3, com.example.ui.screens.countWordsFast("  Segundo   capítulo\n\tcurto. "))
        assertEquals(0, com.example.ui.screens.countWordsFast("   \n\t  "))
    }

    @Test
    fun largeNestedNcxAndPdfDicts_parseWithoutStackOverflow() {
        val giantNcx = buildString {
            append("<ncx><navMap>")
            repeat(500) { idx ->
                append("<navPoint id=\"np_$idx\"><navLabel><text>Capítulo $idx — Título &amp; Texto</text></navLabel>")
                append("<content src=\"page_$idx.xhtml#anchor_$idx\"/>")
            }
            repeat(500) {
                append("</navPoint>")
            }
            append("</navMap></ncx>")
        }
        val entries = com.example.engine.parseTocEntriesRobust(giantNcx, tocDir = "OEBPS/", isNavHtml = false)
        assertEquals(500, entries.size)
        assertEquals("OEBPS/page_0.xhtml", entries.first().zipPath)
        assertEquals("anchor_499", entries.last().fragmentId)

        // Malformed / huge /Kids + /Font PDF snippet parses cleanly without regex stack overflow
        val samplePdf = (
            "%PDF-1.4\n" +
                "1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n" +
                "2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n" +
                "3 0 obj\n<< /Type /Page /Parent 2 0 R /Resources << /Font << /F1 4 0 R >> >> /Contents [5 0 R] >>\nendobj\n" +
                "4 0 obj\n<< /Type /Font /Subtype /Type1 /BaseFont /Helvetica >>\nendobj\n" +
                "5 0 obj\n<< /Length 44 >>\nstream\nBT /F1 12 Tf 72 720 Td (Ola PDF) Tj ET\nendstream\nendobj\n"
            ).toByteArray(Charsets.ISO_8859_1)
        val pages = com.example.engine.PdfLayoutExtractor.extractPages(samplePdf)
        assertEquals(1, pages.size)
        assertTrue(pages[0].cleanText.contains("Ola PDF"))
    }

    @Test
    fun chapterDeduplicationAndDropCapRepair_handlesDuplicateHeadersAndRunningStamps() {
        val repaired = com.example.ui.screens.repairSpacedUppercaseDropCaps(
            "I NTRODUÇÃO À T ERAPIA C OGNITIVO-COMPORTAMENTAL\nA CASA E O LIVRO"
        )
        assertTrue(repaired.startsWith("INTRODUÇÃO À TERAPIA COGNITIVO-COMPORTAMENTAL"))
        assertTrue(repaired.contains("A CASA E O LIVRO"))

        val bodyWithDup = "beck-9\nCapítulo 1\n\nI NTRODUÇÃO À T ERAPIA C OGNITIVO-COMPORTAMENTAL\n\nTexto real começa aqui."
        val startOffset = com.example.ui.screens.computeLeadingDuplicateTitleEndOffset(
            chapterTitle = "Capítulo 1. Introdução à Terapia Cognitivo-comportamental",
            contentText = bodyWithDup
        )
        assertTrue("Expected offset > 0, got $startOffset", startOffset > 0)
        assertEquals("Texto real começa aqui.", bodyWithDup.substring(startOffset))

        val coalesced = com.example.engine.coalescePdfEpubPages(
            bookId = "b_dup",
            pages = listOf(
                com.example.engine.ParsedEpubPageRaw(
                    spineIndex = 0,
                    zipPath = "p1.html",
                    tocTitle = "Capítulo 1. Introdução à Terapia Cognitiva",
                    pageTitle = "Capítulo 1",
                    text = "beck-9\nCapítulo 1",
                    headings = emptyList(),
                    mediaBlocks = emptyList()
                ),
                com.example.engine.ParsedEpubPageRaw(
                    spineIndex = 1,
                    zipPath = "p2.html",
                    tocTitle = "",
                    pageTitle = "I NTRODUÇÃO À T ERAPIA C OGNITIVA",
                    text = "I NTRODUÇÃO À T ERAPIA C OGNITIVA\n\nParágrafo inicial do capítulo.",
                    headings = emptyList(),
                    mediaBlocks = emptyList()
                )
            ),
            shouldCoalesce = true
        )
        assertEquals(1, coalesced.size)
        assertFalse(coalesced[0].contentText.contains("beck-9"))
        assertTrue(coalesced[0].contentText.startsWith("Parágrafo inicial"))
    }

    @Test
    fun pdfLayoutExtractor_resolvesSeparateFontCMapsDifferencesAndRejectsGarbledText() {
        val twoFontPdf = """
            %PDF-1.4
            1 0 obj
            << /Type /Catalog /Pages 2 0 R >>
            endobj
            2 0 obj
            << /Type /Pages /Kids [3 0 R] /Count 1 >>
            endobj
            3 0 obj
            << /Type /Page /Parent 2 0 R /Resources << /Font << /F1 4 0 R /F2 5 0 R /F3 6 0 R >> >> /Contents 9 0 R >>
            endobj
            4 0 obj
            << /Type /Font /Subtype /Type0 /BaseFont /FontOne /ToUnicode 7 0 R >>
            endobj
            5 0 obj
            << /Type /Font /Subtype /Type0 /BaseFont /FontTwo /ToUnicode 8 0 R >>
            endobj
            6 0 obj
            << /Type /Font /Subtype /Type1 /BaseFont /CustomPt /Encoding << /Differences [ 1 /aacute /ccedilla /atilde /space /p /a /l /a /v /r /a ] >> >>
            endobj
            7 0 obj
            << /Length 74 >>
            stream
            begincmap
            1 beginbfchar
            <01> <004F>
            <02> <004C>
            endbfchar
            endcmap
            endstream
            endobj
            8 0 obj
            << /Length 74 >>
            stream
            begincmap
            1 beginbfchar
            <01> <0041>
            <02> <0021>
            endbfchar
            endcmap
            endstream
            endobj
            9 0 obj
            << /Length 96 >>
            stream
            BT /F1 12 Tf 72 720 Td <0102> Tj /F2 12 Tf 18 0 Td <0102> Tj 0 -18 Td /F3 12 Tf <010203> Tj ET
            endstream
            endobj
            %%EOF
        """.trimIndent().toByteArray(Charsets.ISO_8859_1)

        val pages = com.example.engine.PdfLayoutExtractor.extractPages(twoFontPdf, maxPages = 5)
        assertEquals(1, pages.size)
        val txt = pages[0].cleanText
        assertTrue("Expected F1+F2 CMaps 'OL A!' or 'OLA!', got: $txt", txt.contains("OL") && txt.contains("A!"))
        assertTrue("Expected /Differences 'áçã', got: $txt", txt.contains("áçã"))

        val singleLetterNonsense = "x q k  z  p  w  r  t  l  m  n  v  b  j  f  h  c  d  g  a  e"
        assertTrue(com.example.engine.PdfLayoutExtractor.isLikelyGarbledPdfText(singleLetterNonsense))

        val normalPortuguese = "A terapia cognitivo-comportamental ajuda o paciente a identificar pensamentos automáticos com clareza."
        assertFalse(com.example.engine.PdfLayoutExtractor.isLikelyGarbledPdfText(normalPortuguese))
    }

    @Test
    fun coverUrlResolver_unwrapsSearchUrlsDataUrisAndHtmlMetaTags() {
        val googleImgres = "https://www.google.com/imgres?imgurl=https%3A%2F%2Fcdn.example.com%2Fcover.jpg&imgrefurl=https%3A%2F%2Fexample.com"
        assertEquals(
            "https://cdn.example.com/cover.jpg",
            com.example.engine.CoverUrlResolver.normalizeUrlInput(googleImgres)
        )

        val googleUrl = "https://www.google.com/url?q=https%3A%2F%2Fimages.example.org%2Fbook.png"
        assertEquals(
            "https://images.example.org/book.png",
            com.example.engine.CoverUrlResolver.normalizeUrlInput(googleUrl)
        )

        val bingUrl = "https://www.bing.com/images/search?mediaurl=https%3A%2F%2Fimg.host%2Fcapa.webp"
        assertEquals(
            "https://img.host/capa.webp",
            com.example.engine.CoverUrlResolver.unwrapImageSearchUrl(bingUrl)
        )

        val dataUri = "data:image/png;base64,iVBORw0KGgo="
        val decoded = com.example.engine.CoverUrlResolver.decodeDataUriBytes(dataUri)
        assertTrue(decoded != null)
        assertEquals(8, decoded!!.size)
        assertNull(com.example.engine.CoverUrlResolver.decodeDataUriBytes("https://example.com/a.jpg"))

        val html = """
            <html><head>
              <meta property="og:image" content="https://cdn.livros.pt/capa-principal.jpg" />
              <meta name="twitter:image" content="/assets/alt-cover.png" />
            </head><body>
              <img src="/assets/logo.png" class="logo" width="24" height="24" />
              <img src="https://cdn.livros.pt/extra.jpg" width="400" height="600" />
            </body></html>
        """.trimIndent()
        val candidates = com.example.engine.CoverUrlResolver.extractCoverImageCandidatesFromHtml(
            html,
            "https://livros.pt/livro/1"
        )
        assertTrue(candidates.contains("https://cdn.livros.pt/capa-principal.jpg"))
        assertTrue(candidates.contains("https://livros.pt/assets/alt-cover.png"))
        assertFalse(candidates.any { it.contains("logo.png") })
    }

    @Test
    fun onlineTtsSanitizer_cleansControlCharsAndFiltersPunctuationOnly() {
        val raw = "\u0000<speak>Olá,\t\r mundo!\uFFFD</speak>"
        val clean = com.example.engine.TtsAudiobookManager.sanitizeTextForOnlineTts(raw)
        assertFalse(clean.contains('<'))
        assertFalse(clean.contains('>'))
        assertFalse(clean.contains('\u0000'))
        assertTrue(clean.contains("Olá"))
        assertTrue(com.example.engine.TtsAudiobookManager.hasSpeakableContent(clean))

        assertFalse(com.example.engine.TtsAudiobookManager.hasSpeakableContent("... --- *** !!!"))
        assertTrue(com.example.engine.TtsAudiobookManager.hasSpeakableContent("Capítulo 2"))
    }

    @Test
    fun pdfLayoutExtractor_extractsOutlinesWithUtf16BeAndDestPages() {
        val outlinePdf = """
            %PDF-1.4
            1 0 obj
            << /Type /Catalog /Pages 2 0 R /Outlines 5 0 R >>
            endobj
            2 0 obj
            << /Type /Pages /Kids [3 0 R 4 0 R] /Count 2 >>
            endobj
            3 0 obj
            << /Type /Page /Parent 2 0 R >>
            endobj
            4 0 obj
            << /Type /Page /Parent 2 0 R >>
            endobj
            5 0 obj
            << /Type /Outlines /First 6 0 R /Last 7 0 R /Count 2 >>
            endobj
            6 0 obj
            << /Title (Capítulo 1: Introdução) /Parent 5 0 R /Next 7 0 R /First 8 0 R /Dest [3 0 R /Fit] >>
            endobj
            7 0 obj
            << /Title <FEFF00430061007000ED00740075006C006F00200032> /Parent 5 0 R /Prev 6 0 R /Dest [4 0 R /XYZ 0 700 0] >>
            endobj
            8 0 obj
            << /Title (Subseção 1.1) /Parent 6 0 R /Dest [3 0 R /Fit] >>
            endobj
            %%EOF
        """.trimIndent().toByteArray(Charsets.ISO_8859_1)

        val outlines = com.example.engine.PdfLayoutExtractor.extractOutlines(outlinePdf)
        assertEquals(3, outlines.size)
        assertEquals("Capítulo 1: Introdução", outlines[0].title)
        assertEquals(0, outlines[0].pageIndex)
        assertEquals(1, outlines[0].level)

        assertEquals("Subseção 1.1", outlines[1].title)
        assertEquals(0, outlines[1].pageIndex)
        assertEquals(2, outlines[1].level)

        assertEquals("Capítulo 2", outlines[2].title)
        assertEquals(1, outlines[2].pageIndex)
        assertEquals(1, outlines[2].level)

        val spaced = "I N T R O D U Ç Ã O   C O G N I T I V A"
        val collapsed = com.example.engine.PdfLayoutExtractor.collapseSpacedGlyphRuns(spaced)
        assertFalse(collapsed.contains("I N T"))
    }

    @Test
    fun estimateChapterTtsSeconds_preventsSpacedGlyphInflationAndScalesByRate() {
        val spacedPage = (1..200).joinToString("\n") { "P A L A V R A" }
        val secondsNormal = com.example.ui.sheets.estimateChapterTtsSeconds(spacedPage, 1.0f)
        // 200 words at ~2.58 words/sec -> ~77s instead of inflated 1400 single-letter tokens (~542s)
        assertTrue("Expected between 45s and 140s, got $secondsNormal", secondsNormal in 45..140)

        val normalWords = (1..300).joinToString(" ") { "leitura" }
        val sec1x = com.example.ui.sheets.estimateChapterTtsSeconds(normalWords, 1.0f)
        val sec2x = com.example.ui.sheets.estimateChapterTtsSeconds(normalWords, 2.0f)
        assertTrue("Expected 2x rate to be faster ($sec2x < $sec1x)", sec2x < sec1x)
    }

    @Test
    fun resolveMostRecentPosition_prefersNewestReadOrListenedTimestamp() {
        val listenedOlder = com.example.data.local.BookListenedPosition(
            bookId = "book1",
            chapterIndex = 8,
            charOffset = 450,
            updatedAtMillis = 1000L
        )
        val pickRead = com.example.data.local.ReaderPreferencesStore.resolveMostRecentPosition(
            readChapterIndex = 3,
            readCharOffset = 120,
            readUpdatedAtMillis = 2000L,
            listened = listenedOlder
        )
        assertEquals(3 to 120, pickRead)

        val listenedNewer = listenedOlder.copy(updatedAtMillis = 5000L)
        val pickListened = com.example.data.local.ReaderPreferencesStore.resolveMostRecentPosition(
            readChapterIndex = 3,
            readCharOffset = 120,
            readUpdatedAtMillis = 2000L,
            listened = listenedNewer
        )
        assertEquals(8 to 450, pickListened)
    }

    @Test
    fun narrationReturnIndicator_computesDirectionsForContinuousChapterAndPdfModes() {
        val ch0 = com.example.data.local.ChapterEntity(
            id = "c0", bookId = "b1", chapterIndex = 0, title = "Cap 1", contentText = "Um ".repeat(200), pdfPageIndex = 0
        )
        val ch1 = com.example.data.local.ChapterEntity(
            id = "c1", bookId = "b1", chapterIndex = 1, title = "Cap 2", contentText = "Dois ".repeat(200), pdfPageIndex = 1
        )
        val ch2 = com.example.data.local.ChapterEntity(
            id = "c2", bookId = "b1", chapterIndex = 2, title = "Cap 3", contentText = "Três ".repeat(200), pdfPageIndex = 2
        )
        val chapters = listOf(ch0, ch1, ch2)

        // By-chapter mode: listening to ch0 while reading ch2 -> UP
        assertEquals(
            com.example.ui.screens.NarrationReturnDirection.UP,
            com.example.ui.screens.computeNarrationReturnIndicator(
                isAudioPlaying = true,
                activeAudioChapterId = "c0",
                chapters = chapters,
                currentReadingChapterIndex = 2,
                isContinuousMode = false,
                continuousRows = emptyList(),
                firstVisibleContinuousRow = 0,
                lastVisibleContinuousRow = 0,
                activeAudioCharOffset = 0,
                isPdfNormalMode = false,
                currentPdfPageIndex = 0,
                sameChapterLineMidYInRoot = null,
                viewportTopInRoot = 0f,
                viewportHeightPx = 1000f
            )
        )

        // PDF normal mode: listening to page 2 while viewing page 0 -> DOWN
        assertEquals(
            com.example.ui.screens.NarrationReturnDirection.DOWN,
            com.example.ui.screens.computeNarrationReturnIndicator(
                isAudioPlaying = true,
                activeAudioChapterId = "c2",
                chapters = chapters,
                currentReadingChapterIndex = 0,
                isContinuousMode = false,
                continuousRows = emptyList(),
                firstVisibleContinuousRow = 0,
                lastVisibleContinuousRow = 0,
                activeAudioCharOffset = 0,
                isPdfNormalMode = true,
                currentPdfPageIndex = 0,
                sameChapterLineMidYInRoot = null,
                viewportTopInRoot = 0f,
                viewportHeightPx = 1000f
            )
        )

        // Continuous mode: rows at 0..4, audio at row 4 while viewing 0..1 -> DOWN
        val rows = listOf(
            com.example.ui.screens.ContinuousReaderRow.Header("h0", 0, ch0),
            com.example.ui.screens.ContinuousReaderRow.TextChunk("t0", 0, ch0, ch0.contentText, false, 0, ch0.contentText.length),
            com.example.ui.screens.ContinuousReaderRow.Header("h1", 1, ch1),
            com.example.ui.screens.ContinuousReaderRow.TextChunk("t1", 1, ch1, ch1.contentText, false, 0, ch1.contentText.length),
            com.example.ui.screens.ContinuousReaderRow.TextChunk("t2", 2, ch2, ch2.contentText, false, 0, ch2.contentText.length)
        )
        assertEquals(
            com.example.ui.screens.NarrationReturnDirection.DOWN,
            com.example.ui.screens.computeNarrationReturnIndicator(
                isAudioPlaying = true,
                activeAudioChapterId = "c2",
                chapters = chapters,
                currentReadingChapterIndex = 0,
                isContinuousMode = true,
                continuousRows = rows,
                firstVisibleContinuousRow = 0,
                lastVisibleContinuousRow = 1,
                activeAudioCharOffset = 10,
                isPdfNormalMode = false,
                currentPdfPageIndex = 0,
                sameChapterLineMidYInRoot = null,
                viewportTopInRoot = 0f,
                viewportHeightPx = 1000f
            )
        )

        // When audio paused -> null
        assertNull(
            com.example.ui.screens.computeNarrationReturnIndicator(
                isAudioPlaying = false,
                activeAudioChapterId = "c2",
                chapters = chapters,
                currentReadingChapterIndex = 0,
                isContinuousMode = true,
                continuousRows = rows,
                firstVisibleContinuousRow = 0,
                lastVisibleContinuousRow = 1,
                activeAudioCharOffset = 10,
                isPdfNormalMode = false,
                currentPdfPageIndex = 0,
                sameChapterLineMidYInRoot = null,
                viewportTopInRoot = 0f,
                viewportHeightPx = 1000f
            )
        )
    }

    @Test
    fun extractSubchapterHeadings_mergesTwoLineChapterTitleAndCollapsesSpacedCaps() {
        val raw = """
            C A P Í T U L O  3
            A Arquitetura do Pensamento

            Conteúdo principal do capítulo começando logo abaixo.
        """.trimIndent()

        val headings = DocumentConversionEngine.extractSubchapterHeadings(raw)
        assertTrue(
            "Expected merged two-line chapter heading, got: $headings",
            headings.any { it.title.contains("CAPÍTULO 3") && it.title.contains("A Arquitetura do Pensamento") }
        )
    }

    @Test
    fun coverUrlResolver_extractsSrcsetCandidates() {
        val html = """
            <html><body>
              <img src="https://example.com/thumb.jpg"
                   srcset="https://example.com/cover-400.jpg 400w, https://example.com/cover-1200.jpg 1200w"
                   width="300" height="450" />
            </body></html>
        """.trimIndent()
        val candidates = com.example.engine.CoverUrlResolver.extractCoverImageCandidatesFromHtml(
            html,
            "https://example.com/book"
        )
        assertTrue(candidates.contains("https://example.com/cover-1200.jpg"))
    }

    @Test
    fun normalizeAndOrganizeBookText_splitsGluedHeadingsAndRepairsInlineHyphens() {
        val dirty = "CONCEITOS BÁSICOS Ní- veis de processamento cog- nitivo Foram identificados três níveis básicos de pro- cessamento cognitivo na Terapia Cognitivo-comportamental por Beck e seus colegas (Beck et al., 1979)."
        val cleaned = DocumentConversionEngine.normalizeAndOrganizeBookText(dirty)

        assertTrue("Expected CONCEITOS BÁSICOS separated from subtitle: $cleaned", cleaned.contains("CONCEITOS BÁSICOS\n\nNíveis de processamento cognitivo"))
        assertTrue("Expected subtitle separated from body: $cleaned", cleaned.contains("Níveis de processamento cognitivo\n\nForam identificados"))
        assertFalse("Broken hyphen 'Ní- veis' should be repaired", cleaned.contains("Ní- veis"))
        assertFalse("Broken hyphen 'cog- nitivo' should be repaired", cleaned.contains("cog- nitivo"))
        assertFalse("Broken hyphen 'pro- cessamento' should be repaired", cleaned.contains("pro- cessamento"))
        assertTrue("Real compound hyphen word should stay intact", cleaned.contains("Cognitivo-comportamental"))
    }

    @Test
    fun coalescePdfEpubPages_keepsNamedTocChaptersWholeWithoutNumericSuffix() {
        val samplePara = "Este parágrafo descreve a relação terapêutica colaborativa em detalhes práticos para o atendimento clínico diário.\n\n"
        val bigBody = samplePara.repeat(18) // ~2,100 chars per page
        val pages = (0 until 20).map { idx ->
            val toc = if (idx < 6) "Agradecimentos" else "2. A relação terapêutica: empirismo colaborativo em ação"
            com.example.engine.ParsedEpubPageRaw(
                spineIndex = idx,
                zipPath = "p$idx.html",
                tocTitle = toc,
                pageTitle = toc,
                text = "$toc\n\n$bigBody",
                headings = emptyList(),
                mediaBlocks = emptyList()
            )
        }
        val chapters = com.example.engine.coalescePdfEpubPages(
            bookId = "book_tcc",
            pages = pages,
            shouldCoalesce = true
        )
        assertEquals(2, chapters.size)
        assertEquals("Agradecimentos", chapters[0].title)
        assertEquals("2. A relação terapêutica: empirismo colaborativo em ação", chapters[1].title)
        assertFalse(chapters.any { it.title.endsWith(" 1") || it.title.endsWith(" 2") })
    }

    @Test
    fun extractSubchapterHeadings_filtersNumberedTocListInAgradecimentos() {
        val text = """
            Agradecimentos

            Agradecemos aos colegas que contribuíram neste volume.

            9. Problemas e dificuldades no início do tratamento
            10. Encerramento e prevenção de recaídas
            11. Terapia baseada em esquemas
        """.trimIndent()

        val headings = DocumentConversionEngine.extractSubchapterHeadings(
            text = text,
            chapterTitle = "Agradecimentos 1"
        )
        assertFalse(
            "TOC numbered items should not pollute Agradecimentos subheadings: $headings",
            headings.any { it.title.contains("Problemas") || it.title.contains("Encerramento") }
        )
    }

    @Test
    fun mapMsBoundariesToSegmentTimings_appliesLeadingTrimAndCompoundWordsMonotonically() {
        val segText = "Terapia cognitivo-comportamental — eficaz hoje."
        val seg = SegmentRange(0, 10, 10 + segText.length, segText)
        val bounds = listOf(
            MsWordBoundary("Terapia", 200L, 620L),
            MsWordBoundary("cognitivo", 640L, 1020L),
            MsWordBoundary("comportamental", 1030L, 1600L),
            MsWordBoundary("eficaz", 1720L, 2100L),
            MsWordBoundary("hoje", 2120L, 2500L)
        )
        val timings = TtsAudiobookManager.mapMsBoundariesToSegmentTimings(
            segment = seg,
            boundaries = bounds,
            leadingTrimmedMs = 150L,
            fallbackTotalMs = 2400L
        )
        assertEquals(5, timings.size)
        assertEquals(50L, timings[0].startMs) // 200 - 150
        assertEquals(470L, timings[0].endMs)  // 620 - 150
        assertEquals(490L, timings[1].startMs) // 640 - 150 (compound starts at cognitivo)
        assertEquals(1450L, timings[1].endMs) // 1600 - 150 (compound ends at comportamental)
        for (i in 1 until timings.size) {
            assertTrue("Expected monotonic startMs at $i", timings[i].startMs > timings[i - 1].startMs)
            assertTrue("Expected endMs > startMs at $i", timings[i].endMs > timings[i].startMs)
        }
    }

    @Test
    fun buildAcousticPcmWordTimings_mapsExpandedNumbersBackToOriginalText() {
        val original = "Capítulo 21 começa agora"
        val mapping = com.example.engine.PortuguesePhonemizer
            .normalizePortugueseTextMapped(original)
            .toSpokenMapping()
        assertTrue(
            "Expected 21 to be spoken as 'vinte e um', got '${mapping.spokenText}'",
            mapping.spokenText.contains("vinte e um")
        )

        val sampleRate = 48000
        val totalMs = 1600
        val totalSamples = (sampleRate * totalMs) / 1000
        val pcm = ByteArray(totalSamples * 2)
        val bb = java.nio.ByteBuffer.wrap(pcm).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until totalSamples) {
            val ms = (i * 1000) / sampleRate
            val sample: Short = when {
                ms in 100 until 1500 -> if ((i / 60) % 2 == 0) 9000 else -9000
                else -> 0
            }
            bb.putShort(i * 2, sample)
        }

        val seg = SegmentRange(index = 0, startChar = 0, endChar = original.length, text = original)
        val timings = TtsAudiobookManager.buildAcousticPcmWordTimings(seg, pcm, sampleRate, mapping)
        assertTrue("Expected timings for spoken words", timings.isNotEmpty())

        val numberTimings = timings.filter { it.startChar in 9..10 }
        assertEquals("vinte, e, um must all highlight the original '21'", 3, numberTimings.size)
        assertTrue(numberTimings.all { original.substring(it.startChar, it.endChar) == "21" })

        val lastTiming = timings.last()
        assertEquals("agora", original.substring(lastTiming.startChar, lastTiming.endChar))
        for (i in 1 until timings.size) {
            assertTrue("Timestamps must be monotonic", timings[i].startMs >= timings[i - 1].startMs)
        }
    }

    @Test
    fun buildAcousticPcmWordTimings_alignsClausesAcrossPauseGaps() {
        val sampleRate = 48000
        val totalMs = 1200
        val totalSamples = (sampleRate * totalMs) / 1000
        val pcm = ByteArray(totalSamples * 2)
        // Burst 1: 0ms..400ms active speech; Silence: 400ms..650ms; Burst 2: 650ms..1150ms active speech
        for (s in 0 until totalSamples) {
            val ms = (s * 1000) / sampleRate
            val amp: Short = when {
                ms in 20..400 || ms in 650..1150 -> if (s % 2 == 0) 6000 else -6000
                else -> 0
            }
            pcm[s * 2] = (amp.toInt() and 0xFF).toByte()
            pcm[s * 2 + 1] = ((amp.toInt() shr 8) and 0xFF).toByte()
        }
        val text = "Primeiro bloco, segundo bloco final."
        val seg = SegmentRange(0, 0, text.length, text)
        val timings = TtsAudiobookManager.buildAcousticPcmWordTimings(seg, pcm, sampleRate)
        assertEquals(5, timings.size)
        // Comma is at word index 1 ("bloco,"), so word index 2 ("segundo") must start at/after the second burst (~650ms)
        assertTrue("Expected word before comma in burst 1, got ${timings[1].endMs}", timings[1].endMs <= 460L)
        assertTrue("Expected word after comma after silence gap (>=600ms), got ${timings[2].startMs}", timings[2].startMs >= 600L)
    }

    @Test
    fun pdfLayoutExtractor_prefersCropBox_rotatesBoxes_andSplitsFractionalCmTJRuns() {
        val stream1 = "q 0.1 0 0 0.1 0 0 cm BT /F1 120 Tf 1500 5500 Td [(Hello) -350 (World)] TJ ET Q"
        val stream2 = "BT /F1 12 Tf 100 500 Td (Rotated) Tj ET"
        val syntheticPdf = buildString {
            append("%PDF-1.4\n")
            append("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
            append("2 0 obj\n<< /Type /Pages /Kids [3 0 R 5 0 R] /Count 2 >>\nendobj\n")
            append("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 612 792] /CropBox [50 50 550 750] /Contents 4 0 R >>\nendobj\n")
            append("4 0 obj\n<< /Length ${stream1.length} >>\nstream\n$stream1\nendstream\nendobj\n")
            append("5 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 500 800] /Rotate 90 /Contents 6 0 R >>\nendobj\n")
            append("6 0 obj\n<< /Length ${stream2.length} >>\nstream\n$stream2\nendstream\nendobj\n")
            append("%%EOF\n")
        }.toByteArray(Charsets.ISO_8859_1)

        val pages = com.example.engine.PdfLayoutExtractor.extractPages(syntheticPdf, maxPages = 5)
        assertEquals(2, pages.size)

        val page1Boxes = pages[0].wordBoxes
        assertTrue("Expected separate Hello and World boxes, got ${page1Boxes.map { it.text }}", page1Boxes.size >= 2)
        val helloBox = page1Boxes.first { it.text.contains("Hello") }
        val worldBox = page1Boxes.first { it.text.contains("World") }
        assertEquals(0.20f, helloBox.leftNorm, 0.03f)
        assertTrue("World should start to the right of Hello", worldBox.leftNorm > helloBox.rightNorm)
        assertTrue("Fractional cm * 120 Tf should stay compact vertically", (helloBox.bottomNorm - helloBox.topNorm) in 0.005f..0.05f)

        val rotatedBox = pages[1].wordBoxes.first { it.text.contains("Rotated") }
        assertTrue("Rotated leftNorm (${rotatedBox.leftNorm}) expected > 0.55f", rotatedBox.leftNorm > 0.55f)
        assertEquals(0.20f, rotatedBox.topNorm, 0.06f)
    }

    @Test
    fun ocrPdfEngine_needsCalibrationAndAlignsBoxesToChapterText() {
        assertTrue(OcrPdfEngine.isScannedPlaceholderText("Página 4 (digitalizada ou sem camada de texto)"))
        assertFalse(OcrPdfEngine.needsPdfBoxCalibration(emptyList(), "Página 4 (digitalizada ou sem camada de texto)"))

        val chapterText = "Terapia cognitiva aplicada em sessões."
        val alignedSource = listOf(
            com.example.data.local.PdfWordBox("Terapia", 0.1f, 0.1f, 0.2f, 0.13f, 0, 7),
            com.example.data.local.PdfWordBox("cognitiva", 0.22f, 0.1f, 0.35f, 0.13f, 8, 17),
            com.example.data.local.PdfWordBox("aplicada", 0.37f, 0.1f, 0.5f, 0.13f, 18, 26),
            com.example.data.local.PdfWordBox("em", 0.52f, 0.1f, 0.56f, 0.13f, 27, 29),
            com.example.data.local.PdfWordBox("sessoes", 0.58f, 0.1f, 0.72f, 0.13f, 30, 38)
        )
        assertFalse(OcrPdfEngine.needsPdfBoxCalibration(alignedSource, chapterText))

        val shifted = alignedSource.map { it.copy(chapterCharStart = it.chapterCharStart + 4, chapterCharEnd = it.chapterCharEnd + 4) }
        assertTrue(OcrPdfEngine.needsPdfBoxCalibration(shifted, chapterText))

        val repaired = OcrPdfEngine.alignOcrBoxesToChapterText(shifted, chapterText)
        assertEquals(5, repaired.size)
        assertEquals("Terapia", chapterText.substring(repaired[0].chapterCharStart, repaired[0].chapterCharEnd))
        assertEquals("sessões", chapterText.substring(repaired[4].chapterCharStart, repaired[4].chapterCharEnd))
    }

    @Test
    fun mapMsBoundariesToSegmentTimings_resyncsAcrossMultiWordNumericExpansion() {
        val text = "Em 1979 aconteceu."
        val seg = SegmentRange(index = 0, startChar = 0, endChar = text.length, text = text)
        val boundaries = listOf(
            MsWordBoundary("Em", 0L, 180L),
            MsWordBoundary("mil", 190L, 350L),
            MsWordBoundary("novecentos", 360L, 620L),
            MsWordBoundary("e", 630L, 700L),
            MsWordBoundary("setenta", 710L, 920L),
            MsWordBoundary("e", 930L, 1000L),
            MsWordBoundary("nove", 1010L, 1200L),
            MsWordBoundary("aconteceu", 1220L, 1650L)
        )

        val timings = TtsAudiobookManager.mapMsBoundariesToSegmentTimings(
            segment = seg,
            boundaries = boundaries,
            leadingTrimmedMs = 0L,
            fallbackTotalMs = 1700L
        )

        assertEquals(3, timings.size)
        assertEquals("Em", text.substring(timings[0].startChar, timings[0].endChar))
        assertEquals("1979", text.substring(timings[1].startChar, timings[1].endChar))
        assertTrue("1979 should span full year speech (~190..1200ms), got ${timings[1].startMs}..${timings[1].endMs}", timings[1].endMs >= 1150L)
        assertEquals("aconteceu.", text.substring(timings[2].startChar, timings[2].endChar))
        assertTrue("aconteceu. should start around 1220ms, got ${timings[2].startMs}", timings[2].startMs >= 1200L)
    }

    @Test
    fun adjustJustifiedSpanBounds_correctsRightShiftAndHyphenatedEnds() {
        val line = "cada sob o título Cognitive"
        val wordStart = line.indexOf("Cognitive")
        val wordEnd = wordStart + "Cognitive".length
        // Unjustified raw box ends at 868f, while justified line reaches 900f across 4 space gaps (+32f = +8f/gap)
        val (adjLeft, adjRight) = adjustJustifiedSpanBounds(
            lineText = line,
            sliceStartInLine = wordStart,
            sliceEndInLine = wordEnd,
            rawSliceLeft = 720f,
            rawSliceRight = 868f,
            rawFullLineLeft = 0f,
            rawFullLineRight = 868f,
            actualLineLeft = 0f,
            actualLineRight = 900f,
            lineHeightPx = 50f,
            brokeMidWordWithHyphen = false,
            isJustifiedLine = true
        )
        assertEquals(752f, adjLeft, 0.5f)
        assertEquals(900f, adjRight, 0.5f)

        val hyLine = "para realizar tudo sob orien"
        val hyStart = hyLine.indexOf("orien")
        val hyEnd = hyLine.length
        // 4 gaps (+8f each = +32f) + ~12f auto-hyphen width (50f * 0.24f) => rawFullLineRight = 856f, actual = 900f
        val (hyLeft, hyRight) = adjustJustifiedSpanBounds(
            lineText = hyLine,
            sliceStartInLine = hyStart,
            sliceEndInLine = hyEnd,
            rawSliceLeft = 760f,
            rawSliceRight = 856f,
            rawFullLineLeft = 0f,
            rawFullLineRight = 856f,
            actualLineLeft = 0f,
            actualLineRight = 900f,
            lineHeightPx = 50f,
            brokeMidWordWithHyphen = true,
            isJustifiedLine = true
        )
        assertEquals(792f, hyLeft, 0.5f)
        assertEquals(888f, hyRight, 0.5f)
    }

    @Test
    fun ocrPdfEngine_forcesCalibrationForUncalibratedOrPartialBoxesAndAlignsHyphenatedPieces() {
        val text = "Desenvolver estratégias eficazes."
        val uncalibrated = listOf(
            PdfWordBox("Desenvolver", 0.1f, 0.1f, 0.3f, 0.13f, 0, 11, calibrated = false),
            PdfWordBox("estratégias", 0.32f, 0.1f, 0.55f, 0.13f, 12, 23, calibrated = false),
            PdfWordBox("eficazes", 0.57f, 0.1f, 0.78f, 0.13f, 24, 32, calibrated = false)
        )
        assertTrue(OcrPdfEngine.needsPdfBoxCalibration(uncalibrated, text))

        val fragmentCalibrated = listOf(
            PdfWordBox("Desenvolver", 0.1f, 0.1f, 0.3f, 0.13f, 0, 11, calibrated = true),
            PdfWordBox("tra", 0.32f, 0.1f, 0.40f, 0.13f, 12, 23, calibrated = true),
            PdfWordBox("eficazes", 0.57f, 0.1f, 0.78f, 0.13f, 24, 32, calibrated = true)
        )
        assertTrue(OcrPdfEngine.needsPdfBoxCalibration(fragmentCalibrated, text))

        val ocrSplitPieces = listOf(
            PdfWordBox("Desenvolver", 0.1f, 0.1f, 0.3f, 0.13f, 0, 0),
            PdfWordBox("estraté", 0.32f, 0.1f, 0.48f, 0.13f, 0, 0),
            PdfWordBox("gias", 0.1f, 0.15f, 0.22f, 0.18f, 0, 0),
            PdfWordBox("eficazes", 0.24f, 0.15f, 0.45f, 0.18f, 0, 0)
        )
        val aligned = OcrPdfEngine.alignOcrBoxesToChapterText(ocrSplitPieces, text)
        assertEquals(4, aligned.size)
        assertEquals("estratégias", text.substring(aligned[1].chapterCharStart, aligned[1].chapterCharEnd))
        assertEquals("estratégias", text.substring(aligned[2].chapterCharStart, aligned[2].chapterCharEnd))
        assertEquals("eficazes", text.substring(aligned[3].chapterCharStart, aligned[3].chapterCharEnd))
    }

    @Test
    fun pdfLayoutExtractor_coalescesAdjacentTJFragmentsAndUncalibratedFlag() {
        val stream = "BT /F1 12 Tf 80 700 Td [(indi) -40 (vi) -40 (duos) -350 (hoje)] TJ ET"
        val pdfBytes = buildString {
            append("%PDF-1.4\n")
            append("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
            append("2 0 obj\n<< /Type /Pages /Kids [3 0 R] /Count 1 >>\nendobj\n")
            append("3 0 obj\n<< /Type /Page /Parent 2 0 R /MediaBox [0 0 600 800] /Contents 4 0 R >>\nendobj\n")
            append("4 0 obj\n<< /Length ${stream.length} >>\nstream\n$stream\nendstream\nendobj\n")
            append("%%EOF\n")
        }.toByteArray(Charsets.ISO_8859_1)

        val pages = com.example.engine.PdfLayoutExtractor.extractPages(pdfBytes, maxPages = 1)
        assertEquals(1, pages.size)
        val boxes = pages[0].wordBoxes
        assertEquals(2, boxes.size)
        assertEquals("individuos", boxes[0].text)
        assertEquals("hoje", boxes[1].text)
        assertFalse(boxes[0].calibrated)
        assertTrue(OcrPdfEngine.needsPdfBoxCalibration(boxes, pages[0].cleanText))
    }

    @Test
    fun ttsSegmentation_doesNotBreakOnAbbreviationsInitialsDecimalsOrParagraphNumbers() {
        val text = "1. Introdução ao estudo clínico. Dr. João e Judith S. Beck revisaram a 3ª Ed. do manual (v. nota, p. ex. Cap. 2, Pág. 14). A taxa subiu para 3.5 pontos, etc. O paciente respondeu bem!\n\nParágrafo separado por quebra de linha."

        val segments = TtsAudiobookManager.buildCoalescedParagraphSegments(text)
        assertEquals(2, segments.size)
        assertTrue(segments[0].text.startsWith("1. Introdução ao estudo clínico."))
        assertTrue(segments[0].text.contains("Dr. João e Judith S. Beck revisaram a 3ª Ed."))
        assertTrue(segments[0].text.contains("3.5 pontos, etc. O paciente respondeu bem!"))
        assertEquals("Parágrafo separado por quebra de linha.", segments[1].text)
        assertEquals(segments[0].text, text.substring(segments[0].startChar, segments[0].endChar))
        assertEquals(segments[1].text, text.substring(segments[1].startChar, segments[1].endChar))
    }

    @Test
    fun ttsSegmentation_coalescesShortSentencesAndRespectsExcludedRanges() {
        val text = "Primeira frase curta. Segunda frase curta. [Figura 1] Terceira frase após imagem. Quarta frase."
        val figStart = text.indexOf("[Figura 1]")
        val figEnd = figStart + "[Figura 1]".length
        val excluded = listOf(figStart until figEnd)

        val segments = TtsAudiobookManager.buildCoalescedParagraphSegments(text, excludedRanges = excluded)
        assertEquals(2, segments.size)
        assertEquals("Primeira frase curta. Segunda frase curta.", segments[0].text)
        assertEquals("Terceira frase após imagem. Quarta frase.", segments[1].text)
        assertFalse(segments.any { it.text.contains("Figura 1") })
    }

    @Test
    fun ttsOnlineSanitizerAndDialogueSplit_preserveNaturalFlow() {
        val sanitized = TtsAudiobookManager.sanitizeTextForOnlineTts("Espere . . .   algo aconteceu.. <tag> Fim.")
        assertEquals("Espere … algo aconteceu. tag Fim.", sanitized)

        val dialogText = "Ele entrou devagar. \"Olá, Maria!\" Ela sorriu."
        val base = TtsAudiobookManager.buildCoalescedParagraphSegments(dialogText)
        assertEquals(1, base.size)

        val split = TtsAudiobookManager.splitSegmentsWithDialogue(base, dialogText)
        assertEquals(3, split.size)
        assertFalse(split[0].isDialogue)
        assertEquals("Ele entrou devagar.", split[0].text)
        assertTrue(split[1].isDialogue)
        assertEquals("\"Olá, Maria!\"", split[1].text)
        assertFalse(split[2].isDialogue)
        assertEquals("Ela sorriu.", split[2].text)
    }

    @Test
    fun pdfRunningHeaderFilter_blocksRepeatedTitleEchoAndPromotesRealHeadingsAndPrintedToc() {
        val pages = listOf(
            "TERAPIA COGNITIVO-\nSUMÁRIO\nIntrodução 3\nCapítulo 1 Fundamentos 5\n1",
            "TERAPIA COGNITIVO-TERAPIA COGNITIVO-\nPrefácio da terceira edição com notas.\n2",
            "TERAPIA COGNITIVO-TERAPIA COGNITIVO-\nINTRODUÇÃO\nA terapia cognitivo-comportamental ajuda pacientes.\n3",
            "TERAPIA COGNITIVO-\nContinuação da introdução clínica.\n4",
            "TERAPIA COGNITIVO-\nCapítulo 1 Fundamentos\nConteúdo inicial do capítulo.\n5",
            "TERAPIA COGNITIVO-\nMais detalhes do capítulo.\n6"
        )
        val noise = com.example.engine.detectRepeatingPdfHeadersFooters(
            pageTexts = pages,
            bookTitleHint = "TCC TEORIA A PRATICA TERAPIA COGNITIVO"
        )
        assertTrue(noise.any { it.contains("TERAPIA COGNITIVO-") })
        assertTrue(
            com.example.engine.DocumentConversionEngine.isLikelyBookRunningHeader(
                "TERAPIA COGNITIVO-TERAPIA COGNITIVO-",
                "TCC TEORIA E PRATICA",
                noise
            )
        )

        val brokenChapters = pages.mapIndexed { idx, txt ->
            val cleaned = com.example.engine.stripRunningHeaderFooterFromText(txt, noise)
            val headings = com.example.engine.DocumentConversionEngine.extractSubchapterHeadings(
                text = cleaned,
                chapterTitle = "",
                bookTitleHint = "TCC TEORIA E PRATICA",
                repeatingNoise = noise
            )
            assertFalse(headings.any { it.title.contains("TERAPIA COGNITIVO-") })
            com.example.data.local.ChapterEntity(
                id = "pdf_test_$idx",
                bookId = "pdf_test",
                chapterIndex = idx,
                title = if (idx == 0) "TERAPIA COGNITIVO-TERAPIA COGNITIVO-" else "TERAPIA COGNITIVO-TERAPIA COGNITIVO- • Pág. ${idx + 1}",
                contentText = cleaned,
                headingsJson = com.example.data.local.encodeChapterHeadingsJson(headings),
                pdfPageIndex = idx
            )
        }
        val enriched = com.example.engine.DocumentConversionEngine.enrichPdfChaptersWithPrintedToc(
            chapters = brokenChapters,
            bookTitleHint = "TCC TEORIA E PRATICA",
            repeatingNoise = noise
        )
        val repaired = com.example.engine.DocumentConversionEngine.propagatePdfContinuationTitlesAndCrossPageHyphens(
            chapters = enriched,
            bookTitleHint = "TCC TEORIA E PRATICA",
            repeatingNoise = noise
        )

        assertFalse(repaired[1].title.contains("TERAPIA COGNITIVO-TERAPIA"))
        assertEquals("Introdução", repaired[2].title)
        assertTrue(repaired[3].title.startsWith("Introdução • Pág. 4"))
        assertEquals("Capítulo 1 Fundamentos", repaired[4].title)
        assertTrue(repaired[5].title.startsWith("Capítulo 1 Fundamentos • Pág. 6"))
    }

    @Test
    fun mapMsBoundariesToSegmentTimings_anchorsTrimmedStreamToSpeechOnsetWhenRequested() {
        val text = "Olá leitor atento."
        val seg = SegmentRange(0, 0, text.length, text)
        val boundaries = listOf(
            MsWordBoundary("Olá", startMs = 140L, endMs = 360L),
            MsWordBoundary("leitor", startMs = 380L, endMs = 740L),
            MsWordBoundary("atento", startMs = 760L, endMs = 1120L)
        )
        val anchored = TtsAudiobookManager.mapMsBoundariesToSegmentTimings(
            segment = seg,
            boundaries = boundaries,
            leadingTrimmedMs = 15L,
            fallbackTotalMs = 1050L,
            anchorToTrimmedOnset = true
        )
        assertEquals(3, anchored.size)
        assertEquals(10L, anchored[0].startMs)
        assertEquals(250L, anchored[1].startMs)
        assertEquals(630L, anchored[2].startMs)
    }

    @Test
    fun highlightMarkStyles_includeCreativePresetsBeyondBasicThree() {
        val styles = com.example.ui.theme.HighlightMarkStyle.entries
        assertTrue(styles.size >= 10)
        assertTrue(com.example.ui.theme.HighlightMarkStyle.NEON_GLOW in styles)
        assertTrue(com.example.ui.theme.HighlightMarkStyle.GRADIENT_WASH in styles)
        assertTrue(com.example.ui.theme.HighlightMarkStyle.WAVY in styles)
        assertTrue(com.example.ui.theme.HighlightMarkStyle.CALLIGRAPHY_TAPE in styles)
    }

    @Test
    fun shouldStopPlaybackOnChapterSelect_preservesAudioWhenJumpingBackToNarration() {
        assertFalse(
            com.example.ui.shouldStopPlaybackOnChapterSelect(
                stopPlayback = false,
                activeAudioChapterId = "ch_1",
                targetChapterId = "ch_1",
                isPlaying = true
            )
        )
        assertFalse(
            com.example.ui.shouldStopPlaybackOnChapterSelect(
                stopPlayback = true,
                activeAudioChapterId = "ch_2",
                targetChapterId = "ch_2",
                isPlaying = true
            )
        )
        assertTrue(
            com.example.ui.shouldStopPlaybackOnChapterSelect(
                stopPlayback = true,
                activeAudioChapterId = "ch_1",
                targetChapterId = "ch_3",
                isPlaying = true
            )
        )
        assertTrue(
            com.example.ui.shouldStopPlaybackOnChapterSelect(
                stopPlayback = true,
                activeAudioChapterId = "ch_1",
                targetChapterId = "ch_1",
                isPlaying = false
            )
        )
    }

    @Test
    fun resolveReaderTextTapOutcome_revealsHiddenChromeBeforeWordMenuAndDismissesSelection() {
        assertEquals(
            com.example.ui.screens.ReaderTextTapOutcome.DISMISS_SELECTION,
            com.example.ui.screens.resolveReaderTextTapOutcome(
                hasOpenSelection = true,
                autoHideTabsOnRead = true,
                isReaderChromeHidden = true,
                tapWordQuickMenuEnabled = true,
                hasHitHighlight = true,
                hasHitWordOrGlyph = true
            )
        )
        // Even with tapWordQuickMenuEnabled = true and tapping directly on a word, hidden chrome must reappear first
        assertEquals(
            com.example.ui.screens.ReaderTextTapOutcome.REVEAL_CHROME,
            com.example.ui.screens.resolveReaderTextTapOutcome(
                hasOpenSelection = false,
                autoHideTabsOnRead = true,
                isReaderChromeHidden = true,
                tapWordQuickMenuEnabled = true,
                hasHitHighlight = false,
                hasHitWordOrGlyph = true
            )
        )
        // When chrome is visible and a word is tapped with quick menu enabled, open word/highlight menu
        assertEquals(
            com.example.ui.screens.ReaderTextTapOutcome.OPEN_HIGHLIGHT_OR_WORD_MENU,
            com.example.ui.screens.resolveReaderTextTapOutcome(
                hasOpenSelection = false,
                autoHideTabsOnRead = true,
                isReaderChromeHidden = false,
                tapWordQuickMenuEnabled = true,
                hasHitHighlight = false,
                hasHitWordOrGlyph = true
            )
        )
        // When chrome is visible and user taps blank space (or word with quick menu disabled) while autoHide is on, hide chrome
        assertEquals(
            com.example.ui.screens.ReaderTextTapOutcome.HIDE_CHROME,
            com.example.ui.screens.resolveReaderTextTapOutcome(
                hasOpenSelection = false,
                autoHideTabsOnRead = true,
                isReaderChromeHidden = false,
                tapWordQuickMenuEnabled = true,
                hasHitHighlight = false,
                hasHitWordOrGlyph = false
            )
        )
        assertEquals(
            com.example.ui.screens.ReaderTextTapOutcome.HIDE_CHROME,
            com.example.ui.screens.resolveReaderTextTapOutcome(
                hasOpenSelection = false,
                autoHideTabsOnRead = true,
                isReaderChromeHidden = false,
                tapWordQuickMenuEnabled = false,
                hasHitHighlight = false,
                hasHitWordOrGlyph = true
            )
        )
    }

    @Test
    fun offlineTtsCompletionGuards_rejectZeroByteStreamsAndSilentInstantCompletions() {
        assertFalse(com.example.engine.shouldTreatPcmStreamAsCompleted(hadError = true, writtenPcmBytes = 4096L))
        assertFalse(com.example.engine.shouldTreatPcmStreamAsCompleted(hadError = false, writtenPcmBytes = 0L))
        assertFalse(com.example.engine.shouldTreatPcmStreamAsCompleted(hadError = false, writtenPcmBytes = 32L))
        assertTrue(com.example.engine.shouldTreatPcmStreamAsCompleted(hadError = false, writtenPcmBytes = 64L))

        assertTrue(
            com.example.engine.isSuspiciousSilentTtsCompletion(
                hadRangeStart = false,
                textLength = 42,
                hasSpeakable = true,
                elapsedMs = 15L
            )
        )
        assertFalse(
            com.example.engine.isSuspiciousSilentTtsCompletion(
                hadRangeStart = true,
                textLength = 42,
                hasSpeakable = true,
                elapsedMs = 15L
            )
        )
        assertFalse(
            com.example.engine.isSuspiciousSilentTtsCompletion(
                hadRangeStart = false,
                textLength = 8,
                hasSpeakable = true,
                elapsedMs = 15L
            )
        )
        assertFalse(
            com.example.engine.isSuspiciousSilentTtsCompletion(
                hadRangeStart = false,
                textLength = 42,
                hasSpeakable = true,
                elapsedMs = 260L
            )
        )
    }

    @Test
    fun webViewTerminationRecovery_andWattpadPartIdExtraction_behaveSafely() {
        assertEquals(
            com.example.ui.sheets.WebViewTerminationAction.AUTO_RECOVER,
            com.example.ui.sheets.resolveWebViewTerminationAction(didCrash = false, autoRecoveredCount = 0)
        )
        assertEquals(
            com.example.ui.sheets.WebViewTerminationAction.SHOW_CRASH_FALLBACK,
            com.example.ui.sheets.resolveWebViewTerminationAction(didCrash = false, autoRecoveredCount = 1)
        )
        assertEquals(
            com.example.ui.sheets.WebViewTerminationAction.SHOW_CRASH_FALLBACK,
            com.example.ui.sheets.resolveWebViewTerminationAction(didCrash = true, autoRecoveredCount = 0)
        )

        assertEquals(
            "123456789",
            com.example.engine.extractWattpadPartIdFromUrl("https://www.wattpad.com/123456789-capitulo-um")
        )
        assertEquals(
            "987654",
            com.example.engine.extractWattpadPartIdFromUrl("https://www.wattpad.com/story/555/987654-parte-2?utm_source=x")
        )
        assertNull(
            com.example.engine.extractWattpadPartIdFromUrl("https://www.wattpad.com/story/555-minha-historia")
        )
        assertNull(
            com.example.engine.extractWattpadPartIdFromUrl("https://archiveofourown.org/works/12345")
        )
    }

    @Test
    fun kittenCatalogAndVoicePackParsing_coverPortugueseVoices() {
        val kitten = com.example.engine.OfflineNeuralVoiceCatalog.ALL_VOICES
            .filter { it.family == com.example.engine.NeuralTtsFamily.KITTEN }
        assertEquals(4, kitten.size)
        assertTrue(kitten.all { it.languageCode == "pt-BR" && it.isKittenBacked && it.kittenModelLang == "pt" })
        assertTrue(kitten.map { it.kittenVoiceKey }.toSet().containsAll(listOf("juliana", "larissa", "gustavo", "caio")))
        val credits = com.example.engine.OfflineNeuralVoiceCatalog.CREATOR_CREDITS.joinToString(" ") { it.projectName }
        assertTrue(credits.contains("Kitten", ignoreCase = true))

        val vocab = mapOf(
            " " to 16L, "k" to 53L, "o" to 57L, "ɾ" to 125L, "a" to 43L,
            "ɐ" to 70L, "\u0303" to 17L, "w" to 65L, "," to 3L
        )
        val tokens = com.example.engine.kitten.KittenVoicePack.buildTokens("koɾaˈsɐ\u0303w", vocab)
        assertEquals(0L, tokens.first())
        assertEquals(10L, tokens[tokens.size - 2])
        assertEquals(0L, tokens.last())
        assertTrue(tokens.contains(17L) && tokens.contains(65L))
        val parens = com.example.engine.kitten.KittenVoicePack.buildTokens("(a)", vocab)
        assertTrue(parens.contains(3L))

        val header = "{'descr': '<f4', 'fortran_order': False, 'shape': (2, 2), }".padEnd(64, ' ')
        val npy = ByteArray(10 + header.length + 16)
        npy[0] = 0x93.toByte(); npy[1] = 'N'.code.toByte(); npy[2] = 'U'.code.toByte()
        npy[3] = 'M'.code.toByte(); npy[4] = 'P'.code.toByte(); npy[5] = 'Y'.code.toByte()
        npy[6] = 1; npy[7] = 0
        npy[8] = (header.length and 0xff).toByte(); npy[9] = ((header.length shr 8) and 0xff).toByte()
        header.toByteArray(Charsets.US_ASCII).copyInto(npy, 10)
        val bb = java.nio.ByteBuffer.wrap(npy).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until 4) bb.putFloat(10 + header.length + i * 4, i + 1f)
        val parsed = com.example.engine.kitten.KittenVoicePack.parseNpy(npy)
        assertEquals(4, parsed.size)
        assertEquals(3f, parsed[2], 0.001f)

        val pack = FloatArray(3 * 256) { it.toFloat() }
        val style = com.example.engine.kitten.KittenVoicePack.styleFor(pack, 10)
        assertEquals(2 * 256f, style[0], 0.001f)
        assertEquals(256, style.size)

        // Precomposed nasal vowels (ẽ, ĩ, õ, ũ) must become base vowel + tilde, not be dropped.
        val nasalVocab = mapOf(
            " " to 16L, "e" to 47L, "i" to 51L, "o" to 57L, "u" to 63L, "\u0303" to 17L,
            "t" to 130L, "\u0272" to 123L, "s" to 118L, "ɐ" to 70L, "w" to 65L, "k" to 53L
        )
        val folded = com.example.engine.kitten.KittenVoicePack.foldIpa("t\u1ebd\u0272u \u02c8s\u0129")
        assertFalse(folded.contains('\u1ebd') || folded.contains('\u0129'))
        assertTrue(folded.contains("e\u0303") && folded.contains("i\u0303"))
        val nasalTokens = com.example.engine.kitten.KittenVoicePack.buildTokens(folded, nasalVocab)
        // leading 0 + t e tilde ɲ u space ˈ s i tilde + end 10 + 0
        assertEquals(0L, nasalTokens.first())
        assertEquals(10L, nasalTokens[nasalTokens.size - 2])
        assertTrue(nasalTokens.count { it == 17L } == 2)
        assertFalse(nasalTokens.contains(0L) && nasalTokens.drop(1).dropLast(2).count { it == 0L } > 0)

        val words = com.example.engine.kitten.KittenVoicePack.phonemizePtWords("Coração chove na ilha")
        assertEquals(4, words.size)
        val chunks = com.example.engine.kitten.KittenVoicePack.chunkWords(words, maxPhonemes = 8)
        assertTrue(chunks.size >= 1 && chunks.flatten().size == 4)
        val tokenized = com.example.engine.kitten.KittenVoicePack.buildWordTokens(chunks[0], nasalVocab)
        assertEquals(chunks[0].size, tokenized.wordTokenRanges.size)
        assertTrue(tokenized.wordTokenRanges.all { it.first >= 1 && it.last < tokenized.tokens.size - 2 })

        // espeak-ng output (piper-phonemize, no ties) must become Kitten training symbols.
        val espeakIpa = com.example.engine.kitten.KittenVoicePack.espeakToKittenIpa("bˈeɪŋ tˈudʊ fˌelisidˈadʒy")
        assertEquals("bˈAŋ tˈudʊ fˌelisidˈaʤy", espeakIpa)
        val espeakWords = com.example.engine.kitten.KittenVoicePack.phonemizeWords("Olá, tempo felicidade") { token ->
            when (token) {
                "Olá," -> com.example.engine.kitten.KittenVoicePack.espeakToKittenIpa("olˈa,")
                "tempo" -> com.example.engine.kitten.KittenVoicePack.espeakToKittenIpa("tˈeɪmpʊ")
                "felicidade" -> com.example.engine.kitten.KittenVoicePack.espeakToKittenIpa("fˌelisidˈadʒy")
                else -> null
            }
        }
        assertEquals(3, espeakWords.size)
        assertEquals("olˈa,", espeakWords[0].ipa)
        assertEquals("tˈAmpʊ", espeakWords[1].ipa)
        assertEquals("fˌelisidˈaʤy", espeakWords[2].ipa)
        assertEquals(0..3, espeakWords[0].textRange)
    }

    @Test
    fun kittenSentencePhonemizationAndFade_matchReferenceBehavior() {
        // Untied piper-phonemize output: preserve Portuguese hiatus/clusters (voo, futsal, tsunami)
        // while still folding always-tied pt-br diphthongs/affricates and mapping ASCII g -> IPA ɡ.
        assertEquals("vˈoʊ", com.example.engine.kitten.KittenVoicePack.espeakToKittenIpa("vˈoʊ"))
        assertEquals("ˌAŋʒˈoʊ", com.example.engine.kitten.KittenVoicePack.espeakToKittenIpa("ˌeɪŋʒˈoʊ"))
        assertEquals("futsˈW", com.example.engine.kitten.KittenVoicePack.espeakToKittenIpa("futsˈaʊ"))
        assertEquals("tsˌunɐ\u0303mˈi", com.example.engine.kitten.KittenVoicePack.espeakToKittenIpa("tsˌunɐ\u0303mˈi"))
        assertEquals("ɡˈatʊ", com.example.engine.kitten.KittenVoicePack.espeakToKittenIpa("gˈatʊ"))
        // Tied espeak-ng output: keep untied tʃ in "tchau" and fold only tied pairs.
        assertEquals("tʃˈW pˈiʦæ", com.example.engine.kitten.KittenVoicePack.espeakToKittenIpa("tʃˈa^ʊ pˈit^sæ"))

        // Isolated single-word accented-vowel clauses must not be spoken as accent names.
        assertEquals(
            "sˈiŋ, ˈɛ!",
            com.example.engine.kitten.KittenVoicePack.fixIsolatedPtEspeakQuirks("sˈiŋ, ˌɛaɡˈudʊ!", "Sim, é!")
        )
        assertEquals(
            "ˌɛaɡˈudʊ",
            com.example.engine.kitten.KittenVoicePack.fixIsolatedPtEspeakQuirks("ˌɛaɡˈudʊ", "é agudo")
        )

        val vocab = mapOf(
            " " to 16L, "," to 3L, "." to 4L, "!" to 5L, "…" to 10L,
            "ʊ" to 135L, "a" to 43L, "i" to 51L, "e" to 47L, "ɛ" to 86L,
            "ɡ" to 92L, "t" to 62L, "k" to 53L, "z" to 68L, "æ" to 72L,
            "s" to 61L, "ŋ" to 112L, "n" to 56L, "ˈ" to 156L, "p" to 58L
        )

        // Sentence-level phonemization passes full sentences (never one isolated word at a time)
        // and preserves trailing ellipses dropped by piper-phonemize.
        val seenCalls = mutableListOf<String>()
        val text = "O gato e a casa… Sim, é!"
        val chunks = com.example.engine.kitten.KittenVoicePack.prepareSentenceChunks(
            normalizedText = text,
            vocab = vocab,
            maxPhonemes = 350,
            phonemizeSentence = { sent ->
                seenCalls.add(sent)
                when (sent) {
                    "O gato e a casa…" -> "ʊ ɡˈatʊ i a kˈazæ"
                    "Sim, é!" -> com.example.engine.kitten.KittenVoicePack.fixIsolatedPtEspeakQuirks("sˈiŋ, ˌɛaɡˈudʊ!", sent)
                    else -> null
                }
            }
        )
        assertEquals(listOf("O gato e a casa…", "Sim, é!"), seenCalls)
        assertEquals(1, chunks.size)
        val chunk = chunks[0]
        assertEquals(0L, chunk.tokens.first())
        assertEquals(10L, chunk.tokens[chunk.tokens.size - 2])
        assertEquals(0L, chunk.tokens.last())
        // Leading "O" became ʊ (135), "e" became i (51), ellipsis … (10) preserved mid-chunk.
        assertEquals(135L, chunk.tokens[1])
        assertTrue(chunk.tokens.contains(51L))
        assertTrue(chunk.tokens.drop(1).dropLast(2).contains(10L))
        assertEquals(7, chunk.words.size)
        assertEquals("O", text.substring(chunk.words[0].textRange))
        assertEquals("é!", text.substring(chunk.words.last().textRange))

        // Divergent word counts still preserve every phoneme and map word timings monotonically.
        val mismatchChunks = com.example.engine.kitten.KittenVoicePack.prepareSentenceChunks(
            normalizedText = "um dois",
            vocab = vocab,
            phonemizeSentence = { "a i e s" }
        )
        assertEquals(1, mismatchChunks.size)
        assertEquals(listOf(0L, 43L, 16L, 51L, 16L, 47L, 16L, 61L, 10L, 0L), mismatchChunks[0].tokens.toList())
        assertEquals(2, mismatchChunks[0].words.size)
        assertTrue(mismatchChunks[0].words[0].tokenRange.first < mismatchChunks[0].words[1].tokenRange.first)

        // Over-long single token is capped at 512 (ALBERT max_position_embeddings).
        val capped = com.example.engine.kitten.KittenVoicePack.prepareSentenceChunks(
            normalizedText = "longa",
            vocab = vocab,
            maxPhonemes = 600,
            phonemizeSentence = { "a".repeat(600) }
        )
        assertEquals(1, capped.size)
        assertEquals(512, capped[0].tokens.size)

        // Fade-in and fade-out must both taper symmetrically to 0 at the chunk edges.
        val dur = longArrayOf(3L, 2L, 2L, 4L)
        val wav = FloatArray(600 * dur.sum().toInt()) { 1f }
        val processed = com.example.engine.kitten.KittenVoicePack.processChunk(wav, dur, keepStart = true)
        assertEquals(600 * (3 + 2 + 2 + 1), processed.size)
        assertEquals(0f, processed.first(), 0.0001f)
        assertEquals(0f, processed.last(), 0.0001f)
        assertEquals(1f, processed[processed.size / 2], 0.0001f)
        assertTrue(processed[processed.lastIndex - 119] > 0.99f)
    }

    @Test
    fun offlineNeuralCatalog_coversAllLanguagesCreditsAndCloneJsonRoundTrip() {
        val kokoroVoices = com.example.engine.OfflineNeuralVoiceCatalog.ALL_VOICES
            .filter { it.family == com.example.engine.NeuralTtsFamily.KOKORO }
        val kokoroLangs = kokoroVoices
            .map { it.languageCode.substringBefore('-').lowercase() }
            .toSet()
        assertTrue(kokoroLangs.containsAll(listOf("pt", "en", "es", "fr", "it", "ja", "zh", "hi")))
        assertTrue(kokoroVoices.all { it.isKokoroBacked && it.kokoroSid in 0..52 && it.kokoroLang.isNotBlank() })

        val parlerVoices = com.example.engine.OfflineNeuralVoiceCatalog.ALL_VOICES
            .filter { it.family == com.example.engine.NeuralTtsFamily.PARLER }
        val parlerLangs = parlerVoices
            .map { it.languageCode.substringBefore('-').lowercase() }
            .toSet()
        assertTrue("Expected 25+ languages in Parler/Piper catalog, got ${parlerLangs.size}", parlerLangs.size >= 25)
        assertTrue(parlerVoices.all { it.isPiperBacked && it.piperArchiveName!!.endsWith("-int8.tar.bz2") })

        val pocketVoices = com.example.engine.OfflineNeuralVoiceCatalog.ALL_VOICES
            .filter { it.family == com.example.engine.NeuralTtsFamily.POCKET }
        assertTrue(pocketVoices.isNotEmpty() && pocketVoices.all { it.supportsZeroShotClone && it.isPocketBacked })

        val creditText = com.example.engine.OfflineNeuralVoiceCatalog.CREATOR_CREDITS
            .joinToString(" ") { "${it.projectName} ${it.authors}" }
        assertTrue(creditText.contains("Kokoro", ignoreCase = true))
        assertTrue(creditText.contains("Kyutai", ignoreCase = true))
        assertTrue(creditText.contains("Parler", ignoreCase = true))
        assertTrue(creditText.contains("Piper", ignoreCase = true))
        assertTrue(creditText.contains("Sherpa-ONNX", ignoreCase = true))
        assertTrue(creditText.contains("eSpeak-NG", ignoreCase = true))
        assertTrue(creditText.contains("ONNX", ignoreCase = true))

        val clone = com.example.engine.ClonedVoiceProfile(
            id = "clone_test_1",
            name = "Minha Voz",
            languageCode = "en-US",
            baseVoiceId = "pocket:alba_casual",
            sampleAudioPath = "/tmp/sample.wav",
            durationMs = 4500L,
            medianF0Hz = 185f,
            pitchRatio = 0.92f,
            brightnessTilt = 0.62f,
            cadenceRate = 1.04f,
            referenceText = "Hello readers, this is a zero shot test.",
            styleEmbedding256 = List(256) { idx -> (idx - 128) * 0.005f }
        )
        val json = com.example.engine.OfflineNeuralVoiceCatalog.encodeClonedVoicesJson(listOf(clone))
        val decoded = com.example.engine.OfflineNeuralVoiceCatalog.decodeClonedVoicesJson(json)
        assertEquals(1, decoded.size)
        assertEquals("clone_test_1", decoded[0].id)
        assertEquals("Minha Voz", decoded[0].name)
        assertEquals("Hello readers, this is a zero shot test.", decoded[0].referenceText)
        assertEquals(256, decoded[0].styleEmbedding256.size)
        assertEquals(185f, decoded[0].medianF0Hz, 0.01f)
    }

    @Test
    fun offlineNeuralPhonemizer_convertsMultilingualTextToIpaAndTokenIds() {
        val ptIpa = com.example.engine.OfflineNeuralPhonemizer.textToIpa("Coração chuvoso na ilha!", "pt-BR")
        assertTrue(ptIpa.contains("ʃ"))
        assertTrue(ptIpa.contains("ʎ"))
        assertTrue("Expected onset-aligned 'koɾaˈsɐ̃w', got $ptIpa", ptIpa.contains("koɾaˈsɐ̃w"))

        val esEsIpa = com.example.engine.OfflineNeuralPhonemizer.textToIpa("Mañana corazón llueve mucho.", "es-ES")
        assertTrue(esEsIpa.contains("ɲ"))
        assertTrue(esEsIpa.contains("tʃ"))
        assertTrue("Expected Castilian θ in es-ES: $esEsIpa", esEsIpa.contains("θ"))

        val esMxIpa = com.example.engine.OfflineNeuralPhonemizer.textToIpa("Corazón azul.", "es-MX")
        assertFalse("Latin American es-MX must use seseo rather than θ: $esMxIpa", esMxIpa.contains("θ"))

        val clauses = com.example.engine.OfflineNeuralPhonemizer.splitNeuralClauses(
            "Primeira frase longa para teste de divisão neural. " + "Palavra ".repeat(55),
            maxChars = 120
        )
        assertTrue(clauses.size >= 3)
        assertTrue(clauses.all { it.length <= 120 })

        val vocab = mapOf(
            " " to 1L, "k" to 2L, "o" to 3L, "ɾ" to 4L, "ɐ" to 5L,
            "s" to 6L, "a" to 7L, "w" to 8L, "ʃ" to 9L, "u" to 10L, "ˈ" to 11L, "\u0303" to 12L
        )
        val kokoroIds = com.example.engine.OfflineNeuralPhonemizer.encodeForKokoro("Coração", "pt-BR", vocab)
        assertTrue(kokoroIds.size > 2)
        assertEquals(0L, kokoroIds.first())
        assertEquals(0L, kokoroIds.last())
        assertTrue("Expected stress token 11 and tilde token 12 in $kokoroIds", 11L in kokoroIds && 12L in kokoroIds)

        val piperMap = mapOf(
            "^" to intArrayOf(1), "$" to intArrayOf(2), "_" to intArrayOf(0), " " to intArrayOf(3),
            "o" to intArrayOf(11), "l" to intArrayOf(12), "a" to intArrayOf(13), "ˈ" to intArrayOf(14),
            "ã" to intArrayOf(15), "tʃ" to intArrayOf(16)
        )
        val piperIds = com.example.engine.OfflineNeuralPhonemizer.encodeForPiper("Olá", "pt-BR", piperMap)
        assertTrue(piperIds.size >= 5)
        assertEquals(1L, piperIds.first())
        assertEquals(2L, piperIds.last())

        // Piper NFC precomposed nasal fallback ("ɐ\u0303" -> "ã" when "\u0303" is absent) + multi-char "tʃ"
        val piperNfcIds = com.example.engine.OfflineNeuralPhonemizer.encodeForPiper("não tia", "pt-BR", piperMap)
        assertTrue("Expected precomposed 'ã' (15) in Piper IDs", 15L in piperNfcIds)
        assertTrue("Expected multi-char 'tʃ' (16) for affricate 'ʧ'", 16L in piperNfcIds)
    }

    @Test
    fun offlineNeuralPhonemizer_appliesPortugueseOnsetStressNormalizationAndMultilingualG2p() {
        val normalized = com.example.engine.OfflineNeuralPhonemizer.normalizePortugueseTextForTts(
            "— Cap. 3: às 14h30 o Dr. Silva comprou R$ 19,90 na 2ª edição com 45% de desconto nos EUA (10 km, 1.250.000 leitores), etc."
        )
        assertTrue(normalized.contains("capítulo três"))
        assertTrue(normalized.contains("catorze horas e trinta minutos"))
        assertTrue(normalized.contains("doutor"))
        assertTrue(normalized.contains("dezenove reais e noventa centavos"))
        assertTrue(normalized.contains("segunda edição"))
        assertTrue(normalized.contains("quarenta e cinco por cento"))
        assertTrue(normalized.contains("Estados Unidos"))
        assertTrue(normalized.contains("dez quilômetros"))
        assertTrue(normalized.contains("um milhão, duzentos e cinquenta mil"))
        assertTrue(normalized.contains("etcétera"))

        assertEquals("ˈlivɾu", com.example.engine.OfflineNeuralPhonemizer.textToIpa("livro", "pt-BR"))
        assertEquals("ˈpɾatu", com.example.engine.OfflineNeuralPhonemizer.textToIpa("prato", "pt-BR"))
        assertEquals("esˈtɾelɐ", com.example.engine.OfflineNeuralPhonemizer.textToIpa("estrela", "pt-BR"))
        assertEquals("faˈlaʁ", com.example.engine.OfflineNeuralPhonemizer.textToIpa("falar", "pt-BR"))
        assertEquals("ˈkazɐ", com.example.engine.OfflineNeuralPhonemizer.textToIpa("casa", "pt-BR"))
        assertEquals("ˈmũjtu", com.example.engine.OfflineNeuralPhonemizer.textToIpa("muito", "pt-BR"))

        val ptComplex = com.example.engine.OfflineNeuralPhonemizer.textToIpa(
            "exame táxi próximo caixa nascer guarda-chuva falam",
            "pt-BR"
        )
        assertTrue(ptComplex.contains("eˈzɐmi"))
        assertTrue(ptComplex.contains("ˈtaksi"))
        assertTrue(ptComplex.contains("ˈpɾɔsimu"))
        assertTrue(ptComplex.contains("ˈkajʃɐ"))
        assertTrue(ptComplex.contains("naˈseʁ"))
        assertFalse("Hyphen must not leak into IPA", ptComplex.contains("-"))
        assertTrue("3pl verb -am must sound like ɐ̃w", ptComplex.contains("ˈfalɐ̃w"))

        val ptPt = com.example.engine.OfflineNeuralPhonemizer.textToIpa("português noite tia", "pt-PT")
        assertTrue(ptPt.contains("puɾtuˈɡeʃ"))
        assertTrue(ptPt.contains("ˈnojtɨ"))
        assertFalse("pt-PT does not affricate 'ti' to ʧ", ptPt.contains("ʧ"))

        val enUs = com.example.engine.OfflineNeuralPhonemizer.textToIpa("Hello world, the book is great!", "en-US")
        assertTrue(enUs.contains("həˈloʊ"))
        assertTrue(enUs.contains("ˈwɜːɹld"))
        assertTrue(enUs.contains("ðə"))
        assertTrue(enUs.contains("ˈbʊk"))

        val fr = com.example.engine.OfflineNeuralPhonemizer.textToIpa("Bonjour, c'est très bien.", "fr-FR")
        assertTrue(fr.contains("bɔ̃ˈʒuʁ"))
        assertTrue(fr.contains("bjɛ̃"))

        val de = com.example.engine.OfflineNeuralPhonemizer.textToIpa("Deutsch ist schön.", "de-DE")
        assertTrue("Expected ʧ in Deutsch (not x): $de", de.contains("ʧ"))
        assertTrue(de.contains("ø"))

        val ja = com.example.engine.OfflineNeuralPhonemizer.textToIpa("ありがとう！", "ja-JP")
        assertTrue("Expected voiced dakuten ɡ in Japanese: $ja", ja.contains("ɡa"))

        // Kokoro fallback when combining tilde is omitted -> maps to ŋ; ʧ -> t + ʃ
        val reducedVocab = mapOf("n" to 2L, "ɐ" to 3L, "ŋ" to 4L, "w" to 5L, "t" to 6L, "ʃ" to 7L, "i" to 8L, "a" to 9L)
        val fallbackIds = com.example.engine.OfflineNeuralPhonemizer.encodeForKokoro("não tia", "pt-BR", reducedVocab)
        assertTrue(4L in fallbackIds)
        assertTrue(6L in fallbackIds && 7L in fallbackIds)
    }

    @Test
    fun voiceCloningAnalyzer_estimatesPitchResamplesCubicPreprocessesAndParsesFloatWav() {
        val sr = 24_000
        fun sineWave(freqHz: Float, sec: Float = 0.6f): FloatArray {
            val n = (sr * sec).toInt()
            return FloatArray(n) { i ->
                (0.45 * kotlin.math.sin(2.0 * Math.PI * freqHz * i / sr)).toFloat()
            }
        }

        val lowFeatures = com.example.engine.VoiceCloningAnalyzer.extractSpeakerAcousticFeatures(sineWave(112f), sr)
        val highFeatures = com.example.engine.VoiceCloningAnalyzer.extractSpeakerAcousticFeatures(sineWave(232f), sr)
        assertTrue("Expected ~112 Hz, got ${lowFeatures.medianF0Hz}", lowFeatures.medianF0Hz in 105f..120f)
        assertTrue("Expected ~232 Hz, got ${highFeatures.medianF0Hz}", highFeatures.medianF0Hz in 222f..242f)

        val candidateBins = mapOf(
            "pm_alex" to FloatArray(256) { -0.3f },
            "pf_dora" to FloatArray(256) { 0.4f }
        )
        val blendedLow = com.example.engine.VoiceCloningAnalyzer.blendKokoroVoiceEmbeddings(lowFeatures, candidateBins)
        val blendedHigh = com.example.engine.VoiceCloningAnalyzer.blendKokoroVoiceEmbeddings(highFeatures, candidateBins)
        assertEquals(256, blendedLow.size)
        assertEquals(256, blendedHigh.size)
        assertTrue(blendedLow.all { it.isFinite() })
        assertTrue(blendedHigh.average() > blendedLow.average())

        val raw = sineWave(180f, 0.35f)
        val shaped = com.example.engine.VoiceCloningAnalyzer.applyZeroShotTimbreShaping(
            pcm = raw,
            sampleRate = sr,
            pitchRatio = 1.15f,
            brightnessTilt = 0.72f
        )
        assertEquals(raw.size, shaped.size)
        assertTrue(shaped.all { it.isFinite() && it in -1.0f..1.0f })
        assertTrue(shaped.any { kotlin.math.abs(it) > 0.05f })

        // Cubic resample 24k -> 48k doubles length accurately without distortion
        val upsampled = com.example.engine.VoiceCloningAnalyzer.resampleCubicMono(raw, 24_000, 48_000)
        assertEquals(raw.size * 2, upsampled.size)
        assertTrue(upsampled.all { it.isFinite() && it in -1.0f..1.0f })

        // Reference preprocessing trims heavy silence padding and normalizes within -3 dBFS
        val speechBurst = sineWave(180f, 0.5f).map { it * 0.1f + 0.04f }.toFloatArray()
        val padded = FloatArray(12_000) + speechBurst + FloatArray(12_000)
        val preprocessed = com.example.engine.VoiceCloningAnalyzer.preprocessReferenceAudioForCloning(padded, 24_000)
        assertTrue("Expected silence trimming (${preprocessed.size} < ${padded.size})", preprocessed.size < padded.size - 8_000)
        val maxAmp = preprocessed.maxOfOrNull { kotlin.math.abs(it) } ?: 0f
        assertTrue("Normalized peak amplitude $maxAmp should be within 0.2..0.75", maxAmp in 0.2f..0.75f)

        // 32-bit IEEE float WAV parsing check
        val floatCount = 64
        val wavBytes = ByteArray(44 + floatCount * 4)
        val bb = java.nio.ByteBuffer.wrap(wavBytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        wavBytes[0] = 'R'.code.toByte(); wavBytes[1] = 'I'.code.toByte(); wavBytes[2] = 'F'.code.toByte(); wavBytes[3] = 'F'.code.toByte()
        bb.putInt(4, 36 + floatCount * 4)
        wavBytes[8] = 'W'.code.toByte(); wavBytes[9] = 'A'.code.toByte(); wavBytes[10] = 'V'.code.toByte(); wavBytes[11] = 'E'.code.toByte()
        wavBytes[12] = 'f'.code.toByte(); wavBytes[13] = 'm'.code.toByte(); wavBytes[14] = 't'.code.toByte(); wavBytes[15] = ' '.code.toByte()
        bb.putInt(16, 16)
        bb.putShort(20, 3) // IEEE float
        bb.putShort(22, 1) // mono
        bb.putInt(24, 24_000)
        bb.putInt(28, 24_000 * 4)
        bb.putShort(32, 4)
        bb.putShort(34, 32)
        wavBytes[36] = 'd'.code.toByte(); wavBytes[37] = 'a'.code.toByte(); wavBytes[38] = 't'.code.toByte(); wavBytes[39] = 'a'.code.toByte()
        bb.putInt(40, floatCount * 4)
        for (idx in 0 until floatCount) bb.putFloat(44 + idx * 4, 0.5f)
        val parsedFloatWav = com.example.engine.AudioExportEngine.parseWavPcm(wavBytes)
        assertTrue(parsedFloatWav != null && parsedFloatWav.samples.size == floatCount)
        assertTrue(parsedFloatWav!!.samples[0] in 16_000..16_500)
    }

    @Test
    fun formatMusicClockDuration_formatsMinutesSecondsAndHoursAccurately() {
        assertEquals("00:00", TtsAudiobookManager.formatMusicClockDuration(-5))
        assertEquals("00:00", TtsAudiobookManager.formatMusicClockDuration(0))
        assertEquals("01:05", TtsAudiobookManager.formatMusicClockDuration(65))
        assertEquals("59:59", TtsAudiobookManager.formatMusicClockDuration(3599))
        assertEquals("1:00:00", TtsAudiobookManager.formatMusicClockDuration(3600))
        assertEquals("1:04:18", TtsAudiobookManager.formatMusicClockDuration(3858))

        val defaultState = AudioPlaybackUiState()
        assertEquals(0, defaultState.elapsedDurationSec)
        assertEquals(0, defaultState.totalDurationSec)
    }

    @Test
    fun offlineNeuralVoiceCatalog_splitsKokoroOriginalAndParadeeAndIncludesPocketRafael() {
        val all = com.example.engine.OfflineNeuralVoiceCatalog.ALL_VOICES
        assertEquals("Voice IDs must be unique", all.size, all.map { it.id }.toSet().size)

        val kokoroOrig = all.filter { it.family == com.example.engine.NeuralTtsFamily.KOKORO }
        val paradee = all.filter { it.family == com.example.engine.NeuralTtsFamily.PARADEE }
        assertTrue(kokoroOrig.isNotEmpty())
        assertEquals("Paradee-8M should expose exactly 10 real voices (2 PT-BR + 8 multi v1.3)", 10, paradee.size)
        assertTrue(kokoroOrig.all { it.isKokoroBacked && !it.isParadeeBacked })
        assertTrue(paradee.all { it.isParadeeBacked && !it.isKokoroBacked })

        val paradeePt = com.example.engine.OfflineNeuralVoiceCatalog.paradeeVoicesForPack(
            com.example.engine.OfflineNeuralVoiceCatalog.PARADEE_PACK_PT_BR
        )
        val paradeeMulti = com.example.engine.OfflineNeuralVoiceCatalog.paradeeVoicesForPack(
            com.example.engine.OfflineNeuralVoiceCatalog.PARADEE_PACK_MULTI
        )
        assertEquals(setOf("paradee:pf_dora", "paradee:pm_alex"), paradeePt.map { it.id }.toSet())
        assertEquals(
            setOf(
                "paradee:af_heart", "paradee:bf_isabella", "paradee:am_puck", "paradee:bm_fable",
                "paradee:hf_alpha", "paradee:hm_omega", "paradee:ff_siwis", "paradee:em_alex"
            ),
            paradeeMulti.map { it.id }.toSet()
        )

        // Kokoro Original must download the clean unquantized FP32 archive, not the noisy INT8 archive.
        assertTrue(com.example.engine.OfflineNeuralVoiceCatalog.KOKORO_ARCHIVE_URL.endsWith("kokoro-multi-lang-v1_0.tar.bz2"))
        assertFalse(com.example.engine.OfflineNeuralVoiceCatalog.KOKORO_ARCHIVE_URL.contains("kokoro-int8-"))

        // Legacy saved kokoro_paradee:* IDs resolve to real Paradee-8M when available, else Kokoro Original.
        assertEquals("paradee:pf_dora", com.example.engine.OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy("kokoro_paradee:pf_dora")?.id)
        assertEquals("paradee:af_heart", com.example.engine.OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy("kokoro_paradee:af_heart")?.id)
        assertEquals("kokoro:pm_santa", com.example.engine.OfflineNeuralVoiceCatalog.resolveVoiceOrLegacy("kokoro_paradee:pm_santa")?.id)

        val creditIds = com.example.engine.OfflineNeuralVoiceCatalog.CREATOR_CREDITS.map { it.id }.toSet()
        assertTrue("Missing paradee_tts credit", "paradee_tts" in creditIds)
        assertTrue("Missing paradee_ptbr credit", "paradee_ptbr" in creditIds)
        val parlerCredit = com.example.engine.OfflineNeuralVoiceCatalog.CREATOR_CREDITS.firstOrNull { it.id == "parler_tts" }
        if (parlerCredit != null) {
            assertFalse(parlerCredit.projectName.contains("Paradee", ignoreCase = true))
        }

        val rafael = com.example.engine.OfflineNeuralVoiceCatalog.findVoice("pocket:rafael")
        assertTrue(rafael != null)
        assertEquals("pt-BR", rafael!!.languageCode)
        assertEquals("rafael.wav", rafael.pocketPromptPath)
        assertTrue(rafael.supportsZeroShotClone)

        for (id in listOf("pocket:estelle", "pocket:giovanni", "pocket:lola", "pocket:juergen")) {
            val preset = com.example.engine.OfflineNeuralVoiceCatalog.findVoice(id)
            assertTrue("Missing preset $id", preset != null && preset.isPocketBacked)
        }

        for (lang in listOf("pt-BR", "pt-PT", "en-US", "es-ES", "fr-FR", "de-DE", "it-IT")) {
            assertTrue("Expected Pocket support for $lang", com.example.engine.OfflineNeuralVoiceCatalog.isPocketLanguageSupported(lang))
        }
        assertFalse(com.example.engine.OfflineNeuralVoiceCatalog.isPocketLanguageSupported("ja-JP"))
        assertFalse(com.example.engine.OfflineNeuralVoiceCatalog.isPocketLanguageSupported("zh-CN"))

        assertEquals(
            "__pocket_lang_pt__",
            com.example.engine.OfflineNeuralVoiceCatalog.pocketLangModelId("pt-BR")
        )
        assertEquals("Português", com.example.engine.OfflineNeuralVoiceCatalog.pocketLangLabelPt("pt-BR"))
        assertTrue(
            com.example.engine.OfflineNeuralVoiceCatalog.pocketLangDownloadMb("fr") >
                com.example.engine.OfflineNeuralVoiceCatalog.pocketLangDownloadMb("pt")
        )
    }

    @Test
    fun ttsVoiceQualityAndExpressiveness_exposeExpectedTuningValuesAndDefaults() {
        val prefs = ReaderPreferences()
        assertEquals(com.example.data.local.TtsVoiceQuality.BALANCED, prefs.ttsVoiceQuality)
        assertEquals(com.example.data.local.TtsExpressiveness.DEFAULT, prefs.ttsExpressiveness)
        assertEquals(160, prefs.ttsSentencePauseMs)
        assertTrue(prefs.ttsPreloadChapters)

        val qualities = com.example.data.local.TtsVoiceQuality.entries
        assertEquals(3, qualities.size)
        assertTrue(qualities[0].pocketSteps < qualities[1].pocketSteps)
        assertTrue(qualities[1].pocketSteps < qualities[2].pocketSteps)

        val expressiveness = com.example.data.local.TtsExpressiveness.entries
        assertEquals(4, expressiveness.size)
        assertTrue(expressiveness.first().piperNoiseScale < expressiveness.last().piperNoiseScale)
    }

    @Test
    fun voiceCloningAnalyzer_resamplesLinearSincAndRemovesDcBias() {
        val sr = 24_000
        val n = sr / 2
        val raw = FloatArray(n) { i ->
            (0.4 * kotlin.math.sin(2.0 * Math.PI * 190.0 * i / sr)).toFloat()
        }

        val linear48k = com.example.engine.VoiceCloningAnalyzer.resampleLinearMono(raw, 24_000, 48_000)
        val sinc48k = com.example.engine.VoiceCloningAnalyzer.resampleSincMono(raw, 24_000, 48_000)
        assertEquals(n * 2, linear48k.size)
        assertEquals(n * 2, sinc48k.size)
        assertTrue(linear48k.all { it.isFinite() && it in -1.0f..1.0f })
        assertTrue(sinc48k.all { it.isFinite() && it in -1.0f..1.0f })

        val biased = FloatArray(n) { i -> (raw[i] * 0.5f + 0.35f).coerceIn(-0.99f, 0.99f) }
        val cleaned = com.example.engine.VoiceCloningAnalyzer.applyDeHarshAndDcRemoval(biased, gentleDeHarsh = true)
        assertEquals(biased.size, cleaned.size)
        val tailMean = cleaned.drop(n / 4).average()
        assertTrue("DC bias should be removed near zero, got $tailMean", kotlin.math.abs(tailMean) < 0.04)
        assertTrue(cleaned.any { kotlin.math.abs(it) > 0.1f })

        // Non-finite samples must never poison sinc resampling or the DC-blocker IIR state.
        val corrupted = raw.copyOf()
        corrupted[10] = Float.NaN
        corrupted[25] = Float.POSITIVE_INFINITY
        corrupted[40] = Float.NEGATIVE_INFINITY
        val sincClean = com.example.engine.VoiceCloningAnalyzer.resampleSincMono(corrupted, 24_000, 48_000)
        assertTrue(sincClean.all { it.isFinite() })
        val dcClean = com.example.engine.VoiceCloningAnalyzer.applyDeHarshAndDcRemoval(corrupted, gentleDeHarsh = false)
        assertTrue(dcClean.all { it.isFinite() })

        // limitPeakOnly preserves quiet dynamics without pumping noise, and clamps loud peaks.
        val quiet = FloatArray(256) { i -> (0.10 * kotlin.math.sin(2.0 * Math.PI * 10.0 * i / 256.0)).toFloat() }
        val quietOut = com.example.engine.VoiceCloningAnalyzer.limitPeakOnly(quiet)
        val quietMax = quietOut.maxOf { kotlin.math.abs(it) }
        assertTrue("Quiet sine should not be boosted ($quietMax)", quietMax <= 0.105f)

        val loud = floatArrayOf(0f, 1.5f, -1.2f, 0.75f)
        val loudOut = com.example.engine.VoiceCloningAnalyzer.limitPeakOnly(loud, ceiling = 0.94f)
        val loudMax = loudOut.maxOf { kotlin.math.abs(it) }
        assertTrue("Loud peak should be capped at <= 0.94 ($loudMax)", loudMax in 0.93f..0.941f)
    }

    @Test
    fun offlineNeuralTtsEngine_validatesKokoroBaseUnwrapsNestedDirAndBuildsSafeParadeeParams() {
        val tempRoot = kotlin.io.path.createTempDirectory("kokoro_test_").toFile()
        try {
            val nested = java.io.File(tempRoot, "kokoro-int8-multi-lang-v1_0").apply { mkdirs() }
            java.io.File(nested, "model.int8.onnx").writeBytes(ByteArray(12))
            java.io.File(nested, "voices.bin").writeBytes(ByteArray(16))
            java.io.File(nested, "tokens.txt").writeText("0 <pad>\n" + "a ".repeat(60))
            val nestedEspeak = java.io.File(nested, "espeak-ng-data").apply { mkdirs() }
            listOf("phontab", "phonindex", "phondata", "intonations").forEach { name ->
                java.io.File(nestedEspeak, name).writeBytes(byteArrayOf(1, 2, 3))
            }
            java.io.File(nestedEspeak, "lang").mkdirs()

            com.example.engine.OfflineNeuralTtsEngine.unwrapNestedModelRootIfNeeded(
                tempRoot,
                listOf("model.int8.onnx", "model.onnx", "voices.bin")
            )
            assertTrue(java.io.File(tempRoot, "model.int8.onnx").exists())
            assertTrue(java.io.File(tempRoot, "espeak-ng-data/phondata").exists())
            assertTrue(com.example.engine.OfflineNeuralTtsEngine.hasCompleteEspeakData(java.io.File(tempRoot, "espeak-ng-data")))

            // Small placeholder files fail strict Kokoro base check
            assertFalse(com.example.engine.OfflineNeuralTtsEngine.isValidKokoroBaseDirectory(tempRoot))

            // Populate legacy INT8 minimum valid sizes via RandomAccessFile for fast test
            java.io.RandomAccessFile(java.io.File(tempRoot, "model.int8.onnx"), "rw").use { it.setLength(55_000_000L) }
            java.io.RandomAccessFile(java.io.File(tempRoot, "voices.bin"), "rw").use { it.setLength(53L * 510L * 256L * 4L) }
            assertTrue(com.example.engine.OfflineNeuralTtsEngine.isValidKokoroBaseDirectory(tempRoot))
            assertFalse(com.example.engine.OfflineNeuralTtsEngine.hasKokoroFp32Model(tempRoot))
            assertTrue(com.example.engine.OfflineNeuralTtsEngine.isKokoroLegacyInt8Directory(tempRoot))
            assertEquals("model.int8.onnx", com.example.engine.OfflineNeuralTtsEngine.selectKokoroModelFile(tempRoot)?.name)

            // Truncated FP32 file (< 180 MB) must not override valid INT8 fallback
            java.io.RandomAccessFile(java.io.File(tempRoot, "model.onnx"), "rw").use { it.setLength(100_000_000L) }
            assertFalse(com.example.engine.OfflineNeuralTtsEngine.hasKokoroFp32Model(tempRoot))
            assertEquals("model.int8.onnx", com.example.engine.OfflineNeuralTtsEngine.selectKokoroModelFile(tempRoot)?.name)

            // Full FP32 model.onnx takes priority over legacy model.int8.onnx
            java.io.RandomAccessFile(java.io.File(tempRoot, "model.onnx"), "rw").use { it.setLength(200_000_000L) }
            assertTrue(com.example.engine.OfflineNeuralTtsEngine.hasKokoroFp32Model(tempRoot))
            assertFalse(com.example.engine.OfflineNeuralTtsEngine.isKokoroLegacyInt8Directory(tempRoot))
            assertEquals("model.onnx", com.example.engine.OfflineNeuralTtsEngine.selectKokoroModelFile(tempRoot)?.name)

            // Truncated voices.bin (off by 4 bytes) fails validation
            java.io.RandomAccessFile(java.io.File(tempRoot, "voices.bin"), "rw").use { it.setLength(53L * 510L * 256L * 4L - 4L) }
            assertFalse(com.example.engine.OfflineNeuralTtsEngine.isValidKokoroBaseDirectory(tempRoot))

            // Missing core eSpeak file fails validation even with correct model/voices sizes
            java.io.RandomAccessFile(java.io.File(tempRoot, "voices.bin"), "rw").use { it.setLength(53L * 510L * 256L * 4L) }
            java.io.File(tempRoot, "espeak-ng-data/phondata").delete()
            assertFalse(com.example.engine.OfflineNeuralTtsEngine.isValidKokoroBaseDirectory(tempRoot))
        } finally {
            tempRoot.deleteRecursively()
        }

        assertEquals("kokoro:pt-br", com.example.engine.OfflineNeuralTtsEngine.buildKokoroCacheKey("pt-br"))
        assertEquals("kokoro:en-us", com.example.engine.OfflineNeuralTtsEngine.buildKokoroCacheKey("EN-US"))

        // Kokoro and Paradee must use completely distinct synthesis lock keys
        val kokoroDoraLock = com.example.engine.OfflineNeuralTtsEngine.resolveSynthesisLockKey("kokoro:pf_dora")
        val paradeeDoraLock = com.example.engine.OfflineNeuralTtsEngine.resolveSynthesisLockKey("paradee:pf_dora")
        val paradeeAlexLock = com.example.engine.OfflineNeuralTtsEngine.resolveSynthesisLockKey("paradee:pm_alex")
        val paradeeHeartLock = com.example.engine.OfflineNeuralTtsEngine.resolveSynthesisLockKey("paradee:af_heart")
        val paradeeEmAlexLock = com.example.engine.OfflineNeuralTtsEngine.resolveSynthesisLockKey("paradee:em_alex")
        assertEquals(4, setOf(kokoroDoraLock, paradeeDoraLock, paradeeAlexLock, paradeeHeartLock).size)
        assertEquals(paradeeDoraLock, com.example.engine.OfflineNeuralTtsEngine.resolveSynthesisLockKey("kokoro_paradee:pf_dora"))
        assertEquals(paradeeHeartLock, paradeeEmAlexLock)

        val origRate = com.example.engine.OfflineNeuralTtsEngine.computeKokoroOriginalRate(
            speechRate = 1.0f,
            expressiveness = com.example.data.local.TtsExpressiveness.DEFAULT
        )
        assertEquals(1.0f, origRate, 0.001f)

        for (q in com.example.data.local.TtsVoiceQuality.entries) {
            val maxOrig = com.example.engine.OfflineNeuralTtsEngine.resolveKokoroClauseMaxChars(q)
            assertTrue("Expected Kokoro clause max in 220..300, got $maxOrig", maxOrig in 220..300)
        }

        assertEquals("", com.example.engine.OfflineNeuralTtsEngine.sanitizeKokoroClauseText("... — --- \u200B !!"))
        assertEquals(
            "Olá, leitor!",
            com.example.engine.OfflineNeuralTtsEngine.sanitizeKokoroClauseText("  Olá,\u200B\u0007 leitor! ")
        )
    }

    @Test
    fun paradeeVoicePack_parsesConfigTokenizesAndValidatesModelDir() {
        val json = """
            {
              "sample_rate": 24000,
              "voices": ["af_heart", "bf_isabella", "am_puck", "em_alex"],
              "vocab": {"a": 1, "b": 2, "I": 3, "ɡ": 4, " ": 5}
            }
        """.trimIndent()
        val cfg = com.example.engine.paradee.ParadeeVoicePack.parseConfigJson(json)
        assertEquals(24_000, cfg.sampleRate)
        assertEquals(4, cfg.voices.size)
        assertEquals(1L, cfg.vocab["a"])
        assertEquals(0, com.example.engine.paradee.ParadeeVoicePack.resolveVoiceIndex(cfg, "af_heart", 3))
        assertEquals(3, com.example.engine.paradee.ParadeeVoicePack.resolveVoiceIndex(cfg, "EM_ALEX", 0))
        assertEquals(2, com.example.engine.paradee.ParadeeVoicePack.resolveVoiceIndex(cfg, "unknown", 2))

        // [0] + ids + [0] with NO extra END_TOKEN (10)
        val tokens = com.example.engine.paradee.ParadeeVoicePack.buildTokens("ab I", cfg.vocab)
        assertTrue(tokens.contentEquals(longArrayOf(0L, 1L, 2L, 5L, 3L, 0L)))

        // Truncated to 510 phoneme tokens + 2 padding zeros = 512 max
        val longTokens = com.example.engine.paradee.ParadeeVoicePack.buildTokens("a".repeat(600), cfg.vocab)
        assertEquals(512, longTokens.size)
        assertEquals(0L, longTokens.first())
        assertEquals(0L, longTokens.last())

        assertEquals("I ɡ", com.example.engine.paradee.ParadeeVoicePack.espeakToParadeeIpa("a^ɪ g", "en-US"))
        assertTrue(com.example.engine.paradee.ParadeeVoicePack.espeakToParadeeIpa("vˈoʊ", "pt-BR").contains("oʊ"))
        assertEquals("O", com.example.engine.paradee.ParadeeVoicePack.espeakToParadeeIpa("oʊ", "en-US"))

        val clauses = com.example.engine.paradee.ParadeeVoicePack.prepareClauses(
            normalizedText = "Olá mundo. Tudo bem!",
            vocab = cfg.vocab,
            streaming = true,
            phonemize = { "ab I" },
            fallback = { "ab" }
        )
        assertEquals(2, clauses.size)
        assertEquals(0..9, clauses[0].textRange)
        assertEquals(11..19, clauses[1].textRange)

        val tempDir = kotlin.io.path.createTempDirectory("paradee_test_").toFile()
        try {
            assertFalse(com.example.engine.paradee.ParadeeTtsEngine.isValidModelInDir(tempDir, "paradee_dora_int8.onnx"))
            java.io.File(tempDir, "config.json").writeText(json + " ".repeat(120))
            java.io.RandomAccessFile(java.io.File(tempDir, "paradee_dora_int8.onnx"), "rw").use { it.setLength(1_000_000L) }
            assertFalse(com.example.engine.paradee.ParadeeTtsEngine.isValidModelInDir(tempDir, "paradee_dora_int8.onnx"))
            java.io.RandomAccessFile(java.io.File(tempDir, "paradee_dora_int8.onnx"), "rw").use { it.setLength(2_500_000L) }
            assertTrue(com.example.engine.paradee.ParadeeTtsEngine.isValidModelInDir(tempDir, "paradee_dora_int8.onnx"))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun phononImportHelper_classifiesFilesAndComputesLfsOid() {
        val helper = com.example.engine.phonon.PhononModelImportHelper
        assertEquals("model.q8.gguf", helper.normalizeFileName("model.q8 (1).gguf"))
        assertEquals("config.json", helper.normalizeFileName("Config (2).JSON"))

        assertEquals(
            com.example.engine.phonon.PhononPickedFileKind.WEIGHTS_Q8,
            helper.classifyPickedFile("model.q8 (1).gguf", 74_553_568L)
        )
        assertEquals(
            com.example.engine.phonon.PhononPickedFileKind.WEIGHTS_Q4_UNSUPPORTED,
            helper.classifyPickedFile("model.q4k.gguf", 60_397_792L)
        )
        assertEquals(
            com.example.engine.phonon.PhononPickedFileKind.WEIGHTS_SAFETENSORS,
            helper.classifyPickedFile("model.safetensors", 121_713_400L)
        )
        assertEquals(
            com.example.engine.phonon.PhononPickedFileKind.CONFIG,
            helper.classifyPickedFile("config_e312ab69.json", 4_674L)
        )
        assertEquals(
            com.example.engine.phonon.PhononPickedFileKind.TOKENIZER,
            helper.classifyPickedFile("tokenizer_a5e8c606.json", 277_749L)
        )
        assertEquals(
            com.example.engine.phonon.PhononPickedFileKind.IGNORED_METADATA,
            helper.classifyPickedFile("tokenizer.5.0.0_76dfb165.json", 296_928L)
        )
        assertEquals(
            com.example.engine.phonon.PhononPickedFileKind.IGNORED_METADATA,
            helper.classifyPickedFile("tokenizer_config_17d12cf8.json", 575L)
        )
        assertEquals(
            com.example.engine.phonon.PhononPickedFileKind.IGNORED_METADATA,
            helper.classifyPickedFile("generation_config_ffb086e8.json", 220L)
        )
        assertEquals(
            com.example.engine.phonon.PhononPickedFileKind.IGNORED_METADATA,
            helper.classifyPickedFile("processor_config_1ba08d75.json", 747L)
        )
        assertEquals(
            com.example.engine.phonon.PhononPickedFileKind.DEFAULT_VOICE,
            helper.classifyPickedFile("default-voice.safetensors", 256_136L)
        )
        assertEquals(
            com.example.engine.phonon.PhononPickedFileKind.VOICE_FILE,
            helper.classifyPickedFile("KgC2Nqnjj48NUiyV.safetensors", 256_136L)
        )

        // Verified against official gradium/phonon-31m-en model.q8.gguf & default-voice.safetensors
        assertEquals(
            "51b338f2e40bfa4cc491daca6d26a47128fca919",
            helper.computeGitLfsPointerOid(
                "a7d9aad2cd6dc66473f24a08bc6d2939030ef4d751ef82349361fbef3272dbae",
                64_512_352L
            )
        )
        assertEquals(
            "18530f8b2ed9b5252490ba0df8ee67304af86718",
            helper.computeGitLfsPointerOid(
                "dc537478eaadc1a5257fcda2e3501ab81e14c111a5d95a5838f350db2afd0f1a",
                256_136L
            )
        )

        val manuela = com.example.engine.OfflineNeuralVoiceCatalog.findPhononVoiceByFileName("KgC2Nqnjj48NUiyV.safetensors")
        assertEquals("Manuela-Lu", manuela?.phononVoiceName)
        assertEquals(
            "gradium/phonon-40m-multilingual",
            com.example.engine.OfflineNeuralVoiceCatalog.phononModelRepo("multilingual")
        )
    }

    @Test
    fun phononImportHelper_resolvesImportPlansAndRejectsMismatches() {
        val helper = com.example.engine.phonon.PhononModelImportHelper
        val multiQ8Oid = "a1ba95bd7fac66d3b22b3320e9a618669ae35c3a"
        val ptQ8Oid = "b0098ec184f0b79d4046ea894c581f029d79f892"
        val unknownOid = "0000000000000000000000000000000000000000"

        // Multilingual weights alone -> pairs with bundled metadata
        val multiPlan = helper.resolveImportPlan(multiQ8Oid, null, false, "multilingual").getOrThrow()
        assertEquals("multilingual", multiPlan.targetKey)
        assertTrue(multiPlan.useBundledMultilingualMetadata)
        assertTrue("pt" in multiPlan.languages && "en" in multiPlan.languages)

        // Monolingual PT weights alone -> rejected (must not pair with multilingual tokenizer)
        val ptAlone = helper.resolveImportPlan(ptQ8Oid, null, false, "multilingual")
        assertTrue(ptAlone.isFailure)
        assertTrue(ptAlone.exceptionOrNull()?.message.orEmpty().contains("phonon-40m-pt"))

        // Monolingual PT weights + matching PT config/tokenizer -> accepted as "pt"
        val ptPaired = helper.resolveImportPlan(ptQ8Oid, setOf("pt"), true, "multilingual").getOrThrow()
        assertEquals("pt", ptPaired.targetKey)
        assertFalse(ptPaired.useBundledMultilingualMetadata)

        // Cross-mismatched config -> rejected
        assertTrue(helper.resolveImportPlan(ptQ8Oid, setOf("en", "fr", "de", "pt", "es"), true, "multilingual").isFailure)
        assertTrue(helper.resolveImportPlan(multiQ8Oid, setOf("pt"), true, "multilingual").isFailure)

        // Only config without tokenizer -> rejected
        assertTrue(helper.resolveImportPlan(multiQ8Oid, setOf("en", "fr", "de", "pt", "es"), false, "multilingual").isFailure)

        // Unknown weights alone -> rejected; with explicit config+tokenizer -> accepted
        assertTrue(helper.resolveImportPlan(unknownOid, null, false, "multilingual").isFailure)
        val custom = helper.resolveImportPlan(unknownOid, setOf("it"), true, "multilingual").getOrThrow()
        assertEquals("it", custom.targetKey)
        assertFalse(custom.useBundledMultilingualMetadata)
    }

    @Test
    fun phononImportHelper_validatesBundledAssetsAndBinaryHeaders() {
        val helper = com.example.engine.phonon.PhononModelImportHelper
        val assetsDir = listOf(
            java.io.File("src/main/assets/phonon/multilingual"),
            java.io.File("app/src/main/assets/phonon/multilingual")
        ).firstOrNull { it.isDirectory }
        assertTrue("Bundled phonon/multilingual asset dir must exist", assetsDir != null)
        val configFile = java.io.File(assetsDir!!, "config.json")
        val tokenizerFile = java.io.File(assetsDir, "tokenizer.json")
        assertTrue(configFile.isFile)
        assertTrue(tokenizerFile.isFile)
        assertTrue(helper.isValidTokenizerJson(tokenizerFile))
        assertEquals(4674L, configFile.length())
        assertEquals(277749L, tokenizerFile.length())

        val tmp = java.nio.file.Files.createTempDirectory("phonon_hdr_test").toFile()
        try {
            val gguf = java.io.File(tmp, "model.q8.gguf").apply { writeBytes("GGUF\u0003\u0000\u0000\u0000".toByteArray()) }
            val badGguf = java.io.File(tmp, "bad.gguf").apply { writeBytes("<html>401</html>".toByteArray()) }
            assertTrue(helper.hasValidGgufHeader(gguf))
            assertFalse(helper.hasValidGgufHeader(badGguf))

            val configText = configFile.readText()
            assertTrue("\"flow_lm\"" in configText && "\"mimi\"" in configText && "\"languages\"" in configText)
            assertTrue("\"pt\"" in configText && "\"en\"" in configText && "\"es\"" in configText)

            val headerJson = """{"speaker_wavs":{"dtype":"F32","shape":[1],"data_offsets":[0,4]}}""".toByteArray()
            val stBytes = java.nio.ByteBuffer.allocate(8 + headerJson.size + 4)
                .order(java.nio.ByteOrder.LITTLE_ENDIAN)
                .putLong(headerJson.size.toLong())
                .put(headerJson)
                .putInt(0)
                .array()
            val st = java.io.File(tmp, "voice.safetensors").apply { writeBytes(stBytes) }
            val badSt = java.io.File(tmp, "bad.safetensors").apply { writeBytes("not a safetensors file".toByteArray()) }
            assertTrue(helper.hasValidSafetensorsHeader(st))
            assertFalse(helper.hasValidSafetensorsHeader(badSt))
        } finally {
            tmp.deleteRecursively()
        }
    }

    @Test
    fun chapterPrefetch_engineProfilesHaveExpectedConcurrencyAndBudgets() {
        val ms = PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ONLINE_MICROSOFT)
        assertEquals(4, ms.workerConcurrency)
        assertEquals(12, ms.idlePreloadSegments)
        assertTrue(ms.maxAheadSegments >= 48)
        assertTrue(ms.maxRamBytes > 0L && ms.maxDiskBytes > ms.maxRamBytes)

        val rust = PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ONLINE_RUST)
        assertEquals(1, rust.workerConcurrency)

        val neuralSingle = PrefetchEngineProfiles.forEngine(PrefetchEngineKind.NEURAL_OFFLINE, hasDistinctDialogueModel = false)
        val neuralDual = PrefetchEngineProfiles.forEngine(PrefetchEngineKind.NEURAL_OFFLINE, hasDistinctDialogueModel = true)
        assertEquals(1, neuralSingle.workerConcurrency)
        assertEquals(2, neuralDual.workerConcurrency)
        assertTrue(neuralSingle.idlePreloadSegments >= 3)

        val androidFile = PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ANDROID_EXTERNAL_FILE)
        assertEquals(2, androidFile.workerConcurrency)
        assertTrue(androidFile.maxAheadSegments >= 48)

        val androidLive = PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ANDROID_EXTERNAL_LIVE_FALLBACK)
        assertEquals(5, androidLive.maxAheadSegments)
        assertEquals(0L, androidLive.maxTotalBytes)
    }

    @Test
    fun chapterPrefetch_spillableCacheSpillsFarthestAndCleansOnPruneAndClear() {
        val dir = java.nio.file.Files.createTempDirectory("prefetch_spill_test").toFile()
        try {
            val cache = SpillableSegmentCache<Int>(dir, initialMaxRamBytes = 1000L, initialMaxDiskBytes = 4000L)
            val b0 = ByteArray(600) { 10 }
            val b1 = ByteArray(600) { 20 }
            val b2 = ByteArray(600) { 30 }

            cache.put("k0", "ch1", 0, b0, 0)
            cache.put("k1", "ch1", 1, b1, 1)
            cache.put("k2", "ch1", 2, b2, 2)

            assertEquals(3, cache.size())
            assertEquals(1800L, cache.totalBytes())
            assertEquals(600L, cache.ramBytes())
            assertEquals(1200L, cache.diskBytes())
            assertEquals(2, dir.listFiles()?.size ?: 0)

            val taken2 = cache.take("k2")
            assertEquals(2, taken2?.metadata)
            assertEquals(600, taken2?.pcmBytes?.size)
            assertEquals(30.toByte(), taken2?.pcmBytes?.first())
            assertEquals(600L, cache.diskBytes())
            assertEquals(1, dir.listFiles()?.size ?: 0)

            cache.pruneBehind("ch1", minKeepIndex = 1)
            assertFalse(cache.contains("k0"))
            assertTrue(cache.contains("k1"))
            assertEquals(0L, cache.ramBytes())
            assertEquals(600L, cache.diskBytes())

            cache.clearAll()
            assertEquals(0, cache.size())
            assertEquals(0L, cache.totalBytes())
            assertTrue(dir.listFiles().isNullOrEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun chapterPrefetch_coordinatorOrdersByIndexRespectsConcurrencyAndPreservesOnPause() {
        val dir = java.nio.file.Files.createTempDirectory("prefetch_coord_test").toFile()
        kotlinx.coroutines.runBlocking {
            val workerScope = kotlinx.coroutines.CoroutineScope(
                kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default
            )
            try {
                val coord = OrderedChapterPrefetchCoordinator<Int>(workerScope, dir, kotlinx.coroutines.Dispatchers.Default)
                val order = java.util.Collections.synchronizedList(mutableListOf<Int>())
                val doneAll = kotlinx.coroutines.CompletableDeferred<Unit>()
                val singleProfile = PrefetchEngineProfile(1, 10, 1024L * 1024L, 1024L * 1024L, 2)

                coord.startOrAdvance(
                    chapterId = "ch1",
                    nextIndex = 1,
                    totalSegments = 5,
                    profile = singleProfile,
                    sessionTag = "t1",
                    stopAtHorizon = true,
                    keyForIndex = { "t1_ch1_$it" },
                    shouldContinue = { true },
                    synthesize = { idx ->
                        order.add(idx)
                        kotlinx.coroutines.delay(15L)
                        if (order.size == 4) doneAll.complete(Unit)
                        SynthesizedSegment(ByteArray(128) { idx.toByte() }, idx)
                    }
                )
                kotlinx.coroutines.withTimeout(3000L) { doneAll.await() }
                kotlinx.coroutines.delay(40L)
                assertEquals(listOf(1, 2, 3, 4), order.toList())

                // Pause keeps already-completed segments available for instant resume.
                coord.pause()
                assertTrue(coord.hasBuffered("t1_ch1_1"))
                assertTrue(coord.hasBuffered("t1_ch1_2"))
                assertEquals(1, coord.takeOrAwait("t1_ch1_1")?.metadata)

                // Switching to a 4-worker online-style session clears the old tag and runs up to 4 concurrently.
                val active = java.util.concurrent.atomic.AtomicInteger(0)
                val peak = java.util.concurrent.atomic.AtomicInteger(0)
                val completed = java.util.concurrent.atomic.AtomicInteger(0)
                val doneParallel = kotlinx.coroutines.CompletableDeferred<Unit>()
                val quadProfile = PrefetchEngineProfile(4, 12, 1024L * 1024L, 1024L * 1024L, 4)
                coord.startOrAdvance(
                    chapterId = "ch1",
                    nextIndex = 0,
                    totalSegments = 8,
                    profile = quadProfile,
                    sessionTag = "t2",
                    stopAtHorizon = true,
                    keyForIndex = { "t2_ch1_$it" },
                    shouldContinue = { true },
                    synthesize = { idx ->
                        val now = active.incrementAndGet()
                        peak.accumulateAndGet(now, ::maxOf)
                        kotlinx.coroutines.delay(40L)
                        active.decrementAndGet()
                        if (completed.incrementAndGet() == 8) doneParallel.complete(Unit)
                        SynthesizedSegment(ByteArray(128) { idx.toByte() }, idx)
                    }
                )
                kotlinx.coroutines.withTimeout(3000L) { doneParallel.await() }
                assertFalse(coord.hasBuffered("t1_ch1_2"))
                assertTrue("Expected concurrent workers (>1), was ${peak.get()}", peak.get() in 2..4)

                coord.clearAll()
                assertEquals(0, coord.bufferedCount())
            } finally {
                workerScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
                dir.deleteRecursively()
            }
        }
    }

    @Test
    fun chapterPrefetch_coordinatorCancelIfInFlightAndAdvancePrunesBehind() {
        val dir = java.nio.file.Files.createTempDirectory("prefetch_cancel_test").toFile()
        kotlinx.coroutines.runBlocking {
            val workerScope = kotlinx.coroutines.CoroutineScope(
                kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default
            )
            try {
                val coord = OrderedChapterPrefetchCoordinator<Int>(workerScope, dir, kotlinx.coroutines.Dispatchers.Default)
                val started1 = kotlinx.coroutines.CompletableDeferred<Unit>()
                val cancelled1 = kotlinx.coroutines.CompletableDeferred<Unit>()
                val gate1 = kotlinx.coroutines.CompletableDeferred<Unit>()
                val done4 = kotlinx.coroutines.CompletableDeferred<Unit>()
                val profile = PrefetchEngineProfile(1, 2, 1024L * 1024L, 1024L * 1024L, 2)

                coord.startOrAdvance(
                    chapterId = "ch1",
                    nextIndex = 0,
                    totalSegments = 5,
                    profile = profile,
                    sessionTag = "tk",
                    stopAtHorizon = false,
                    keyForIndex = { "tk_ch1_$it" },
                    shouldContinue = { true },
                    synthesize = { idx ->
                        if (idx == 1) {
                            started1.complete(Unit)
                            try {
                                gate1.await()
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                cancelled1.complete(Unit)
                                throw ce
                            }
                        }
                        if (idx == 4) done4.complete(Unit)
                        SynthesizedSegment(ByteArray(128) { idx.toByte() }, idx)
                    }
                )
                kotlinx.coroutines.withTimeout(3000L) { started1.await() }
                assertTrue(coord.hasBuffered("tk_ch1_0"))

                // Cancel in-flight segment 1 without blocking (used by Kokoro live streaming).
                assertNull(coord.takeOrAwait("tk_ch1_1", cancelIfInFlight = true))
                kotlinx.coroutines.withTimeout(3000L) { cancelled1.await() }

                // Advance cursor past 0..2: should prune 0 and generate 3 and 4.
                coord.startOrAdvance(
                    chapterId = "ch1",
                    nextIndex = 3,
                    totalSegments = 5,
                    profile = profile,
                    sessionTag = "tk",
                    stopAtHorizon = false,
                    keyForIndex = { "tk_ch1_$it" },
                    shouldContinue = { true },
                    synthesize = { idx ->
                        if (idx == 4) done4.complete(Unit)
                        SynthesizedSegment(ByteArray(128) { idx.toByte() }, idx)
                    }
                )
                kotlinx.coroutines.withTimeout(3000L) { done4.await() }
                kotlinx.coroutines.delay(40L)
                assertFalse(coord.hasBuffered("tk_ch1_0"))
                assertEquals(3, coord.takeOrAwait("tk_ch1_3")?.metadata)
                assertEquals(4, coord.takeOrAwait("tk_ch1_4")?.metadata)
                coord.clearAll()
            } finally {
                workerScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
                dir.deleteRecursively()
            }
        }
    }

    @Test
    fun recentAudioCache_putGetAndLruEvictionAndCorruptHandling() {
        val dir = java.nio.file.Files.createTempDirectory("recent_audio_cache_test").toFile()
        try {
            // Each 500-byte PCM entry uses 12 header + 500 payload = 512 bytes.
            val cache = com.example.engine.RecentAudioSegmentCache(dir, maxBytes = 1100L)
            val pcmA = ByteArray(500) { 1 }
            val pcmB = ByteArray(500) { 2 }
            val pcmC = ByteArray(500) { 3 }

            assertTrue(cache.put("kA", pcmA, 42L))
            assertTrue(cache.put("kB", pcmB, 84L))
            assertEquals(2, cache.entryCount())
            assertEquals(1024L, cache.totalBytes())

            // Touch kA so kB becomes least-recently used.
            val hitA = cache.get("kA")
            assertTrue(hitA != null)
            assertEquals(42L, hitA!!.leadingTrimmedMs)
            assertEquals(500, hitA.pcmBytes.size)
            assertEquals(1.toByte(), hitA.pcmBytes.first())

            // Inserting kC should evict kB and keep kA + kC.
            assertTrue(cache.put("kC", pcmC, 126L))
            assertTrue(cache.contains("kA"))
            assertFalse(cache.contains("kB"))
            assertTrue(cache.contains("kC"))
            assertEquals(2, cache.entryCount())
            assertEquals(1024L, cache.totalBytes())

            // Corrupt the file backing kC and confirm get returns null and deletes it.
            val files = dir.listFiles()?.filter { it.name.endsWith(".rpcm") }.orEmpty()
            assertEquals(2, files.size)
            val kAFile = files.first { it.readBytes().last() == 1.toByte() }
            val kCFile = files.first { it != kAFile }
            kCFile.writeBytes(byteArrayOf(0, 1, 2, 3, 4, 5))
            assertNull(cache.get("kC"))
            assertFalse(kCFile.exists())
            assertEquals(1, cache.entryCount())
            assertTrue(cache.contains("kA"))

            cache.clear()
            assertEquals(0, cache.entryCount())
            assertEquals(0L, cache.totalBytes())
            assertTrue(dir.listFiles().isNullOrEmpty())
        } finally {
            dir.deleteRecursively()
        }
    }

    @Test
    fun chapterPrefetch_userThreadOverrideRespectsEngineLimits() {
        assertEquals(4, PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ONLINE_MICROSOFT, userThreadOverride = 0).workerConcurrency)
        assertEquals(1, PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ONLINE_MICROSOFT, userThreadOverride = 1).workerConcurrency)
        assertEquals(2, PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ONLINE_MICROSOFT, userThreadOverride = 2).workerConcurrency)
        assertEquals(4, PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ONLINE_MICROSOFT, userThreadOverride = 4).workerConcurrency)
        assertEquals(4, PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ONLINE_MICROSOFT, userThreadOverride = 8).workerConcurrency)

        assertEquals(1, PrefetchEngineProfiles.forEngine(PrefetchEngineKind.NEURAL_OFFLINE, hasDistinctDialogueModel = false, userThreadOverride = 4).workerConcurrency)
        assertEquals(1, PrefetchEngineProfiles.forEngine(PrefetchEngineKind.NEURAL_OFFLINE, hasDistinctDialogueModel = true, userThreadOverride = 1).workerConcurrency)
        assertEquals(2, PrefetchEngineProfiles.forEngine(PrefetchEngineKind.NEURAL_OFFLINE, hasDistinctDialogueModel = true, userThreadOverride = 4).workerConcurrency)

        assertEquals(1, PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ONLINE_RUST, userThreadOverride = 4).workerConcurrency)
        assertEquals(2, PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ANDROID_EXTERNAL_FILE, userThreadOverride = 4).workerConcurrency)
        assertEquals(1, PrefetchEngineProfiles.forEngine(PrefetchEngineKind.ANDROID_EXTERNAL_LIVE_FALLBACK, userThreadOverride = 4).workerConcurrency)
    }

    @Test
    fun chapterPrefetch_onChapterBufferedAndPruneExceptChapters() {
        val dir = java.nio.file.Files.createTempDirectory("prefetch_buffered_test").toFile()
        kotlinx.coroutines.runBlocking {
            val workerScope = kotlinx.coroutines.CoroutineScope(
                kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default
            )
            try {
                val coord = OrderedChapterPrefetchCoordinator<Int>(workerScope, dir, kotlinx.coroutines.Dispatchers.Default)
                val profile = PrefetchEngineProfile(1, 10, 1024L * 1024L, 1024L * 1024L, 2)
                val bufferedCount = java.util.concurrent.atomic.AtomicInteger(0)
                val bufferedDeferred = kotlinx.coroutines.CompletableDeferred<Unit>()

                coord.startOrAdvance(
                    chapterId = "ch1",
                    nextIndex = 0,
                    totalSegments = 2,
                    profile = profile,
                    sessionTag = "tb",
                    stopAtHorizon = false,
                    onChapterBuffered = {
                        bufferedCount.incrementAndGet()
                        bufferedDeferred.complete(Unit)
                    },
                    keyForIndex = { "tb_ch1_$it" },
                    shouldContinue = { true },
                    synthesize = { idx -> SynthesizedSegment(ByteArray(128) { idx.toByte() }, idx) }
                )
                kotlinx.coroutines.withTimeout(3000L) { bufferedDeferred.await() }
                kotlinx.coroutines.delay(40L)
                assertEquals(1, bufferedCount.get())
                assertTrue(coord.hasBuffered("tb_ch1_0"))
                assertTrue(coord.hasBuffered("tb_ch1_1"))

                // Preload ch2 while protecting ch1 (before pruning ch1), then prune everything except ch2.
                val ch2Done = kotlinx.coroutines.CompletableDeferred<Unit>()
                coord.startOrAdvance(
                    chapterId = "ch2",
                    nextIndex = 0,
                    totalSegments = 1,
                    profile = profile,
                    sessionTag = "tb",
                    stopAtHorizon = false,
                    protectedChapterId = "ch1",
                    onChapterBuffered = { ch2Done.complete(Unit) },
                    keyForIndex = { "tb_ch2_$it" },
                    shouldContinue = { true },
                    synthesize = { idx -> SynthesizedSegment(ByteArray(128) { (idx + 10).toByte() }, idx) }
                )
                kotlinx.coroutines.withTimeout(3000L) { ch2Done.await() }
                assertTrue(coord.hasBuffered("tb_ch1_0"))
                assertTrue(coord.hasBuffered("tb_ch1_1"))
                assertTrue(coord.hasBuffered("tb_ch2_0"))

                coord.pruneExceptChapters(setOf("ch2"))
                assertFalse(coord.hasBuffered("tb_ch1_0"))
                assertFalse(coord.hasBuffered("tb_ch1_1"))
                assertTrue(coord.hasBuffered("tb_ch2_0"))

                // Calling startOrAdvance again on already-notified ch2 does not double-fire.
                val duplicateCount = java.util.concurrent.atomic.AtomicInteger(0)
                coord.startOrAdvance(
                    chapterId = "ch2",
                    nextIndex = 1,
                    totalSegments = 1,
                    profile = profile,
                    sessionTag = "tb",
                    stopAtHorizon = false,
                    onChapterBuffered = { duplicateCount.incrementAndGet() },
                    keyForIndex = { "tb_ch2_$it" },
                    shouldContinue = { true },
                    synthesize = { null }
                )
                assertEquals(0, duplicateCount.get())

                // Fresh chapter at safeNext >= safeTotal (e.g. last segment already playing) fires immediately once.
                val immediateCount = java.util.concurrent.atomic.AtomicInteger(0)
                coord.startOrAdvance(
                    chapterId = "ch3",
                    nextIndex = 1,
                    totalSegments = 1,
                    profile = profile,
                    sessionTag = "tb",
                    stopAtHorizon = false,
                    onChapterBuffered = { immediateCount.incrementAndGet() },
                    keyForIndex = { "tb_ch3_$it" },
                    shouldContinue = { true },
                    synthesize = { null }
                )
                assertEquals(1, immediateCount.get())
                coord.clearAll()
            } finally {
                workerScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
                dir.deleteRecursively()
            }
        }
    }

    @Test
    fun chapterPrefetch_progressCallbacksReportMonotonicHorizonAndFullChapterAndPause() {
        val dir = java.nio.file.Files.createTempDirectory("prefetch_progress_test").toFile()
        kotlinx.coroutines.runBlocking {
            val workerScope = kotlinx.coroutines.CoroutineScope(
                kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Default
            )
            try {
                val coord = OrderedChapterPrefetchCoordinator<Int>(workerScope, dir, kotlinx.coroutines.Dispatchers.Default)

                // A. Horizon preload (stopAtHorizon = true) completes with finished = true.
                val horizonEvents = java.util.Collections.synchronizedList(mutableListOf<Pair<Int, Int>>())
                val horizonStopped = kotlinx.coroutines.CompletableDeferred<Triple<Int, Int, Boolean>>()
                val horizonProfile = PrefetchEngineProfile(1, 3, 1024L * 1024L, 1024L * 1024L, 3)
                coord.startOrAdvance(
                    chapterId = "ch_h",
                    nextIndex = 0,
                    totalSegments = 6,
                    profile = horizonProfile,
                    sessionTag = "tp",
                    stopAtHorizon = true,
                    onProgress = { done, total, _ -> horizonEvents.add(done to total) },
                    onStopped = { done, total, finished -> horizonStopped.complete(Triple(done, total, finished)) },
                    keyForIndex = { "tp_ch_h_$it" },
                    shouldContinue = { true },
                    synthesize = { idx -> SynthesizedSegment(ByteArray(64) { idx.toByte() }, idx) }
                )
                val hStop = kotlinx.coroutines.withTimeout(3000L) { horizonStopped.await() }
                assertEquals(Triple(3, 3, true), hStop)
                assertTrue(horizonEvents.isNotEmpty())
                assertTrue(horizonEvents.all { it.second == 3 })
                for (i in 1 until horizonEvents.size) {
                    assertTrue(horizonEvents[i].first >= horizonEvents[i - 1].first)
                }

                // B. Already-buffered horizon on same chapter does not emit spurious progress.
                val replayEvents = java.util.concurrent.atomic.AtomicInteger(0)
                coord.startOrAdvance(
                    chapterId = "ch_h",
                    nextIndex = 0,
                    totalSegments = 6,
                    profile = horizonProfile,
                    sessionTag = "tp",
                    stopAtHorizon = true,
                    onProgress = { _, _, _ -> replayEvents.incrementAndGet() },
                    keyForIndex = { "tp_ch_h_$it" },
                    shouldContinue = { true },
                    synthesize = { null }
                )
                kotlinx.coroutines.delay(50L)
                assertEquals(0, replayEvents.get())

                // C. Full-chapter continuous prefetch (stopAtHorizon = false) completes monotonically.
                val fullEvents = java.util.Collections.synchronizedList(mutableListOf<Pair<Int, Int>>())
                val fullStopped = kotlinx.coroutines.CompletableDeferred<Triple<Int, Int, Boolean>>()
                val fullProfile = PrefetchEngineProfile(2, 10, 1024L * 1024L, 1024L * 1024L, 2)
                coord.startOrAdvance(
                    chapterId = "ch_full",
                    nextIndex = 0,
                    totalSegments = 4,
                    profile = fullProfile,
                    sessionTag = "tp",
                    stopAtHorizon = false,
                    onProgress = { done, total, _ -> fullEvents.add(done to total) },
                    onStopped = { done, total, finished -> fullStopped.complete(Triple(done, total, finished)) },
                    keyForIndex = { "tp_ch_full_$it" },
                    shouldContinue = { true },
                    synthesize = { idx -> SynthesizedSegment(ByteArray(64) { idx.toByte() }, idx) }
                )
                val fStop = kotlinx.coroutines.withTimeout(3000L) { fullStopped.await() }
                assertEquals(Triple(4, 4, true), fStop)
                assertTrue(fullEvents.isNotEmpty())
                for (i in 1 until fullEvents.size) {
                    assertTrue(fullEvents[i].first >= fullEvents[i - 1].first)
                }

                // D. Pausing mid-preload notifies onStopped with finished = false.
                val startedSynth = kotlinx.coroutines.CompletableDeferred<Unit>()
                val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
                val pauseProgress = java.util.Collections.synchronizedList(mutableListOf<Pair<Int, Int>>())
                val pauseStopped = kotlinx.coroutines.CompletableDeferred<Triple<Int, Int, Boolean>>()
                coord.startOrAdvance(
                    chapterId = "ch_pause",
                    nextIndex = 0,
                    totalSegments = 4,
                    profile = PrefetchEngineProfile(1, 4, 1024L * 1024L, 1024L * 1024L, 4),
                    sessionTag = "tp",
                    stopAtHorizon = true,
                    onProgress = { done, total, _ -> pauseProgress.add(done to total) },
                    onStopped = { done, total, finished -> pauseStopped.complete(Triple(done, total, finished)) },
                    keyForIndex = { "tp_ch_pause_$it" },
                    shouldContinue = { true },
                    synthesize = {
                        startedSynth.complete(Unit)
                        gate.await()
                        SynthesizedSegment(ByteArray(64), 0)
                    }
                )
                kotlinx.coroutines.withTimeout(3000L) { startedSynth.await() }
                assertTrue(pauseProgress.isNotEmpty())
                assertEquals(0 to 4, pauseProgress.first())
                coord.pause()
                val pStop = kotlinx.coroutines.withTimeout(3000L) { pauseStopped.await() }
                assertFalse(pStop.third)
                gate.complete(Unit)
                coord.clearAll()
            } finally {
                workerScope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
                dir.deleteRecursively()
            }
        }
    }
}



