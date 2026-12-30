package com.example.data.remote

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

@Keep
@IgnoreExtraProperties
data class CloudBook(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val author: String = "",
    val format: String = "EPUB",
    val totalChapters: Long = 1L,
    val currentChapterIndex: Long = 0L,
    val currentCharOffset: Long = 0L,
    val progressPercent: Double = 0.0,
    val coverColorHex: String = "#1B2238",
    val sourceUrl: String? = null,
    val collectionTag: String = "Todos",
    @ServerTimestamp val lastReadAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudHighlight(
    @DocumentId val id: String = "",
    val userId: String = "",
    val bookId: String = "",
    val bookTitle: String = "",
    val chapterIndex: Long = 0L,
    val chapterTitle: String = "",
    val startOffset: Long = 0L,
    val endOffset: Long = 0L,
    val selectedText: String = "",
    val noteText: String = "",
    val colorKey: String = "AMBER",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudBookmark(
    @DocumentId val id: String = "",
    val userId: String = "",
    val bookId: String = "",
    val chapterIndex: Long = 0L,
    val charOffset: Long = 0L,
    val title: String = "",
    val snippet: String = "",
    val smart: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudReadingSession(
    @DocumentId val id: String = "",
    val userId: String = "",
    val bookId: String = "",
    val bookTitle: String = "",
    val chapterIndex: Long = 0L,
    val chapterTitle: String = "",
    val mode: String = "READ",
    val dayKey: String = "",
    val startedAtMillis: Long = 0L,
    val endedAtMillis: Long = 0L,
    val durationSeconds: Long = 0L,
    val speechRate: Double = 1.0,
    val chaptersCompletedDelta: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudBookReadingMeta(
    @DocumentId val id: String = "",
    val userId: String = "",
    val bookId: String = "",
    val status: String = "READING",
    val startedDateKey: String? = null,
    val finishedDateKey: String? = null,
    val targetFinishDateKey: String? = null,
    val avgMinutesPerChapter: Long = 12L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudReadingReminder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val title: String = "",
    val bookId: String? = null,
    val bookTitle: String? = null,
    val hour: Long = 20L,
    val minute: Long = 0L,
    val daysMask: Long = 127L,
    val oneTimeDateKey: String? = null,
    val autoStartAudio: Boolean = true,
    val enabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class CloudAppSettings(
    @DocumentId val id: String = "default",
    val userId: String = "",
    val payloadJson: String = "",
    val schemaVersion: Long = 1L,
    val clientUpdatedAtMillis: Long = 0L,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
