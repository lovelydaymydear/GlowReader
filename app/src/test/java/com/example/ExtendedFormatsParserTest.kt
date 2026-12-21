package com.example

import com.example.engine.ExtendedFormatsParser
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ExtendedFormatsParserTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun detectDocumentFormat_recognizesAllSupportedExtensionsAndMimes() {
        assertEquals("EPUB", ExtendedFormatsParser.detectDocumentFormat("livro.epub", ""))
        assertEquals("PDF", ExtendedFormatsParser.detectDocumentFormat("livro.pdf", ""))
        assertEquals("MOBI", ExtendedFormatsParser.detectDocumentFormat("livro.mobi", ""))
        assertEquals("MOBI", ExtendedFormatsParser.detectDocumentFormat("livro.azw3", ""))
        assertEquals("FB2", ExtendedFormatsParser.detectDocumentFormat("livro.fb2", ""))
        assertEquals("FB2", ExtendedFormatsParser.detectDocumentFormat("livro.fb2.zip", ""))
        assertEquals("DOCX", ExtendedFormatsParser.detectDocumentFormat("artigo.docx", ""))
        assertEquals("ODT", ExtendedFormatsParser.detectDocumentFormat("texto.odt", ""))
        assertEquals("RTF", ExtendedFormatsParser.detectDocumentFormat("nota.rtf", ""))
        assertEquals("HTML", ExtendedFormatsParser.detectDocumentFormat("pagina.html", ""))
        assertEquals("HTML", ExtendedFormatsParser.detectDocumentFormat("pagina.htm", ""))
        assertEquals("MD", ExtendedFormatsParser.detectDocumentFormat("guia.md", ""))
        assertEquals("CBZ", ExtendedFormatsParser.detectDocumentFormat("manga.cbz", ""))
        assertEquals("TXT", ExtendedFormatsParser.detectDocumentFormat("notas.txt", "text/plain"))
    }

    @Test
    fun parseMarkdown_extractsFrontmatterHeadingsAndStripsMarkup() {
        val md = """
            ---
            title: Guia de Leitura
            author: Maria Silva
            ---
            # Capítulo 1
            Texto com **negrito**, *itálico*, `código` e [link](https://example.com).
            - Item um
            - Item dois
            ${"A".repeat(220)}

            ## Capítulo 2
            > Citação inspiradora
        """.trimIndent()
        val parsed = ExtendedFormatsParser.parseMarkdown(md, "fallback")
        assertEquals("Guia de Leitura", parsed.title)
        assertEquals("Maria Silva", parsed.author)
        assertEquals(2, parsed.chapters.size)
        assertTrue(parsed.chapters[0].contentText.contains("negrito"))
        assertTrue(!parsed.chapters[0].contentText.contains("**"))
        assertTrue(parsed.chapters[0].contentText.contains("• Item um"))
        assertTrue(parsed.chapters[0].contentText.contains("link"))
        assertEquals("Capítulo 2", parsed.chapters[1].title)
        assertTrue(parsed.chapters[1].contentText.contains("Citação inspiradora"))
    }

    @Test
    fun parseHtml_stripsScriptsAndPreservesEntitiesAndMeta() {
        val html = """
            <html>
            <head>
              <title>Ensaio Cl&aacute;ssico</title>
              <meta name="author" content="Machado" />
              <style>body { color: red; }</style>
              <script>alert('x')</script>
            </head>
            <body>
              <h1>Prólogo</h1>
              <p>Ol&aacute; &mdash; mundo &amp; livros!</p>
            </body>
            </html>
        """.trimIndent()
        val parsed = ExtendedFormatsParser.parseHtml(html, "fallback")
        assertEquals("Machado", parsed.author)
        assertTrue(parsed.chapters.first().contentText.contains("—"))
        assertTrue(parsed.chapters.first().contentText.contains("&"))
        assertTrue(!parsed.chapters.first().contentText.contains("alert"))
        assertTrue(!parsed.chapters.first().contentText.contains("color: red"))
    }

    @Test
    fun parseFb2_readsMetadataSectionsAndBase64Cover() {
        val xml = """
            <?xml version="1.0" encoding="utf-8"?>
            <FictionBook xmlns="http://www.gribuser.ru/xml/fictionbook/2.0" xmlns:l="http://www.w3.org/1999/xlink">
              <description>
                <title-info>
                  <author><first-name>João</first-name><last-name>Pereira</last-name></author>
                  <book-title>Contos Noturnos</book-title>
                  <coverpage><image l:href="#cover.png"/></coverpage>
                </title-info>
              </description>
              <body>
                <section>
                  <title><p>Noite I</p></title>
                  <p>Era uma vez uma biblioteca silenciosa.</p>
                </section>
                <section>
                  <title><p>Noite II</p></title>
                  <p>As estrelas iluminavam a janela.</p>
                </section>
              </body>
              <binary id="cover.png" content-type="image/png">aGVsbG8=</binary>
            </FictionBook>
        """.trimIndent()
        val parsed = ExtendedFormatsParser.parseFb2(xml, "fallback")
        assertEquals("Contos Noturnos", parsed.title)
        assertEquals("João Pereira", parsed.author)
        assertEquals(2, parsed.chapters.size)
        assertEquals("Noite I", parsed.chapters[0].title)
        assertEquals("Noite II", parsed.chapters[1].title)
        assertNotNull(parsed.coverBytes)
        assertEquals("hello", String(parsed.coverBytes!!, Charsets.UTF_8))
        assertEquals("png", parsed.coverExtension)
    }

    @Test
    fun parseRtf_decodesAccentsAndSkipsFontTable() {
        val rtf = "{\\rtf1\\ansi{\\fonttbl{\\f0 Arial;}}Ol\\'e1 caf\\'e9\\par Segunda linha}"
        val parsed = ExtendedFormatsParser.parseRtf(rtf.toByteArray(Charsets.ISO_8859_1), "Nota")
        val text = parsed.chapters.first().contentText
        assertTrue(!text.contains("Arial"))
        assertTrue(text.contains("Olá café"))
        assertTrue(text.contains("Segunda linha"))
    }

    @Test
    fun parseDocx_extractsMetadataAndParagraphs() {
        val file = tempFolder.newFile("sample.docx")
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            zip.putNextEntry(ZipEntry("docProps/core.xml"))
            zip.write(
                """<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/">
                    <dc:title>Meu Docx</dc:title><dc:creator>Ana Costa</dc:creator>
                </cp:coreProperties>""".toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("word/document.xml"))
            zip.write(
                """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>
                    <w:p><w:pPr><w:pStyle w:val="Heading1"/></w:pPr><w:r><w:t>Introdução</w:t></w:r></w:p>
                    <w:p><w:r><w:t>Primeiro parágrafo do documento.</w:t></w:r></w:p>
                </w:body></w:document>""".toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        val parsed = ExtendedFormatsParser.parseDocx(file, "fallback")
        assertEquals("Meu Docx", parsed.title)
        assertEquals("Ana Costa", parsed.author)
        assertTrue(parsed.chapters.first().contentText.contains("Primeiro parágrafo do documento."))
    }

    @Test
    fun parseOdt_extractsMetadataAndText() {
        val file = tempFolder.newFile("sample.odt")
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            zip.putNextEntry(ZipEntry("meta.xml"))
            zip.write(
                """<office:document-meta xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:dc="http://purl.org/dc/elements/1.1/" xmlns:meta="urn:oasis:names:tc:opendocument:xmlns:meta:1.0">
                    <office:meta><dc:title>Texto ODT</dc:title><meta:initial-creator>Carlos</meta:initial-creator></office:meta>
                </office:document-meta>""".toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("content.xml"))
            zip.write(
                """<office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0">
                    <office:body><office:text>
                        <text:h text:outline-level="1">Abertura</text:h>
                        <text:p>Conteúdo salvo em LibreOffice.</text:p>
                    </office:text></office:body>
                </office:document-content>""".toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }

        val parsed = ExtendedFormatsParser.parseOdt(file, "fallback")
        assertEquals("Texto ODT", parsed.title)
        assertEquals("Carlos", parsed.author)
        assertTrue(parsed.chapters.first().contentText.contains("Conteúdo salvo em LibreOffice."))
    }

    @Test
    fun parseCbz_sortsPagesNaturallyAndCreatesCover() {
        val file = tempFolder.newFile("comic.cbz")
        ZipOutputStream(FileOutputStream(file)).use { zip ->
            listOf("page_10.jpg", "page_2.jpg", "page_1.jpg").forEach { name ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(name.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }
        }
        val mediaDir = tempFolder.newFolder("media")
        val coversDir = tempFolder.newFolder("covers")
        val parsed = ExtendedFormatsParser.parseCbz(file, "bk1", mediaDir, coversDir, "Manga")
        assertEquals(3, parsed.chapters.size)
        assertNotNull(parsed.coverImagePath)
        assertTrue(File(parsed.coverImagePath!!).exists())
        val firstImg = parsed.chapters[0].mediaBlocks.first().localImagePath!!
        assertEquals("page_1.jpg", File(firstImg).readText(Charsets.UTF_8))
        val secondImg = parsed.chapters[1].mediaBlocks.first().localImagePath!!
        assertEquals("page_2.jpg", File(secondImg).readText(Charsets.UTF_8))
        val thirdImg = parsed.chapters[2].mediaBlocks.first().localImagePath!!
        assertEquals("page_10.jpg", File(thirdImg).readText(Charsets.UTF_8))
    }
}
