package com.example

import android.Manifest
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.LuminaDatabase
import com.example.engine.AudioExportEngine
import com.example.engine.DownloadForegroundService
import com.example.engine.DownloadNotificationBridge
import com.example.engine.ResumableBatchChapterTask
import com.example.engine.TtsAudiobookManager
import com.example.ui.BatchAudioExportCoordinator
import com.example.ui.BatchDownloadState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class DownloadCancelFeedbackTest {

    private lateinit var context: Context
    private lateinit var db: LuminaDatabase
    private lateinit var ttsManager: TtsAudiobookManager
    private lateinit var audioExportEngine: AudioExportEngine
    private val testDispatcher = StandardTestDispatcher()
    private val testScope = TestScope(testDispatcher)

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        Shadows.shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        context.getSharedPreferences("glowreader_batch_downloads", Context.MODE_PRIVATE)
            .edit().clear().commit()
        db = Room.inMemoryDatabaseBuilder(context, LuminaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        ttsManager = TtsAudiobookManager(context)
        audioExportEngine = AudioExportEngine(context)
    }

    @After
    fun tearDown() {
        DownloadNotificationBridge.cancelAllTasks(context)
        db.close()
    }

    @Test
    fun cancelTask_removesActiveTaskAndPostsCancelledNotification() {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val shadowNm = Shadows.shadowOf(nm)

        DownloadNotificationBridge.updateTask(
            context = context,
            taskId = "audio_batch:test_1",
            title = "Áudio: Dom Casmurro",
            detail = "Capítulo 1 (1/5)",
            progress = 0.2f,
            forceNotify = true
        )
        assertTrue(DownloadNotificationBridge.activeTasks.value.any { it.id == "audio_batch:test_1" })

        DownloadNotificationBridge.cancelTask(
            context = context,
            taskId = "audio_batch:test_1",
            cancelledTitle = "Download cancelado",
            cancelledDetail = "Download cancelado: Dom Casmurro"
        )

        assertFalse(DownloadNotificationBridge.activeTasks.value.any { it.id == "audio_batch:test_1" })
        val notif = shadowNm.getNotification(DownloadForegroundService.COMPLETE_NOTIFICATION_ID)
        assertNotNull("Expected a visible 'Download cancelado' notification", notif)
        assertEquals("Download cancelado", notif.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("Download cancelado: Dom Casmurro", notif.extras.getString(Notification.EXTRA_TEXT))
    }

    @Test
    fun cancelAndDiscardAll_clearsCheckpointPublishesBannerAndPostsNotification() = runTest(testDispatcher) {
        val prefs = context.getSharedPreferences("glowreader_batch_downloads", Context.MODE_PRIVATE)
        val paused = ResumableBatchChapterTask(
            bookId = "book-1",
            bookTitle = "O Cortiço",
            remainingChapterIndices = listOf(1, 2, 3),
            completedChapters = 1,
            totalChapters = 4,
            updatedAtMs = 1766000000L
        )
        prefs.edit().putString("paused_chapters_task", ResumableBatchChapterTask.encode(paused)).commit()

        val messages = mutableListOf<String>()
        val coordinator = BatchAudioExportCoordinator(
            appContext = context,
            scope = testScope,
            dao = db.readerDao(),
            ttsManager = ttsManager,
            audioExportEngine = audioExportEngine,
            emitMessage = { messages.add(it) }
        )

        assertNotNull(coordinator.state.value.pausedTask)
        val token = coordinator.beginExternalTask(
            BatchDownloadState(
                isDownloading = true,
                completedCount = 1,
                totalCount = 4,
                currentChapterTitle = "Capítulo 2",
                downloadingBookId = "book-1",
                downloadingBookTitle = "O Cortiço"
            )
        )
        assertTrue(coordinator.state.value.isDownloading)

        coordinator.cancelAndDiscardAll()
        advanceUntilIdle()

        assertFalse(coordinator.state.value.isDownloading)
        assertNull("Paused checkpoint must be cleared on cancel", coordinator.state.value.pausedTask)
        assertNull("Persisted checkpoint must be removed", prefs.getString("paused_chapters_task", null))
        assertEquals("Download cancelado: O Cortiço", coordinator.state.value.lastCancelledMessage)

        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val notif = Shadows.shadowOf(nm).getNotification(DownloadForegroundService.COMPLETE_NOTIFICATION_ID)
        assertNotNull(notif)
        assertEquals("Download cancelado", notif.extras.getString(Notification.EXTRA_TITLE))

        coordinator.dismissCancelledMessage()
        assertNull(coordinator.state.value.lastCancelledMessage)

        // Ensure stale external task finish does not clobber cancelled/idle state
        coordinator.finishExternalTask(token)
        assertFalse(coordinator.state.value.isDownloading)
    }

    @Test
    fun cancelActiveChapterDownload_whenIdle_keepsStateClean() {
        ttsManager.cancelActiveChapterDownload()
        assertFalse(ttsManager.state.value.isDownloadingAudio)
        assertEquals(0f, ttsManager.state.value.downloadProgress, 0.0001f)
    }
}
