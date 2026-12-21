package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AlarmAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.BookEntity
import com.example.data.local.BookReadingMetaEntity
import com.example.data.local.ReadingReminderEntity
import com.example.engine.BookReadingStatus
import com.example.engine.ReadingGoalUnit
import com.example.engine.ReadingHabitEngine
import com.example.ui.theme.LocalReaderTheme
import java.util.Locale
import java.util.UUID

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GoalAndRestDaysDialog(
    goalMinutes: Int,
    goalChapters: Int,
    goalUnit: ReadingGoalUnit,
    restDaysMask: Int,
    todayIsRestDay: Boolean,
    onDismiss: () -> Unit,
    onSave: (minutes: Int, chapters: Int, unit: ReadingGoalUnit, restMask: Int) -> Unit,
    onToggleTodayRest: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var selectedUnit by remember(goalUnit) { mutableStateOf(goalUnit) }
    var minutes by remember(goalMinutes) { mutableIntStateOf(goalMinutes.coerceIn(5, 360)) }
    var chapters by remember(goalChapters) { mutableIntStateOf(goalChapters.coerceIn(1, 30)) }
    var mask by remember(restDaysMask) { mutableIntStateOf(restDaysMask and 0b1111111) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text("Meta diária e folgas", fontWeight = FontWeight.Bold)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Tipo de meta",
                    style = MaterialTheme.typography.labelLarge,
                    color = theme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ReadingGoalUnit.entries.forEach { unit ->
                        val active = selectedUnit == unit
                        FilterChip(
                            selected = active,
                            onClick = { selectedUnit = unit },
                            label = { Text(unit.labelPt, maxLines = 1) },
                            leadingIcon = if (active) {
                                { Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .testTag("goal_unit_${unit.code.lowercase()}")
                        )
                    }
                }

                if (selectedUnit == ReadingGoalUnit.MINUTES) {
                    StepperRow(
                        label = "Minutos por dia",
                        valueText = "$minutes min",
                        onDecrement = { minutes = (minutes - 5).coerceAtLeast(5) },
                        onIncrement = { minutes = (minutes + 5).coerceAtMost(360) },
                        decrementTag = "goal_minutes_minus",
                        incrementTag = "goal_minutes_plus"
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(10, 15, 20, 30, 45, 60).forEach { preset ->
                            FilterChip(
                                selected = minutes == preset,
                                onClick = { minutes = preset },
                                label = { Text("${preset}m") },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                } else {
                    StepperRow(
                        label = "Capítulos por dia",
                        valueText = if (chapters == 1) "1 capítulo" else "$chapters capítulos",
                        onDecrement = { chapters = (chapters - 1).coerceAtLeast(1) },
                        onIncrement = { chapters = (chapters + 1).coerceAtMost(30) },
                        decrementTag = "goal_chapters_minus",
                        incrementTag = "goal_chapters_plus"
                    )
                }

                HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

                Text(
                    text = "Dias fixos de descanso",
                    style = MaterialTheme.typography.labelLarge,
                    color = theme.onSurfaceVariant
                )
                Text(
                    text = "Nos dias marcados como descanso, sua sequência (streak) é preservada sem contar como falha.",
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.onSurfaceVariant
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ReadingHabitEngine.WEEKDAY_LABELS_PT.forEachIndexed { idx, label ->
                        val bit = 1 shl idx
                        val selected = (mask and bit) != 0
                        FilterChip(
                            selected = selected,
                            onClick = { mask = mask xor bit },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = theme.primaryContainer,
                                selectedLabelColor = theme.onPrimaryContainer
                            ),
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("rest_day_chip_$idx")
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = theme.surfaceVariant.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.2f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Folga hoje", style = MaterialTheme.typography.titleSmall)
                            Text(
                                text = "Protege sua sequência apenas hoje",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = todayIsRestDay,
                            onCheckedChange = { onToggleTodayRest() },
                            modifier = Modifier.testTag("dialog_today_rest_switch")
                        )
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
        confirmButton = {
            Button(
                onClick = { onSave(minutes, chapters, selectedUnit, mask) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("save_goal_dialog_button")
            ) {
                Text("Salvar")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReminderEditorDialog(
    initial: ReadingReminderEntity?,
    books: List<BookEntity>,
    todayKey: String,
    defaultBookId: String? = null,
    onDismiss: () -> Unit,
    onSave: (ReadingReminderEntity) -> Unit
) {
    val theme = LocalReaderTheme.current
    var title by remember(initial) { mutableStateOf(initial?.title ?: "Hora de ler") }
    var selectedBookId by remember(initial, defaultBookId) {
        mutableStateOf(initial?.bookId ?: defaultBookId)
    }
    var bookMenuExpanded by remember { mutableStateOf(false) }
    var hour by remember(initial) { mutableIntStateOf(initial?.hour ?: 20) }
    var minute by remember(initial) { mutableIntStateOf(initial?.minute ?: 0) }
    var isOneTime by remember(initial) { mutableStateOf(initial != null && initial.daysMask == 0) }
    var daysMask by remember(initial) {
        mutableIntStateOf(
            if (initial == null) 0b1111111
            else if (initial.daysMask == 0) 0b1111111
            else initial.daysMask and 0b1111111
        )
    }
    var oneTimeDate by remember(initial, todayKey) {
        mutableStateOf(initial?.oneTimeDateKey ?: ReadingHabitEngine.addDaysToDayKey(todayKey, 1))
    }
    var autoStartAudio by remember(initial) { mutableStateOf(initial?.autoStartAudio ?: true) }
    var enabled by remember(initial) { mutableStateOf(initial?.enabled ?: true) }

    val selectedBook = books.firstOrNull { it.id == selectedBookId }
    val validOneTime = !isOneTime || ReadingHabitEngine.parseDayKey(oneTimeDate) != null
    val canSave = title.trim().isNotEmpty() && validOneTime && (isOneTime || daysMask != 0)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (initial == null) "Novo lembrete" else "Editar lembrete",
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { if (it.length <= 160) title = it },
                    label = { Text("Título") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reminder_title_input")
                )

                Box(modifier = Modifier.fillMaxWidth()) {
                    OutlinedButton(
                        onClick = { bookMenuExpanded = true },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("reminder_book_picker")
                    ) {
                        Text(
                            text = selectedBook?.title?.let { "Livro: $it" } ?: "Qualquer livro (geral)",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    DropdownMenu(
                        expanded = bookMenuExpanded,
                        onDismissRequest = { bookMenuExpanded = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Qualquer livro (geral)") },
                            onClick = {
                                selectedBookId = null
                                bookMenuExpanded = false
                            }
                        )
                        books.forEach { b ->
                            DropdownMenuItem(
                                text = {
                                    Text(b.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                },
                                onClick = {
                                    selectedBookId = b.id
                                    if (title == "Hora de ler") {
                                        title = "Ler ${b.title.take(36)}"
                                    }
                                    bookMenuExpanded = false
                                }
                            )
                        }
                    }
                }

                // Hour & minute selector
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = theme.surfaceVariant.copy(alpha = 0.4f),
                    border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.2f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Horário: ${ReadingHabitEngine.formatTimeHm(hour, minute)}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = theme.primary
                        )
                        StepperRow(
                            label = "Hora",
                            valueText = String.format(Locale.US, "%02dh", hour),
                            onDecrement = { hour = (hour + 23) % 24 },
                            onIncrement = { hour = (hour + 1) % 24 },
                            decrementTag = "reminder_hour_minus",
                            incrementTag = "reminder_hour_plus"
                        )
                        StepperRow(
                            label = "Minuto",
                            valueText = String.format(Locale.US, "%02d min", minute),
                            onDecrement = { minute = (minute + 55) % 60 },
                            onIncrement = { minute = (minute + 5) % 60 },
                            decrementTag = "reminder_min_minus",
                            incrementTag = "reminder_min_plus"
                        )
                    }
                }

                // Frequency: repeating vs one-time
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = !isOneTime,
                        onClick = { isOneTime = false },
                        label = { Text("Repetir") },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("reminder_mode_repeat")
                    )
                    FilterChip(
                        selected = isOneTime,
                        onClick = { isOneTime = true },
                        label = { Text("Data única") },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("reminder_mode_once")
                    )
                }

                if (!isOneTime) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ReadingHabitEngine.WEEKDAY_LABELS_PT.forEachIndexed { idx, label ->
                            val bit = 1 shl idx
                            val selected = (daysMask and bit) != 0
                            FilterChip(
                                selected = selected,
                                onClick = { daysMask = daysMask xor bit },
                                label = { Text(label) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(onClick = { daysMask = 0b1111111 }) { Text("Todos") }
                        TextButton(onClick = { daysMask = 0b0011111 }) { Text("Seg-Sex") }
                        TextButton(onClick = { daysMask = 0b1100000 }) { Text("Fim sem.") }
                    }
                } else {
                    OutlinedTextField(
                        value = oneTimeDate,
                        onValueChange = { oneTimeDate = it.trim().take(10) },
                        label = { Text("Data (AAAA-MM-DD)") },
                        isError = !validOneTime,
                        supportingText = {
                            if (!validOneTime) Text("Use o formato AAAA-MM-DD (ex.: $todayKey)")
                        },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf("Hoje" to 0, "Amanhã" to 1, "+3 dias" to 3, "+7 dias" to 7).forEach { (lbl, delta) ->
                            val target = ReadingHabitEngine.addDaysToDayKey(todayKey, delta)
                            FilterChip(
                                selected = oneTimeDate == target,
                                onClick = { oneTimeDate = target },
                                label = { Text(lbl) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Botão rápido \"Ouvir agora\"", style = MaterialTheme.typography.titleSmall)
                        Text(
                            text = "Inicia a narração ao tocar na ação da notificação",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = autoStartAudio,
                        onCheckedChange = { autoStartAudio = it }
                    )
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
        confirmButton = {
            Button(
                enabled = canSave,
                onClick = {
                    val now = System.currentTimeMillis()
                    val entity = ReadingReminderEntity(
                        id = initial?.id ?: "rem_${UUID.randomUUID().toString().replace("-", "").take(16)}",
                        title = title.trim().ifBlank { "Hora de ler" },
                        bookId = selectedBook?.id,
                        bookTitle = selectedBook?.title,
                        hour = hour.coerceIn(0, 23),
                        minute = minute.coerceIn(0, 59),
                        daysMask = if (isOneTime) 0 else (daysMask and 0b1111111),
                        oneTimeDateKey = if (isOneTime) oneTimeDate else null,
                        autoStartAudio = autoStartAudio,
                        enabled = enabled,
                        createdAtMillis = initial?.createdAtMillis ?: now,
                        updatedAtMillis = now
                    )
                    onSave(entity)
                },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("save_reminder_dialog_button")
            ) {
                Text("Agendar")
            }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookPlanDialog(
    book: BookEntity,
    meta: BookReadingMetaEntity?,
    todayKey: String,
    onDismiss: () -> Unit,
    onSave: (status: BookReadingStatus, targetFinishDateKey: String?) -> Unit,
    onCreateReminderForBook: (BookEntity, suggestedMinutes: Int) -> Unit
) {
    val theme = LocalReaderTheme.current
    var status by remember(meta) {
        mutableStateOf(
            if (meta != null) BookReadingStatus.fromCode(meta.status)
            else if (book.progressPercent >= 0.99) BookReadingStatus.COMPLETED
            else BookReadingStatus.READING
        )
    }
    var targetDate by remember(meta) { mutableStateOf(meta?.targetFinishDateKey.orEmpty()) }
    val validDate = targetDate.isBlank() || ReadingHabitEngine.parseDayKey(targetDate) != null
    val plan = remember(book.totalChapters, book.currentChapterIndex, targetDate, todayKey) {
        if (targetDate.isNotBlank() && ReadingHabitEngine.parseDayKey(targetDate) != null) {
            ReadingHabitEngine.computeBookReadingPlan(
                totalChapters = book.totalChapters,
                currentChapterIndex = book.currentChapterIndex,
                targetFinishDateKey = targetDate,
                todayKey = todayKey,
                avgMinutesPerChapter = meta?.avgMinutesPerChapter ?: 12
            )
        } else null
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = book.title,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                fontWeight = FontWeight.Bold
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("Status do livro", style = MaterialTheme.typography.labelLarge, color = theme.onSurfaceVariant)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    BookReadingStatus.entries.forEach { st ->
                        val active = status == st
                        FilterChip(
                            selected = active,
                            onClick = { status = st },
                            label = { Text(st.labelPt) },
                            leadingIcon = if (active) {
                                { Icon(Icons.Rounded.Check, null, modifier = Modifier.size(16.dp)) }
                            } else null,
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("book_status_${st.code.lowercase()}")
                        )
                    }
                }

                HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

                Text("Prazo desejado (opcional)", style = MaterialTheme.typography.labelLarge, color = theme.onSurfaceVariant)
                OutlinedTextField(
                    value = targetDate,
                    onValueChange = { targetDate = it.trim().take(10) },
                    label = { Text("Concluir até (AAAA-MM-DD)") },
                    isError = !validDate,
                    supportingText = {
                        if (!validDate) Text("Formato esperado: AAAA-MM-DD")
                    },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("+7d" to 7, "+14d" to 14, "+30d" to 30, "+60d" to 60).forEach { (lbl, days) ->
                        val date = ReadingHabitEngine.addDaysToDayKey(todayKey, days)
                        FilterChip(
                            selected = targetDate == date,
                            onClick = { targetDate = date },
                            label = { Text(lbl) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                    if (targetDate.isNotBlank()) {
                        TextButton(
                            onClick = { targetDate = "" },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) { Text("Limpar") }
                    }
                }

                if (plan != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = theme.primaryContainer.copy(alpha = 0.45f),
                        border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = if (plan.isPastDue) "Prazo vencido — ritmo sugerido:" else "Ritmo diário calculado",
                                style = MaterialTheme.typography.labelLarge,
                                color = if (plan.isPastDue) MaterialTheme.colorScheme.error else theme.primary
                            )
                            Text(
                                text = "${String.format(Locale.US, "%.1f", plan.chaptersPerDay)} cap/dia • ~${plan.minutesPerDay} min/dia",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Faltam ${plan.remainingChapters} capítulo(s) em ${plan.daysRemaining} dia(s).",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            OutlinedButton(
                                onClick = {
                                    onSave(status, targetDate.ifBlank { null })
                                    onCreateReminderForBook(book, plan.minutesPerDay)
                                },
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("plan_create_reminder_button")
                            ) {
                                Icon(Icons.Rounded.AlarmAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Criar lembrete diário")
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
        confirmButton = {
            Button(
                enabled = validDate,
                onClick = { onSave(status, targetDate.ifBlank { null }) },
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("save_book_plan_button")
            ) {
                Text("Salvar")
            }
        }
    )
}

@Composable
private fun StepperRow(
    label: String,
    valueText: String,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit,
    decrementTag: String,
    incrementTag: String
) {
    val theme = LocalReaderTheme.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            IconButton(
                onClick = onDecrement,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(theme.surfaceVariant.copy(alpha = 0.6f))
                    .testTag(decrementTag)
            ) {
                Icon(Icons.Rounded.Remove, contentDescription = "Diminuir $label")
            }
            Text(
                text = valueText,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 8.dp)
            )
            IconButton(
                onClick = onIncrement,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(theme.surfaceVariant.copy(alpha = 0.6f))
                    .testTag(incrementTag)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Aumentar $label")
            }
        }
    }
}
