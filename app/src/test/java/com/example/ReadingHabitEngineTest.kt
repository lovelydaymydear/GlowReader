package com.example

import com.example.engine.HabitReminderSpec
import com.example.engine.HabitSessionRecord
import com.example.engine.ReadingGoalUnit
import com.example.engine.ReadingHabitEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class ReadingHabitEngineTest {

    private fun session(
        id: String,
        dayKey: String,
        mode: String = ReadingHabitEngine.MODE_READ,
        durationSeconds: Int = 600,
        speechRate: Float = 1.0f,
        chaptersDelta: Int = 0,
        bookId: String = "book1",
        chapterIndex: Int = 0,
        endedAtMillis: Long = 1000L
    ) = HabitSessionRecord(
        id = id,
        bookId = bookId,
        bookTitle = "Dom Casmurro",
        chapterIndex = chapterIndex,
        chapterTitle = "Cap ${chapterIndex + 1}",
        mode = mode,
        dayKey = dayKey,
        startedAtMillis = (endedAtMillis - durationSeconds * 1000L).coerceAtLeast(0L),
        endedAtMillis = endedAtMillis,
        durationSeconds = durationSeconds,
        speechRate = speechRate,
        chaptersCompletedDelta = chaptersDelta
    )

    @Test
    fun parseAndFormatDayKey_roundTrips() {
        assertEquals(Triple(2026, 12, 21), ReadingHabitEngine.parseDayKey("2026-12-21"))
        assertNull(ReadingHabitEngine.parseDayKey("invalid"))
        assertEquals("21/12/2026", ReadingHabitEngine.formatShortDatePt("2026-12-21"))
        assertEquals("2026-12-22", ReadingHabitEngine.addDaysToDayKey("2026-12-21", 1))
        assertEquals(5, ReadingHabitEngine.daysBetweenDayKeys("2026-12-20", "2026-12-25"))
    }

    @Test
    fun computeStreakStats_preservesStreakAcrossRestDaysAndIncompleteToday() {
        // 2026-12-18 (Fri) met, 2026-12-19 (Sat) rest day, 2026-12-20 (Sun) met, 2026-12-21 (Mon) incomplete
        val sessions = listOf(
            session("s1", "2026-12-18", durationSeconds = 1500),
            session("s2", "2026-12-20", durationSeconds = 1300)
        )
        val satMask = 1 shl 5 // Saturday
        val stats = ReadingHabitEngine.computeStreakStats(
            sessions = sessions,
            dailyGoalMinutes = 20,
            dailyGoalChapters = 1,
            goalUnit = ReadingGoalUnit.MINUTES,
            restDaysMask = satMask,
            restDateKeys = emptySet(),
            todayKey = "2026-12-21"
        )
        assertEquals(2, stats.currentStreakDays)
        assertEquals(2, stats.bestStreakDays)
        assertFalse(stats.isTodayGoalMet)
    }

    @Test
    fun computeStreakStats_chaptersGoalUnitWorks() {
        val sessions = listOf(
            session("s1", "2026-12-20", durationSeconds = 300, chaptersDelta = 2),
            session("s2", "2026-12-21", durationSeconds = 120, chaptersDelta = 1)
        )
        val stats = ReadingHabitEngine.computeStreakStats(
            sessions = sessions,
            dailyGoalMinutes = 30,
            dailyGoalChapters = 1,
            goalUnit = ReadingGoalUnit.CHAPTERS,
            restDaysMask = 0,
            restDateKeys = emptySet(),
            todayKey = "2026-12-21"
        )
        assertEquals(2, stats.currentStreakDays)
        assertTrue(stats.isTodayGoalMet)
        assertEquals(1f, stats.goalProgressFraction, 0.001f)
    }

    @Test
    fun computePeriodStats_calculatesAudioShareAndTopSpeechRate() {
        val sessions = listOf(
            session("r1", "2026-12-10", ReadingHabitEngine.MODE_READ, 600),
            session("a1", "2026-12-10", ReadingHabitEngine.MODE_AUDIO, 300, speechRate = 1.25f),
            session("a2", "2026-12-11", ReadingHabitEngine.MODE_AUDIO, 900, speechRate = 1.50f),
            session("other", "2026-11-11", ReadingHabitEngine.MODE_READ, 3600)
        )
        val decStats = ReadingHabitEngine.computePeriodStats(sessions, monthKeyFilter = "2026-12")
        assertEquals(600, decStats.totalReadSeconds)
        assertEquals(1200, decStats.totalAudioSeconds)
        assertEquals(2, decStats.activeDaysCount)
        assertEquals(900, decStats.averageDailySeconds)
        assertEquals(1.50f, decStats.topSpeechRate, 0.01f)
        assertEquals(1200f / 1800f, decStats.audioShareFraction, 0.001f)
    }

    @Test
    fun computeMonthCalendarCells_marksHeatReminderAndRestDay() {
        val sessions = listOf(
            session("s1", "2026-12-21", ReadingHabitEngine.MODE_READ, 1800)
        )
        val reminders = listOf(
            HabitReminderSpec(
                id = "rem1",
                title = "Noite",
                bookId = null,
                hour = 21,
                minute = 0,
                daysMask = 0,
                oneTimeDateKey = "2026-12-22",
                enabled = true
            )
        )
        val cells = ReadingHabitEngine.computeMonthCalendarCells(
            year = 2026,
            monthOneBased = 12,
            sessions = sessions,
            reminders = reminders,
            dailyGoalMinutes = 20,
            restDaysMask = 0,
            restDateKeys = setOf("2026-12-25"),
            todayKey = "2026-12-21"
        )
        assertTrue(cells.size % 7 == 0)
        val day21 = cells.first { it.dayKey == "2026-12-21" }
        assertTrue(day21.isToday)
        assertEquals(4, day21.heatLevel)
        assertTrue(cells.first { it.dayKey == "2026-12-22" }.hasReminder)
        assertTrue(cells.first { it.dayKey == "2026-12-25" }.isRestDay)
    }

    @Test
    fun computeBookReadingPlan_calculatesDailyPaceAndPastDue() {
        val plan = ReadingHabitEngine.computeBookReadingPlan(
            totalChapters = 20,
            currentChapterIndex = 10,
            targetFinishDateKey = "2026-12-25",
            todayKey = "2026-12-20",
            avgMinutesPerChapter = 12
        )
        assertEquals(10, plan.remainingChapters)
        assertEquals(5, plan.daysRemaining)
        assertEquals(2.0, plan.chaptersPerDay, 0.001)
        assertEquals(24, plan.minutesPerDay)
        assertFalse(plan.isPastDue)

        val overdue = ReadingHabitEngine.computeBookReadingPlan(
            totalChapters = 10,
            currentChapterIndex = 5,
            targetFinishDateKey = "2026-12-18",
            todayKey = "2026-12-20"
        )
        assertTrue(overdue.isPastDue)
    }

    @Test
    fun shouldMergeSession_mergesWithinGapAndSplitsOnModeOrGap() {
        val last = session("s1", "2026-12-21", ReadingHabitEngine.MODE_READ, 60, endedAtMillis = 100_000L)
        assertTrue(
            ReadingHabitEngine.shouldMergeSession(
                last, "book1", 0, ReadingHabitEngine.MODE_READ, "2026-12-21", 100_000L + 60_000L
            )
        )
        assertFalse(
            ReadingHabitEngine.shouldMergeSession(
                last, "book1", 0, ReadingHabitEngine.MODE_AUDIO, "2026-12-21", 100_000L + 60_000L
            )
        )
        assertFalse(
            ReadingHabitEngine.shouldMergeSession(
                last, "book1", 0, ReadingHabitEngine.MODE_READ, "2026-12-21", 100_000L + 15 * 60_000L
            )
        )
    }

    @Test
    fun computeNextReminderTriggerMillis_handlesRepeatingAndOneTime() {
        val nowCal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 21, 18, 0, 0) // Monday 18:00
            set(Calendar.MILLISECOND, 0)
        }
        val daily = HabitReminderSpec(
            id = "r1",
            title = "Leitura",
            bookId = null,
            hour = 20,
            minute = 30,
            daysMask = 0b1111111,
            oneTimeDateKey = null,
            enabled = true
        )
        val nextDaily = ReadingHabitEngine.computeNextReminderTriggerMillis(daily, nowCal.timeInMillis)
        assertNotNull(nextDaily)
        val dailyCal = Calendar.getInstance().apply { timeInMillis = nextDaily!! }
        assertEquals(21, dailyCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(20, dailyCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(30, dailyCal.get(Calendar.MINUTE))

        val pastOnce = daily.copy(daysMask = 0, oneTimeDateKey = "2026-12-20")
        assertNull(ReadingHabitEngine.computeNextReminderTriggerMillis(pastOnce, nowCal.timeInMillis))
    }

    @Test
    fun computeWeekdayBreakdownSeconds_bucketsByMondayZeroIndex() {
        val sessions = listOf(
            session("s1", "2026-12-21", durationSeconds = 900), // Monday -> idx 0
            session("s2", "2026-12-23", durationSeconds = 1200), // Wednesday -> idx 2
            session("s3", "2026-12-27", durationSeconds = 600), // Sunday -> idx 6
            session("s4", "2026-11-02", durationSeconds = 3000) // November (excluded by Dec filter)
        )
        val dec = ReadingHabitEngine.computeWeekdayBreakdownSeconds(sessions, periodKeyFilter = "2026-12")
        assertEquals(7, dec.size)
        assertEquals(900, dec[0])
        assertEquals(1200, dec[2])
        assertEquals(600, dec[6])
        assertEquals(0, dec[1])
    }

    @Test
    fun computeTimeOfDayBreakdownSeconds_groupsMorningAfternoonNightLateNight() {
        fun msAt(hour: Int): Long = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 21, hour, 15, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val sessions = listOf(
            HabitSessionRecord("m", "b", "L", 0, "C", "READ", "2026-12-21", msAt(8), msAt(8) + 600_000L, 600, 1f, 0),
            HabitSessionRecord("t", "b", "L", 0, "C", "READ", "2026-12-21", msAt(15), msAt(15) + 900_000L, 900, 1f, 0),
            HabitSessionRecord("n", "b", "L", 0, "C", "AUDIO", "2026-12-21", msAt(21), msAt(21) + 1200_000L, 1200, 1f, 0),
            HabitSessionRecord("d", "b", "L", 0, "C", "AUDIO", "2026-12-21", msAt(1), msAt(1) + 300_000L, 300, 1f, 0)
        )
        val tod = ReadingHabitEngine.computeTimeOfDayBreakdownSeconds(sessions, periodKeyFilter = "2026-12")
        assertEquals(listOf("Manhã" to 600, "Tarde" to 900, "Noite" to 1200, "Madrugada" to 300), tod)
    }

    @Test
    fun estimateRemainingMinutesAndFormatEta_handlesCompletedAndActiveBooks() {
        assertEquals(0, ReadingHabitEngine.estimateRemainingMinutesForBook(10, 9, 1.0))
        assertEquals("Concluído", ReadingHabitEngine.formatRemainingEtaPt(0))

        val etaMin = ReadingHabitEngine.estimateRemainingMinutesForBook(
            totalChapters = 10,
            currentChapterIndex = 5,
            progressPercent = 0.5,
            avgMinutesPerChapter = 12,
            speechRate = 1.0f
        )
        assertTrue(etaMin in 50..70)
        assertEquals("~1h 25m rest.", ReadingHabitEngine.formatRemainingEtaPt(85))
        assertEquals("~40 min rest.", ReadingHabitEngine.formatRemainingEtaPt(40))
    }

    @Test
    fun compactOcrLanguageBadge_shortensNames() {
        assertEquals("OCR PT", ReadingHabitEngine.compactOcrLanguageBadge("Português"))
        assertEquals("OCR EN", ReadingHabitEngine.compactOcrLanguageBadge("Inglês"))
        assertEquals("OCR ES", ReadingHabitEngine.compactOcrLanguageBadge("Espanhol"))
        assertEquals("OCR FR", ReadingHabitEngine.compactOcrLanguageBadge("Francês"))
        assertEquals("OCR", ReadingHabitEngine.compactOcrLanguageBadge(""))
    }
}
