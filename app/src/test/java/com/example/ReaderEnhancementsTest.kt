package com.example

import com.example.data.local.AiProviderOption
import com.example.data.local.AudiobookPlayerLayout
import com.example.data.local.BookEntity
import com.example.data.local.BookmarkEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.HomeSectionType
import com.example.data.local.LibraryLayoutMode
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
import com.example.engine.SegmentRange
import com.example.engine.TtsAudiobookManager
import com.example.ui.PendingScrollTarget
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
}
