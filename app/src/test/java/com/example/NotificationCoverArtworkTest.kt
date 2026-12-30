package com.example

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.media.MediaMetadata
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.engine.NotificationArtworkRenderer
import com.example.engine.TtsAudiobookManager
import com.example.engine.TtsNotificationBridge
import com.example.engine.TtsPlaybackService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files

@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class NotificationCoverArtworkTest {

    @After
    fun tearDown() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        TtsAudiobookManager.getInstance(ctx).stopPlaybackAndClearTrack()
        TtsNotificationBridge.dismiss(ctx)
        TtsNotificationBridge.coverBitmap = null
        TtsNotificationBridge.coverImagePath = null
        TtsNotificationBridge.coverColorHex = null
        TtsNotificationBridge.coverSignature = ""
    }

    @Test
    fun monogramCover_rendersSizedArtworkWithoutImageFile() {
        val bmp = NotificationArtworkRenderer.renderMonogramCover(
            bookTitle = "Dom Casmurro",
            coverColorHex = "#1E3A5F"
        )
        assertFalse(bmp.isRecycled)
        assertEquals(320, bmp.width)
        assertEquals(320, bmp.height)
        assertEquals(Bitmap.Config.ARGB_8888, bmp.config)
        assertTrue(Color.alpha(bmp.getPixel(160, 160)) > 0)
        assertEquals(Color.parseColor("#1E3A5F"), NotificationArtworkRenderer.parseCoverColor("#1E3A5F"))
    }

    @Test
    fun loadCoverArtwork_scalesOversizedFileCoverAndFallsBackWhenMissing() {
        val tempDir: File = Files.createTempDirectory("cover_art_test").toFile()
        try {
            val coverFile = File(tempDir, "large_cover.png")
            val source = Bitmap.createBitmap(720, 1080, Bitmap.Config.ARGB_8888).apply {
                Canvas(this).drawColor(Color.rgb(180, 48, 64))
            }
            FileOutputStream(coverFile).use { out ->
                source.compress(Bitmap.CompressFormat.PNG, 100, out)
            }

            val loaded = NotificationArtworkRenderer.loadCoverArtworkForNotification(
                bookTitle = "Dom Casmurro",
                coverImagePath = coverFile.absolutePath,
                coverColorHex = "#1E3A5F"
            )
            assertFalse(loaded.isRecycled)
            assertTrue(maxOf(loaded.width, loaded.height) <= 360)
            assertTrue(loaded.height > loaded.width)

            val fallback = NotificationArtworkRenderer.loadCoverArtworkForNotification(
                bookTitle = "Dom Casmurro",
                coverImagePath = File(tempDir, "does_not_exist.jpg").absolutePath,
                coverColorHex = "#245540"
            )
            assertEquals(320, fallback.width)
            assertEquals(320, fallback.height)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun shouldDispatchSync_detectsCoverSignatureChangeOnly() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        TtsNotificationBridge.coverSignature = "sig_book_a"
        TtsNotificationBridge.syncPlayback(
            context = ctx,
            enabled = true,
            playing = true,
            book = "Dom Casmurro",
            chapter = "Capítulo III — A Denúncia",
            extra = "00:10 / 02:45",
            elapsedMs = 10_000L,
            totalMs = 165_000L,
            speed = 1.0f,
            forceNotify = true
        )

        assertFalse(
            TtsNotificationBridge.shouldDispatchSync(
                playing = true,
                buffering = false,
                keepForeground = false,
                enabled = true,
                book = "Dom Casmurro",
                chapter = "Capítulo III — A Denúncia",
                extra = "00:10 / 02:45",
                totalMs = 165_000L,
                speed = 1.0f,
                coverSignature = "sig_book_a"
            )
        )

        assertTrue(
            TtsNotificationBridge.shouldDispatchSync(
                playing = true,
                buffering = false,
                keepForeground = false,
                enabled = true,
                book = "Dom Casmurro",
                chapter = "Capítulo III — A Denúncia",
                extra = "00:10 / 02:45",
                totalMs = 165_000L,
                speed = 1.0f,
                coverSignature = "sig_book_b"
            )
        )
    }

    @Test
    fun managerUpdateNotificationMetadata_populatesCoverAndReplacesWhenSwitchingBooks() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val manager = TtsAudiobookManager.getInstance(ctx)
        val tempDir: File = Files.createTempDirectory("mgr_cover_test").toFile()
        try {
            val coverFile = File(tempDir, "book_a_cover.png")
            val source = Bitmap.createBitmap(300, 420, Bitmap.Config.ARGB_8888).apply {
                Canvas(this).drawColor(Color.rgb(20, 140, 210))
            }
            FileOutputStream(coverFile).use { out ->
                source.compress(Bitmap.CompressFormat.PNG, 100, out)
            }

            manager.updateNotificationMetadata(
                bookTitle = "Livro A",
                chapterTitle = "Capítulo 1",
                coverImagePath = coverFile.absolutePath,
                coverColorHex = "#148CD2"
            )

            // Wait briefly for IO cover decode coroutine
            val deadline = System.currentTimeMillis() + 3_000L
            while (System.currentTimeMillis() < deadline && !TtsNotificationBridge.coverSignature.endsWith("|decoded")) {
                Thread.sleep(20L)
            }

            assertEquals(coverFile.absolutePath, TtsNotificationBridge.coverImagePath)
            assertEquals("#148CD2", TtsNotificationBridge.coverColorHex)
            assertTrue(TtsNotificationBridge.coverSignature.endsWith("|decoded"))
            val decodedBmp = TtsNotificationBridge.coverBitmap
            assertNotNull(decodedBmp)
            assertTrue(decodedBmp!!.height > decodedBmp.width)

            // Switch to a book without an image file (like Dom Casmurro)
            manager.updateNotificationMetadata(
                bookTitle = "Dom Casmurro",
                chapterTitle = "Capítulo III — A Denúncia",
                coverImagePath = null,
                coverColorHex = "#1E293B"
            )
            assertEquals(null, TtsNotificationBridge.coverImagePath)
            assertEquals("#1E293B", TtsNotificationBridge.coverColorHex)
            val monogramBmp = TtsNotificationBridge.coverBitmap
            assertNotNull(monogramBmp)
            assertEquals(320, monogramBmp!!.width)
            assertEquals(320, monogramBmp.height)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun playbackService_publishesCoverBitmapToMediaMetadataAndNotificationLargeIcon() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val expectedArt = NotificationArtworkRenderer.renderMonogramCover(
            bookTitle = "Dom Casmurro",
            coverColorHex = "#3B2854"
        )
        TtsNotificationBridge.isNotificationEnabled = true
        TtsNotificationBridge.isPlaying = true
        TtsNotificationBridge.isBuffering = false
        TtsNotificationBridge.keepForeground = false
        TtsNotificationBridge.bookTitle = "Dom Casmurro"
        TtsNotificationBridge.chapterTitle = "Capítulo III — A Denúncia"
        TtsNotificationBridge.coverColorHex = "#3B2854"
        TtsNotificationBridge.coverBitmap = expectedArt
        TtsNotificationBridge.hasShownSessionNotification = true

        val intent = Intent(ctx, TtsPlaybackService::class.java).apply {
            action = TtsPlaybackService.ACTION_UPDATE
            putExtra(TtsPlaybackService.EXTRA_STARTED_FOREGROUND, true)
        }
        val controller = Robolectric.buildService(TtsPlaybackService::class.java, intent)
            .create()
            .startCommand(0, 1)
        val service = controller.get()

        assertNotNull(service.mediaSession)
        val metadata = service.mediaSession?.controller?.metadata ?: service.lastPublishedMediaMetadata
        assertNotNull(metadata)
        assertNotNull(metadata!!.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART))
        assertNotNull(metadata.getBitmap(MediaMetadata.METADATA_KEY_ART))
        assertNotNull(metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON))
        assertEquals("Capítulo III — A Denúncia", metadata.getString(MediaMetadata.METADATA_KEY_TITLE))
        assertEquals("Dom Casmurro", metadata.getString(MediaMetadata.METADATA_KEY_ARTIST))

        val shadowService = Shadows.shadowOf(service)
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = Shadows.shadowOf(nm)
        val notification = shadowNm.getNotification(TtsPlaybackService.NOTIFICATION_ID)
            ?: shadowService.lastForegroundNotification
        assertNotNull(notification)
        assertNotNull(notification!!.getLargeIcon())

        controller.destroy()
    }
}
