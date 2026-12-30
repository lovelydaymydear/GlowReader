package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EmojiEvents
import androidx.compose.material.icons.rounded.EventAvailable
import androidx.compose.material.icons.rounded.FilterList
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.BookEntity
import com.example.data.local.BookReadingMetaEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReadingReminderEntity
import com.example.data.local.ReadingSessionEntity
import com.example.data.local.toHabitRecord
import com.example.data.local.toHabitSpec
import com.example.engine.BookReadingStatus
import com.example.engine.CalendarDayCell
import com.example.engine.ReadingGoalUnit
import com.example.engine.ReadingHabitEngine
import com.example.ui.theme.AmbientGlowBackdrop
import com.example.ui.theme.LocalLayoutProfile
import com.example.ui.theme.LocalOuterChromeInsets
import com.example.ui.theme.LocalReaderTheme
import java.util.Calendar
import java.util.Locale

private enum class AgendaSubTab(val label: String, val icon: ImageVector, val testTag: String) {
    CALENDAR("Calendário", Icons.Rounded.CalendarMonth, "agenda_tab_calendar"),
    HISTORY("Histórico", Icons.Rounded.History, "agenda_tab_history"),
    SCHEDULE("Agenda", Icons.Rounded.Alarm, "agenda_tab_schedule"),
    STATS("Stats", Icons.Rounded.BarChart, "agenda_tab_stats")
}

@Composable
fun ReadingHistoryAndCalendarScreen(
    books: List<BookEntity>,
    sessions: List<ReadingSessionEntity>,
    bookMetaList: List<BookReadingMetaEntity>,
    reminders: List<ReadingReminderEntity>,
    preferences: ReaderPreferences,
    onJumpToBookChapter: (bookId: String, chapterIndex: Int) -> Unit,
    onDeleteSession: (sessionId: String) -> Unit,
    onSaveReminder: (ReadingReminderEntity) -> Unit,
    onToggleReminder: (reminderId: String, enabled: Boolean) -> Unit,
    onDeleteReminder: (reminderId: String) -> Unit,
    onUpdateBookMeta: (bookId: String, status: BookReadingStatus, targetFinishDateKey: String?) -> Unit,
    onUpdateGoalAndRest: (minutes: Int, chapters: Int, unit: ReadingGoalUnit, restMask: Int) -> Unit,
    onToggleRestDateKey: (dayKey: String) -> Unit,
    onRequestNotifPermission: () -> Unit,
    onAddManualSession: (ReadingSessionEntity) -> Unit = {},
    onUpdateAnnualGoalBooks: (Int) -> Unit = {},
    onExportLocalBackup: () -> Unit = {},
    onImportLocalBackup: () -> Unit = {},
    onBack: () -> Unit = {}
) {
    val theme = LocalReaderTheme.current
    val layoutProfile = LocalLayoutProfile.current
    val outerChrome = LocalOuterChromeInsets.current
    val navBottomPad = if (!outerChrome.hasOuterBottomBar) {
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    } else {
        0.dp
    }
    val todayKey = remember { ReadingHabitEngine.formatDayKey(System.currentTimeMillis()) }
    val todayCal = remember { Calendar.getInstance() }

    var activeSubTab by remember { mutableStateOf(AgendaSubTab.CALENDAR) }
    var displayedYear by remember { mutableIntStateOf(todayCal.get(Calendar.YEAR)) }
    var displayedMonth by remember { mutableIntStateOf(todayCal.get(Calendar.MONTH) + 1) }
    var selectedDayKey by remember { mutableStateOf(todayKey) }

    var showGoalDialog by remember { mutableStateOf(false) }
    var showManualSessionDialog by remember { mutableStateOf(false) }
    var showAnnualGoalDialog by remember { mutableStateOf(false) }
    var editingReminder by remember { mutableStateOf<ReadingReminderEntity?>(null) }
    var showReminderDialog by remember { mutableStateOf(false) }
    var defaultReminderBookId by remember { mutableStateOf<String?>(null) }
    var planningBook by remember { mutableStateOf<BookEntity?>(null) }

    var historyQuery by remember { mutableStateOf("") }
    var historyModeFilter by remember { mutableStateOf("ALL") } // ALL, READ, AUDIO
    var historyBookIdFilter by remember { mutableStateOf<String?>(null) }
    var statsScope by remember { mutableStateOf("MONTH") } // MONTH, YEAR, ALL

    val goalUnit = remember(preferences.readingGoalUnit) {
        ReadingGoalUnit.fromCode(preferences.readingGoalUnit)
    }
    val sessionRecords = remember(sessions) { sessions.map { it.toHabitRecord() } }
    val reminderSpecs = remember(reminders) { reminders.map { it.toHabitSpec() } }
    val metaByBookId = remember(bookMetaList) { bookMetaList.associateBy { it.bookId } }

    val streakStats = remember(
        sessionRecords,
        preferences.readingDailyGoalMinutes,
        preferences.readingDailyGoalChapters,
        goalUnit,
        preferences.readingRestDaysMask,
        preferences.readingRestDateKeys,
        todayKey
    ) {
        ReadingHabitEngine.computeStreakStats(
            sessions = sessionRecords,
            dailyGoalMinutes = preferences.readingDailyGoalMinutes,
            dailyGoalChapters = preferences.readingDailyGoalChapters,
            goalUnit = goalUnit,
            restDaysMask = preferences.readingRestDaysMask,
            restDateKeys = preferences.readingRestDateKeys,
            todayKey = todayKey
        )
    }

    val calendarCells = remember(
        displayedYear,
        displayedMonth,
        sessionRecords,
        reminderSpecs,
        preferences.readingDailyGoalMinutes,
        preferences.readingRestDaysMask,
        preferences.readingRestDateKeys,
        todayKey
    ) {
        ReadingHabitEngine.computeMonthCalendarCells(
            year = displayedYear,
            monthOneBased = displayedMonth,
            sessions = sessionRecords,
            reminders = reminderSpecs,
            dailyGoalMinutes = preferences.readingDailyGoalMinutes,
            restDaysMask = preferences.readingRestDaysMask,
            restDateKeys = preferences.readingRestDateKeys,
            todayKey = todayKey
        )
    }

    val monthKeyFilter = remember(displayedYear, displayedMonth) {
        String.format(Locale.US, "%04d-%02d", displayedYear, displayedMonth)
    }
    val yearKeyFilter = remember(displayedYear) {
        String.format(Locale.US, "%04d-", displayedYear)
    }
    val activePeriodFilter = when (statsScope) {
        "MONTH" -> monthKeyFilter
        "YEAR" -> yearKeyFilter
        else -> null
    }

    val periodStats = remember(sessionRecords, activePeriodFilter) {
        ReadingHabitEngine.computePeriodStats(
            sessions = sessionRecords,
            monthKeyFilter = activePeriodFilter
        )
    }
    val weekdayBreakdown = remember(sessionRecords, activePeriodFilter) {
        ReadingHabitEngine.computeWeekdayBreakdownSeconds(
            sessions = sessionRecords,
            periodKeyFilter = activePeriodFilter
        )
    }
    val timeOfDayBreakdown = remember(sessionRecords, activePeriodFilter) {
        ReadingHabitEngine.computeTimeOfDayBreakdownSeconds(
            sessions = sessionRecords,
            periodKeyFilter = activePeriodFilter
        )
    }

    val historyBookOptions = remember(books, sessions) {
        val seen = linkedMapOf<String, String>()
        books.forEach { seen[it.id] = it.title }
        sessions.forEach { s ->
            if (!seen.containsKey(s.bookId) && s.bookId.isNotBlank()) {
                seen[s.bookId] = s.bookTitle
            }
        }
        seen.entries.map { it.key to it.value }
    }

    val filteredHistory = remember(sessions, historyQuery, historyModeFilter, historyBookIdFilter) {
        val q = historyQuery.trim().lowercase()
        sessions.filter { s ->
            val modeOk = historyModeFilter == "ALL" || s.mode == historyModeFilter
            val bookOk = historyBookIdFilter == null || s.bookId == historyBookIdFilter
            val queryOk = q.isEmpty() ||
                s.bookTitle.lowercase().contains(q) ||
                s.chapterTitle.lowercase().contains(q) ||
                s.dayKey.contains(q)
            modeOk && bookOk && queryOk
        }
    }

    AmbientGlowBackdrop(
        modifier = Modifier.fillMaxSize(),
        intensity = layoutProfile.glowIntensity
    ) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .then(if (!outerChrome.hasOuterTopBar) Modifier.statusBarsPadding() else Modifier)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 760.dp)
                .align(Alignment.TopCenter)
        ) {
            // Top bar title
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("agenda_back_btn")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Voltar à Biblioteca",
                        tint = theme.onSurface
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Agenda e Histórico",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = theme.onBackground
                    )
                    Text(
                        text = "Acompanhe ritmo, calendário, metas e lembretes",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant
                    )
                }
                IconButton(
                    onClick = { showGoalDialog = true },
                    modifier = Modifier.testTag("agenda_edit_goal_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Tune,
                        contentDescription = "Configurar meta diária e folgas",
                        tint = theme.primary
                    )
                }
            }

            // Streak & Goal Header Card
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = theme.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.2f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Streak Flame Badge
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (streakStats.currentStreakDays > 0) {
                                Color(0xFFFF8F00).copy(alpha = 0.16f)
                            } else {
                                theme.surfaceVariant.copy(alpha = 0.55f)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocalFireDepartment,
                                    contentDescription = "Sequência de leitura",
                                    tint = if (streakStats.currentStreakDays > 0) Color(0xFFFF8F00) else theme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "${streakStats.currentStreakDays}d",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = theme.onSurface
                                )
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            val goalLabel = if (goalUnit == ReadingGoalUnit.CHAPTERS) {
                                "${streakStats.todayChapters}/${preferences.readingDailyGoalChapters} cap. hoje"
                            } else {
                                "${ReadingHabitEngine.formatDurationPt(streakStats.todaySeconds)} / ${preferences.readingDailyGoalMinutes} min hoje"
                            }
                            Text(
                                text = goalLabel,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = theme.onSurface
                            )
                            Text(
                                text = "Recorde: ${streakStats.bestStreakDays} dia(s) • Hoje: ${ReadingHabitEngine.formatDurationPt(streakStats.todayReadSeconds)} lendo, ${ReadingHabitEngine.formatDurationPt(streakStats.todayAudioSeconds)} áudio",
                                style = MaterialTheme.typography.labelSmall,
                                color = theme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        FilterChip(
                            selected = streakStats.isTodayRestDay,
                            onClick = { onToggleRestDateKey(todayKey) },
                            label = {
                                Text(
                                    text = if (streakStats.isTodayRestDay) "Folga" else "Folga hoje",
                                    fontSize = 11.sp,
                                    maxLines = 1
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Rounded.Bedtime,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = theme.primaryContainer,
                                selectedLabelColor = theme.onPrimaryContainer
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("agenda_today_rest_chip")
                        )
                    }

                    LinearProgressIndicator(
                        progress = { streakStats.goalProgressFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp)),
                        color = if (streakStats.isTodayGoalMet) Color(0xFF2E9E6B) else theme.primary,
                        trackColor = theme.surfaceVariant.copy(alpha = 0.6f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 4 Sub-tabs row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                AgendaSubTab.entries.forEach { tab ->
                    val selected = activeSubTab == tab
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) theme.primary else theme.surfaceVariant.copy(alpha = 0.5f),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { activeSubTab = tab }
                            .testTag(tab.testTag)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 2.dp)
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.label,
                                tint = if (selected) theme.onPrimary else theme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) theme.onPrimary else theme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Tab content
            when (activeSubTab) {
                AgendaSubTab.CALENDAR -> CalendarSubTabContent(
                    year = displayedYear,
                    month = displayedMonth,
                    cells = calendarCells,
                    selectedDayKey = selectedDayKey,
                    sessions = sessions,
                    reminders = reminders,
                    restDaysMask = preferences.readingRestDaysMask,
                    restDateKeys = preferences.readingRestDateKeys,
                    bottomInsetPad = navBottomPad,
                    onPrevMonth = {
                        if (displayedMonth == 1) {
                            displayedMonth = 12
                            displayedYear -= 1
                        } else {
                            displayedMonth -= 1
                        }
                    },
                    onNextMonth = {
                        if (displayedMonth == 12) {
                            displayedMonth = 1
                            displayedYear += 1
                        } else {
                            displayedMonth += 1
                        }
                    },
                    onSelectDay = { selectedDayKey = it },
                    onToggleDayRest = onToggleRestDateKey,
                    onJumpToBookChapter = onJumpToBookChapter,
                    onAddReminderOnSelectedDay = {
                        defaultReminderBookId = null
                        editingReminder = ReadingReminderEntity(
                            id = "",
                            title = "Sessão agendada",
                            hour = 20,
                            minute = 0,
                            daysMask = 0,
                            oneTimeDateKey = selectedDayKey,
                            autoStartAudio = true,
                            enabled = true
                        )
                        showReminderDialog = true
                    }
                )

                AgendaSubTab.HISTORY -> HistorySubTabContent(
                    query = historyQuery,
                    onQueryChange = { historyQuery = it },
                    modeFilter = historyModeFilter,
                    onModeFilterChange = { historyModeFilter = it },
                    bookFilterId = historyBookIdFilter,
                    bookFilterOptions = historyBookOptions,
                    onBookFilterChange = { historyBookIdFilter = it },
                    sessions = filteredHistory,
                    bottomInsetPad = navBottomPad,
                    onOpenManualSession = { showManualSessionDialog = true },
                    onJumpToBookChapter = onJumpToBookChapter,
                    onDeleteSession = onDeleteSession
                )

                AgendaSubTab.SCHEDULE -> ScheduleSubTabContent(
                    books = books,
                    metaByBookId = metaByBookId,
                    reminders = reminders,
                    todayKey = todayKey,
                    bottomInsetPad = navBottomPad,
                    onAddReminder = {
                        onRequestNotifPermission()
                        editingReminder = null
                        defaultReminderBookId = null
                        showReminderDialog = true
                    },
                    onEditReminder = {
                        editingReminder = it
                        defaultReminderBookId = it.bookId
                        showReminderDialog = true
                    },
                    onToggleReminder = { id, enabled ->
                        if (enabled) onRequestNotifPermission()
                        onToggleReminder(id, enabled)
                    },
                    onDeleteReminder = onDeleteReminder,
                    onOpenBookPlan = { planningBook = it }
                )

                AgendaSubTab.STATS -> StatsSubTabContent(
                    displayedYear = displayedYear,
                    monthLabel = ReadingHabitEngine.formatMonthLabelPt(displayedYear, displayedMonth),
                    statsScope = statsScope,
                    onScopeChange = { statsScope = it },
                    stats = periodStats,
                    weekdayBreakdown = weekdayBreakdown,
                    timeOfDayBreakdown = timeOfDayBreakdown,
                    annualGoalBooks = preferences.annualReadingGoalBooks,
                    onEditAnnualGoal = { showAnnualGoalDialog = true },
                    books = books,
                    metaByBookId = metaByBookId,
                    activePeriodFilter = activePeriodFilter,
                    bottomInsetPad = navBottomPad,
                    onOpenBookPlan = { planningBook = it },
                    onExportLocalBackup = onExportLocalBackup,
                    onImportLocalBackup = onImportLocalBackup
                )
            }
        }

        if (activeSubTab == AgendaSubTab.SCHEDULE) {
            FloatingActionButton(
                onClick = {
                    onRequestNotifPermission()
                    editingReminder = null
                    defaultReminderBookId = null
                    showReminderDialog = true
                },
                containerColor = theme.primary,
                contentColor = theme.onPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + navBottomPad)
                    .testTag("agenda_add_reminder_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Novo lembrete de leitura")
            }
        }
    }
    }

    if (showGoalDialog) {
        GoalAndRestDaysDialog(
            goalMinutes = preferences.readingDailyGoalMinutes,
            goalChapters = preferences.readingDailyGoalChapters,
            goalUnit = goalUnit,
            restDaysMask = preferences.readingRestDaysMask,
            todayIsRestDay = streakStats.isTodayRestDay,
            onDismiss = { showGoalDialog = false },
            onSave = { min, ch, unit, mask ->
                onUpdateGoalAndRest(min, ch, unit, mask)
                showGoalDialog = false
            },
            onToggleTodayRest = { onToggleRestDateKey(todayKey) }
        )
    }

    if (showReminderDialog) {
        val cleanInitial = editingReminder?.takeIf { it.id.isNotBlank() } ?: editingReminder
        ReminderEditorDialog(
            initial = cleanInitial?.let { if (it.id.isBlank()) it.copy(id = "rem_${java.util.UUID.randomUUID().toString().replace("-", "").take(16)}") else it },
            books = books,
            todayKey = todayKey,
            defaultBookId = defaultReminderBookId,
            onDismiss = {
                showReminderDialog = false
                editingReminder = null
            },
            onSave = { rem ->
                onRequestNotifPermission()
                onSaveReminder(rem)
                showReminderDialog = false
                editingReminder = null
            }
        )
    }

    planningBook?.let { book ->
        BookPlanDialog(
            book = book,
            meta = metaByBookId[book.id],
            todayKey = todayKey,
            onDismiss = { planningBook = null },
            onSave = { st, targetDate ->
                onUpdateBookMeta(book.id, st, targetDate)
                planningBook = null
            },
            onCreateReminderForBook = { targetBook, _ ->
                planningBook = null
                onRequestNotifPermission()
                editingReminder = null
                defaultReminderBookId = targetBook.id
                showReminderDialog = true
            }
        )
    }

    if (showManualSessionDialog) {
        ManualSessionDialog(
            books = books,
            todayKey = todayKey,
            defaultSpeechRate = preferences.ttsSpeechRate,
            onDismiss = { showManualSessionDialog = false },
            onSave = { entity ->
                onAddManualSession(entity)
                showManualSessionDialog = false
            }
        )
    }

    if (showAnnualGoalDialog) {
        AnnualGoalDialog(
            year = displayedYear,
            currentTarget = preferences.annualReadingGoalBooks,
            onDismiss = { showAnnualGoalDialog = false },
            onSave = { target ->
                onUpdateAnnualGoalBooks(target)
                showAnnualGoalDialog = false
            }
        )
    }
}

@Composable
private fun CalendarSubTabContent(
    year: Int,
    month: Int,
    cells: List<CalendarDayCell>,
    selectedDayKey: String,
    sessions: List<ReadingSessionEntity>,
    reminders: List<ReadingReminderEntity>,
    restDaysMask: Int,
    restDateKeys: Set<String>,
    bottomInsetPad: androidx.compose.ui.unit.Dp = 0.dp,
    onPrevMonth: () -> Unit,
    onNextMonth: () -> Unit,
    onSelectDay: (String) -> Unit,
    onToggleDayRest: (String) -> Unit,
    onJumpToBookChapter: (String, Int) -> Unit,
    onAddReminderOnSelectedDay: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val selectedDaySessions = remember(sessions, selectedDayKey) {
        sessions.filter { it.dayKey == selectedDayKey }
    }
    val selectedDayIsRest = remember(selectedDayKey, restDaysMask, restDateKeys) {
        ReadingHabitEngine.isRestDay(selectedDayKey, restDaysMask, restDateKeys)
    }
    val selectedDayReminders = remember(reminders, selectedDayKey) {
        val bit = ReadingHabitEngine.weekdayBitForDayKey(selectedDayKey)
        reminders.filter { r ->
            r.enabled && (
                (r.daysMask != 0 && bit != null && (r.daysMask and (1 shl bit)) != 0) ||
                    (r.daysMask == 0 && r.oneTimeDateKey == selectedDayKey)
                )
        }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp + bottomInsetPad, top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = theme.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.18f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        IconButton(onClick = onPrevMonth, modifier = Modifier.testTag("calendar_prev_month")) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Mês anterior")
                        }
                        Text(
                            text = ReadingHabitEngine.formatMonthLabelPt(year, month),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        IconButton(onClick = onNextMonth, modifier = Modifier.testTag("calendar_next_month")) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Próximo mês")
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth()) {
                        ReadingHabitEngine.WEEKDAY_LABELS_PT.forEach { label ->
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall,
                                color = theme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }

                    cells.chunked(7).forEach { week ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            week.forEach { cell ->
                                CalendarHeatCell(
                                    cell = cell,
                                    selected = cell.dayKey == selectedDayKey,
                                    onClick = { onSelectDay(cell.dayKey) },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text("Menos", style = MaterialTheme.typography.labelSmall, color = theme.onSurfaceVariant)
                            (0..4).forEach { lvl ->
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(RoundedCornerShape(3.dp))
                                        .background(heatColorForLevel(lvl, theme.primary, theme.surfaceVariant))
                                )
                            }
                            Text("Mais", style = MaterialTheme.typography.labelSmall, color = theme.onSurfaceVariant)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(modifier = Modifier.size(7.dp).clip(CircleShape).background(Color(0xFFFFB300)))
                            Text("Lembrete", style = MaterialTheme.typography.labelSmall, color = theme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = theme.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.18f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Dia ${ReadingHabitEngine.formatShortDatePt(selectedDayKey)}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            val totalSec = selectedDaySessions.sumOf { it.durationSeconds }
                            val readSec = selectedDaySessions.filter { it.mode == ReadingHabitEngine.MODE_READ }.sumOf { it.durationSeconds }
                            val audioSec = selectedDaySessions.filter { it.mode == ReadingHabitEngine.MODE_AUDIO }.sumOf { it.durationSeconds }
                            Text(
                                text = if (totalSec > 0) {
                                    "${ReadingHabitEngine.formatDurationPt(totalSec)} • ${ReadingHabitEngine.formatDurationPt(readSec)} lendo • ${ReadingHabitEngine.formatDurationPt(audioSec)} áudio"
                                } else if (selectedDayIsRest) {
                                    "Dia de descanso (sequência protegida)"
                                } else {
                                    "Nenhuma sessão registrada neste dia"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                        }
                        FilterChip(
                            selected = selectedDayIsRest,
                            onClick = { onToggleDayRest(selectedDayKey) },
                            label = { Text(if (selectedDayIsRest) "Folga" else "Marcar folga") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }

                    if (selectedDayReminders.isNotEmpty()) {
                        HorizontalDivider(color = theme.outline.copy(alpha = 0.2f))
                        selectedDayReminders.forEach { r ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.NotificationsActive,
                                    contentDescription = null,
                                    tint = Color(0xFFFFB300),
                                    modifier = Modifier.size(18.dp)
                                )
                                Text(
                                    text = "${ReadingHabitEngine.formatTimeHm(r.hour, r.minute)} — ${r.title}",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                        }
                    }

                    if (selectedDaySessions.isNotEmpty()) {
                        HorizontalDivider(color = theme.outline.copy(alpha = 0.2f))
                        selectedDaySessions.forEach { s ->
                            CompactSessionRow(
                                session = s,
                                onClick = { onJumpToBookChapter(s.bookId, s.chapterIndex) }
                            )
                        }
                    }

                    OutlinedButton(
                        onClick = onAddReminderOnSelectedDay,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.EventAvailable, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Agendar sessão neste dia")
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarHeatCell(
    cell: CalendarDayCell,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current
    val bgColor = if (cell.inCurrentMonth) {
        heatColorForLevel(cell.heatLevel, theme.primary, theme.surfaceVariant.copy(alpha = 0.45f))
    } else {
        theme.surfaceVariant.copy(alpha = 0.14f)
    }
    val textColor = when {
        !cell.inCurrentMonth -> theme.onSurfaceVariant.copy(alpha = 0.45f)
        cell.heatLevel >= 3 -> theme.onPrimary
        else -> theme.onSurface
    }
    val borderColor = when {
        selected -> theme.primary
        cell.isToday -> theme.secondary
        else -> Color.Transparent
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(bgColor)
            .border(
                width = if (selected) 2.dp else if (cell.isToday) 1.5.dp else 0.dp,
                color = borderColor,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .testTag("calendar_day_${cell.dayKey}"),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "${cell.dayOfMonth}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (cell.isToday || selected) FontWeight.ExtraBold else FontWeight.Medium,
            color = textColor
        )
        if (cell.hasReminder) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(4.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFFFB300))
            )
        }
        if (cell.isRestDay && cell.totalSeconds == 0) {
            Icon(
                imageVector = Icons.Rounded.Bedtime,
                contentDescription = "Folga",
                tint = theme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 2.dp)
                    .size(10.dp)
            )
        }
    }
}

private fun heatColorForLevel(level: Int, primary: Color, empty: Color): Color = when (level) {
    0 -> empty
    1 -> primary.copy(alpha = 0.25f)
    2 -> primary.copy(alpha = 0.48f)
    3 -> primary.copy(alpha = 0.76f)
    else -> primary
}

@Composable
private fun CompactSessionRow(
    session: ReadingSessionEntity,
    onClick: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val isAudio = session.mode == ReadingHabitEngine.MODE_AUDIO
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(10.dp),
            color = if (isAudio) theme.secondary.copy(alpha = 0.18f) else theme.primaryContainer
        ) {
            Icon(
                imageVector = if (isAudio) Icons.Rounded.Headphones else Icons.AutoMirrored.Rounded.MenuBook,
                contentDescription = if (isAudio) "Áudio" else "Leitura",
                tint = if (isAudio) theme.secondary else theme.onPrimaryContainer,
                modifier = Modifier
                    .padding(8.dp)
                    .size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = session.bookTitle,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = session.chapterTitle.ifBlank { "Capítulo ${session.chapterIndex + 1}" },
                style = MaterialTheme.typography.bodySmall,
                color = theme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = ReadingHabitEngine.formatDurationPt(session.durationSeconds),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = theme.primary
            )
            if (isAudio) {
                Text(
                    text = String.format(Locale.US, "%.2fx", session.speechRate),
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun HistorySubTabContent(
    query: String,
    onQueryChange: (String) -> Unit,
    modeFilter: String,
    onModeFilterChange: (String) -> Unit,
    bookFilterId: String?,
    bookFilterOptions: List<Pair<String, String>>,
    onBookFilterChange: (String?) -> Unit,
    sessions: List<ReadingSessionEntity>,
    bottomInsetPad: androidx.compose.ui.unit.Dp = 0.dp,
    onOpenManualSession: () -> Unit,
    onJumpToBookChapter: (String, Int) -> Unit,
    onDeleteSession: (String) -> Unit
) {
    val theme = LocalReaderTheme.current
    var bookDropdownExpanded by remember { mutableStateOf(false) }
    val activeBookFilterLabel = remember(bookFilterId, bookFilterOptions) {
        bookFilterOptions.firstOrNull { it.first == bookFilterId }?.second ?: "Todos os livros"
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = query,
                onValueChange = onQueryChange,
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                placeholder = { Text("Buscar livro ou data...") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .weight(1f)
                    .testTag("history_search_input")
            )
            Button(
                onClick = onOpenManualSession,
                shape = RoundedCornerShape(14.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
                modifier = Modifier
                    .heightIn(min = 52.dp)
                    .testTag("history_add_manual_button")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Registrar", maxLines = 1)
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            listOf("ALL" to "Todos", "READ" to "Leitura", "AUDIO" to "Áudio").forEach { (code, label) ->
                FilterChip(
                    selected = modeFilter == code,
                    onClick = { onModeFilterChange(code) },
                    label = { Text(label, maxLines = 1) },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                FilterChip(
                    selected = bookFilterId != null,
                    onClick = { bookDropdownExpanded = true },
                    leadingIcon = {
                        Icon(Icons.Rounded.FilterList, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = {
                        Text(
                            text = activeBookFilterLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("history_book_filter_chip")
                )
                DropdownMenu(
                    expanded = bookDropdownExpanded,
                    onDismissRequest = { bookDropdownExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = if (bookFilterId == null) "✓ Todos os livros" else "Todos os livros",
                                fontWeight = if (bookFilterId == null) FontWeight.Bold else FontWeight.Normal
                            )
                        },
                        onClick = {
                            onBookFilterChange(null)
                            bookDropdownExpanded = false
                        }
                    )
                    bookFilterOptions.forEach { (id, title) ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = if (bookFilterId == id) "✓ $title" else title,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    fontWeight = if (bookFilterId == id) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                onBookFilterChange(id)
                                bookDropdownExpanded = false
                            }
                        )
                    }
                }
            }
        }

        if (sessions.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(
                        Icons.Rounded.History,
                        contentDescription = null,
                        tint = theme.onSurfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.size(44.dp)
                    )
                    Text(
                        text = "Nenhuma sessão encontrada ainda.",
                        style = MaterialTheme.typography.titleMedium,
                        color = theme.onSurfaceVariant
                    )
                    Text(
                        text = "Ao ler ou ouvir seus livros, as sessões aparecem aqui automaticamente.",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp + bottomInsetPad, top = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(sessions, key = { it.id }) { s ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = theme.surface.copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.16f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onJumpToBookChapter(s.bookId, s.chapterIndex) }
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            val isAudio = s.mode == ReadingHabitEngine.MODE_AUDIO
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isAudio) theme.secondary.copy(alpha = 0.18f) else theme.primaryContainer
                            ) {
                                Icon(
                                    imageVector = if (isAudio) Icons.Rounded.Headphones else Icons.AutoMirrored.Rounded.MenuBook,
                                    contentDescription = if (isAudio) "Áudio" else "Leitura",
                                    tint = if (isAudio) theme.secondary else theme.onPrimaryContainer,
                                    modifier = Modifier.padding(8.dp).size(18.dp)
                                )
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = s.bookTitle,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${s.chapterTitle.ifBlank { "Cap. ${s.chapterIndex + 1}" }} • ${ReadingHabitEngine.formatShortDatePt(s.dayKey)}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = theme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = buildString {
                                        append(ReadingHabitEngine.formatDurationPt(s.durationSeconds))
                                        if (isAudio) append(String.format(Locale.US, " • %.2fx", s.speechRate))
                                        if (s.chaptersCompletedDelta > 0) append(" • +${s.chaptersCompletedDelta} cap.")
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = theme.primary,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            IconButton(
                                onClick = { onDeleteSession(s.id) },
                                modifier = Modifier.testTag("delete_session_${s.id}")
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remover sessão",
                                    tint = theme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ScheduleSubTabContent(
    books: List<BookEntity>,
    metaByBookId: Map<String, BookReadingMetaEntity>,
    reminders: List<ReadingReminderEntity>,
    todayKey: String,
    bottomInsetPad: androidx.compose.ui.unit.Dp = 0.dp,
    onAddReminder: () -> Unit,
    onEditReminder: (ReadingReminderEntity) -> Unit,
    onToggleReminder: (String, Boolean) -> Unit,
    onDeleteReminder: (String) -> Unit,
    onOpenBookPlan: (BookEntity) -> Unit
) {
    val theme = LocalReaderTheme.current
    val plannedBooks = remember(books, metaByBookId) {
        books.filter { !metaByBookId[it.id]?.targetFinishDateKey.isNullOrBlank() }
    }

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 96.dp + bottomInsetPad, top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Lembretes e agendamentos",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                TextButton(
                    onClick = onAddReminder,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Adicionar")
                }
            }
        }

        if (reminders.isEmpty()) {
            item {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = theme.surface.copy(alpha = 0.9f),
                    border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.16f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Alarm, null, tint = theme.primary, modifier = Modifier.size(34.dp))
                        Text("Nenhum lembrete agendado", fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Crie horários recorrentes, sessões únicas ou lembretes com ação rápida \"Ouvir agora\" e \"Adiar 30 min\".",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = onAddReminder,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Criar primeiro lembrete")
                        }
                    }
                }
            }
        } else {
            items(reminders, key = { it.id }) { rem ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = theme.surface.copy(alpha = 0.94f),
                    border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.16f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onEditReminder(rem) }
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = ReadingHabitEngine.formatTimeHm(rem.hour, rem.minute),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = if (rem.enabled) theme.primary else theme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = rem.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = ReadingHabitEngine.formatDaysMaskPt(rem.daysMask, rem.oneTimeDateKey),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = theme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = rem.enabled,
                                onCheckedChange = { onToggleReminder(rem.id, it) }
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = rem.bookTitle?.let { "Livro: $it" } ?: "Lembrete geral",
                                style = MaterialTheme.typography.labelSmall,
                                color = theme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Row {
                                IconButton(onClick = { onEditReminder(rem) }) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Editar lembrete", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onDeleteReminder(rem.id) }) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Excluir lembrete", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = "Planos de leitura por prazo",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Toque em um livro para definir prazo de término e calcular capítulos/dia.",
                style = MaterialTheme.typography.bodySmall,
                color = theme.onSurfaceVariant
            )
        }

        if (plannedBooks.isNotEmpty()) {
            items(plannedBooks, key = { "plan_${it.id}" }) { book ->
                val meta = metaByBookId[book.id]
                val targetKey = meta?.targetFinishDateKey.orEmpty()
                val avgMin = meta?.avgMinutesPerChapter ?: 12
                val plan = ReadingHabitEngine.computeBookReadingPlan(
                    totalChapters = book.totalChapters,
                    currentChapterIndex = book.currentChapterIndex,
                    targetFinishDateKey = targetKey,
                    todayKey = todayKey,
                    avgMinutesPerChapter = avgMin
                )
                val etaText = ReadingHabitEngine.formatRemainingEtaPt(
                    ReadingHabitEngine.estimateRemainingMinutesForBook(
                        totalChapters = book.totalChapters,
                        currentChapterIndex = book.currentChapterIndex,
                        progressPercent = book.progressPercent,
                        avgMinutesPerChapter = avgMin
                    )
                )
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = theme.primaryContainer.copy(alpha = 0.3f),
                    border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.25f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenBookPlan(book) }
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(book.title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "Meta: até ${ReadingHabitEngine.formatShortDatePt(targetKey)} • ${String.format(Locale.US, "%.1f", plan.chaptersPerDay)} cap/dia (~${plan.minutesPerDay} min/dia)",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (plan.isPastDue) MaterialTheme.colorScheme.error else theme.primary
                        )
                        Text(
                            text = etaText,
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        items(books.filter { it !in plannedBooks }.take(8), key = { "unplanned_${it.id}" }) { book ->
            val meta = metaByBookId[book.id]
            val etaText = ReadingHabitEngine.formatRemainingEtaPt(
                ReadingHabitEngine.estimateRemainingMinutesForBook(
                    totalChapters = book.totalChapters,
                    currentChapterIndex = book.currentChapterIndex,
                    progressPercent = book.progressPercent,
                    avgMinutesPerChapter = meta?.avgMinutesPerChapter ?: 12
                )
            )
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = theme.surface.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.14f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenBookPlan(book) }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(book.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = "Cap. ${book.currentChapterIndex + 1}/${book.totalChapters} • $etaText • Definir prazo",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = theme.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatsSubTabContent(
    displayedYear: Int,
    monthLabel: String,
    statsScope: String,
    onScopeChange: (String) -> Unit,
    stats: com.example.engine.PeriodReadingStats,
    weekdayBreakdown: List<Int>,
    timeOfDayBreakdown: List<Pair<String, Int>>,
    annualGoalBooks: Int,
    onEditAnnualGoal: () -> Unit,
    books: List<BookEntity>,
    metaByBookId: Map<String, BookReadingMetaEntity>,
    activePeriodFilter: String?,
    bottomInsetPad: androidx.compose.ui.unit.Dp = 0.dp,
    onOpenBookPlan: (BookEntity) -> Unit,
    onExportLocalBackup: () -> Unit,
    onImportLocalBackup: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val completedBooks = remember(books, metaByBookId, activePeriodFilter) {
        books.filter { b ->
            val m = metaByBookId[b.id]
            val isCompleted = m?.status == BookReadingStatus.COMPLETED.code || b.progressPercent >= 0.99
            if (!isCompleted) return@filter false
            if (activePeriodFilter.isNullOrBlank()) return@filter true
            val finishedKey = m?.finishedDateKey
            finishedKey.isNullOrBlank() || finishedKey.startsWith(activePeriodFilter)
        }
    }
    val annualCompletedCount = remember(books, metaByBookId, displayedYear) {
        val yearPrefix = String.format(Locale.US, "%04d-", displayedYear)
        books.count { b ->
            val m = metaByBookId[b.id]
            val isCompleted = m?.status == BookReadingStatus.COMPLETED.code || b.progressPercent >= 0.99
            if (!isCompleted) return@count false
            val finishedKey = m?.finishedDateKey
            finishedKey.isNullOrBlank() || finishedKey.startsWith(yearPrefix)
        }
    }
    val annualFraction = (annualCompletedCount.toFloat() / annualGoalBooks.coerceAtLeast(1).toFloat()).coerceIn(0f, 1f)

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 32.dp + bottomInsetPad, top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilterChip(
                    selected = statsScope == "MONTH",
                    onClick = { onScopeChange("MONTH") },
                    label = { Text(monthLabel) },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("stats_scope_month")
                )
                FilterChip(
                    selected = statsScope == "YEAR",
                    onClick = { onScopeChange("YEAR") },
                    label = { Text("Ano $displayedYear") },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("stats_scope_year")
                )
                FilterChip(
                    selected = statsScope == "ALL",
                    onClick = { onScopeChange("ALL") },
                    label = { Text("Total") },
                    modifier = Modifier.heightIn(min = 48.dp).testTag("stats_scope_all")
                )
            }
        }

        // Annual reading challenge card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = theme.primaryContainer.copy(alpha = 0.28f),
                border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.28f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.EmojiEvents,
                            contentDescription = "Desafio anual",
                            tint = Color(0xFFFFB300),
                            modifier = Modifier.size(26.dp)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Desafio de leitura $displayedYear",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "$annualCompletedCount de $annualGoalBooks livros concluídos (${(annualFraction * 100).toInt()}%)",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = onEditAnnualGoal,
                            modifier = Modifier.testTag("stats_edit_annual_goal_button")
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Editar meta anual", tint = theme.primary)
                        }
                    }
                    LinearProgressIndicator(
                        progress = { annualFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(10.dp)
                            .clip(RoundedCornerShape(5.dp)),
                        color = if (annualCompletedCount >= annualGoalBooks) Color(0xFF2E9E6B) else theme.primary,
                        trackColor = theme.surfaceVariant.copy(alpha = 0.6f)
                    )
                }
            }
        }

        // Visual vs Audio bar chart
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = theme.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.16f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Leitura visual vs. Áudio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    val readColor = theme.primary
                    val audioColor = theme.secondary
                    val trackColor = theme.surfaceVariant.copy(alpha = 0.55f)
                    val audioFrac = stats.audioShareFraction
                    val readFrac = if (stats.totalSeconds <= 0) 0f else (1f - audioFrac).coerceIn(0f, 1f)

                    Canvas(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(22.dp)
                            .clip(RoundedCornerShape(11.dp))
                    ) {
                        drawRoundRect(
                            color = trackColor,
                            size = size,
                            cornerRadius = CornerRadius(11.dp.toPx())
                        )
                        if (readFrac > 0f) {
                            drawRect(
                                color = readColor,
                                topLeft = Offset.Zero,
                                size = Size(size.width * readFrac, size.height)
                            )
                        }
                        if (audioFrac > 0f) {
                            drawRect(
                                color = audioColor,
                                topLeft = Offset(size.width * readFrac, 0f),
                                size = Size(size.width * audioFrac, size.height)
                            )
                        }
                    }

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(readColor))
                            Text(
                                text = "Leitura: ${ReadingHabitEngine.formatDurationPt(stats.totalReadSeconds)}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(audioColor))
                            Text(
                                text = "Áudio: ${ReadingHabitEngine.formatDurationPt(stats.totalAudioSeconds)}",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            }
        }

        // Weekday breakdown bar chart
        item {
            val maxWd = (weekdayBreakdown.maxOrNull() ?: 0).coerceAtLeast(1)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = theme.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.16f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Ritmo por dia da semana", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(108.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        ReadingHabitEngine.WEEKDAY_LABELS_PT.forEachIndexed { idx, label ->
                            val sec = weekdayBreakdown.getOrElse(idx) { 0 }
                            val frac = if (sec <= 0) 0.04f else (sec.toFloat() / maxWd.toFloat()).coerceIn(0.08f, 1f)
                            val mins = sec / 60
                            Column(
                                modifier = Modifier.weight(1f),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom
                            ) {
                                Text(
                                    text = if (mins > 0) "${mins}m" else "-",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = theme.onSurfaceVariant,
                                    fontSize = 10.sp,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height((68f * frac).dp)
                                        .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 3.dp, bottomEnd = 3.dp))
                                        .background(if (sec > 0) theme.primary else theme.surfaceVariant.copy(alpha = 0.5f))
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Medium,
                                    color = theme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }

        // Time of day distribution
        item {
            val totalTod = timeOfDayBreakdown.sumOf { it.second }.coerceAtLeast(1)
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = theme.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.16f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(Icons.Rounded.Schedule, contentDescription = null, tint = theme.primary, modifier = Modifier.size(18.dp))
                        Text("Horário favorito", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    }
                    timeOfDayBreakdown.forEach { (label, sec) ->
                        val frac = if (sec <= 0) 0f else (sec.toFloat() / totalTod.toFloat()).coerceIn(0f, 1f)
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text(label, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                                Text(
                                    text = if (sec > 0) "${ReadingHabitEngine.formatDurationPt(sec)} (${(frac * 100).toInt()}%)" else "0 min",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = theme.onSurfaceVariant
                                )
                            }
                            LinearProgressIndicator(
                                progress = { frac },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(7.dp)
                                    .clip(RoundedCornerShape(4.dp)),
                                color = theme.secondary,
                                trackColor = theme.surfaceVariant.copy(alpha = 0.45f)
                            )
                        }
                    }
                }
            }
        }

        // KPI metrics grid
        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatMetricCard(
                    title = "Tempo total",
                    value = ReadingHabitEngine.formatDurationPt(stats.totalSeconds),
                    subtitle = "${stats.activeDaysCount} dia(s) ativo(s)",
                    icon = Icons.Rounded.History,
                    modifier = Modifier.weight(1f)
                )
                StatMetricCard(
                    title = "Média diária",
                    value = ReadingHabitEngine.formatDurationPt(stats.averageDailySeconds),
                    subtitle = "${stats.totalChaptersCompleted} cap. concluído(s)",
                    icon = Icons.Rounded.BarChart,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatMetricCard(
                    title = "Velocidade favorita",
                    value = String.format(Locale.US, "%.2fx", stats.topSpeechRate),
                    subtitle = "Narração de áudio",
                    icon = Icons.Rounded.Speed,
                    modifier = Modifier.weight(1f)
                )
                StatMetricCard(
                    title = "Livros concluídos",
                    value = "${completedBooks.size}",
                    subtitle = when (statsScope) {
                        "MONTH" -> "Neste mês"
                        "YEAR" -> "Em $displayedYear"
                        else -> "No histórico"
                    },
                    icon = Icons.Rounded.EventAvailable,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Local JSON Backup Card
        item {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = theme.surface.copy(alpha = 0.94f),
                border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.16f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Backup local (JSON)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Exporte ou restaure seu histórico, planos, lembretes, destaques e marcadores sem depender da nuvem.",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(
                            onClick = onExportLocalBackup,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("stats_export_backup_button")
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Exportar JSON", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = onImportLocalBackup,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("stats_import_backup_button")
                        ) {
                            Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restaurar JSON", maxLines = 1)
                        }
                    }
                }
            }
        }

        item {
            Text(
                text = "Status dos livros",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(top = 4.dp)
            )
            Text(
                text = "Toque para alterar entre Quero ler, Lendo, Pausado ou Concluído.",
                style = MaterialTheme.typography.bodySmall,
                color = theme.onSurfaceVariant
            )
        }

        items(books, key = { "stat_book_${it.id}" }) { b ->
            val m = metaByBookId[b.id]
            val st = if (m != null) BookReadingStatus.fromCode(m.status)
            else if (b.progressPercent >= 0.99) BookReadingStatus.COMPLETED
            else BookReadingStatus.READING

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = theme.surface.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.14f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpenBookPlan(b) }
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(b.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val dateInfo = when {
                            st == BookReadingStatus.COMPLETED && !m?.finishedDateKey.isNullOrBlank() ->
                                "Concluído em ${ReadingHabitEngine.formatShortDatePt(m?.finishedDateKey)}"
                            !m?.startedDateKey.isNullOrBlank() ->
                                "Iniciado em ${ReadingHabitEngine.formatShortDatePt(m?.startedDateKey)}"
                            else -> "${(b.progressPercent * 100).toInt()}% concluído"
                        }
                        Text(dateInfo, style = MaterialTheme.typography.labelSmall, color = theme.onSurfaceVariant)
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = theme.primaryContainer.copy(alpha = 0.65f)
                    ) {
                        Text(
                            text = st.labelPt,
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold,
                            color = theme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatMetricCard(
    title: String,
    value: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = theme.surface.copy(alpha = 0.94f),
        border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.16f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(icon, contentDescription = null, tint = theme.primary, modifier = Modifier.size(16.dp))
                Text(title, style = MaterialTheme.typography.labelSmall, color = theme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = theme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = theme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
