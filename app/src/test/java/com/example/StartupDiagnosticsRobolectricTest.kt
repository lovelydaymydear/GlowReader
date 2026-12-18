package com.example

import android.app.Application
import android.content.Context
import android.graphics.BitmapFactory
import android.os.Looper
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.BookEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.LibraryLayoutMode
import com.example.data.local.LuminaDatabase
import com.example.data.local.ReaderLayoutStyle
import com.example.data.local.ReaderPreferencesStore
import com.example.engine.ChapterPreloadProgress
import com.example.engine.DocumentConversionEngine
import com.example.engine.DownloadNotificationBridge
import com.example.engine.TtsAudiobookManager
import com.example.engine.TtsNotificationBridge
import com.example.engine.TtsPlaybackService
import com.example.ui.theme.ReaderThemeMode
import com.example.ui.theme.UiFontOption
import com.example.ui.theme.buildAppTypography
import com.example.ui.theme.safeProgressFraction
import com.example.ui.theme.safeProgressPercent
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class StartupDiagnosticsRobolectricTest {

    @Test
    fun `res fonts and drawables are valid and safe size`() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        val fontNames = listOf(
            "cormorant_garamond", "crimson_pro", "dm_sans", "inter",
            "jetbrains_mono", "literata", "lora", "manrope",
            "merriweather", "nunito", "outfit", "plus_jakarta_sans", "space_grotesk"
        )
        for (name in fontNames) {
            val resId = context.resources.getIdentifier(name, "font", context.packageName)
            assertTrue("Missing font res $name", resId != 0)
            context.resources.openRawResource(resId).use { stream ->
                val header = ByteArray(4)
                val read = stream.read(header)
                assertTrue("Empty font $name", read == 4)
                val b0 = header[0].toInt() and 0xFF
                val b1 = header[1].toInt() and 0xFF
                val b2 = header[2].toInt() and 0xFF
                val b3 = header[3].toInt() and 0xFF
                val isTtf = (b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00)
                val isOtf = (b0 == 0x4F && b1 == 0x54 && b2 == 0x54 && b3 == 0x4F)
                val isTrue = (b0 == 0x74 && b1 == 0x72 && b2 == 0x75 && b3 == 0x65)
                assertTrue(
                    "Invalid TTF/OTF header for $name: %02X %02X %02X %02X".format(b0, b1, b2, b3),
                    isTtf || isOtf || isTrue
                )
            }
        }

        val drawables = listOf("ic_launcher_art", "img_empty_bookshelf", "img_library_hero", "img_smart_chapters")
        for (dName in drawables) {
            val resId = context.resources.getIdentifier(dName, "drawable", context.packageName)
            assertTrue("Missing drawable $dName", resId != 0)
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(context.resources, resId, opts)
            assertTrue("Unreadable image $dName (${opts.outWidth}x${opts.outHeight})", opts.outWidth > 0 && opts.outHeight > 0)
            val estimatedBytes = opts.outWidth.toLong() * opts.outHeight.toLong() * 4L
            println("DRAWABLE $dName: ${opts.outWidth}x${opts.outHeight} (${estimatedBytes} bytes)")
            assertTrue(
                "Drawable $dName too huge (${opts.outWidth}x${opts.outHeight}, ${estimatedBytes} bytes)",
                estimatedBytes < 64L * 1024L * 1024L && opts.outWidth <= 4096 && opts.outHeight <= 4096
            )
        }
    }

    @Test
    fun `main activity launches and renders visible frame without crash`() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(400)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val root = controller.get().window.decorView
        root.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(2400, android.view.View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2400)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        controller.pause().stop().destroy()
    }

    @Test
    fun `room migrations 1 to 3 and 2 to 3 succeed`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dbName = "migration_test_${System.nanoTime()}.db"
        val factory = FrameworkSQLiteOpenHelperFactory()
        val helper = factory.create(
            SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : SupportSQLiteOpenHelper.Callback(1) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL(
                            """CREATE TABLE IF NOT EXISTS books (
                                id TEXT NOT NULL PRIMARY KEY,
                                title TEXT NOT NULL,
                                author TEXT NOT NULL,
                                format TEXT NOT NULL,
                                localFilePath TEXT,
                                coverColorHex TEXT NOT NULL,
                                sourceUrl TEXT,
                                collectionTag TEXT NOT NULL,
                                totalChapters INTEGER NOT NULL,
                                currentChapterIndex INTEGER NOT NULL,
                                currentCharOffset INTEGER NOT NULL,
                                progressPercent REAL NOT NULL,
                                pdfReflowEnabled INTEGER NOT NULL,
                                isOfflineAvailable INTEGER NOT NULL,
                                lastReadAtMillis INTEGER NOT NULL
                            )"""
                        )
                        db.execSQL(
                            """CREATE TABLE IF NOT EXISTS chapters (
                                id TEXT NOT NULL PRIMARY KEY,
                                bookId TEXT NOT NULL,
                                chapterIndex INTEGER NOT NULL,
                                title TEXT NOT NULL,
                                contentText TEXT NOT NULL,
                                translatedText TEXT,
                                translatedLanguage TEXT,
                                aiSummary TEXT,
                                aiKeyPointsJson TEXT,
                                audioFilePath TEXT,
                                wordTimingsJson TEXT
                            )"""
                        )
                        db.execSQL(
                            """CREATE TABLE IF NOT EXISTS highlights (
                                id TEXT NOT NULL PRIMARY KEY,
                                bookId TEXT NOT NULL,
                                bookTitle TEXT NOT NULL,
                                chapterIndex INTEGER NOT NULL,
                                chapterTitle TEXT NOT NULL,
                                startOffset INTEGER NOT NULL,
                                endOffset INTEGER NOT NULL,
                                selectedText TEXT NOT NULL,
                                noteText TEXT NOT NULL,
                                colorKey TEXT NOT NULL,
                                createdAtMillis INTEGER NOT NULL
                            )"""
                        )
                        db.execSQL(
                            """CREATE TABLE IF NOT EXISTS bookmarks (
                                id TEXT NOT NULL PRIMARY KEY,
                                bookId TEXT NOT NULL,
                                chapterIndex INTEGER NOT NULL,
                                charOffset INTEGER NOT NULL,
                                title TEXT NOT NULL,
                                snippet TEXT NOT NULL,
                                smart INTEGER NOT NULL,
                                createdAtMillis INTEGER NOT NULL
                            )"""
                        )
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
                })
                .build()
        )
        helper.writableDatabase.close()

        val migrated = Room.databaseBuilder(context, LuminaDatabase::class.java, dbName)
            .addMigrations(LuminaDatabase.MIGRATION_1_2, LuminaDatabase.MIGRATION_2_3)
            .allowMainThreadQueries()
            .build()
        runBlocking {
            migrated.readerDao().upsertBook(
                BookEntity(id = "test_b", title = "Teste", author = "Autor", format = "PDF")
            )
            migrated.readerDao().upsertChapter(
                ChapterEntity(id = "test_b_0", bookId = "test_b", chapterIndex = 0, title = "Cap 1", contentText = "Olá")
            )
        }
        migrated.close()
        context.deleteDatabase(dbName)
    }

    @Test
    fun `preexisting pdf book and preferences do not crash startup`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = LuminaDatabase.getInstance(context)
        val bogusPdf = File(context.filesDir, "corrupt_test.pdf").apply {
            writeText("NOT A VALID PDF FILE %PDF-broken")
        }
        val prefs = ReaderPreferencesStore(context)
        runBlocking {
            prefs.setLibraryLayoutMode(LibraryLayoutMode.BENTO_MOSAIC)
            prefs.setReaderLayoutStyle(ReaderLayoutStyle.TOP_COMMAND)
            prefs.setThemeMode(ReaderThemeMode.BOOK_COVER_DARK)
            prefs.setUiFontOption(UiFontOption.LORA)
            prefs.setLastListenedPosition("pdf_1", 0, 12)
            db.readerDao().upsertBook(
                BookEntity(
                    id = "pdf_1",
                    title = "PDF Teste",
                    author = "Autor",
                    format = "PDF",
                    localFilePath = bogusPdf.absolutePath,
                    coverImagePath = File(context.filesDir, "pdf_1_cover.jpg").absolutePath,
                    totalChapters = 2
                )
            )
            db.readerDao().upsertChapter(
                ChapterEntity(
                    id = "pdf_1_0",
                    bookId = "pdf_1",
                    chapterIndex = 0,
                    title = "Página 1",
                    contentText = "Capítulo 1 introdução"
                )
            )
        }

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(400)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val root = controller.get().window.decorView
        root.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(2400, android.view.View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2400)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        TtsAudiobookManager.getInstance(context).release()
        controller.pause().stop().destroy()
    }

    @Test
    fun `nan progress and corrupted datastore floats do not crash startup`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = LuminaDatabase.getInstance(context)
        val prefs = ReaderPreferencesStore(context)
        runBlocking {
            prefs.setFontSize(Float.NaN)
            prefs.setUiFontScale(Float.POSITIVE_INFINITY)
            prefs.setUiIconScale(Float.NaN)
            prefs.setTtsRate(Float.NaN)
            prefs.setTtsPitch(Float.NEGATIVE_INFINITY)
            prefs.setHighlightOpacity(Float.NaN)

            val sanitized = prefs.preferences.first()
            assertTrue(sanitized.fontSizeSp in 13f..30f)
            assertTrue(sanitized.uiFontScale in 0.80f..1.40f)
            assertTrue(sanitized.uiIconScale in 0.75f..1.45f)
            assertTrue(sanitized.ttsSpeechRate in 0.5f..2.5f)
            assertTrue(sanitized.ttsPitch in 0.6f..1.6f)
            assertTrue(sanitized.highlightOpacity in 0.25f..1.0f)

            val typography = buildAppTypography(UiFontOption.SYSTEM_DEFAULT, Float.NaN)
            assertTrue(typography.bodyLarge.fontSize.value.isFinite())
            assertEquals(0f, safeProgressFraction(Double.NaN))
            assertEquals(0, safeProgressPercent(Double.NaN))
            assertEquals(0f, safeProgressFraction(Float.NaN))
            assertEquals(0, safeProgressPercent(Float.POSITIVE_INFINITY))

            db.readerDao().upsertBook(
                BookEntity(
                    id = "nan_book_1",
                    title = "Livro InfNeg",
                    author = "Autor",
                    format = "EPUB",
                    coverColorHex = "not-a-color",
                    progressPercent = Double.NEGATIVE_INFINITY,
                    coverImagePath = "/nonexistent/corrupt_cover.jpg",
                    totalChapters = 3
                )
            )
            db.readerDao().upsertBook(
                BookEntity(
                    id = "inf_book_2",
                    title = "Livro Infinito",
                    author = "Autor",
                    format = "PDF",
                    progressPercent = Double.POSITIVE_INFINITY,
                    totalChapters = 1
                )
            )
        }

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(300)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val root = controller.get().window.decorView
        root.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1080, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(2400, android.view.View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1080, 2400)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        TtsAudiobookManager.getInstance(context).release()
        controller.pause().stop().destroy()
    }

    @Test
    fun `prior crashed pdf cover attempt quarantines book on next startup`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = DocumentConversionEngine(context)
        val bookId = "crashed_pdf_99"
        val coversDir = File(context.filesDir, "covers").apply { mkdirs() }
        val attemptMarker = File(coversDir, "${bookId}.pdf_cover_attempt").apply {
            writeText("123456")
        }
        val fakePdf = File(context.filesDir, "${bookId}.pdf").apply {
            writeText("%PDF-1.4\nbroken")
        }
        val book = BookEntity(
            id = bookId,
            title = "PDF Que Fechava",
            author = "Teste",
            format = "PDF",
            localFilePath = fakePdf.absolutePath,
            totalChapters = 5
        )

        assertTrue(engine.isPdfCoverQuarantined(bookId))
        assertTrue(!attemptMarker.exists())
        assertNull(engine.ensurePdfCoverRendered(book))
    }

    @Test
    @Config(sdk = [36], qualifiers = "xxxhdpi")
    fun `xxxhdpi launch decodes nodpi drawables safely and renders main activity`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val drawables = listOf("ic_launcher_art", "img_empty_bookshelf", "img_library_hero", "img_smart_chapters")
        for (dName in drawables) {
            val resId = context.resources.getIdentifier(dName, "drawable", context.packageName)
            assertTrue("Missing drawable $dName", resId != 0)
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeResource(context.resources, resId, opts)
            assertTrue(
                "Drawable $dName upscaled dangerously on xxxhdpi (${opts.outWidth}x${opts.outHeight})",
                opts.outWidth in 1..2048 && opts.outHeight in 1..2048
            )
        }

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup().visible()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        Thread.sleep(300)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val root = controller.get().window.decorView
        root.measure(
            android.view.View.MeasureSpec.makeMeasureSpec(1440, android.view.View.MeasureSpec.EXACTLY),
            android.view.View.MeasureSpec.makeMeasureSpec(3120, android.view.View.MeasureSpec.EXACTLY)
        )
        root.layout(0, 0, 1440, 3120)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        TtsAudiobookManager.getInstance(context).release()
        controller.pause().stop().destroy()
    }

    @Test
    fun `per book and global voice profiles persist across preferences`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ReaderPreferencesStore(context)
        runBlocking {
            val profileBookA = com.example.data.local.BookVoiceProfile(
                bookId = "book_a",
                ttsUseMicrosoftOnline = true,
                ttsOnlineBackend = "RUST",
                msNarrationVoiceShortName = "pt-BR-AntonioNeural",
                msDialogueVoiceShortName = "pt-BR-FranciscaNeural",
                ttsDialogueVoiceEnabled = true,
                updatedAtMillis = 1000L
            )
            val profileBookB = com.example.data.local.BookVoiceProfile(
                bookId = "book_b",
                ttsUseMicrosoftOnline = false,
                ttsEnginePackage = "com.google.android.tts",
                ttsVoiceName = "pt-br-x-ptd-local",
                ttsDialogueVoiceEnabled = false,
                updatedAtMillis = 2000L
            )
            prefs.saveVoiceProfileForBook(profileBookA)
            prefs.saveVoiceProfileForBook(profileBookB)
            prefs.applyVoiceProfileGlobally(profileBookB)

            val loaded = prefs.preferences.first()
            assertEquals("pt-BR-AntonioNeural", loaded.bookVoiceProfiles["book_a"]?.msNarrationVoiceShortName)
            assertTrue(loaded.bookVoiceProfiles["book_a"]?.ttsDialogueVoiceEnabled == true)
            assertEquals("RUST", loaded.bookVoiceProfiles["book_a"]?.ttsOnlineBackend)

            assertEquals("com.google.android.tts", loaded.bookVoiceProfiles["book_b"]?.ttsEnginePackage)
            assertEquals("pt-br-x-ptd-local", loaded.bookVoiceProfiles["book_b"]?.ttsVoiceName)
            assertEquals(false, loaded.ttsUseMicrosoftOnline)
            assertEquals("pt-br-x-ptd-local", loaded.ttsVoiceName)
        }
    }

    @Test
    fun `enrichPdfChaptersWithPrintedToc assigns chapter titles and voice profile json roundtrips`() {
        val chapters = listOf(
            ChapterEntity("c0", "b", 0, "Página 1", "Livro Exemplo\nAutor Teste"),
            ChapterEntity(
                "c1",
                "b",
                1,
                "Página 2",
                "S U M Á R I O\nCapítulo 1. Fundamentos Cognitivos ....... 1\nCapítulo 2. Estrutura da Sessão ....... 3"
            ),
            ChapterEntity("c2", "b", 2, "Página 3", "Capítulo 1. Fundamentos Cognitivos\nTexto introdutório da primeira parte."),
            ChapterEntity("c3", "b", 3, "Página 4", "Continuação da página anterior sem novo capítulo."),
            ChapterEntity("c4", "b", 4, "Página 5", "Capítulo 2. Estrutura da Sessão\nExplicando a sessão clínica inicial."),
            ChapterEntity("c5", "b", 5, "Página 6", "Conclusão do capítulo dois.")
        )

        val enriched = DocumentConversionEngine.enrichPdfChaptersWithPrintedToc(chapters)
        assertEquals("Capítulo 1. Fundamentos Cognitivos", enriched[2].title)
        assertEquals("Capítulo 2. Estrutura da Sessão", enriched[4].title)
        assertEquals("Página 1", enriched[0].title)

        val profile = com.example.data.local.BookVoiceProfile(
            bookId = "pdf_42",
            ttsUseMicrosoftOnline = true,
            ttsOnlineBackend = "MICROSOFT",
            msNarrationVoiceShortName = "pt-PT-RaquelNeural",
            msDialogueVoiceShortName = "pt-PT-DuarteNeural",
            ttsDialogueVoiceEnabled = true,
            updatedAtMillis = 9999L
        )
        val json = ReaderPreferencesStore.encodeBookVoiceProfilesJson(mapOf("pdf_42" to profile))
        val parsed = ReaderPreferencesStore.parseBookVoiceProfilesJson(json)
        assertEquals(profile.msNarrationVoiceShortName, parsed["pdf_42"]?.msNarrationVoiceShortName)
        assertEquals("MICROSOFT", parsed["pdf_42"]?.ttsOnlineBackend)
        assertTrue(parsed["pdf_42"]?.ttsDialogueVoiceEnabled == true)
    }

    @Test
    fun `native edge tts stays unloaded on startup and auto-quarantines on stale lock`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val native = com.exemplo.edgetts.native.EdgeTtsNative
        native.clearQuarantine(context)
        native.configure(context)

        // Initializing TtsAudiobookManager must never call System.loadLibrary eagerly.
        val manager = TtsAudiobookManager.getInstance(context)
        assertEquals(false, native.isLoaded())
        assertEquals(false, native.isAvailable(loadIfNeeded = false))
        assertTrue(native.canUseNativeNonBlocking())
        manager.release()

        // Simulate an unclean SIGABRT during native load/list and re-configure via reflection reset.
        val staleLock = File(context.filesDir, "glowtts_native_load.lock").apply {
            writeText("123456:test")
        }
        val configuredField = native.javaClass.getDeclaredField("configured").apply {
            isAccessible = true
        }
        configuredField.setBoolean(native, false)
        native.configure(context)

        assertTrue(native.isQuarantined())
        assertEquals(false, native.canUseNativeNonBlocking())
        assertEquals(false, staleLock.exists())

        native.clearQuarantine(context)
        assertEquals(false, native.isQuarantined())
        assertTrue(native.canUseNativeNonBlocking())
    }

    @Test
    fun `safe startup mode activates after consecutive incomplete startups and clears when healthy`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val dir = context.filesDir
        val pendingFile = File(dir, "startup_in_progress.flag").apply { writeText("1000") }
        val streakFile = File(dir, "startup_crash_streak.txt").apply { writeText("1") }

        val evaluateMethod = LuminaApplication.Companion::class.java.getDeclaredMethod(
            "evaluateStartupHealth",
            Context::class.java
        ).apply { isAccessible = true }
        evaluateMethod.invoke(LuminaApplication.Companion, context)

        assertTrue(LuminaApplication.isSafeStartupMode)
        assertTrue(pendingFile.exists())

        LuminaApplication.markStartupHealthy(context)
        assertEquals(false, pendingFile.exists())
        assertEquals(false, streakFile.exists())
        LuminaApplication.clearRecentCrashSummary(context)
        val safeField = LuminaApplication::class.java.getDeclaredField("isSafeStartupMode").apply {
            isAccessible = true
        }
        safeField.setBoolean(null, false)
        com.exemplo.edgetts.native.EdgeTtsNative.clearQuarantine(context)
    }

    @Test
    fun `reader preferences persists collapsed app nav bar flag`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val prefs = ReaderPreferencesStore(context)
        runBlocking {
            prefs.setAppNavBarCollapsed(false)
            assertFalse(prefs.preferences.first().appNavBarCollapsed)

            prefs.setAppNavBarCollapsed(true)
            assertTrue(prefs.preferences.first().appNavBarCollapsed)

            prefs.setAppNavBarCollapsed(false)
            assertFalse(prefs.preferences.first().appNavBarCollapsed)
        }
    }

    @Test
    fun `tts playback service stays foreground during pause grace and transitions without notif toggle`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val mainLooper = Shadows.shadowOf(Looper.getMainLooper())
        TtsNotificationBridge.dismiss(app)
        mainLooper.idle()

        val controller = Robolectric.buildService(TtsPlaybackService::class.java).create()
        val service = controller.get()
        try {
            // Even when notification controls toggle is disabled, active playback stays in foreground.
            TtsNotificationBridge.syncPlayback(
                context = app,
                enabled = false,
                playing = true,
                book = "Livro Teste",
                chapter = "Cap 1",
                forceNotify = true
            )
            mainLooper.idle()
            assertTrue(service.isInForeground)

            // During an async chapter transition (keepForeground = true), service stays foreground past grace delay.
            TtsNotificationBridge.syncPlayback(
                context = app,
                enabled = false,
                playing = false,
                book = "Livro Teste",
                chapter = "Cap 2",
                keepForeground = true,
                forceNotify = true
            )
            mainLooper.idleFor(TtsPlaybackService.PAUSE_DETACH_DELAY_MS + 1_000L, TimeUnit.MILLISECONDS)
            assertTrue(service.isInForeground)

            // On a brief pause (keepForeground = false), service remains foreground within the grace window.
            TtsNotificationBridge.syncPlayback(
                context = app,
                enabled = true,
                playing = false,
                book = "Livro Teste",
                chapter = "Cap 2",
                keepForeground = false,
                forceNotify = true
            )
            mainLooper.idleFor(1_500L, TimeUnit.MILLISECONDS)
            assertTrue(service.isInForeground)

            // Once the grace period elapses while still paused, it detaches from foreground.
            mainLooper.idleFor(TtsPlaybackService.PAUSE_DETACH_DELAY_MS, TimeUnit.MILLISECONDS)
            assertFalse(service.isInForeground)
        } finally {
            TtsNotificationBridge.dismiss(app)
            controller.destroy()
            mainLooper.idle()
        }

        // When no service is running yet, starting playback requests TtsPlaybackService even without POST_NOTIFICATIONS.
        Shadows.shadowOf(app).clearStartedServices()
        try {
            TtsNotificationBridge.syncPlayback(
                context = app,
                enabled = false,
                playing = true,
                book = "Livro Teste",
                chapter = "Cap 3",
                forceNotify = true
            )
            val started = Shadows.shadowOf(app).nextStartedService
            assertNotNull(started)
            assertEquals(TtsPlaybackService::class.java.name, started.component?.className)
            assertTrue(started.getBooleanExtra(TtsPlaybackService.EXTRA_STARTED_FOREGROUND, false))
        } finally {
            TtsNotificationBridge.dismiss(app)
            mainLooper.idle()
        }
    }

    @Test
    fun `download notification bridge preload cancel does not cancel active downloads`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        var downloadCancelled = 0
        var preloadCancelled = 0
        try {
            DownloadNotificationBridge.updateTask(
                context = context,
                taskId = "dl_test_1",
                title = "Baixando voz",
                detail = "50%",
                progress = 0.5f,
                forceNotify = true,
                onCancel = { downloadCancelled++ }
            )
            DownloadNotificationBridge.updatePreloadProgress(
                context = context,
                chapterTitle = "Capítulo 4",
                completed = 2,
                total = 8,
                isNextChapter = false,
                forceNotify = true,
                onCancel = { preloadCancelled++ }
            )
            assertEquals(
                ChapterPreloadProgress("Capítulo 4", 2, 8, false),
                DownloadNotificationBridge.preloadProgress.value
            )

            DownloadNotificationBridge.cancelPreload(context)
            assertEquals(1, preloadCancelled)
            assertEquals(0, downloadCancelled)
            assertNull(DownloadNotificationBridge.preloadProgress.value)
            assertTrue(DownloadNotificationBridge.activeTasks.value.any { it.id == "dl_test_1" })

            DownloadNotificationBridge.updatePreloadProgress(
                context = context,
                chapterTitle = "Capítulo 5",
                completed = 3,
                total = 3,
                isNextChapter = true,
                forceNotify = true
            )
            DownloadNotificationBridge.finishPreloadProgress(
                context = context,
                chapterTitle = "Capítulo 5",
                completed = 3,
                total = 3,
                showCompletedNotice = true,
                isNextChapter = true
            )
            assertNull(DownloadNotificationBridge.preloadProgress.value)
        } finally {
            DownloadNotificationBridge.finishPreloadProgress(context)
            DownloadNotificationBridge.completeTask(context, "dl_test_1")
        }
    }
}

