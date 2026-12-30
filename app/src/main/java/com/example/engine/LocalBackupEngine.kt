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

data class LocalBackupBookProgress(
    val id: String,
    val title: String,
    val author: String,
    val format: String,
    val coverColorHex: String = "#1B2238",
    val sourceUrl: String? = null,
    val collectionTag: String = "Todos",
    val totalChapters: Int = 1,
    val currentChapterIndex: Int = 0,
    val currentCharOffset: Int = 0,
    val progressPercent: Double = 0.0,
    val lastReadAtMillis: Long = 0L
)

data class LocalBackupPayload(
    val version: Int = CURRENT_VERSION,
    val exportedAtMillis: Long = System.currentTimeMillis(),
    val books: List<LocalBackupBookProgress> = emptyList(),
    val sessions: List<ReadingSessionEntity> = emptyList(),
    val bookMeta: List<BookReadingMetaEntity> = emptyList(),
    val reminders: List<ReadingReminderEntity> = emptyList(),
    val highlights: List<HighlightEntity> = emptyList(),
    val bookmarks: List<BookmarkEntity> = emptyList(),
    val goalSettings: LocalBackupGoalSettings? = null,
    val appSettingsJson: String? = null
) {
    companion object {
        const val CURRENT_VERSION = 3
    }
}

object LocalBackupEngine {

    fun mergePayloads(
        local: LocalBackupPayload,
        remote: LocalBackupPayload
    ): LocalBackupPayload {
        val booksById = LinkedHashMap<String, LocalBackupBookProgress>()
        (local.books + remote.books).forEach { candidate ->
            val existing = booksById[candidate.id]
            if (existing == null) {
                booksById[candidate.id] = candidate
            } else {
                val winner = if (candidate.lastReadAtMillis >= existing.lastReadAtMillis) candidate else existing
                val other = if (winner === candidate) existing else candidate
                booksById[candidate.id] = winner.copy(
                    sourceUrl = winner.sourceUrl?.takeIf { it.isNotBlank() } ?: other.sourceUrl,
                    collectionTag = winner.collectionTag.takeIf { it.isNotBlank() } ?: other.collectionTag
                )
            }
        }

        val sessionsById = LinkedHashMap<String, ReadingSessionEntity>()
        (local.sessions + remote.sessions).forEach { candidate ->
            val existing = sessionsById[candidate.id]
            if (existing == null ||
                candidate.endedAtMillis > existing.endedAtMillis ||
                (candidate.endedAtMillis == existing.endedAtMillis && candidate.durationSeconds > existing.durationSeconds)
            ) {
                sessionsById[candidate.id] = candidate
            }
        }

        val metaByBookId = LinkedHashMap<String, BookReadingMetaEntity>()
        (local.bookMeta + remote.bookMeta).forEach { candidate ->
            val existing = metaByBookId[candidate.bookId]
            if (existing == null || candidate.updatedAtMillis >= existing.updatedAtMillis) {
                metaByBookId[candidate.bookId] = candidate
            }
        }

        val remindersById = LinkedHashMap<String, ReadingReminderEntity>()
        (local.reminders + remote.reminders).forEach { candidate ->
            val existing = remindersById[candidate.id]
            if (existing == null || candidate.updatedAtMillis >= existing.updatedAtMillis) {
                remindersById[candidate.id] = candidate
            }
        }

        val highlightsById = LinkedHashMap<String, HighlightEntity>()
        (local.highlights + remote.highlights).forEach { candidate ->
            val existing = highlightsById[candidate.id]
            if (existing == null || candidate.createdAtMillis >= existing.createdAtMillis) {
                highlightsById[candidate.id] = candidate
            }
        }

        val bookmarksById = LinkedHashMap<String, BookmarkEntity>()
        (local.bookmarks + remote.bookmarks).forEach { candidate ->
            val existing = bookmarksById[candidate.id]
            if (existing == null || candidate.createdAtMillis >= existing.createdAtMillis) {
                bookmarksById[candidate.id] = candidate
            }
        }

        val mergedGoals = if (remote.exportedAtMillis >= local.exportedAtMillis) {
            remote.goalSettings ?: local.goalSettings
        } else {
            local.goalSettings ?: remote.goalSettings
        }

        val mergedAppSettings = if (remote.exportedAtMillis >= local.exportedAtMillis) {
            remote.appSettingsJson?.takeIf { it.isNotBlank() } ?: local.appSettingsJson?.takeIf { it.isNotBlank() }
        } else {
            local.appSettingsJson?.takeIf { it.isNotBlank() } ?: remote.appSettingsJson?.takeIf { it.isNotBlank() }
        }

        return LocalBackupPayload(
            version = LocalBackupPayload.CURRENT_VERSION,
            exportedAtMillis = maxOf(System.currentTimeMillis(), local.exportedAtMillis, remote.exportedAtMillis),
            books = booksById.values.toList(),
            sessions = sessionsById.values.toList(),
            bookMeta = metaByBookId.values.toList(),
            reminders = remindersById.values.toList(),
            highlights = highlightsById.values.toList(),
            bookmarks = bookmarksById.values.toList(),
            goalSettings = mergedGoals,
            appSettingsJson = mergedAppSettings
        )
    }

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

        payload.appSettingsJson?.takeIf { it.isNotBlank() }?.let { raw ->
            runCatching { JSONObject(raw) }.getOrNull()?.let { obj ->
                root.put("appSettings", obj)
            }
        }

        val booksArr = JSONArray()
        payload.books.forEach { b ->
            booksArr.put(
                JSONObject().apply {
                    put("id", b.id)
                    put("title", b.title)
                    put("author", b.author)
                    put("format", b.format)
                    put("coverColorHex", b.coverColorHex)
                    if (!b.sourceUrl.isNullOrBlank()) put("sourceUrl", b.sourceUrl)
                    put("collectionTag", b.collectionTag)
                    put("totalChapters", b.totalChapters.coerceAtLeast(1))
                    put("currentChapterIndex", b.currentChapterIndex.coerceAtLeast(0))
                    put("currentCharOffset", b.currentCharOffset.coerceAtLeast(0))
                    put("progressPercent", b.progressPercent.coerceIn(0.0, 1.0))
                    put("lastReadAtMillis", b.lastReadAtMillis.coerceAtLeast(0L))
                }
            )
        }
        root.put("books", booksArr)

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

        val books = buildList {
            val arr = root.optJSONArray("books") ?: return@buildList
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").trim()
                if (id.isEmpty()) continue
                add(
                    LocalBackupBookProgress(
                        id = id,
                        title = o.optString("title").trim().ifBlank { "Livro" },
                        author = o.optString("author").trim(),
                        format = o.optString("format").trim().ifBlank { "EPUB" },
                        coverColorHex = o.optString("coverColorHex").trim().ifBlank { "#1B2238" },
                        sourceUrl = o.optString("sourceUrl").takeIf { it.isNotBlank() },
                        collectionTag = o.optString("collectionTag").trim().ifBlank { "Todos" },
                        totalChapters = o.optInt("totalChapters", 1).coerceAtLeast(1),
                        currentChapterIndex = o.optInt("currentChapterIndex", 0).coerceAtLeast(0),
                        currentCharOffset = o.optInt("currentCharOffset", 0).coerceAtLeast(0),
                        progressPercent = o.optDouble("progressPercent", 0.0).let {
                            if (it.isNaN() || it.isInfinite()) 0.0 else it.coerceIn(0.0, 1.0)
                        },
                        lastReadAtMillis = o.optLong("lastReadAtMillis", 0L).coerceAtLeast(0L)
                    )
                )
            }
        }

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

        val appSettingsJson = root.optJSONObject("appSettings")?.toString()?.takeIf { it.length in 2..65536 }

        LocalBackupPayload(
            version = version,
            exportedAtMillis = root.optLong("exportedAtMillis", System.currentTimeMillis()),
            books = books,
            sessions = sessions,
            bookMeta = bookMeta,
            reminders = reminders,
            highlights = highlights,
            bookmarks = bookmarks,
            goalSettings = goalSettings,
            appSettingsJson = appSettingsJson
        )
    }
}
