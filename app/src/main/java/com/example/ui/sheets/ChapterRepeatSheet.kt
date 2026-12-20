package com.example.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AllInclusive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ChapterEntity
import com.example.engine.ChapterRepeatEngine
import com.example.engine.ChapterRepeatScope
import com.example.engine.ChapterRepeatState
import com.example.engine.TtsAudiobookManager
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.safeFiniteCoerced

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun ChapterRepeatSheet(
    chapters: List<ChapterEntity>,
    currentChapterIndex: Int,
    repeatState: ChapterRepeatState,
    speechRate: Float = 1.0f,
    sentencePauseMs: Int = 260,
    onApplyRepeat: (
        scope: ChapterRepeatScope,
        selectedIndices: List<Int>,
        maxPasses: Int?,
        startPlaybackNow: Boolean
    ) -> Unit,
    onDisableRepeat: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val validIndices = remember(chapters) { chapters.map { it.chapterIndex } }
    val safeRate = speechRate.safeFiniteCoerced(1.0f, 0.5f, 3.0f)

    var draftScope by remember(repeatState) {
        mutableStateOf(
            if (repeatState.scope == ChapterRepeatScope.OFF) {
                ChapterRepeatScope.CURRENT_CHAPTER
            } else {
                repeatState.scope
            }
        )
    }
    var draftInfinite by remember(repeatState) {
        mutableStateOf(repeatState.scope == ChapterRepeatScope.OFF || repeatState.maxPasses == null)
    }
    var draftPassCount by remember(repeatState) {
        mutableStateOf((repeatState.maxPasses ?: 2).coerceIn(1, 99))
    }
    var draftSelectedIndices by remember(repeatState, currentChapterIndex, chapters) {
        val initial = if (repeatState.selectedChapterIndices.isNotEmpty()) {
            ChapterRepeatEngine.normalizeSelection(repeatState.selectedChapterIndices, validIndices)
        } else {
            listOfNotNull(currentChapterIndex.takeIf { it in validIndices } ?: validIndices.firstOrNull())
        }
        mutableStateOf(initial.toSet())
    }

    val currentPos = chapters.indexOfFirst { it.chapterIndex == currentChapterIndex }.coerceAtLeast(0)
    var rangeFromPos by remember(chapters, currentChapterIndex) {
        mutableStateOf(currentPos)
    }
    var rangeToPos by remember(chapters, currentChapterIndex) {
        mutableStateOf((currentPos + 1).coerceAtMost(chapters.lastIndex.coerceAtLeast(0)))
    }

    val chapterDurationMap = remember(chapters, safeRate, sentencePauseMs) {
        chapters.associate { ch ->
            ch.chapterIndex to estimateChapterRealDurationSec(
                text = ch.contentText,
                audioFilePath = ch.audioFilePath,
                speechRate = safeRate,
                sentencePauseMs = sentencePauseMs
            )
        }
    }

    val activeTargetIndices = remember(draftScope, draftSelectedIndices, currentChapterIndex, validIndices) {
        when (draftScope) {
            ChapterRepeatScope.OFF -> emptyList()
            ChapterRepeatScope.CURRENT_CHAPTER -> listOfNotNull(
                currentChapterIndex.takeIf { it in validIndices } ?: validIndices.firstOrNull()
            )
            ChapterRepeatScope.SELECTED_CHAPTERS -> ChapterRepeatEngine.normalizeSelection(
                draftSelectedIndices,
                validIndices
            )
        }
    }

    val perPassDurationSec = remember(activeTargetIndices, chapterDurationMap) {
        activeTargetIndices.sumOf { chapterDurationMap[it] ?: 0 }
    }
    val effectiveMaxPasses: Int? = if (draftInfinite) null else draftPassCount.coerceIn(1, 99)

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = theme.primaryContainer,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = if (draftScope == ChapterRepeatScope.CURRENT_CHAPTER) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        },
                        contentDescription = null,
                        tint = theme.onPrimaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Repetição de Capítulos",
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold)
                    )
                    Text(
                        text = "Ouça 1 ou mais capítulos quantas vezes quiser",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant
                    )
                }
            }

            if (repeatState.isActive) {
                Surface(
                    color = theme.primaryContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = theme.onPrimaryContainer
                            )
                            Text(
                                text = repeatState.readableSummary(),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = theme.onPrimaryContainer
                            )
                        }
                        TextButton(
                            onClick = {
                                onDisableRepeat()
                                onDismiss()
                            },
                            modifier = Modifier.testTag("disable_chapter_repeat_btn")
                        ) {
                            Text("Desativar")
                        }
                    }
                }
            }

            // 1. Scope selector
            Text(
                text = "O que repetir",
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
            )
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = draftScope == ChapterRepeatScope.OFF,
                    onClick = { draftScope = ChapterRepeatScope.OFF },
                    shape = SegmentedButtonDefaults.itemShape(0, 3),
                    modifier = Modifier.testTag("repeat_scope_off_btn")
                ) {
                    Text("Desligado", maxLines = 1)
                }
                SegmentedButton(
                    selected = draftScope == ChapterRepeatScope.CURRENT_CHAPTER,
                    onClick = { draftScope = ChapterRepeatScope.CURRENT_CHAPTER },
                    shape = SegmentedButtonDefaults.itemShape(1, 3),
                    modifier = Modifier.testTag("repeat_scope_current_btn")
                ) {
                    Text("Cap. Atual", maxLines = 1)
                }
                SegmentedButton(
                    selected = draftScope == ChapterRepeatScope.SELECTED_CHAPTERS,
                    onClick = { draftScope = ChapterRepeatScope.SELECTED_CHAPTERS },
                    shape = SegmentedButtonDefaults.itemShape(2, 3),
                    modifier = Modifier.testTag("repeat_scope_multi_btn")
                ) {
                    Text("Escolher", maxLines = 1)
                }
            }

            if (draftScope != ChapterRepeatScope.OFF) {
                // 2. Pass count selector
                Text(
                    text = "Quantas vezes ouvir",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = draftInfinite,
                        onClick = { draftInfinite = true },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.AllInclusive,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text("Contínuo (∞)") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = theme.primaryContainer,
                            selectedLabelColor = theme.onPrimaryContainer
                        ),
                        modifier = Modifier.testTag("repeat_count_infinite_chip")
                    )
                    listOf(1, 2, 3, 5).forEach { count ->
                        FilterChip(
                            selected = !draftInfinite && draftPassCount == count,
                            onClick = {
                                draftInfinite = false
                                draftPassCount = count
                            },
                            label = { Text("${count}x") },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = theme.primaryContainer,
                                selectedLabelColor = theme.onPrimaryContainer
                            ),
                            modifier = Modifier.testTag("repeat_count_${count}x_chip")
                        )
                    }
                }

                // Custom 1..99 stepper
                Surface(
                    color = theme.surfaceVariant.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (draftInfinite) "Contagem personalizada" else "Ouvir ${draftPassCount}x no total",
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Text(
                                text = when {
                                    draftInfinite -> "Repete sem parar até você pausar ou desativar."
                                    draftPassCount == 1 -> "Toca a seleção 1 vez do início ao fim e para."
                                    else -> "Reproduz a seleção $draftPassCount vezes e para ao concluir."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilledTonalIconButton(
                                onClick = {
                                    draftInfinite = false
                                    draftPassCount = (draftPassCount - 1).coerceAtLeast(1)
                                },
                                enabled = draftInfinite || draftPassCount > 1,
                                modifier = Modifier.testTag("repeat_count_minus_btn")
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Diminuir repetições")
                            }
                            Text(
                                text = if (draftInfinite) "∞" else "${draftPassCount}x",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                modifier = Modifier.padding(horizontal = 6.dp)
                            )
                            FilledTonalIconButton(
                                onClick = {
                                    if (draftInfinite) {
                                        draftInfinite = false
                                        draftPassCount = 2
                                    } else {
                                        draftPassCount = (draftPassCount + 1).coerceAtMost(99)
                                    }
                                },
                                modifier = Modifier.testTag("repeat_count_plus_btn")
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Aumentar repetições")
                            }
                        }
                    }
                }
            }

            // 3. Multi-chapter selector
            if (draftScope == ChapterRepeatScope.SELECTED_CHAPTERS && chapters.isNotEmpty()) {
                Text(
                    text = "Capítulos para repetir (${activeTargetIndices.size}/${chapters.size})",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = activeTargetIndices == listOf(currentChapterIndex),
                        onClick = { draftSelectedIndices = setOf(currentChapterIndex) },
                        label = { Text("Só este") },
                        modifier = Modifier.testTag("repeat_preset_current_chip")
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            val end = (currentPos + 2).coerceAtMost(chapters.lastIndex)
                            draftSelectedIndices = chapters.slice(currentPos..end).map { it.chapterIndex }.toSet()
                        },
                        label = { Text("Próx. 3") },
                        modifier = Modifier.testTag("repeat_preset_next3_chip")
                    )
                    FilterChip(
                        selected = false,
                        onClick = {
                            draftSelectedIndices = chapters.drop(currentPos).map { it.chapterIndex }.toSet()
                        },
                        label = { Text("Atual ao fim") },
                        modifier = Modifier.testTag("repeat_preset_to_end_chip")
                    )
                    FilterChip(
                        selected = activeTargetIndices.size == chapters.size,
                        onClick = {
                            draftSelectedIndices = validIndices.toSet()
                        },
                        label = { Text("Livro todo") },
                        modifier = Modifier.testTag("repeat_preset_all_chip")
                    )
                    FilterChip(
                        selected = false,
                        onClick = { draftSelectedIndices = emptySet() },
                        label = { Text("Limpar") },
                        modifier = Modifier.testTag("repeat_preset_clear_chip")
                    )
                }

                // Quick range selector for large books (De X até Y)
                if (chapters.size > 2) {
                    Surface(
                        color = theme.surfaceVariant.copy(alpha = 0.35f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FilledTonalIconButton(
                                    onClick = {
                                        rangeFromPos = (rangeFromPos - 1).coerceAtLeast(0)
                                    },
                                    enabled = rangeFromPos > 0
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Diminuir capítulo inicial")
                                }
                                Text(
                                    text = "De ${rangeFromPos + 1}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                )
                                FilledTonalIconButton(
                                    onClick = {
                                        rangeFromPos = (rangeFromPos + 1).coerceAtMost(rangeToPos)
                                    },
                                    enabled = rangeFromPos < rangeToPos
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Avançar capítulo inicial")
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                FilledTonalIconButton(
                                    onClick = {
                                        rangeToPos = (rangeToPos - 1).coerceAtLeast(rangeFromPos)
                                    },
                                    enabled = rangeToPos > rangeFromPos
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Diminuir capítulo final")
                                }
                                Text(
                                    text = "até ${rangeToPos + 1}",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold)
                                )
                                FilledTonalIconButton(
                                    onClick = {
                                        rangeToPos = (rangeToPos + 1).coerceAtMost(chapters.lastIndex)
                                    },
                                    enabled = rangeToPos < chapters.lastIndex
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Avançar capítulo final")
                                }
                            }
                            TextButton(
                                onClick = {
                                    val s = minOf(rangeFromPos, rangeToPos).coerceIn(0, chapters.lastIndex)
                                    val e = maxOf(rangeFromPos, rangeToPos).coerceIn(s, chapters.lastIndex)
                                    draftSelectedIndices = chapters.slice(s..e).map { it.chapterIndex }.toSet()
                                },
                                modifier = Modifier.testTag("repeat_apply_range_btn")
                            ) {
                                Text("Aplicar")
                            }
                        }
                    }
                }

                // Individual chapter checklist
                Surface(
                    color = theme.surface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, theme.glassBorder),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 240.dp)
                            .testTag("repeat_chapters_checklist")
                    ) {
                        items(chapters, key = { it.id }) { ch ->
                            val checked = ch.chapterIndex in draftSelectedIndices
                            val durSec = chapterDurationMap[ch.chapterIndex] ?: 0
                            val isCurrent = ch.chapterIndex == currentChapterIndex
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .clickable {
                                        draftSelectedIndices = if (checked) {
                                            draftSelectedIndices - ch.chapterIndex
                                        } else {
                                            draftSelectedIndices + ch.chapterIndex
                                        }
                                    }
                                    .padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = null
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = ch.title.ifBlank { "Capítulo ${ch.chapterIndex + 1}" },
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (isCurrent) theme.primary else theme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = buildString {
                                            append("#${ch.chapterIndex + 1}")
                                            if (isCurrent) append(" • Atual")
                                            if (durSec > 0) {
                                                append(" • ~${TtsAudiobookManager.formatMusicClockDuration(durSec)}")
                                            }
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = theme.onSurfaceVariant
                                    )
                                }
                            }
                            HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))
                        }
                    }
                }
            }

            // Summary banner
            if (draftScope != ChapterRepeatScope.OFF && activeTargetIndices.isNotEmpty() && perPassDurationSec > 0) {
                val passClock = TtsAudiobookManager.formatMusicClockDuration(perPassDurationSec)
                val summaryLine = if (effectiveMaxPasses == null) {
                    "${activeTargetIndices.size} cap. • ~$passClock por volta • loop contínuo"
                } else {
                    val totalClock = TtsAudiobookManager.formatMusicClockDuration(perPassDurationSec * effectiveMaxPasses)
                    "${activeTargetIndices.size} cap. • ~$passClock/volta • ~$totalClock (${effectiveMaxPasses}x)"
                }
                Surface(
                    color = theme.primaryContainer.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = summaryLine,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = theme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
                    )
                }
            }

            // Footer action buttons
            val canApplyActive = draftScope == ChapterRepeatScope.OFF || activeTargetIndices.isNotEmpty()
            if (draftScope == ChapterRepeatScope.OFF) {
                Button(
                    onClick = {
                        onDisableRepeat()
                        onDismiss()
                    },
                    shape = CircleShape,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("confirm_repeat_off_btn")
                ) {
                    Text("Desativar repetição")
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            onApplyRepeat(
                                draftScope,
                                activeTargetIndices,
                                effectiveMaxPasses,
                                false
                            )
                            onDismiss()
                        },
                        enabled = canApplyActive,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("save_repeat_rule_btn")
                    ) {
                        Text("Salvar regra", maxLines = 1)
                    }
                    Button(
                        onClick = {
                            onApplyRepeat(
                                draftScope,
                                activeTargetIndices,
                                effectiveMaxPasses,
                                true
                            )
                            onDismiss()
                        },
                        enabled = canApplyActive,
                        shape = CircleShape,
                        modifier = Modifier
                            .weight(1.2f)
                            .heightIn(min = 48.dp)
                            .testTag("start_repeat_playback_btn")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayArrow,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Ouvir agora", maxLines = 1)
                    }
                }
            }
            Spacer(modifier = Modifier.height(6.dp))
        }
    }
}
