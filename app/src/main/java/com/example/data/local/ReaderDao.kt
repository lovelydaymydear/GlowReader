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
            "COALESCE(SUM(LENGTH(COALESCE(pdfWordBoxesJson, ''))), 0) " +
            "FROM chapters WHERE bookId = :bookId"
    )
    fun observeChapterChangeToken(bookId: String): Flow<Long>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC LIMIT :limit OFFSET :offset")
    suspend fun getChaptersPage(bookId: String, limit: Int, offset: Int): List<ChapterEntity>

    @Query("SELECT * FROM chapters WHERE bookId = :bookId ORDER BY chapterIndex ASC")
    suspend fun getChaptersForBook(bookId: String): List<ChapterEntity>

    suspend fun getChaptersForBookSafe(bookId: String, pageSize: Int = 12): List<ChapterEntity> {
        val all = mutableListOf<ChapterEntity>()
        var offset = 0
        while (true) {
            val batch = getChaptersPage(bookId, pageSize, offset)
            if (batch.isEmpty()) break
            all.addAll(batch)
            if (batch.size < pageSize) break
            offset += batch.size
        }
        return all
    }

    @Query("SELECT * FROM chapters WHERE id = :chapterId LIMIT 1")
    suspend fun getChapterById(chapterId: String): ChapterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapters(chapters: List<ChapterEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertChapter(chapter: ChapterEntity)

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
}

@Database(
    entities = [
        BookEntity::class,
        ChapterEntity::class,
        HighlightEntity::class,
        BookmarkEntity::class
    ],
    version = 3,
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

        @Volatile
        private var INSTANCE: LuminaDatabase? = null

        fun getInstance(context: Context): LuminaDatabase {
            return INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    LuminaDatabase::class.java,
                    "lumina_leitor_offline.db"
                )
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                    .also { INSTANCE = it }
            }
        }
    }
}
