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
