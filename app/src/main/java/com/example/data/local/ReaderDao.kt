package com.example.data.local

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

@Dao
interface ReaderDao {

    @Query("SELECT * FROM books ORDER BY lastReadAtMillis DESC")
    fun observeBooks(): Flow<List<BookEntity>>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    fun observeBook(bookId: String): Flow<BookEntity?>

    @Query("SELECT * FROM books WHERE id = :bookId LIMIT 1")
    suspend fun getBookById(bookId: String): BookEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBook(book: BookEntity)

    @Query("UPDATE books SET currentChapterIndex = :chapterIndex, currentCharOffset = :charOffset, progressPercent = :progress, lastReadAtMillis = :timestamp WHERE id = :bookId")
    suspend fun updateProgress(
        bookId: String,
        chapterIndex: Int,
        charOffset: Int,
        progress: Double,
        timestamp: Long
    )

    @Query("UPDATE books SET pdfReflowEnabled = :reflow WHERE id = :bookId")
    suspend fun updatePdfReflowMode(bookId: String, reflow: Boolean)

    @Query("UPDATE books SET collectionTag = :tag WHERE id = :bookId")
    suspend fun updateCollectionTag(bookId: String, tag: String)

    @Query("UPDATE books SET title = :title, author = :author, collectionTag = :collectionTag, coverColorHex = :coverColorHex WHERE id = :bookId")
    suspend fun updateBookDetails(
        bookId: String,
        title: String,
        author: String,
        collectionTag: String,
        coverColorHex: String
    )

    @Query("UPDATE books SET coverImagePath = :coverImagePath, coverColorHex = :coverColorHex WHERE id = :bookId")
    suspend fun updateBookCover(
        bookId: String,
        coverImagePath: String?,
        coverColorHex: String
    )

    @Query("UPDATE books SET localFilePath = :localFilePath WHERE id = :bookId")
    suspend fun updateBookLocalFilePath(
        bookId: String,
        localFilePath: String
    )

    @Query("UPDATE books SET autoUpdateChapters = :enabled WHERE id = :bookId")
    suspend fun updateAutoUpdateChapters(bookId: String, enabled: Boolean)

    @Query("UPDATE books SET totalChapters = :totalChapters, newChaptersCount = :newChaptersCount, lastCheckedAtMillis = :lastCheckedAtMillis WHERE id = :bookId")
    suspend fun updateNewChaptersInfo(
        bookId: String,
        totalChapters: Int,
        newChaptersCount: Int,
        lastCheckedAtMillis: Long
    )

    @Query("UPDATE books SET newChaptersCount = 0 WHERE id = :bookId")
    suspend fun clearNewChaptersBadge(bookId: String)

    @Query("DELETE FROM books WHERE id = :bookId")
    suspend fun deleteBookById(bookId: String)

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC")
    fun observeChapters(bookId: String): Flow<List<ChapterEntity>>

    @Query(
        "SELECT COUNT(*) * 1000003 + " +
            "COALESCE(SUM(LENGTH(contentText)), 0) + " +
            "COALESCE(SUM(LENGTH(COALESCE(translatedText, ''))), 0) + " +
            "COALESCE(SUM(LENGTH(COALESCE(pdfWordBoxesJson, ''))), 0) + " +
            "COALESCE(SUM(LENGTH(COALESCE(audioFilePath, ''))), 0) * 31 + " +
            "COALESCE(SUM(LENGTH(COALESCE(wordTimingsJson, ''))), 0) * 7 + " +
            "COALESCE(SUM(CASE WHEN audioFilePath IS NOT NULL AND audioFilePath != '' THEN 997 ELSE 0 END), 0) " +
            "FROM chapters WHERE bookId = :bookId"
    )
    fun observeChapterChangeToken(bookId: String): Flow<Long>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC LIMIT :limit OFFSET :offset")
    suspend fun getChaptersPage(bookId: String, limit: Int, offset: Int): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC")
    suspend fun getChaptersForBook(bookId: String): List<ChapterEntity>

    @Query("SELECT COUNT(*) FROM chapters WHERE bookId = :bookId")
    suspend fun getChapterCountForBook(bookId: String): Int

    @Query(
        "SELECT id, bookId, chapterIndex, title, SUBSTR(contentText, 1, 200000) AS contentText, " +
            "sourceUrl, headingsJson, NULL AS translatedText, translatedLanguage, aiSummary, " +
            "NULL AS aiKeyPointsJson, audioFilePath, NULL AS wordTimingsJson, NULL AS mediaBlocksJson, " +
            "NULL AS pdfWordBoxesJson, pdfPageIndex " +
            "FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC LIMIT 1 OFFSET :offset"
    )
    suspend fun getChapterTruncatedFallback(bookId: String, offset: Int): ChapterEntity?

    suspend fun getChaptersForBookSafe(bookId: String, pageSize: Int = 40): List<ChapterEntity> {
        val totalCount = runCatching { getChapterCountForBook(bookId) }.getOrDefault(0)
        if (totalCount <= 0) return emptyList()
        val all = mutableListOf<ChapterEntity>()
        var offset = 0
        var currentBatchSize = pageSize.coerceAtLeast(1)
        while (offset < totalCount) {
            val batch = try {
                getChaptersPage(bookId, currentBatchSize, offset)
            } catch (_: Exception) {
                if (currentBatchSize > 1) {
                    currentBatchSize = (currentBatchSize / 2).coerceAtLeast(1)
                    continue
                }
                val fallback = runCatching { getChapterTruncatedFallback(bookId, offset) }.getOrNull()
                if (fallback != null) {
                    listOf(fallback)
                } else {
                    offset++
                    continue
                }
            }
            if (batch.isEmpty()) break
            all.addAll(batch)
            offset += batch.size
            if (currentBatchSize < pageSize && batch.size == currentBatchSize) {
                currentBatchSize = (currentBatchSize * 2).coerceAtMost(pageSize)
            }
        }
        return all
    }

    @Query("SELECT * FROM chapters WHERE id = :chapterId LIMIT 1")
    suspend fun getChapterById(chapterId: String): ChapterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapters(chapters: List<ChapterEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapter(chapter: ChapterEntity)

    @Query("UPDATE chapters SET audioFilePath = :audioPath, wordTimingsJson = :timingsJson WHERE id = :chapterId")
    suspend fun updateChapterAudio(chapterId: String, audioPath: String?, timingsJson: String?)

    @Query("UPDATE chapters SET audioFilePath = NULL, wordTimingsJson = NULL WHERE bookId = :bookId")
    suspend fun clearAudioForBook(bookId: String)

    @Query("UPDATE chapters SET audioFilePath = NULL, wordTimingsJson = NULL")
    suspend fun clearAllChapterAudio()

    @Query("SELECT id, bookId, audioFilePath FROM chapters WHERE audioFilePath IS NOT NULL AND audioFilePath != ''")
    suspend fun getAllOfflineAudioRefs(): List<ChapterAudioRef>

    @Query("DELETE FROM chapters WHERE bookId = :bookId")
    suspend fun deleteChaptersForBook(bookId: String)

    @Query("SELECT * FROM highlights ORDER BY createdAtMillis DESC")
    fun observeAllHighlights(): Flow<List<HighlightEntity>>

    @Query("SELECT * FROM highlights WHERE bookId = :bookId ORDER BY chapterIndex ASC, startOffset ASC")
    fun observeBookHighlights(bookId: String): Flow<List<HighlightEntity>>

    @Query("SELECT * FROM highlights WHERE bookId = :bookId AND chapterIndex = :chapterIndex ORDER BY startOffset ASC")
    fun observeChapterHighlights(bookId: String, chapterIndex: Int): Flow<List<HighlightEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertHighlight(highlight: HighlightEntity)

    @Query("DELETE FROM highlights WHERE id = :highlightId")
    suspend fun deleteHighlightById(highlightId: String)

    @Query("DELETE FROM highlights WHERE bookId = :bookId")
    suspend fun deleteHighlightsForBook(bookId: String)

    @Query("SELECT * FROM bookmarks ORDER BY createdAtMillis DESC")
    fun observeAllBookmarks(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE bookId = :bookId ORDER BY chapterIndex ASC, charOffset ASC")
    fun observeBookBookmarks(bookId: String): Flow<List<BookmarkEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :bookmarkId")
    suspend fun deleteBookmarkById(bookmarkId: String)

    @Query("DELETE FROM bookmarks WHERE bookId = :bookId")
    suspend fun deleteBookmarksForBook(bookId: String)

    // --- Reading History, Calendar, Goals & Reminders ---

    @Query("SELECT * FROM reading_sessions ORDER BY endedAtMillis DESC")
    fun observeAllReadingSessions(): Flow<List<ReadingSessionEntity>>

    @Query("SELECT * FROM reading_sessions ORDER BY endedAtMillis DESC LIMIT 1")
    suspend fun getRecentReadingSession(): ReadingSessionEntity?

    @Query("SELECT * FROM reading_sessions WHERE id = :sessionId LIMIT 1")
    suspend fun getReadingSessionById(sessionId: String): ReadingSessionEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadingSession(session: ReadingSessionEntity)

    @Query("DELETE FROM reading_sessions WHERE id = :sessionId")
    suspend fun deleteReadingSessionById(sessionId: String)

    @Query("SELECT * FROM book_reading_meta ORDER BY updatedAtMillis DESC")
    fun observeAllBookReadingMeta(): Flow<List<BookReadingMetaEntity>>

    @Query("SELECT * FROM book_reading_meta WHERE bookId = :bookId LIMIT 1")
    suspend fun getBookReadingMeta(bookId: String): BookReadingMetaEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertBookReadingMeta(meta: BookReadingMetaEntity)

    @Query("DELETE FROM book_reading_meta WHERE bookId = :bookId")
    suspend fun deleteBookReadingMetaById(bookId: String)

    @Query("SELECT * FROM reading_reminders ORDER BY enabled DESC, hour ASC, minute ASC")
    fun observeAllReadingReminders(): Flow<List<ReadingReminderEntity>>

    @Query("SELECT * FROM reading_reminders WHERE enabled = 1")
    suspend fun getAllEnabledReadingReminders(): List<ReadingReminderEntity>

    @Query("SELECT * FROM reading_reminders WHERE id = :reminderId LIMIT 1")
    suspend fun getReadingReminderById(reminderId: String): ReadingReminderEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertReadingReminder(reminder: ReadingReminderEntity)

    @Query("UPDATE reading_reminders SET enabled = :enabled, updatedAtMillis = :updatedAtMillis WHERE id = :reminderId")
    suspend fun setReadingReminderEnabled(reminderId: String, enabled: Boolean, updatedAtMillis: Long)

    @Query("DELETE FROM reading_reminders WHERE id = :reminderId")
    suspend fun deleteReadingReminderById(reminderId: String)

    // --- Language Learning Vocabulary & SRS Flashcards ---

    @Query("SELECT * FROM vocab_cards ORDER BY dueAtMillis ASC, createdAtMillis DESC")
    fun observeAllVocabCards(): Flow<List<VocabCardEntity>>

    @Query("SELECT * FROM vocab_cards WHERE dueAtMillis <= :nowMillis ORDER BY dueAtMillis ASC")
    suspend fun getDueVocabCards(nowMillis: Long): List<VocabCardEntity>

    @Query("SELECT * FROM vocab_cards WHERE LOWER(term) = LOWER(:term) LIMIT 1")
    suspend fun findVocabCardByTerm(term: String): VocabCardEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertVocabCard(card: VocabCardEntity)

    @Query("DELETE FROM vocab_cards WHERE id = :cardId")
    suspend fun deleteVocabCardById(cardId: String)
}

@Database(
    entities = [
        BookEntity::class,
        ChapterEntity::class,
        HighlightEntity::class,
        BookmarkEntity::class,
        ReadingSessionEntity::class,
        BookReadingMetaEntity::class,
        ReadingReminderEntity::class,
        VocabCardEntity::class
    ],
    version = 5,
    exportSchema = false
)
abstract class LuminaDatabase : RoomDatabase() {
    abstract fun readerDao(): ReaderDao

    companion object {
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE books ADD COLUMN coverImagePath TEXT")
                db.execSQL("ALTER TABLE books ADD COLUMN autoUpdateChapters INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE books ADD COLUMN lastCheckedAtMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE books ADD COLUMN newChaptersCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE chapters ADD COLUMN sourceUrl TEXT")
                db.execSQL("ALTER TABLE chapters ADD COLUMN headingsJson TEXT")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chapters ADD COLUMN mediaBlocksJson TEXT")
                db.execSQL("ALTER TABLE chapters ADD COLUMN pdfWordBoxesJson TEXT")
                db.execSQL("ALTER TABLE chapters ADD COLUMN pdfPageIndex INTEGER NOT NULL DEFAULT -1")
            }
        }

        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS reading_sessions (
                        id TEXT NOT NULL PRIMARY KEY,
                        bookId TEXT NOT NULL,
                        bookTitle TEXT NOT NULL,
                        chapterIndex INTEGER NOT NULL,
                        chapterTitle TEXT NOT NULL,
                        mode TEXT NOT NULL,
                        dayKey TEXT NOT NULL,
                        startedAtMillis INTEGER NOT NULL,
                        endedAtMillis INTEGER NOT NULL,
                        durationSeconds INTEGER NOT NULL,
                        speechRate REAL NOT NULL DEFAULT 1.0,
                        chaptersCompletedDelta INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_reading_sessions_dayKey ON reading_sessions(dayKey)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_reading_sessions_bookId ON reading_sessions(bookId)")
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS book_reading_meta (
                        bookId TEXT NOT NULL PRIMARY KEY,
                        status TEXT NOT NULL DEFAULT 'READING',
                        startedDateKey TEXT,
                        finishedDateKey TEXT,
                        targetFinishDateKey TEXT,
                        avgMinutesPerChapter INTEGER NOT NULL DEFAULT 12,
                        updatedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS reading_reminders (
                        id TEXT NOT NULL PRIMARY KEY,
                        title TEXT NOT NULL,
                        bookId TEXT,
                        bookTitle TEXT,
                        hour INTEGER NOT NULL DEFAULT 20,
                        minute INTEGER NOT NULL DEFAULT 0,
                        daysMask INTEGER NOT NULL DEFAULT 127,
                        oneTimeDateKey TEXT,
                        autoStartAudio INTEGER NOT NULL DEFAULT 1,
                        enabled INTEGER NOT NULL DEFAULT 1,
                        createdAtMillis INTEGER NOT NULL,
                        updatedAtMillis INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS vocab_cards (
                        id TEXT NOT NULL PRIMARY KEY,
                        term TEXT NOT NULL,
                        translation TEXT NOT NULL DEFAULT '',
                        contextSentence TEXT NOT NULL DEFAULT '',
                        translatedContext TEXT NOT NULL DEFAULT '',
                        grammarNote TEXT NOT NULL DEFAULT '',
                        language TEXT NOT NULL DEFAULT 'Inglês',
                        sourceBookId TEXT,
                        sourceBookTitle TEXT,
                        sourceChapterIndex INTEGER NOT NULL DEFAULT 0,
                        status TEXT NOT NULL DEFAULT 'LEARNING',
                        easeFactor REAL NOT NULL DEFAULT 2.5,
                        intervalDays INTEGER NOT NULL DEFAULT 0,
                        repetitions INTEGER NOT NULL DEFAULT 0,
                        dueAtMillis INTEGER NOT NULL DEFAULT 0,
                        lastReviewedAtMillis INTEGER,
                        createdAtMillis INTEGER NOT NULL DEFAULT 0
                    )
                    """.trimIndent()
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS index_vocab_cards_status ON vocab_cards(status)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_vocab_cards_dueAtMillis ON vocab_cards(dueAtMillis)")
                db.execSQL("CREATE INDEX IF NOT EXISTS index_vocab_cards_sourceBookId ON vocab_cards(sourceBookId)")
            }
        }

        @Volatile
        private var INSTANCE: LuminaDatabase? = null

        fun getInstance(context: Context): LuminaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LuminaDatabase::class.java,
                    "lumina_leitor_offline.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .fallbackToDestructiveMigrationOnDowngrade(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
