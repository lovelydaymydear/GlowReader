package com.example

import com.example.data.local.HighlightEntity
import com.example.data.remote.WebDavUrlValidator
import com.example.engine.LocalBackupBookProgress
import com.example.engine.LocalBackupEngine
import com.example.engine.LocalBackupPayload
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class WebDavAndBackupMergeTest {

    @Test
    fun webDavUrlValidator_enforcesHttpsAndSanitizesFilename() {
        val httpsOk = WebDavUrlValidator.buildTargetFileUrl("https://app.koofr.net/dav/Koofr/", "../sync")
        assertTrue(httpsOk.isSuccess)
        assertEquals("https://app.koofr.net/dav/Koofr/_sync.json", httpsOk.getOrThrow())

        val directFileOk = WebDavUrlValidator.buildTargetFileUrl("https://cloud.example.com/dav/my.json", "ignored.json")
        assertTrue(directFileOk.isSuccess)
        assertEquals("https://cloud.example.com/dav/my.json", directFileOk.getOrThrow())

        val lanHttpOk = WebDavUrlValidator.buildTargetFileUrl("http://192.168.1.10:8080/webdav", "glowreader-sync.json")
        assertTrue(lanHttpOk.isSuccess)

        val publicHttpRejected = WebDavUrlValidator.buildTargetFileUrl("http://example.com/dav", "glowreader-sync.json")
        assertTrue(publicHttpRejected.isFailure)
    }

    @Test
    fun localBackupEngine_roundTripsV2BooksAndDecodesV1() {
        val payload = LocalBackupPayload(
            version = LocalBackupPayload.CURRENT_VERSION,
            exportedAtMillis = 1700000000000L,
            books = listOf(
                LocalBackupBookProgress(
                    id = "b1",
                    title = "Dom Casmurro",
                    author = "Machado",
                    format = "EPUB",
                    sourceUrl = "https://example.org/book",
                    collectionTag = "Favoritos",
                    totalChapters = 10,
                    currentChapterIndex = 4,
                    currentCharOffset = 320,
                    progressPercent = 0.45,
                    lastReadAtMillis = 1700000001000L
                )
            ),
            highlights = listOf(
                HighlightEntity(
                    id = "h1",
                    bookId = "b1",
                    bookTitle = "Dom Casmurro",
                    chapterIndex = 2,
                    chapterTitle = "Cap 3",
                    startOffset = 10,
                    endOffset = 25,
                    selectedText = "Olhos de ressaca",
                    noteText = "Clássico",
                    colorKey = "AMBER",
                    createdAtMillis = 1700000000500L
                )
            )
        )

        val json = LocalBackupEngine.encodeToJson(payload)
        val decoded = LocalBackupEngine.decodeFromJson(json).getOrThrow()
        assertEquals(1, decoded.books.size)
        assertEquals(4, decoded.books.first().currentChapterIndex)
        assertEquals(0.45, decoded.books.first().progressPercent, 0.0001)
        assertEquals("Olhos de ressaca", decoded.highlights.first().selectedText)

        val v1Json = """{"app":"GlowReader","version":1,"exportedAtMillis":1700000000000,"sessions":[]}"""
        val decodedV1 = LocalBackupEngine.decodeFromJson(v1Json).getOrThrow()
        assertEquals(1, decodedV1.version)
        assertTrue(decodedV1.books.isEmpty())
    }

    @Test
    fun mergePayloads_keepsNewestBookProgressAndUnionsItems() {
        val local = LocalBackupPayload(
            exportedAtMillis = 1000L,
            books = listOf(
                LocalBackupBookProgress(
                    id = "b1",
                    title = "Book",
                    author = "A",
                    format = "EPUB",
                    sourceUrl = "https://source.example/b1",
                    currentChapterIndex = 2,
                    progressPercent = 0.2,
                    lastReadAtMillis = 100L
                )
            ),
            highlights = listOf(
                HighlightEntity("h_local", "b1", "Book", 0, "", 0, 5, "local", "", "AMBER", 100L)
            )
        )
        val remote = LocalBackupPayload(
            exportedAtMillis = 2000L,
            books = listOf(
                LocalBackupBookProgress(
                    id = "b1",
                    title = "Book",
                    author = "A",
                    format = "EPUB",
                    sourceUrl = null,
                    currentChapterIndex = 6,
                    progressPercent = 0.65,
                    lastReadAtMillis = 500L
                )
            ),
            highlights = listOf(
                HighlightEntity("h_remote", "b1", "Book", 1, "", 0, 6, "remote", "", "TEAL", 200L)
            )
        )

        val merged = LocalBackupEngine.mergePayloads(local, remote)
        assertEquals(1, merged.books.size)
        assertEquals(6, merged.books.first().currentChapterIndex)
        assertEquals(0.65, merged.books.first().progressPercent, 0.0001)
        assertEquals("https://source.example/b1", merged.books.first().sourceUrl)
        assertEquals(setOf("h_local", "h_remote"), merged.highlights.map { it.id }.toSet())
    }
}
