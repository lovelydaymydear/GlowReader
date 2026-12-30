package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey
import org.json.JSONArray
import org.json.JSONObject

@Entity(tableName = "books")
data class BookEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String,
    val format: String, // EPUB, PDF, MOBI, TXT, WEB
    val localFilePath: String? = null,
    val coverColorHex: String = "#1B2238",
    val coverImagePath: String? = null,
    val sourceUrl: String? = null,
    val collectionTag: String = "Todos",
    val totalChapters: Int = 1,
    val currentChapterIndex: Int = 0,
    val currentCharOffset: Int = 0,
    val progressPercent: Double = 0.0,
    val pdfReflowEnabled: Boolean = true,
    val isOfflineAvailable: Boolean = true,
    val autoUpdateChapters: Boolean = false,
    val lastCheckedAtMillis: Long = 0L,
    val newChaptersCount: Int = 0,
    val lastReadAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "chapters")
data class ChapterEntity(
    @PrimaryKey val id: String, // "${bookId}_$chapterIndex"
    val bookId: String,
    val chapterIndex: Int,
    val title: String,
    val contentText: String,
    val sourceUrl: String? = null,
    val headingsJson: String? = null,
    val translatedText: String? = null,
    val translatedLanguage: String? = null,
    val aiSummary: String? = null,
    val aiKeyPointsJson: String? = null,
    val audioFilePath: String? = null,
    val wordTimingsJson: String? = null,
    val mediaBlocksJson: String? = null,
    val pdfWordBoxesJson: String? = null,
    val pdfPageIndex: Int = -1
)

data class ChapterAudioRef(
    val id: String,
    val bookId: String,
    val audioFilePath: String?
)

data class ChapterHeading(
    val title: String,
    val charOffset: Int,
    val level: Int = 2
)

enum class ChapterMediaType { IMAGE, TABLE, FIGURE }

data class ChapterMediaBlock(
    val id: String,
    val type: ChapterMediaType,
    val anchorCharStart: Int,
    val anchorCharEnd: Int,
    val localImagePath: String? = null,
    val caption: String = "",
    val altText: String = "",
    val aiDescription: String? = null,
    val tableHeaders: List<String> = emptyList(),
    val tableRows: List<List<String>> = emptyList()
)

data class PdfWordBox(
    val text: String,
    val leftNorm: Float,
    val topNorm: Float,
    val rightNorm: Float,
    val bottomNorm: Float,
    val chapterCharStart: Int,
    val chapterCharEnd: Int,
    val calibrated: Boolean = true,
    val needsOcrUpgrade: Boolean = false
)

fun encodeChapterMediaBlocksJson(blocks: List<ChapterMediaBlock>): String? {
    if (blocks.isEmpty()) return null
    val arr = JSONArray()
    blocks.forEach { b ->
        arr.put(
            JSONObject().apply {
                put("id", b.id)
                put("type", b.type.name)
                put("anchorCharStart", b.anchorCharStart)
                put("anchorCharEnd", b.anchorCharEnd)
                if (!b.localImagePath.isNullOrBlank()) put("localImagePath", b.localImagePath)
                put("caption", b.caption)
                put("altText", b.altText)
                if (!b.aiDescription.isNullOrBlank()) put("aiDescription", b.aiDescription)
                if (b.tableHeaders.isNotEmpty()) {
                    put("tableHeaders", JSONArray(b.tableHeaders))
                }
                if (b.tableRows.isNotEmpty()) {
                    val rowsArr = JSONArray()
                    b.tableRows.forEach { row -> rowsArr.put(JSONArray(row)) }
                    put("tableRows", rowsArr)
                }
            }
        )
    }
    return arr.toString()
}

fun parseChapterMediaBlocksJson(raw: String?): List<ChapterMediaBlock> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val id = obj.optString("id").ifBlank { "media_$i" }
                val type = ChapterMediaType.entries.firstOrNull {
                    it.name == obj.optString("type")
                } ?: ChapterMediaType.IMAGE
                val headersArr = obj.optJSONArray("tableHeaders")
                val headers = buildList {
                    if (headersArr != null) {
                        for (h in 0 until headersArr.length()) {
                            add(headersArr.optString(h))
                        }
                    }
                }
                val rowsArr = obj.optJSONArray("tableRows")
                val rows = buildList {
                    if (rowsArr != null) {
                        for (r in 0 until rowsArr.length()) {
                            val rowArr = rowsArr.optJSONArray(r) ?: continue
                            add(buildList {
                                for (c in 0 until rowArr.length()) add(rowArr.optString(c))
                            })
                        }
                    }
                }
                add(
                    ChapterMediaBlock(
                        id = id,
                        type = type,
                        anchorCharStart = obj.optInt("anchorCharStart", 0).coerceAtLeast(0),
                        anchorCharEnd = obj.optInt("anchorCharEnd", 0).coerceAtLeast(0),
                        localImagePath = obj.optString("localImagePath").takeIf { it.isNotBlank() },
                        caption = obj.optString("caption"),
                        altText = obj.optString("altText"),
                        aiDescription = obj.optString("aiDescription").takeIf { it.isNotBlank() },
                        tableHeaders = headers,
                        tableRows = rows
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}

fun encodePdfWordBoxesJson(boxes: List<PdfWordBox>): String? {
    if (boxes.isEmpty()) return null
    val arr = JSONArray()
    boxes.forEach { w ->
        arr.put(
            JSONObject().apply {
                put("t", w.text)
                put("l", Math.round(w.leftNorm * 10000.0) / 10000.0)
                put("to", Math.round(w.topNorm * 10000.0) / 10000.0)
                put("r", Math.round(w.rightNorm * 10000.0) / 10000.0)
                put("b", Math.round(w.bottomNorm * 10000.0) / 10000.0)
                put("cs", w.chapterCharStart)
                put("ce", w.chapterCharEnd)
                val calFlag = when {
                    !w.calibrated -> 0
                    w.needsOcrUpgrade -> 1
                    else -> 3
                }
                put("c", calFlag)
            }
        )
    }
    return arr.toString()
}

fun parsePdfWordBoxesJson(raw: String?): List<PdfWordBox> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val text = obj.optString("t")
                if (text.isNotEmpty()) {
                    val calFlag = if (obj.has("c")) obj.optInt("c", 0) else 0
                    add(
                        PdfWordBox(
                            text = text,
                            leftNorm = obj.optDouble("l", 0.0).toFloat().coerceIn(0f, 1f),
                            topNorm = obj.optDouble("to", 0.0).toFloat().coerceIn(0f, 1f),
                            rightNorm = obj.optDouble("r", 0.0).toFloat().coerceIn(0f, 1f),
                            bottomNorm = obj.optDouble("b", 0.0).toFloat().coerceIn(0f, 1f),
                            chapterCharStart = obj.optInt("cs", 0).coerceAtLeast(0),
                            chapterCharEnd = obj.optInt("ce", 0).coerceAtLeast(0),
                            calibrated = calFlag >= 1,
                            needsOcrUpgrade = calFlag < 3
                        )
                    )
                }
            }
        }
    }.getOrDefault(emptyList())
}

private fun escapeChapterHeadingJson(raw: String): String = buildString(raw.length + 8) {
    for (ch in raw) {
        when (ch) {
            '\\' -> append("\\\\")
            '"' -> append("\\\"")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
        }
    }
}

fun encodeChapterHeadingsJson(headings: List<ChapterHeading>): String? {
    if (headings.isEmpty()) return null
    return headings.joinToString(prefix = "[", postfix = "]", separator = ",") { h ->
        """{"title":"${escapeChapterHeadingJson(h.title)}","charOffset":${h.charOffset},"level":${h.level}}"""
    }
}

fun parseChapterHeadingsJson(raw: String?): List<ChapterHeading> {
    if (raw.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = JSONArray(raw)
        buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val title = obj.optString("title").trim()
                if (title.isNotEmpty()) {
                    add(
                        ChapterHeading(
                            title = title,
                            charOffset = obj.optInt("charOffset", 0).coerceAtLeast(0),
                            level = obj.optInt("level", 2).coerceIn(1, 4)
                        )
                    )
                }
            }
        }
    }.getOrDefault(emptyList())
}

@Entity(tableName = "highlights")
data class HighlightEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val bookTitle: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val startOffset: Int,
    val endOffset: Int,
    val selectedText: String,
    val noteText: String,
    val colorKey: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "bookmarks")
data class BookmarkEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val chapterIndex: Int,
    val charOffset: Int,
    val title: String,
    val snippet: String,
    val smart: Boolean = false,
    val createdAtMillis: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "reading_sessions",
    indices = [
        androidx.room.Index(value = ["dayKey"]),
        androidx.room.Index(value = ["bookId"])
    ]
)
data class ReadingSessionEntity(
    @PrimaryKey val id: String,
    val bookId: String,
    val bookTitle: String,
    val chapterIndex: Int,
    val chapterTitle: String,
    val mode: String, // "READ" or "AUDIO"
    val dayKey: String, // "YYYY-MM-DD"
    val startedAtMillis: Long,
    val endedAtMillis: Long,
    val durationSeconds: Int,
    val speechRate: Float = 1.0f,
    val chaptersCompletedDelta: Int = 0
)

fun ReadingSessionEntity.toHabitRecord(): com.example.engine.HabitSessionRecord =
    com.example.engine.HabitSessionRecord(
        id = id,
        bookId = bookId,
        bookTitle = bookTitle,
        chapterIndex = chapterIndex,
        chapterTitle = chapterTitle,
        mode = mode,
        dayKey = dayKey,
        startedAtMillis = startedAtMillis,
        endedAtMillis = endedAtMillis,
        durationSeconds = durationSeconds,
        speechRate = speechRate,
        chaptersCompletedDelta = chaptersCompletedDelta
    )

@Entity(tableName = "book_reading_meta")
data class BookReadingMetaEntity(
    @PrimaryKey val bookId: String,
    val status: String = "READING", // WANT_TO_READ, READING, PAUSED, COMPLETED
    val startedDateKey: String? = null,
    val finishedDateKey: String? = null,
    val targetFinishDateKey: String? = null,
    val avgMinutesPerChapter: Int = 12,
    val updatedAtMillis: Long = System.currentTimeMillis()
)

@Entity(tableName = "reading_reminders")
data class ReadingReminderEntity(
    @PrimaryKey val id: String,
    val title: String,
    val bookId: String? = null,
    val bookTitle: String? = null,
    val hour: Int = 20,
    val minute: Int = 0,
    val daysMask: Int = 0b1111111, // Mon=1..Sun=64; 0 = one-time date
    val oneTimeDateKey: String? = null,
    val autoStartAudio: Boolean = true,
    val enabled: Boolean = true,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val updatedAtMillis: Long = System.currentTimeMillis()
)

fun ReadingReminderEntity.toHabitSpec(): com.example.engine.HabitReminderSpec =
    com.example.engine.HabitReminderSpec(
        id = id,
        title = title,
        bookId = bookId,
        hour = hour,
        minute = minute,
        daysMask = daysMask,
        oneTimeDateKey = oneTimeDateKey,
        enabled = enabled
    )

@Entity(
    tableName = "vocab_cards",
    indices = [
        androidx.room.Index(value = ["status"]),
        androidx.room.Index(value = ["dueAtMillis"]),
        androidx.room.Index(value = ["sourceBookId"])
    ]
)
data class VocabCardEntity(
    @PrimaryKey val id: String,
    val term: String,
    val translation: String = "",
    val contextSentence: String = "",
    val translatedContext: String = "",
    val grammarNote: String = "",
    val language: String = "Inglês",
    val sourceBookId: String? = null,
    val sourceBookTitle: String? = null,
    val sourceChapterIndex: Int = 0,
    val status: String = "LEARNING", // LEARNING, REVIEWING, MASTERED
    val easeFactor: Float = 2.5f,
    val intervalDays: Int = 0,
    val repetitions: Int = 0,
    val dueAtMillis: Long = System.currentTimeMillis(),
    val lastReviewedAtMillis: Long? = null,
    val createdAtMillis: Long = System.currentTimeMillis()
)
