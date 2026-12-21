package com.example.engine

import java.util.Calendar
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

enum class BookReadingStatus(val code: String, val labelPt: String) {
    WANT_TO_READ("WANT_TO_READ", "Quero ler"),
    READING("READING", "Lendo"),
    PAUSED("PAUSED", "Pausado"),
    COMPLETED("COMPLETED", "Concluído");

    companion object {
        fun fromCode(raw: String?): BookReadingStatus =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: READING
    }
}

enum class ReadingGoalUnit(val code: String, val labelPt: String) {
    MINUTES("MINUTES", "Minutos/dia"),
    CHAPTERS("CHAPTERS", "Capítulos/dia");

    companion object {
        fun fromCode(raw: String?): ReadingGoalUnit =
            entries.firstOrNull { it.code.equals(raw, ignoreCase = true) } ?: MINUTES
    }
}

data class HabitSessionRecord(
    val id: String,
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

data class HabitReminderSpec(
    val id: String,
    val title: String,
    val bookId: String?,
    val hour: Int,
    val minute: Int,
    val daysMask: Int, // bit 0=Mon, 1=Tue, ..., 6=Sun; 0 means one-time date
    val oneTimeDateKey: String?,
    val enabled: Boolean
)

data class CalendarDayCell(
    val dayKey: String,
    val dayOfMonth: Int,
    val inCurrentMonth: Boolean,
    val isToday: Boolean,
    val totalSeconds: Int,
    val readSeconds: Int,
    val audioSeconds: Int,
    val chaptersCompleted: Int,
    val heatLevel: Int, // 0..4
    val isRestDay: Boolean,
    val hasReminder: Boolean
)

data class StreakStats(
    val currentStreakDays: Int,
    val bestStreakDays: Int,
    val todaySeconds: Int,
    val todayReadSeconds: Int,
    val todayAudioSeconds: Int,
    val todayChapters: Int,
    val goalProgressFraction: Float,
    val isTodayGoalMet: Boolean,
    val isTodayRestDay: Boolean
)

data class PeriodReadingStats(
    val totalReadSeconds: Int,
    val totalAudioSeconds: Int,
    val activeDaysCount: Int,
    val averageDailySeconds: Int,
    val topSpeechRate: Float,
    val totalChaptersCompleted: Int
) {
    val totalSeconds: Int get() = totalReadSeconds + totalAudioSeconds
    val audioShareFraction: Float
        get() = if (totalSeconds <= 0) 0f else (totalAudioSeconds.toFloat() / totalSeconds.toFloat()).coerceIn(0f, 1f)
}

data class BookReadingPlan(
    val remainingChapters: Int,
    val daysRemaining: Int,
    val chaptersPerDay: Double,
    val minutesPerDay: Int,
    val suggestedDailyChaptersInt: Int,
    val isPastDue: Boolean
)

object ReadingHabitEngine {

    const val MODE_READ = "READ"
    const val MODE_AUDIO = "AUDIO"

    // Bitmask order: Mon=1, Tue=2, Wed=4, Thu=8, Fri=16, Sat=32, Sun=64
    val WEEKDAY_LABELS_PT = listOf("Seg", "Ter", "Qua", "Qui", "Sex", "Sáb", "Dom")

    fun formatDayKey(epochMillis: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = epochMillis }
        return formatDayKey(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun formatDayKey(year: Int, monthOneBased: Int, day: Int): String =
        String.format(Locale.US, "%04d-%02d-%02d", year, monthOneBased, day)

    fun parseDayKey(key: String?): Triple<Int, Int, Int>? {
        if (key.isNullOrBlank()) return null
        val parts = key.trim().split('-')
        if (parts.size != 3) return null
        val y = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val d = parts[2].toIntOrNull() ?: return null
        if (y !in 1970..2200 || m !in 1..12 || d !in 1..31) return null
        return Triple(y, m, d)
    }

    fun monthKeyOf(dayKey: String): String =
        if (dayKey.length >= 7) dayKey.substring(0, 7) else ""

    fun formatMonthLabelPt(year: Int, monthOneBased: Int): String {
        val names = listOf(
            "Janeiro", "Fevereiro", "Março", "Abril", "Maio", "Junho",
            "Julho", "Agosto", "Setembro", "Outubro", "Novembro", "Dezembro"
        )
        val idx = (monthOneBased - 1).coerceIn(0, 11)
        return "${names[idx]} $year"
    }

    fun formatShortDatePt(dayKey: String?): String {
        val (y, m, d) = parseDayKey(dayKey) ?: return "—"
        return String.format(Locale.US, "%02d/%02d/%04d", d, m, y)
    }

    fun formatDurationPt(totalSeconds: Int): String {
        val safe = totalSeconds.coerceAtLeast(0)
        val hours = safe / 3600
        val minutes = (safe % 3600) / 60
        return when {
            hours > 0 && minutes > 0 -> "${hours}h ${minutes}m"
            hours > 0 -> "${hours}h"
            minutes > 0 -> "${minutes} min"
            safe > 0 -> "${safe}s"
            else -> "0 min"
        }
    }

    fun formatTimeHm(hour: Int, minute: Int): String =
        String.format(Locale.US, "%02d:%02d", hour.coerceIn(0, 23), minute.coerceIn(0, 59))

    fun weekdayBitForCalendarDay(calendarDayOfWeek: Int): Int = when (calendarDayOfWeek) {
        Calendar.MONDAY -> 0
        Calendar.TUESDAY -> 1
        Calendar.WEDNESDAY -> 2
        Calendar.THURSDAY -> 3
        Calendar.FRIDAY -> 4
        Calendar.SATURDAY -> 5
        Calendar.SUNDAY -> 6
        else -> 0
    }

    fun weekdayBitForDayKey(dayKey: String): Int? {
        val (y, m, d) = parseDayKey(dayKey) ?: return null
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, y)
            set(Calendar.MONTH, m - 1)
            set(Calendar.DAY_OF_MONTH, d)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        return weekdayBitForCalendarDay(cal.get(Calendar.DAY_OF_WEEK))
    }

    fun formatDaysMaskPt(daysMask: Int, oneTimeDateKey: String? = null): String {
        if (daysMask == 0) {
            return if (!oneTimeDateKey.isNullOrBlank()) {
                "Único em ${formatShortDatePt(oneTimeDateKey)}"
            } else {
                "Uma vez"
            }
        }
        if (daysMask == 0b1111111) return "Todos os dias"
        if (daysMask == 0b0011111) return "Seg a Sex"
        if (daysMask == 0b1100000) return "Fins de semana"
        return WEEKDAY_LABELS_PT.mapIndexedNotNull { idx, label ->
            if ((daysMask and (1 shl idx)) != 0) label else null
        }.joinToString(", ")
    }

    fun isRestDay(dayKey: String, restDaysMask: Int, restDateKeys: Set<String>): Boolean {
        if (dayKey in restDateKeys) return true
        val bit = weekdayBitForDayKey(dayKey) ?: return false
        return (restDaysMask and (1 shl bit)) != 0
    }

    fun addDaysToDayKey(dayKey: String, deltaDays: Int): String {
        val (y, m, d) = parseDayKey(dayKey) ?: return dayKey
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, y)
            set(Calendar.MONTH, m - 1)
            set(Calendar.DAY_OF_MONTH, d)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_MONTH, deltaDays)
        }
        return formatDayKey(cal.timeInMillis)
    }

    fun daysBetweenDayKeys(startKey: String, endKey: String): Int {
        val s = parseDayKey(startKey) ?: return 0
        val e = parseDayKey(endKey) ?: return 0
        val c1 = Calendar.getInstance().apply {
            set(s.first, s.second - 1, s.third, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val c2 = Calendar.getInstance().apply {
            set(e.first, e.second - 1, e.third, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val diffMs = c2.timeInMillis - c1.timeInMillis
        return (diffMs / 86_400_000.0).roundToInt()
    }

    fun computeHeatLevel(totalSeconds: Int, dailyGoalMinutes: Int): Int {
        if (totalSeconds <= 0) return 0
        val goalSec = (dailyGoalMinutes.coerceAtLeast(5)) * 60
        val ratio = totalSeconds.toFloat() / goalSec.toFloat()
        return when {
            ratio >= 1.25f -> 4
            ratio >= 0.85f -> 3
            ratio >= 0.40f -> 2
            else -> 1
        }
    }

    fun computeMonthCalendarCells(
        year: Int,
        monthOneBased: Int,
        sessions: List<HabitSessionRecord>,
        reminders: List<HabitReminderSpec>,
        dailyGoalMinutes: Int,
        restDaysMask: Int,
        restDateKeys: Set<String>,
        todayKey: String
    ): List<CalendarDayCell> {
        val byDay = sessions.groupBy { it.dayKey }
        val cal = Calendar.getInstance().apply {
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, monthOneBased - 1)
            set(Calendar.DAY_OF_MONTH, 1)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val firstDayOffset = weekdayBitForCalendarDay(cal.get(Calendar.DAY_OF_WEEK))
        val daysInMonth = cal.getActualMaximum(Calendar.DAY_OF_MONTH)
        val totalCells = ((firstDayOffset + daysInMonth + 6) / 7) * 7
        cal.add(Calendar.DAY_OF_MONTH, -firstDayOffset)

        val cells = ArrayList<CalendarDayCell>(totalCells)
        repeat(totalCells) {
            val cYear = cal.get(Calendar.YEAR)
            val cMonth = cal.get(Calendar.MONTH) + 1
            val cDay = cal.get(Calendar.DAY_OF_MONTH)
            val key = formatDayKey(cYear, cMonth, cDay)
            val daySessions = byDay[key].orEmpty()
            val readSec = daySessions.filter { it.mode == MODE_READ }.sumOf { it.durationSeconds.coerceAtLeast(0) }
            val audioSec = daySessions.filter { it.mode == MODE_AUDIO }.sumOf { it.durationSeconds.coerceAtLeast(0) }
            val totalSec = readSec + audioSec
            val chapters = daySessions.sumOf { it.chaptersCompletedDelta.coerceAtLeast(0) }
            val wdBit = weekdayBitForCalendarDay(cal.get(Calendar.DAY_OF_WEEK))
            val hasRem = reminders.any { r ->
                r.enabled && (
                    (r.daysMask != 0 && (r.daysMask and (1 shl wdBit)) != 0) ||
                        (r.daysMask == 0 && r.oneTimeDateKey == key)
                    )
            }
            cells.add(
                CalendarDayCell(
                    dayKey = key,
                    dayOfMonth = cDay,
                    inCurrentMonth = (cYear == year && cMonth == monthOneBased),
                    isToday = key == todayKey,
                    totalSeconds = totalSec,
                    readSeconds = readSec,
                    audioSeconds = audioSec,
                    chaptersCompleted = chapters,
                    heatLevel = computeHeatLevel(totalSec, dailyGoalMinutes),
                    isRestDay = isRestDay(key, restDaysMask, restDateKeys),
                    hasReminder = hasRem
                )
            )
            cal.add(Calendar.DAY_OF_MONTH, 1)
        }
        return cells
    }

    fun computeStreakStats(
        sessions: List<HabitSessionRecord>,
        dailyGoalMinutes: Int,
        dailyGoalChapters: Int,
        goalUnit: ReadingGoalUnit,
        restDaysMask: Int,
        restDateKeys: Set<String>,
        todayKey: String
    ): StreakStats {
        val safeMinGoal = dailyGoalMinutes.coerceAtLeast(1)
        val safeChapGoal = dailyGoalChapters.coerceAtLeast(1)
        val byDay = sessions.groupBy { it.dayKey }

        fun isGoalMet(dayKey: String): Boolean {
            val dayList = byDay[dayKey].orEmpty()
            return if (goalUnit == ReadingGoalUnit.CHAPTERS) {
                dayList.sumOf { it.chaptersCompletedDelta.coerceAtLeast(0) } >= safeChapGoal
            } else {
                dayList.sumOf { it.durationSeconds.coerceAtLeast(0) } >= safeMinGoal * 60
            }
        }

        val todayList = byDay[todayKey].orEmpty()
        val todayRead = todayList.filter { it.mode == MODE_READ }.sumOf { it.durationSeconds.coerceAtLeast(0) }
        val todayAudio = todayList.filter { it.mode == MODE_AUDIO }.sumOf { it.durationSeconds.coerceAtLeast(0) }
        val todayTotal = todayRead + todayAudio
        val todayChapters = todayList.sumOf { it.chaptersCompletedDelta.coerceAtLeast(0) }
        val todayRest = isRestDay(todayKey, restDaysMask, restDateKeys)
        val todayMet = isGoalMet(todayKey)
        val goalProgress = if (goalUnit == ReadingGoalUnit.CHAPTERS) {
            (todayChapters.toFloat() / safeChapGoal.toFloat()).coerceIn(0f, 1f)
        } else {
            (todayTotal.toFloat() / (safeMinGoal * 60).toFloat()).coerceIn(0f, 1f)
        }

        // Current streak walking backward from today (allow today incomplete without breaking yesterday's streak)
        var currentStreak = 0
        var cursorKey = todayKey
        var checkedStart = false
        for (i in 0 until 730) {
            val met = isGoalMet(cursorKey)
            val rest = isRestDay(cursorKey, restDaysMask, restDateKeys)
            if (met) {
                currentStreak++
                checkedStart = true
            } else if (rest) {
                // Rest day preserves streak without adding or breaking it
                if (!checkedStart && cursorKey == todayKey) {
                    // keep going to check previous active days
                }
            } else if (!checkedStart && cursorKey == todayKey) {
                // Today hasn't reached the goal yet; don't break streak until yesterday fails
            } else {
                break
            }
            cursorKey = addDaysToDayKey(cursorKey, -1)
        }

        // Best streak across recorded date span
        val activeKeys = byDay.keys.sorted()
        var bestStreak = currentStreak
        if (activeKeys.isNotEmpty()) {
            var spanKey = activeKeys.first()
            val endKey = maxOf(activeKeys.last(), todayKey)
            var running = 0
            var guard = 0
            while (spanKey <= endKey && guard < 1500) {
                val met = isGoalMet(spanKey)
                val rest = isRestDay(spanKey, restDaysMask, restDateKeys)
                when {
                    met -> {
                        running++
                        if (running > bestStreak) bestStreak = running
                    }
                    rest -> {
                        // preserve running streak across scheduled/marked rest days
                    }
                    else -> running = 0
                }
                spanKey = addDaysToDayKey(spanKey, 1)
                guard++
            }
        }

        return StreakStats(
            currentStreakDays = currentStreak,
            bestStreakDays = bestStreak,
            todaySeconds = todayTotal,
            todayReadSeconds = todayRead,
            todayAudioSeconds = todayAudio,
            todayChapters = todayChapters,
            goalProgressFraction = goalProgress,
            isTodayGoalMet = todayMet,
            isTodayRestDay = todayRest
        )
    }

    fun computePeriodStats(
        sessions: List<HabitSessionRecord>,
        monthKeyFilter: String? = null
    ): PeriodReadingStats {
        val scoped = if (monthKeyFilter.isNullOrBlank()) {
            sessions
        } else {
            sessions.filter { it.dayKey.startsWith(monthKeyFilter) }
        }
        val readSec = scoped.filter { it.mode == MODE_READ }.sumOf { it.durationSeconds.coerceAtLeast(0) }
        val audioSec = scoped.filter { it.mode == MODE_AUDIO }.sumOf { it.durationSeconds.coerceAtLeast(0) }
        val activeDays = scoped.filter { it.durationSeconds > 0 }.map { it.dayKey }.toSet().size
        val avgDaily = if (activeDays > 0) (readSec + audioSec) / activeDays else 0
        val chapters = scoped.sumOf { it.chaptersCompletedDelta.coerceAtLeast(0) }

        val rateBuckets = mutableMapOf<Int, Int>()
        scoped.filter { it.mode == MODE_AUDIO && it.durationSeconds > 0 }.forEach { s ->
            val bucket = (s.speechRate.coerceIn(0.5f, 3.0f) * 100f).roundToInt()
            rateBuckets[bucket] = (rateBuckets[bucket] ?: 0) + s.durationSeconds
        }
        val topRate = rateBuckets.maxByOrNull { it.value }?.key?.let { it / 100f } ?: 1.0f

        return PeriodReadingStats(
            totalReadSeconds = readSec,
            totalAudioSeconds = audioSec,
            activeDaysCount = activeDays,
            averageDailySeconds = avgDaily,
            topSpeechRate = topRate,
            totalChaptersCompleted = chapters
        )
    }

    fun computeBookReadingPlan(
        totalChapters: Int,
        currentChapterIndex: Int,
        targetFinishDateKey: String,
        todayKey: String,
        avgMinutesPerChapter: Int = 12
    ): BookReadingPlan {
        val safeTotal = totalChapters.coerceAtLeast(1)
        val remaining = (safeTotal - currentChapterIndex.coerceIn(0, safeTotal - 1)).coerceAtLeast(0)
        val rawDays = daysBetweenDayKeys(todayKey, targetFinishDateKey)
        val isPastDue = rawDays < 0 && remaining > 0
        val effectiveDays = rawDays.coerceAtLeast(1)
        val chaptersPerDay = if (remaining == 0) 0.0 else remaining.toDouble() / effectiveDays.toDouble()
        val minutesPerDay = (chaptersPerDay * avgMinutesPerChapter.coerceAtLeast(3)).roundToInt().coerceAtLeast(
            if (remaining == 0) 0 else 5
        )
        return BookReadingPlan(
            remainingChapters = remaining,
            daysRemaining = rawDays.coerceAtLeast(0),
            chaptersPerDay = chaptersPerDay,
            minutesPerDay = minutesPerDay,
            suggestedDailyChaptersInt = if (remaining == 0) 0 else ceil(chaptersPerDay).toInt().coerceAtLeast(1),
            isPastDue = isPastDue
        )
    }

    fun shouldMergeSession(
        lastSession: HabitSessionRecord?,
        bookId: String,
        chapterIndex: Int,
        mode: String,
        dayKey: String,
        nowMillis: Long,
        maxGapMillis: Long = 10 * 60_000L
    ): Boolean {
        if (lastSession == null) return false
        return lastSession.bookId == bookId &&
            lastSession.chapterIndex == chapterIndex &&
            lastSession.mode == mode &&
            lastSession.dayKey == dayKey &&
            (nowMillis - lastSession.endedAtMillis) in 0..maxGapMillis
    }

    fun computeNextReminderTriggerMillis(
        reminder: HabitReminderSpec,
        nowMillis: Long
    ): Long? {
        if (!reminder.enabled) return null
        val h = reminder.hour.coerceIn(0, 23)
        val m = reminder.minute.coerceIn(0, 59)
        if (reminder.daysMask == 0) {
            val parsed = parseDayKey(reminder.oneTimeDateKey) ?: return null
            val cal = Calendar.getInstance().apply {
                set(Calendar.YEAR, parsed.first)
                set(Calendar.MONTH, parsed.second - 1)
                set(Calendar.DAY_OF_MONTH, parsed.third)
                set(Calendar.HOUR_OF_DAY, h)
                set(Calendar.MINUTE, m)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            return cal.timeInMillis.takeIf { it > nowMillis + 5_000L }
        }
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, h)
            set(Calendar.MINUTE, m)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        for (offset in 0..7) {
            val candidate = (cal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_MONTH, offset)
            }
            val wdBit = weekdayBitForCalendarDay(candidate.get(Calendar.DAY_OF_WEEK))
            if ((reminder.daysMask and (1 shl wdBit)) != 0 && candidate.timeInMillis > nowMillis + 5_000L) {
                return candidate.timeInMillis
            }
        }
        return null
    }

    /** Returns 7 ints (Mon=0..Sun=6) representing total seconds read/listened on each weekday. */
    fun computeWeekdayBreakdownSeconds(
        sessions: List<HabitSessionRecord>,
        periodKeyFilter: String? = null
    ): List<Int> {
        val buckets = IntArray(7)
        val scoped = if (periodKeyFilter.isNullOrBlank()) sessions else sessions.filter { it.dayKey.startsWith(periodKeyFilter) }
        scoped.forEach { s ->
            val bit = weekdayBitForDayKey(s.dayKey) ?: return@forEach
            buckets[bit] += s.durationSeconds.coerceAtLeast(0)
        }
        return buckets.toList()
    }

    /**
     * Returns 4 pairs (label, seconds):
     * 0: Manhã (05h-11h), 1: Tarde (12h-17h), 2: Noite (18h-22h), 3: Madrugada (23h-04h).
     */
    fun computeTimeOfDayBreakdownSeconds(
        sessions: List<HabitSessionRecord>,
        periodKeyFilter: String? = null
    ): List<Pair<String, Int>> {
        val labels = listOf("Manhã", "Tarde", "Noite", "Madrugada")
        val buckets = IntArray(4)
        val scoped = if (periodKeyFilter.isNullOrBlank()) sessions else sessions.filter { it.dayKey.startsWith(periodKeyFilter) }
        scoped.forEach { s ->
            if (s.durationSeconds <= 0) return@forEach
            val refMillis = if (s.startedAtMillis > 0L) s.startedAtMillis else s.endedAtMillis
            if (refMillis <= 0L) return@forEach
            val cal = Calendar.getInstance().apply { timeInMillis = refMillis }
            val hour = cal.get(Calendar.HOUR_OF_DAY)
            val idx = when (hour) {
                in 5..11 -> 0
                in 12..17 -> 1
                in 18..22 -> 2
                else -> 3
            }
            buckets[idx] += s.durationSeconds
        }
        return labels.mapIndexed { idx, lbl -> lbl to buckets[idx] }
    }

    fun estimateRemainingMinutesForBook(
        totalChapters: Int,
        currentChapterIndex: Int,
        progressPercent: Double,
        avgMinutesPerChapter: Int = 12,
        speechRate: Float = 1.0f
    ): Int {
        if (progressPercent >= 0.99) return 0
        val safeTotal = totalChapters.coerceAtLeast(1)
        val safeAvg = avgMinutesPerChapter.coerceIn(3, 180)
        val safeRate = speechRate.coerceIn(0.5f, 3.0f)
        val remainingByChapter = (safeTotal - currentChapterIndex.coerceIn(0, safeTotal - 1)).coerceAtLeast(1)
        val remainingByProgress = (safeTotal * (1.0 - progressPercent.coerceIn(0.0, 1.0))).coerceAtLeast(0.1)
        val effectiveChapters = minOf(remainingByChapter.toDouble(), remainingByProgress + 0.5)
        return ((effectiveChapters * safeAvg) / safeRate).roundToInt().coerceAtLeast(1)
    }

    fun formatRemainingEtaPt(minutesRemaining: Int): String {
        if (minutesRemaining <= 0) return "Concluído"
        val hours = minutesRemaining / 60
        val mins = minutesRemaining % 60
        return when {
            hours >= 24 -> "~${hours}h rest."
            hours > 0 && mins > 0 -> "~${hours}h ${mins}m rest."
            hours > 0 -> "~${hours}h rest."
            else -> "~${mins} min rest."
        }
    }

    fun compactOcrLanguageBadge(ocrLanguage: String): String {
        val norm = ocrLanguage.trim().lowercase()
        val code = when {
            norm.startsWith("port") -> "PT"
            norm.startsWith("ingl") || norm.startsWith("eng") -> "EN"
            norm.startsWith("espa") || norm.startsWith("span") -> "ES"
            norm.startsWith("fran") -> "FR"
            norm.startsWith("alem") || norm.startsWith("germ") -> "DE"
            norm.startsWith("ital") -> "IT"
            norm.startsWith("jap") -> "JA"
            norm.startsWith("chin") -> "ZH"
            norm.startsWith("core") || norm.startsWith("kor") -> "KO"
            norm.length >= 2 -> norm.take(2).uppercase(Locale.US)
            else -> ""
        }
        return if (code.isNotEmpty()) "OCR $code" else "OCR"
    }
}
