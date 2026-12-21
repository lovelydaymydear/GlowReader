package com.example.engine

import com.example.data.local.BookReadingMetaEntity
import com.example.data.local.BookmarkEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.ReadingReminderEntity
import com.example.data.local.ReadingSessionEntity
import org.json.JSONArray
import org.json.JSONObject

data class LocalBackupGoalSettings(
    val dailyGoalMinutes: Int,
    val dailyGoalChapters: Int,
    val goalUnit: String,
    val restDaysMask: Int,
    val restDateKeys: Set<String>,
    val annualGoalBooks: Int
)

data class LocalBackupPayload(
    val version: Int = CURRENT_VERSION,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val sessions: List<ReadingSessionEntity> = emptyList(),
    val bookMeta: List<BookReadingMetaEntity> = emptyList(),
    val reminders: List<ReadingReminderEntity> = emptyList(),
    val highlights: List<HighlightEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val goalSettings: LocalBackupGoalSettings? = null
) {
    companion object {
        const val CURRENT_VERSION = 1
    }
}

object LocalBackupEngine {

    fun encodeToJson(payload: LocalBackupPayload): String {
        val root = JSONObject()
        root.put("app", "GlowReader")
        root.put("version", payload.version)
        root.put("exportedAtMillis", payload.exportedAtMillis)

        payload.goalSettings?.let { g ->
            root.put(
                "goalSettings",
                JSONObject().apply {
                    put("dailyGoalMinutes", g.dailyGoalMinutes.coerceIn(5, 360))
                    put("dailyGoalChapters", g.dailyGoalChapters.coerceIn(1, 30))
                    put("goalUnit", if (g.goalUnit.equals("CHAPTERS", ignoreCase = true)) "CHAPTERS" else "MINUTES")
                    put("restDaysMask", g.restDaysMask and 0b1111111)
                    put("restDateKeys", JSONArray(g.restDateKeys.sorted()))
                    put("annualGoalBooks", g.annualGoalBooks.coerceIn(1, 365))
                }
            )
        }

        val sessionsArr = JSONArray()
        payload.sessions.forEach { s ->
            sessionsArr.put(
                JSONObject().apply {
                    put("id", s.id)
                    put("bookId", s.bookId)
                    put("bookTitle", s.bookTitle)
                    put("chapterIndex", s.chapterIndex)
                    put("chapterTitle", s.chapterTitle)
                    put("mode", s.mode)
                    put("dayKey", s.dayKey)
                    put("startedAtMillis", s.startedAtMillis)
                    put("endedAtMillis", s.endedAtMillis)
                    put("durationSeconds", s.durationSeconds)
                    put("speechRate", s.speechRate.toDouble())
                    put("chaptersCompletedDelta", s.chaptersCompletedDelta)
                }
            )
        }
        root.put("sessions", sessionsArr)

        val metaArr = JSONArray()
        payload.bookMeta.forEach { m ->
            metaArr.put(
                JSONObject().apply {
                    put("bookId", m.bookId)
                    put("status", m.status)
                    if (!m.startedDateKey.isNullOrBlank()) put("startedDateKey", m.startedDateKey)
                    if (!m.finishedDateKey.isNullOrBlank()) put("finishedDateKey", m.finishedDateKey)
                    if (!m.targetFinishDateKey.isNullOrBlank()) put("targetFinishDateKey", m.targetFinishDateKey)
                    put("avgMinutesPerChapter", m.avgMinutesPerChapter)
                    put("updatedAtMillis", m.updatedAtMillis)
                }
            )
        }
        root.put("bookMeta", metaArr)

        val remArr = JSONArray()
        payload.reminders.forEach { r ->
            remArr.put(
                JSONObject().apply {
                    put("id", r.id)
                    put("title", r.title)
                    if (!r.bookId.isNullOrBlank()) put("bookId", r.bookId)
                    if (!r.bookTitle.isNullOrBlank()) put("bookTitle", r.bookTitle)
                    put("hour", r.hour)
                    put("minute", r.minute)
                    put("daysMask", r.daysMask)
                    if (!r.oneTimeDateKey.isNullOrBlank()) put("oneTimeDateKey", r.oneTimeDateKey)
                    put("autoStartAudio", r.autoStartAudio)
                    put("enabled", r.enabled)
                    put("createdAtMillis", r.createdAtMillis)
                    put("updatedAtMillis", r.updatedAtMillis)
                }
            )
        }
        root.put("reminders", remArr)

        val hlArr = JSONArray()
        payload.highlights.forEach { h ->
            hlArr.put(
                JSONObject().apply {
                    put("id", h.id)
                    put("bookId", h.bookId)
                    put("bookTitle", h.bookTitle)
                    put("chapterIndex", h.chapterIndex)
                    put("chapterTitle", h.chapterTitle)
                    put("startOffset", h.startOffset)
                    put("endOffset", h.endOffset)
                    put("selectedText", h.selectedText)
                    put("noteText", h.noteText)
                    put("colorKey", h.colorKey)
                    put("createdAtMillis", h.createdAtMillis)
                }
            )
        }
        root.put("highlights", hlArr)

        val bmArr = JSONArray()
        payload.bookmarks.forEach { b ->
            bmArr.put(
                JSONObject().apply {
                    put("id", b.id)
                    put("bookId", b.bookId)
                    put("chapterIndex", b.chapterIndex)
                    put("charOffset", b.charOffset)
                    put("title", b.title)
                    put("snippet", b.snippet)
                    put("smart", b.smart)
                    put("createdAtMillis", b.createdAtMillis)
                }
            )
        }
        root.put("bookmarks", bmArr)

        return root.toString(2)
    }

    fun decodeFromJson(rawJson: String): Result<LocalBackupPayload> = runCatching {
        val trimmed = rawJson.trim()
        require(trimmed.isNotEmpty()) { "Arquivo de backup vazio." }
        val root = JSONObject(trimmed)
        val version = root.optInt("version", 1)
        require(version in 1..10) { "Versão de backup não suportada ($version)." }

        val goalSettings = root.optJSONObject("goalSettings")?.let { g ->
            val restArr = g.optJSONArray("restDateKeys")
            val restSet = buildSet {
                if (restArr != null) {
                    for (i in 0 until restArr.length()) {
                        val key = restArr.optString(i).trim()
                        if (ReadingHabitEngine.parseDayKey(key) != null) add(key)
                    }
                }
            }
            LocalBackupGoalSettings(
                dailyGoalMinutes = g.optInt("dailyGoalMinutes", 20).coerceIn(5, 360),
                dailyGoalChapters = g.optInt("dailyGoalChapters", 1).coerceIn(1, 30),
                goalUnit = if (g.optString("goalUnit").equals("CHAPTERS", ignoreCase = true)) "CHAPTERS" else "MINUTES",
                restDaysMask = g.optInt("restDaysMask", 0) and 0b1111111,
                restDateKeys = restSet,
                annualGoalBooks = g.optInt("annualGoalBooks", 12).coerceIn(1, 365)
            )
        }

        val sessions = buildList {
            val arr = root.optJSONArray("sessions") ?: return@buildList
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").trim()
                val dayKey = o.optString("dayKey").trim()
                if (id.isEmpty() || ReadingHabitEngine.parseDayKey(dayKey) == null) continue
                val mode = if (o.optString("mode").equals("AUDIO", ignoreCase = true)) "AUDIO" else "READ"
                val started = o.optLong("startedAtMillis", 0L).coerceAtLeast(0L)
                val ended = o.optLong("endedAtMillis", started).coerceAtLeast(started)
                add(
                    ReadingSessionEntity(
                        id = id,
                        bookId = o.optString("bookId").trim().ifBlank { "manual" },
                        bookTitle = o.optString("bookTitle").trim().ifBlank { "Livro" },
                        chapterIndex = o.optInt("chapterIndex", 0).coerceAtLeast(0),
                        chapterTitle = o.optString("chapterTitle"),
                        mode = mode,
                        dayKey = dayKey,
                        startedAtMillis = started,
                        endedAtMillis = ended,
                        durationSeconds = o.optInt("durationSeconds", 0).coerceIn(0, 86400),
                        speechRate = o.optDouble("speechRate", 1.0).toFloat().coerceIn(0.5f, 3.0f),
                        chaptersCompletedDelta = o.optInt("chaptersCompletedDelta", 0).coerceIn(0, 500)
                    )
                )
            }
        }

        val bookMeta = buildList {
            val arr = root.optJSONArray("bookMeta") ?: return@buildList
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val bookId = o.optString("bookId").trim()
                if (bookId.isEmpty()) continue
                add(
                    BookReadingMetaEntity(
                        bookId = bookId,
                        status = BookReadingStatus.fromCode(o.optString("status")).code,
                        startedDateKey = o.optString("startedDateKey").takeIf { ReadingHabitEngine.parseDayKey(it) != null },
                        finishedDateKey = o.optString("finishedDateKey").takeIf { ReadingHabitEngine.parseDayKey(it) != null },
                        targetFinishDateKey = o.optString("targetFinishDateKey").takeIf { ReadingHabitEngine.parseDayKey(it) != null },
                        avgMinutesPerChapter = o.optInt("avgMinutesPerChapter", 12).coerceIn(3, 180),
                        updatedAtMillis = o.optLong("updatedAtMillis", System.currentTimeMillis())
                    )
                )
            }
        }

        val reminders = buildList {
            val arr = root.optJSONArray("reminders") ?: return@buildList
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").trim()
                if (id.isEmpty()) continue
                add(
                    ReadingReminderEntity(
                        id = id,
                        title = o.optString("title").trim().ifBlank { "Hora de ler" },
                        bookId = o.optString("bookId").takeIf { it.isNotBlank() },
                        bookTitle = o.optString("bookTitle").takeIf { it.isNotBlank() },
                        hour = o.optInt("hour", 20).coerceIn(0, 23),
                        minute = o.optInt("minute", 0).coerceIn(0, 59),
                        daysMask = o.optInt("daysMask", 127) and 0b1111111,
                        oneTimeDateKey = o.optString("oneTimeDateKey").takeIf { ReadingHabitEngine.parseDayKey(it) != null },
                        autoStartAudio = o.optBoolean("autoStartAudio", true),
                        enabled = o.optBoolean("enabled", true),
                        createdAtMillis = o.optLong("createdAtMillis", System.currentTimeMillis()),
                        updatedAtMillis = o.optLong("updatedAtMillis", System.currentTimeMillis())
                    )
                )
            }
        }

        val highlights = buildList {
            val arr = root.optJSONArray("highlights") ?: return@buildList
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").trim()
                val bookId = o.optString("bookId").trim()
                if (id.isEmpty() || bookId.isEmpty()) continue
                val start = o.optInt("startOffset", 0).coerceAtLeast(0)
                val end = o.optInt("endOffset", start).coerceAtLeast(start)
                add(
                    HighlightEntity(
                        id = id,
                        bookId = bookId,
                        bookTitle = o.optString("bookTitle").trim().ifBlank { "Livro" },
                        chapterIndex = o.optInt("chapterIndex", 0).coerceAtLeast(0),
                        chapterTitle = o.optString("chapterTitle"),
                        startOffset = start,
                        endOffset = end,
                        selectedText = o.optString("selectedText"),
                        noteText = o.optString("noteText"),
                        colorKey = o.optString("colorKey").ifBlank { "AMBER" },
                        createdAtMillis = o.optLong("createdAtMillis", System.currentTimeMillis())
                    )
                )
            }
        }

        val bookmarks = buildList {
            val arr = root.optJSONArray("bookmarks") ?: return@buildList
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").trim()
                val bookId = o.optString("bookId").trim()
                if (id.isEmpty() || bookId.isEmpty()) continue
                add(
                    BookmarkEntity(
                        id = id,
                        bookId = bookId,
                        chapterIndex = o.optInt("chapterIndex", 0).coerceAtLeast(0),
                        charOffset = o.optInt("charOffset", 0).coerceAtLeast(0),
                        title = o.optString("title").trim().ifBlank { "Marcador" },
                        snippet = o.optString("snippet"),
                        smart = o.optBoolean("smart", false),
                        createdAtMillis = o.optLong("createdAtMillis", System.currentTimeMillis())
                    )
                )
            }
        }

        LocalBackupPayload(
            version = version,
            exportedAtMillis = root.optLong("exportedAtMillis", System.currentTimeMillis()),
            sessions = sessions,
            bookMeta = bookMeta,
            reminders = reminders,
            highlights = highlights,
            bookmarks = bookmarks,
            goalSettings = goalSettings
        )
    }
}
