package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DirectionsCar
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.SubtitlesOff
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AudioNarrationMode
import com.example.data.local.AudiobookPlayerLayout
import com.example.data.local.BookEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.TranslationDisplayMode
import com.example.engine.OfflineAudioMeta
import com.example.engine.OfflineAudioMetadataStore
import com.example.ui.screens.alignBilingualParagraphs
import kotlinx.coroutines.delay
import kotlin.math.abs
import com.example.engine.AudioExportEngine
import com.example.engine.AudioPlaybackUiState
import com.example.engine.ChapterRepeatScope
import com.example.engine.ChapterRepeatState
import com.example.engine.NotesAudioUiState
import com.example.engine.SleepTimerMode
import com.example.engine.SleepTimerUiState
import com.example.engine.TtsAudiobookManager
import com.example.ui.BatchDownloadState
import com.example.ui.screens.BookCoverArt
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.safeFiniteCoerced
import com.example.ui.theme.safeProgressFraction
import com.example.ui.theme.safeProgressPercent
import com.example.ui.theme.safeRoundToInt
import com.example.ui.theme.scaledIconSize
import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private data class TranscriptParagraphChunk(
    val index: Int,
    val startOffset: Int,
    val endOffset: Int,
    val text: String,
    val translatedText: String? = null
)

private fun splitChapterIntoTranscriptParagraphs(text: String): List<TranscriptParagraphChunk> {
    if (text.isBlank()) return emptyList()
    val result = mutableListOf<TranscriptParagraphChunk>()
    var cursor = 0
    var idx = 0
    val len = text.length
    while (cursor < len) {
        while (cursor < len && text[cursor].isWhitespace()) cursor++
        if (cursor >= len) break
        var end = cursor
        while (end < len && text[end] != '\n') end++
        val slice = text.substring(cursor, end).trim()
        if (slice.isNotEmpty()) {
            // Trim exact bounds for highlight matching
            var realStart = cursor
            while (realStart < end && text[realStart].isWhitespace()) realStart++
            var realEnd = end
            while (realEnd > realStart && text[realEnd - 1].isWhitespace()) realEnd--
            result.add(
                TranscriptParagraphChunk(
                    index = idx++,
                    startOffset = realStart,
                    endOffset = realEnd,
                    text = text.substring(realStart, realEnd)
                )
            )
        }
        cursor = end + 1
    }
    return result
}

private fun formatPlayerDuration(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val h = safe / 3600
    val m = (safe % 3600) / 60
    val s = safe % 60
    return if (h > 0) String.format("%dh %02dm", h, m) else String.format("%d:%02d", m, s)
}

private fun countWordsFastLocal(text: String): Int {
    var count = 0
    var inWord = false
    for (i in text.indices) {
        val ws = text[i].isWhitespace()
        if (!ws && !inWord) {
            count++
            inWord = true
        } else if (ws) {
            inWord = false
        }
    }
    return count
}

@Composable
fun AudiobookPlayerScreen(
    book: BookEntity,
    chapter: ChapterEntity,
    allChapters: List<ChapterEntity>,
    audioState: AudioPlaybackUiState,
    preferences: ReaderPreferences,
    sleepTimerState: SleepTimerUiState,
    batchDownloadState: BatchDownloadState = BatchDownloadState(),
    currentVoiceKey: String = "",
    offlineAudioMeta: OfflineAudioMeta? = null,
    isFullscreen: Boolean = false,
    onToggleFullscreen: () -> Unit = {},
    onOpenVoiceSynthesis: () -> Unit = {},
    onSwitchToTextReader: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPlayFromOffset: (Int) -> Unit,
    onSeekFraction: (Float) -> Unit,
    onSkipSegment: (Int) -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onSelectChapter: (Int) -> Unit,
    onChangeSpeechRate: (Float) -> Unit,
    onSelectLayout: (AudiobookPlayerLayout) -> Unit,
    onToggleShowText: (Boolean) -> Unit,
    onOpenDownloadSheet: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenChaptersSheet: () -> Unit = {},
    repeatState: ChapterRepeatState = ChapterRepeatState(),
    paragraphRepeatState: com.example.engine.ParagraphRepeatState = com.example.engine.ParagraphRepeatState(),
    onOpenRepeatSheet: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current
    val layout = preferences.audiobookPlayerLayout
    val showText = preferences.audiobookPlayerShowText
    val isThisChapterActive = audioState.activeChapterId == chapter.id &&
        (audioState.isPlaying || audioState.totalSegments > 0)
    val isPlaying = isThisChapterActive && audioState.isPlaying
    val progressFraction = if (isThisChapterActive) {
        safeProgressFraction(audioState.currentProgressFraction)
    } else 0f

    val chapterIdxPos = allChapters.indexOfFirst { it.chapterIndex == chapter.chapterIndex }.coerceAtLeast(0)
    val hasPrevChapter = chapterIdxPos > 0
    val hasNextChapter = chapterIdxPos < allChapters.lastIndex
    val activeSegRange = if (isThisChapterActive) audioState.activeSegmentRange else null
    val activeWordRange = if (isThisChapterActive) audioState.activeWordRange else null

    val activeBilingualPhase = if (isThisChapterActive) audioState.activeBilingualPhase else null
    val effectivePlayerDisplayMode = remember(preferences.translationDisplayMode, preferences.audioNarrationMode) {
        when {
            preferences.translationDisplayMode == TranslationDisplayMode.BILINGUAL -> TranslationDisplayMode.BILINGUAL
            preferences.audioNarrationMode == AudioNarrationMode.BOTH -> TranslationDisplayMode.BILINGUAL
            else -> preferences.translationDisplayMode
        }
    }

    val paragraphs = remember(chapter.id, chapter.contentText, chapter.translatedText, effectivePlayerDisplayMode) {
        val trans = chapter.translatedText.orEmpty()
        when {
            effectivePlayerDisplayMode == TranslationDisplayMode.BILINGUAL && trans.isNotBlank() -> {
                alignBilingualParagraphs(chapter.contentText, trans).map { pair ->
                    TranscriptParagraphChunk(
                        index = pair.index,
                        startOffset = pair.originalStartOffset,
                        endOffset = pair.originalEndOffset,
                        text = pair.originalText,
                        translatedText = pair.translatedText
                    )
                }
            }
            effectivePlayerDisplayMode == TranslationDisplayMode.TRANSLATED && trans.isNotBlank() -> {
                splitChapterIntoTranscriptParagraphs(trans)
            }
            else -> splitChapterIntoTranscriptParagraphs(chapter.contentText)
        }
    }

    val estimatedTotalSec = remember(
        audioState.totalDurationSec,
        audioState.elapsedDurationSec,
        audioState.remainingDurationSec,
        chapter.contentText,
        preferences.ttsSpeechRate,
        isThisChapterActive
    ) {
        if (isThisChapterActive && audioState.totalDurationSec > 0) {
            audioState.totalDurationSec
        } else if (isThisChapterActive && audioState.remainingDurationSec > 0) {
            (audioState.elapsedDurationSec + audioState.remainingDurationSec).coerceAtLeast(1)
        } else {
            val rate = preferences.ttsSpeechRate.safeFiniteCoerced(1.0f, 0.5f, 3.0f)
            com.example.ui.sheets.estimateChapterRealDurationSec(
                text = chapter.contentText,
                audioFilePath = chapter.audioFilePath,
                speechRate = rate,
                sentencePauseMs = preferences.ttsSentencePauseMs
            )
        }
    }
    val estimatedElapsedSec = remember(
        audioState.elapsedDurationSec,
        estimatedTotalSec,
        progressFraction,
        isThisChapterActive
    ) {
        if (isThisChapterActive) {
            audioState.elapsedDurationSec.coerceIn(0, estimatedTotalSec)
        } else {
            (estimatedTotalSec * progressFraction).safeRoundToInt(0).coerceIn(0, estimatedTotalSec)
        }
    }
    val hasOfflineAudio = remember(chapter.id, chapter.audioFilePath) {
        !chapter.audioFilePath.isNullOrBlank() && AudioExportEngine.isValidAudioFile(File(chapter.audioFilePath))
    }
    val resolvedOfflineMeta = remember(chapter.id, chapter.audioFilePath, offlineAudioMeta, hasOfflineAudio) {
        if (!hasOfflineAudio) null
        else offlineAudioMeta ?: OfflineAudioMetadataStore.readMeta(chapter.id, chapter.audioFilePath)
    }
    val isOfflineVoiceMismatch = hasOfflineAudio &&
        currentVoiceKey.isNotBlank() &&
        resolvedOfflineMeta != null &&
        !OfflineAudioMetadataStore.doesVoiceMatch(resolvedOfflineMeta, currentVoiceKey)
    val isOfflineReady = hasOfflineAudio || (isThisChapterActive && audioState.isOfflineAudioMode)
    val safeSpeechRate = preferences.ttsSpeechRate.safeFiniteCoerced(1.0f, 0.5f, 3.0f)
    val estimatedRemainingSec = if (isThisChapterActive && audioState.remainingDurationSec > 0) {
        audioState.remainingDurationSec
    } else {
        (estimatedTotalSec - estimatedElapsedSec).coerceAtLeast(0)
    }
    val bookClockTiming = remember(allChapters, chapter.chapterIndex, safeSpeechRate, preferences.ttsSentencePauseMs) {
        if (allChapters.size <= 1) {
            0 to 0
        } else {
            var beforeSec = 0
            var totalSec = 0
            for (ch in allChapters) {
                val sec = com.example.ui.sheets.estimateChapterRealDurationSec(
                    text = ch.contentText,
                    audioFilePath = ch.audioFilePath,
                    speechRate = safeSpeechRate,
                    sentencePauseMs = preferences.ttsSentencePauseMs
                )
                totalSec += sec
                if (ch.chapterIndex < chapter.chapterIndex) {
                    beforeSec += sec
                }
            }
            beforeSec to totalSec
        }
    }
    val useContinuousBookClock = allChapters.size > 1 && bookClockTiming.second > 0
    val displayTotalSec = if (useContinuousBookClock) {
        bookClockTiming.second.coerceAtLeast(bookClockTiming.first + estimatedTotalSec)
    } else {
        estimatedTotalSec
    }
    val displayElapsedSec = if (useContinuousBookClock) {
        (bookClockTiming.first + estimatedElapsedSec).coerceIn(0, displayTotalSec)
    } else {
        estimatedElapsedSec
    }
    val displayRemainingSec = if (useContinuousBookClock) {
        (displayTotalSec - displayElapsedSec).coerceAtLeast(0)
    } else {
        estimatedRemainingSec
    }

    val scrollContainerState = rememberScrollState()

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(
                if (layout == AudiobookPlayerLayout.LYRIC_STAGE && showText) {
                    Modifier
                } else {
                    Modifier.verticalScroll(scrollContainerState)
                }
            )
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .testTag("audiobook_player_screen"),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Player Mode Toolbar: Switch back to Text, Voice Synthesis, Timer, Download & Fullscreen
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                onClick = onSwitchToTextReader,
                shape = CircleShape,
                color = theme.glassSurfaceStrong,
                border = BorderStroke(1.dp, theme.glassBorder),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .testTag("audiobook_switch_to_text_btn")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.AutoMirrored.Rounded.MenuBook,
                        contentDescription = "Voltar ao modo leitura de texto",
                        tint = theme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Modo Texto",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = theme.onSurface,
                        maxLines = 1
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onOpenVoiceSynthesis,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("audiobook_voice_synthesis_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RecordVoiceOver,
                        contentDescription = "Configurar síntese de voz",
                        tint = theme.primary
                    )
                }

                IconButton(
                    onClick = onOpenRepeatSheet,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("audiobook_repeat_btn")
                ) {
                    val repeatActive = paragraphRepeatState.hasValidSelection || repeatState.isActive
                    Icon(
                        imageVector = if (repeatActive && (paragraphRepeatState.hasValidSelection || repeatState.scope == ChapterRepeatScope.CURRENT_CHAPTER)) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        },
                        contentDescription = "Repetição de capítulos ou parágrafos",
                        tint = if (repeatActive) theme.primary else theme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onOpenSleepTimer,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("audiobook_sleep_timer_btn")
                ) {
                    Icon(
                        imageVector = if (sleepTimerState.isActive) Icons.Rounded.Timer else Icons.Rounded.Bedtime,
                        contentDescription = "Temporizador de sono",
                        tint = if (sleepTimerState.isActive) theme.primary else theme.onSurfaceVariant
                    )
                }

                IconButton(
                    onClick = onOpenDownloadSheet,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("audiobook_download_btn")
                ) {
                    if (batchDownloadState.isDownloading || audioState.isDownloadingAudio) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(
                            imageVector = if (isOfflineReady) Icons.Rounded.CloudDone else Icons.Rounded.Download,
                            contentDescription = if (isOfflineReady) "Áudio offline pronto" else "Baixar áudio MP3 ou M4A",
                            tint = theme.primary
                        )
                    }
                }

                IconButton(
                    onClick = onToggleFullscreen,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("audiobook_fullscreen_btn")
                ) {
                    Icon(
                        imageVector = if (isFullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                        contentDescription = if (isFullscreen) "Sair do ecrã completo" else "Ecrã completo",
                        tint = if (isFullscreen) theme.primary else theme.onSurfaceVariant
                    )
                }
            }
        }

        // Quick Controls Strip: Text Transcript toggle & Voice Synthesis summary chip
        val activeVoiceSummary = remember(
            preferences.ttsUseMicrosoftOnline,
            preferences.ttsOnlineBackend,
            preferences.msNarrationVoiceShortName,
            preferences.ttsVoiceName,
            audioState.availableMsVoices,
            audioState.activeEngineLabel
        ) {
            if (preferences.ttsUseMicrosoftOnline) {
                val backendPrefix = if (preferences.ttsOnlineBackend == "MICROSOFT") "MS" else "Rust"
                val msName = audioState.availableMsVoices.firstOrNull {
                    it.shortName == preferences.msNarrationVoiceShortName
                }?.displayName ?: backendPrefix
                "$backendPrefix: $msName"
            } else {
                val engine = audioState.activeEngineLabel.substringBefore(' ').ifBlank { "Sistema" }
                "Sistema: $engine"
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            FilterChip(
                selected = showText,
                onClick = { onToggleShowText(!showText) },
                leadingIcon = {
                    Icon(
                        imageVector = if (showText) Icons.Rounded.Subtitles else Icons.Rounded.SubtitlesOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text(if (showText) "Com Texto" else "Sem Texto", maxLines = 1) },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = theme.primaryContainer,
                    selectedLabelColor = theme.onPrimaryContainer,
                    selectedLeadingIconColor = theme.primary
                ),
                modifier = Modifier.testTag("audiobook_show_text_toggle")
            )

            FilterChip(
                selected = false,
                onClick = onOpenVoiceSynthesis,
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Rounded.RecordVoiceOver,
                        contentDescription = null,
                        tint = theme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = { Text(activeVoiceSummary, maxLines = 1) },
                modifier = Modifier.testTag("audiobook_voice_synthesis_chip")
            )

            val anyRepeatActive = paragraphRepeatState.hasValidSelection || repeatState.isActive
            val anyRepeatBadge = paragraphRepeatState.compactBadgeLabel() ?: repeatState.compactBadgeLabel()
            FilterChip(
                selected = anyRepeatActive,
                onClick = onOpenRepeatSheet,
                leadingIcon = {
                    Icon(
                        imageVector = if (anyRepeatActive && (paragraphRepeatState.hasValidSelection || repeatState.scope == ChapterRepeatScope.CURRENT_CHAPTER)) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        },
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    Text(
                        text = anyRepeatBadge?.let { "Loop: $it" } ?: "Repetir",
                        maxLines = 1
                    )
                },
                colors = FilterChipDefaults.filterChipColors(
                    selectedContainerColor = theme.primaryContainer,
                    selectedLabelColor = theme.onPrimaryContainer,
                    selectedLeadingIconColor = theme.primary
                ),
                modifier = Modifier.testTag("audiobook_repeat_chip")
            )

            if (audioState.isPlaying || audioState.isOfflineAudioMode || hasOfflineAudio) {
                val usingOfflineNow = isThisChapterActive && audioState.isOfflineAudioMode
                val offlineVoiceShort = resolvedOfflineMeta?.voiceDisplayName
                    ?.takeIf { it.isNotBlank() }
                    ?.substringBefore(" (")
                    ?.take(14)
                val sourceLabel = when {
                    usingOfflineNow && offlineVoiceShort != null -> "Offline: $offlineVoiceShort"
                    usingOfflineNow -> "Offline pronto"
                    isOfflineVoiceMismatch && preferences.preferLiveVoiceOnMismatch ->
                        if (offlineVoiceShort != null) "Ao vivo (baixado: $offlineVoiceShort)" else "Ao vivo (outra voz)"
                    hasOfflineAudio && offlineVoiceShort != null -> "Offline: $offlineVoiceShort"
                    hasOfflineAudio -> "Offline pronto"
                    else -> "Síntese ao vivo"
                }
                FilterChip(
                    selected = isOfflineReady && !(isOfflineVoiceMismatch && preferences.preferLiveVoiceOnMismatch && !usingOfflineNow),
                    onClick = onOpenDownloadSheet,
                    leadingIcon = {
                        Icon(
                            imageVector = if (isOfflineReady) {
                                Icons.Rounded.CloudDone
                            } else {
                                Icons.Rounded.GraphicEq
                            },
                            contentDescription = null,
                            tint = if (isOfflineVoiceMismatch && !usingOfflineNow) theme.secondary else theme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(
                            sourceLabel,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag("audiobook_audio_source_chip")
                )
            }
        }

        // 2. 5 Player Layout Picker Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AudiobookPlayerLayout.entries.forEach { mode ->
                val selected = mode == layout
                val modeIcon = when (mode) {
                    AudiobookPlayerLayout.VINYL_STUDIO -> Icons.Rounded.MusicNote
                    AudiobookPlayerLayout.LYRIC_STAGE -> Icons.Rounded.Lyrics
                    AudiobookPlayerLayout.WAVE_SPECTRUM -> Icons.Rounded.GraphicEq
                    AudiobookPlayerLayout.MINIMAL_ZEN -> Icons.Rounded.SelfImprovement
                    AudiobookPlayerLayout.CAR_DRIVE -> Icons.Rounded.DirectionsCar
                }
                FilterChip(
                    selected = selected,
                    onClick = { onSelectLayout(mode) },
                    leadingIcon = {
                        Icon(modeIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text(mode.labelPt, maxLines = 1) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = theme.primaryContainer,
                        selectedLabelColor = theme.onPrimaryContainer,
                        selectedLeadingIconColor = theme.primary
                    ),
                    modifier = Modifier.testTag("player_layout_${mode.name}")
                )
            }
        }

        // 3. Layout-Specific Centerpiece + Controls
        when (layout) {
            AudiobookPlayerLayout.VINYL_STUDIO -> {
                VinylStudioPlayerSection(
                    book = book,
                    chapter = chapter,
                    chapterPosition = chapterIdxPos + 1,
                    totalChapters = allChapters.size,
                    isPlaying = isPlaying,
                    progressFraction = progressFraction,
                    elapsedSec = displayElapsedSec,
                    totalSec = displayTotalSec,
                    remainingSec = displayRemainingSec,
                    speechRate = preferences.ttsSpeechRate,
                    hasPrevChapter = hasPrevChapter,
                    hasNextChapter = hasNextChapter,
                    engineLabel = audioState.activeEngineLabel,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeekFraction = onSeekFraction,
                    onSkipSegment = onSkipSegment,
                    onPreviousChapter = onPreviousChapter,
                    onNextChapter = onNextChapter,
                    onChangeSpeechRate = onChangeSpeechRate,
                    onOpenChaptersSheet = onOpenChaptersSheet
                )
            }

            AudiobookPlayerLayout.LYRIC_STAGE -> {
                LyricStagePlayerSection(
                    book = book,
                    chapter = chapter,
                    chapterPosition = chapterIdxPos + 1,
                    totalChapters = allChapters.size,
                    paragraphs = paragraphs,
                    activeSegmentRange = activeSegRange,
                    activeWordRange = activeWordRange,
                    activeBilingualPhase = activeBilingualPhase,
                    showText = showText,
                    isPlaying = isPlaying,
                    progressFraction = progressFraction,
                    elapsedSec = displayElapsedSec,
                    totalSec = displayTotalSec,
                    remainingSec = displayRemainingSec,
                    speechRate = preferences.ttsSpeechRate,
                    hasPrevChapter = hasPrevChapter,
                    hasNextChapter = hasNextChapter,
                    onTogglePlayPause = onTogglePlayPause,
                    onPlayFromOffset = onPlayFromOffset,
                    onSeekFraction = onSeekFraction,
                    onSkipSegment = onSkipSegment,
                    onPreviousChapter = onPreviousChapter,
                    onNextChapter = onNextChapter,
                    onChangeSpeechRate = onChangeSpeechRate,
                    onToggleShowText = { onToggleShowText(true) },
                    modifier = Modifier.weight(1f)
                )
            }

            AudiobookPlayerLayout.WAVE_SPECTRUM -> {
                WaveSpectrumPlayerSection(
                    book = book,
                    chapter = chapter,
                    chapterPosition = chapterIdxPos + 1,
                    totalChapters = allChapters.size,
                    isPlaying = isPlaying,
                    progressFraction = progressFraction,
                    elapsedSec = displayElapsedSec,
                    totalSec = displayTotalSec,
                    remainingSec = displayRemainingSec,
                    speechRate = preferences.ttsSpeechRate,
                    hasPrevChapter = hasPrevChapter,
                    hasNextChapter = hasNextChapter,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeekFraction = onSeekFraction,
                    onSkipSegment = onSkipSegment,
                    onPreviousChapter = onPreviousChapter,
                    onNextChapter = onNextChapter,
                    onChangeSpeechRate = onChangeSpeechRate
                )
            }

            AudiobookPlayerLayout.MINIMAL_ZEN -> {
                MinimalZenPlayerSection(
                    book = book,
                    chapter = chapter,
                    chapterPosition = chapterIdxPos + 1,
                    totalChapters = allChapters.size,
                    isPlaying = isPlaying,
                    progressFraction = progressFraction,
                    elapsedSec = displayElapsedSec,
                    totalSec = displayTotalSec,
                    remainingSec = displayRemainingSec,
                    speechRate = preferences.ttsSpeechRate,
                    hasPrevChapter = hasPrevChapter,
                    hasNextChapter = hasNextChapter,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeekFraction = onSeekFraction,
                    onSkipSegment = onSkipSegment,
                    onPreviousChapter = onPreviousChapter,
                    onNextChapter = onNextChapter,
                    onChangeSpeechRate = onChangeSpeechRate
                )
            }

            AudiobookPlayerLayout.CAR_DRIVE -> {
                CarDrivePlayerSection(
                    book = book,
                    chapter = chapter,
                    chapterPosition = chapterIdxPos + 1,
                    totalChapters = allChapters.size,
                    isPlaying = isPlaying,
                    progressFraction = progressFraction,
                    elapsedSec = displayElapsedSec,
                    totalSec = displayTotalSec,
                    remainingSec = displayRemainingSec,
                    speechRate = preferences.ttsSpeechRate,
                    hasPrevChapter = hasPrevChapter,
                    hasNextChapter = hasNextChapter,
                    onTogglePlayPause = onTogglePlayPause,
                    onSeekFraction = onSeekFraction,
                    onSkipSegment = onSkipSegment,
                    onPreviousChapter = onPreviousChapter,
                    onNextChapter = onNextChapter,
                    onChangeSpeechRate = onChangeSpeechRate,
                    onSelectChapter = onSelectChapter
                )
            }
        }

        // 4. Live Synced Transcript Drawer (when "Com Texto" is ON on non-Lyric layouts)
        AnimatedVisibility(visible = showText && layout != AudiobookPlayerLayout.LYRIC_STAGE) {
            SyncedTranscriptCard(
                paragraphs = paragraphs,
                activeSegmentRange = activeSegRange,
                activeWordRange = activeWordRange,
                activeBilingualPhase = activeBilingualPhase,
                onPlayFromOffset = onPlayFromOffset,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(260.dp)
            )
        }
    }
}

@Composable
private fun VinylStudioPlayerSection(
    book: BookEntity,
    chapter: ChapterEntity,
    chapterPosition: Int,
    totalChapters: Int,
    isPlaying: Boolean,
    progressFraction: Float,
    elapsedSec: Int,
    totalSec: Int,
    remainingSec: Int,
    speechRate: Float,
    hasPrevChapter: Boolean,
    hasNextChapter: Boolean,
    engineLabel: String,
    onTogglePlayPause: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onSkipSegment: (Int) -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onChangeSpeechRate: (Float) -> Unit,
    onOpenChaptersSheet: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val infiniteTransition = rememberInfiniteTransition(label = "vinylSpin")
    val spinAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 12000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vinylAngle"
    )
    val activeAngle = if (isPlaying) spinAngle else 0f

    Surface(
        color = theme.glassSurface,
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(1.2.dp, theme.glowPrimary.copy(alpha = 0.42f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Rotating Vinyl + Cover Centerpiece
            Box(
                modifier = Modifier.size(210.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(204.dp)
                        .graphicsLayer { rotationZ = activeAngle }
                        .clip(CircleShape)
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFF1E222B),
                                    Color(0xFF0A0C10),
                                    Color(0xFF191D26),
                                    Color(0xFF05070A)
                                )
                            )
                        )
                        .shadow(16.dp, CircleShape, spotColor = theme.glowPrimary),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val r = size.minDimension / 2f
                        for (ring in 1..6) {
                            drawCircle(
                                color = Color.White.copy(alpha = if (ring % 2 == 0) 0.08f else 0.04f),
                                radius = r * (0.48f + ring * 0.075f),
                                style = Stroke(width = 1.2f)
                            )
                        }
                    }
                    BookCoverArt(
                        book = book,
                        compact = true,
                        showTitleOverlay = false,
                        cornerRadiusDp = 64,
                        modifier = Modifier
                            .size(112.dp)
                            .clip(CircleShape)
                    )
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(theme.background)
                    )
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Surface(
                    onClick = onOpenChaptersSheet,
                    shape = CircleShape,
                    color = theme.primary.copy(alpha = 0.14f)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = null, tint = theme.primary, modifier = Modifier.size(14.dp))
                        Text(
                            text = "Capítulo $chapterPosition de $totalChapters",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = theme.primary
                        )
                    }
                }
                Text(
                    text = chapter.title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = theme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${book.title} • ${book.author}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = theme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = engineLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.primary.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                ModernAudioScrubber(
                    progress = progressFraction,
                    onSeekFraction = onSeekFraction,
                    variant = ScrubberVariant.SMOOTH_GLOW,
                    isPlaying = isPlaying,
                    primaryColor = theme.primary,
                    glowColor = theme.glowPrimary,
                    trackColor = theme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = TtsAudiobookManager.formatMusicClockDuration(elapsedSec),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = theme.onSurface
                    )
                    Text(
                        text = "${TtsAudiobookManager.formatMusicClockDuration(totalSec)} (-${TtsAudiobookManager.formatMusicClockDuration(remainingSec)})",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = theme.onSurfaceVariant
                    )
                }
            }

            PlayerTransportBar(
                isPlaying = isPlaying,
                hasPrevChapter = hasPrevChapter,
                hasNextChapter = hasNextChapter,
                onPreviousChapter = onPreviousChapter,
                onRewindSegment = { onSkipSegment(-1) },
                onTogglePlayPause = onTogglePlayPause,
                onForwardSegment = { onSkipSegment(1) },
                onNextChapter = onNextChapter
            )

            SpeedSelectorRow(
                currentRate = speechRate,
                onSelectRate = onChangeSpeechRate
            )
        }
    }
}

@Composable
private fun LyricStagePlayerSection(
    book: BookEntity,
    chapter: ChapterEntity,
    chapterPosition: Int,
    totalChapters: Int,
    paragraphs: List<TranscriptParagraphChunk>,
    activeSegmentRange: IntRange?,
    activeWordRange: IntRange?,
    activeBilingualPhase: String? = null,
    showText: Boolean,
    isPlaying: Boolean,
    progressFraction: Float,
    elapsedSec: Int,
    totalSec: Int,
    remainingSec: Int,
    speechRate: Float,
    hasPrevChapter: Boolean,
    hasNextChapter: Boolean,
    onTogglePlayPause: () -> Unit,
    onPlayFromOffset: (Int) -> Unit,
    onSeekFraction: (Float) -> Unit,
    onSkipSegment: (Int) -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onChangeSpeechRate: (Float) -> Unit,
    onToggleShowText: () -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Surface(
            color = theme.glassSurface,
            shape = RoundedCornerShape(20.dp),
            border = BorderStroke(1.dp, theme.glassBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BookCoverArt(
                    book = book,
                    compact = true,
                    showTitleOverlay = false,
                    modifier = Modifier.size(54.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = chapter.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = theme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${book.title} • Cap. $chapterPosition/$totalChapters",
                        style = MaterialTheme.typography.labelMedium,
                        color = theme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                SpeedBadgePill(speechRate = speechRate, onChangeSpeechRate = onChangeSpeechRate)
            }
        }

        if (showText) {
            SyncedTranscriptCard(
                paragraphs = paragraphs,
                activeSegmentRange = activeSegmentRange,
                activeWordRange = activeWordRange,
                activeBilingualPhase = activeBilingualPhase,
                onPlayFromOffset = onPlayFromOffset,
                prominentMode = true,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            )
        } else {
            Surface(
                color = theme.glassSurface,
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, theme.glowPrimary.copy(alpha = 0.35f)),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        Icons.Rounded.Headphones,
                        contentDescription = null,
                        tint = theme.primary,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Modo Somente Áudio",
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = theme.onSurface
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "O texto está oculto para escuta sem distrações.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = theme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        onClick = onToggleShowText,
                        shape = CircleShape,
                        color = theme.primaryContainer
                    ) {
                        Text(
                            text = "Exibir letras sincronizadas",
                            style = MaterialTheme.typography.labelLarge,
                            color = theme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }

        Surface(
            color = theme.glassSurfaceStrong,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, theme.glassBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ModernAudioScrubber(
                    progress = progressFraction,
                    onSeekFraction = onSeekFraction,
                    variant = ScrubberVariant.SMOOTH_GLOW,
                    isPlaying = isPlaying,
                    primaryColor = theme.primary,
                    glowColor = theme.glowPrimary,
                    trackColor = theme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = TtsAudiobookManager.formatMusicClockDuration(elapsedSec),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = theme.onSurface
                    )
                    Text(
                        text = "${TtsAudiobookManager.formatMusicClockDuration(totalSec)} (-${TtsAudiobookManager.formatMusicClockDuration(remainingSec)})",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = theme.onSurfaceVariant
                    )
                }
                PlayerTransportBar(
                    isPlaying = isPlaying,
                    hasPrevChapter = hasPrevChapter,
                    hasNextChapter = hasNextChapter,
                    onPreviousChapter = onPreviousChapter,
                    onRewindSegment = { onSkipSegment(-1) },
                    onTogglePlayPause = onTogglePlayPause,
                    onForwardSegment = { onSkipSegment(1) },
                    onNextChapter = onNextChapter
                )
            }
        }
    }
}

@Composable
private fun WaveSpectrumPlayerSection(
    book: BookEntity,
    chapter: ChapterEntity,
    chapterPosition: Int,
    totalChapters: Int,
    isPlaying: Boolean,
    progressFraction: Float,
    elapsedSec: Int,
    totalSec: Int,
    remainingSec: Int,
    speechRate: Float,
    hasPrevChapter: Boolean,
    hasNextChapter: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onSkipSegment: (Int) -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onChangeSpeechRate: (Float) -> Unit
) {
    val theme = LocalReaderTheme.current
    val infiniteTransition = rememberInfiniteTransition(label = "spectrum")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "spectrumPhase"
    )
    val activePhase = if (isPlaying) phase else 0f

    Surface(
        color = theme.glassSurfaceStrong,
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.5.dp, theme.primary.copy(alpha = 0.6f)),
        modifier = Modifier
            .fillMaxWidth()
            .shadow(14.dp, RoundedCornerShape(26.dp), spotColor = theme.glowPrimary)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                BookCoverArt(
                    book = book,
                    compact = false,
                    showTitleOverlay = true,
                    modifier = Modifier
                        .width(86.dp)
                        .height(122.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = theme.primary.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = "CAP. $chapterPosition/$totalChapters • ESPECTRO",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = theme.primary,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                        )
                    }
                    Text(
                        text = chapter.title,
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = theme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = theme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // Live Animated Equalizer Spectrum
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(68.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(theme.background.copy(alpha = 0.45f))
            ) {
                val barCount = 30
                val gap = 4.dp.toPx()
                val usableW = size.width - 16.dp.toPx()
                val barW = ((usableW - gap * (barCount - 1)) / barCount).coerceAtLeast(3f)
                val maxH = size.height * 0.78f
                val startX = 8.dp.toPx()
                val centerY = size.height / 2f
                val activeCutoff = (safeProgressFraction(progressFraction) * barCount).safeRoundToInt(0)

                for (i in 0 until barCount) {
                    val baseAmp = 0.25f + 0.65f * abs(sin(i * 0.42f + activePhase))
                    val barH = (maxH * if (isPlaying) baseAmp else (0.18f + 0.35f * ((i % 4) / 3f)))
                        .coerceIn(6.dp.toPx(), maxH)
                    val x = startX + i * (barW + gap)
                    val isPlayed = i <= activeCutoff
                    drawRoundRect(
                        color = if (isPlayed) theme.glowPrimary else theme.primary.copy(alpha = 0.32f),
                        topLeft = Offset(x, centerY - barH / 2f),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }
            }

            ModernAudioScrubber(
                progress = progressFraction,
                onSeekFraction = onSeekFraction,
                variant = ScrubberVariant.WAVEFORM,
                isPlaying = isPlaying,
                primaryColor = theme.primary,
                glowColor = theme.glowPrimary,
                trackColor = theme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${TtsAudiobookManager.formatMusicClockDuration(elapsedSec)} / ${TtsAudiobookManager.formatMusicClockDuration(totalSec)} • ${safeProgressPercent(progressFraction)}%",
                    style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                    color = theme.onSurfaceVariant
                )
                SpeedBadgePill(speechRate = speechRate, onChangeSpeechRate = onChangeSpeechRate)
            }

            PlayerTransportBar(
                isPlaying = isPlaying,
                hasPrevChapter = hasPrevChapter,
                hasNextChapter = hasNextChapter,
                onPreviousChapter = onPreviousChapter,
                onRewindSegment = { onSkipSegment(-1) },
                onTogglePlayPause = onTogglePlayPause,
                onForwardSegment = { onSkipSegment(1) },
                onNextChapter = onNextChapter
            )
        }
    }
}

@Composable
private fun MinimalZenPlayerSection(
    book: BookEntity,
    chapter: ChapterEntity,
    chapterPosition: Int,
    totalChapters: Int,
    isPlaying: Boolean,
    progressFraction: Float,
    elapsedSec: Int,
    totalSec: Int,
    remainingSec: Int,
    speechRate: Float,
    hasPrevChapter: Boolean,
    hasNextChapter: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onSkipSegment: (Int) -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onChangeSpeechRate: (Float) -> Unit
) {
    val theme = LocalReaderTheme.current

    Surface(
        color = theme.surface.copy(alpha = 0.88f),
        shape = RoundedCornerShape(28.dp),
        border = BorderStroke(0.8.dp, theme.outline.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            BookCoverArt(
                book = book,
                compact = false,
                showTitleOverlay = false,
                cornerRadiusDp = 18,
                modifier = Modifier
                    .width(120.dp)
                    .height(172.dp)
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text(
                    text = "CAPÍTULO $chapterPosition DE $totalChapters",
                    style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.6.sp),
                    color = theme.onSurfaceVariant
                )
                Text(
                    text = chapter.title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontFamily = FontFamily.Serif),
                    color = theme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${book.title} — ${book.author}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = theme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                ModernAudioScrubber(
                    progress = progressFraction,
                    onSeekFraction = onSeekFraction,
                    variant = ScrubberVariant.HAIRLINE,
                    isPlaying = isPlaying,
                    primaryColor = theme.primary,
                    glowColor = theme.glowPrimary,
                    trackColor = theme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = TtsAudiobookManager.formatMusicClockDuration(elapsedSec),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = theme.onSurface
                    )
                    Text(
                        text = "${TtsAudiobookManager.formatMusicClockDuration(totalSec)} (-${TtsAudiobookManager.formatMusicClockDuration(remainingSec)})",
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = theme.onSurfaceVariant
                    )
                }
            }

            PlayerTransportBar(
                isPlaying = isPlaying,
                hasPrevChapter = hasPrevChapter,
                hasNextChapter = hasNextChapter,
                onPreviousChapter = onPreviousChapter,
                onRewindSegment = { onSkipSegment(-1) },
                onTogglePlayPause = onTogglePlayPause,
                onForwardSegment = { onSkipSegment(1) },
                onNextChapter = onNextChapter
            )

            SpeedSelectorRow(
                currentRate = speechRate,
                onSelectRate = onChangeSpeechRate
            )
        }
    }
}

@Composable
private fun CarDrivePlayerSection(
    book: BookEntity,
    chapter: ChapterEntity,
    chapterPosition: Int,
    totalChapters: Int,
    isPlaying: Boolean,
    progressFraction: Float,
    elapsedSec: Int,
    totalSec: Int,
    remainingSec: Int,
    speechRate: Float,
    hasPrevChapter: Boolean,
    hasNextChapter: Boolean,
    onTogglePlayPause: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onSkipSegment: (Int) -> Unit,
    onPreviousChapter: () -> Unit,
    onNextChapter: () -> Unit,
    onChangeSpeechRate: (Float) -> Unit,
    onSelectChapter: (Int) -> Unit
) {
    val theme = LocalReaderTheme.current

    Surface(
        color = theme.glassSurfaceStrong,
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.5.dp, theme.primary.copy(alpha = 0.55f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = theme.primary,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text(
                        text = "MODO DIREÇÃO",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.ExtraBold),
                        color = theme.onPrimary,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
                Surface(
                    onClick = {
                        val nextRate = when {
                            speechRate < 1.0f -> 1.0f
                            speechRate < 1.25f -> 1.25f
                            speechRate < 1.5f -> 1.5f
                            speechRate < 1.8f -> 1.8f
                            else -> 0.85f
                        }
                        onChangeSpeechRate(nextRate)
                    },
                    shape = RoundedCornerShape(12.dp),
                    color = theme.primaryContainer,
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = "${String.format("%.2g", speechRate)}x",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = theme.onPrimaryContainer
                        )
                    }
                }
            }

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = chapter.title,
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                    color = theme.onSurface,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${book.title} • Cap. $chapterPosition/$totalChapters • ${TtsAudiobookManager.formatMusicClockDuration(elapsedSec)} / ${TtsAudiobookManager.formatMusicClockDuration(totalSec)}",
                    style = MaterialTheme.typography.titleSmall.copy(fontFeatureSettings = "tnum"),
                    color = theme.primary,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Column(modifier = Modifier.fillMaxWidth()) {
                ModernAudioScrubber(
                    progress = progressFraction,
                    onSeekFraction = onSeekFraction,
                    variant = ScrubberVariant.SEGMENTED,
                    isPlaying = isPlaying,
                    primaryColor = theme.primary,
                    glowColor = theme.glowPrimary,
                    trackColor = theme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = TtsAudiobookManager.formatMusicClockDuration(elapsedSec),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = theme.onSurface
                    )
                    Text(
                        text = "${TtsAudiobookManager.formatMusicClockDuration(totalSec)} (-${TtsAudiobookManager.formatMusicClockDuration(remainingSec)})",
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        color = theme.onSurfaceVariant
                    )
                }
            }

            // Oversized accessible touch buttons for effortless control
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilledIconButton(
                    onClick = { onSkipSegment(-1) },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = theme.surfaceVariant,
                        contentColor = theme.onSurface
                    ),
                    modifier = Modifier
                        .size(64.dp)
                        .testTag("car_player_rewind_btn")
                ) {
                    Icon(Icons.Rounded.FastRewind, contentDescription = "Voltar trecho", modifier = Modifier.size(32.dp))
                }

                FilledIconButton(
                    onClick = onTogglePlayPause,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = theme.primary,
                        contentColor = theme.onPrimary
                    ),
                    modifier = Modifier
                        .size(88.dp)
                        .shadow(14.dp, CircleShape, spotColor = theme.glowPrimary)
                        .testTag("car_player_play_pause_btn")
                ) {
                    Icon(
                        imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (isPlaying) "Pausar audiolivro" else "Reproduzir audiolivro",
                        modifier = Modifier.size(44.dp)
                    )
                }

                FilledIconButton(
                    onClick = { onSkipSegment(1) },
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = theme.surfaceVariant,
                        contentColor = theme.onSurface
                    ),
                    modifier = Modifier
                        .size(64.dp)
                        .testTag("car_player_forward_btn")
                ) {
                    Icon(Icons.Rounded.FastForward, contentDescription = "Avançar trecho", modifier = Modifier.size(32.dp))
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    onClick = { if (hasPrevChapter) onPreviousChapter() },
                    enabled = hasPrevChapter,
                    shape = RoundedCornerShape(16.dp),
                    color = if (hasPrevChapter) theme.surfaceVariant else theme.surfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Rounded.SkipPrevious, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Cap. Anterior", fontWeight = FontWeight.SemiBold)
                    }
                }
                Surface(
                    onClick = {
                        if (hasNextChapter) onNextChapter() else onSelectChapter(chapter.chapterIndex)
                    },
                    enabled = hasNextChapter,
                    shape = RoundedCornerShape(16.dp),
                    color = if (hasNextChapter) theme.surfaceVariant else theme.surfaceVariant.copy(alpha = 0.35f),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Próximo Cap.", fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.width(6.dp))
                        Icon(Icons.Rounded.SkipNext, contentDescription = null)
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerTransportBar(
    isPlaying: Boolean,
    hasPrevChapter: Boolean,
    hasNextChapter: Boolean,
    onPreviousChapter: () -> Unit,
    onRewindSegment: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onForwardSegment: () -> Unit,
    onNextChapter: () -> Unit
) {
    val theme = LocalReaderTheme.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(
            onClick = onPreviousChapter,
            enabled = hasPrevChapter,
            modifier = Modifier
                .size(48.dp)
                .testTag("player_prev_chapter_btn")
        ) {
            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Capítulo anterior", modifier = Modifier.size(26.dp))
        }
        IconButton(
            onClick = onRewindSegment,
            modifier = Modifier
                .size(48.dp)
                .testTag("player_prev_segment_btn")
        ) {
            Icon(Icons.Rounded.FastRewind, contentDescription = "Trecho anterior", modifier = Modifier.size(26.dp))
        }
        FilledIconButton(
            onClick = onTogglePlayPause,
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = theme.primary,
                contentColor = theme.onPrimary
            ),
            modifier = Modifier
                .size(64.dp)
                .shadow(12.dp, CircleShape, spotColor = theme.glowPrimary)
                .testTag("player_play_pause_btn")
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                contentDescription = if (isPlaying) "Pausar reprodução" else "Iniciar reprodução",
                modifier = Modifier.size(34.dp)
            )
        }
        IconButton(
            onClick = onForwardSegment,
            modifier = Modifier
                .size(48.dp)
                .testTag("player_next_segment_btn")
        ) {
            Icon(Icons.Rounded.FastForward, contentDescription = "Próximo trecho", modifier = Modifier.size(26.dp))
        }
        IconButton(
            onClick = onNextChapter,
            enabled = hasNextChapter,
            modifier = Modifier
                .size(48.dp)
                .testTag("player_next_chapter_btn")
        ) {
            Icon(Icons.Rounded.SkipNext, contentDescription = "Próximo capítulo", modifier = Modifier.size(26.dp))
        }
    }
}

@Composable
private fun SpeedSelectorRow(
    currentRate: Float,
    onSelectRate: (Float) -> Unit
) {
    val theme = LocalReaderTheme.current
    val presets = listOf(0.85f, 1.0f, 1.25f, 1.5f, 1.8f)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        presets.forEachIndexed { i, rate ->
            if (i > 0) Spacer(modifier = Modifier.width(6.dp))
            val selected = abs(currentRate - rate) < 0.08f
            Surface(
                onClick = { onSelectRate(rate) },
                shape = CircleShape,
                color = if (selected) theme.primary else theme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.heightIn(min = 36.dp)
            ) {
                Text(
                    text = "${String.format("%.2g", rate)}x",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (selected) theme.onPrimary else theme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun SpeedBadgePill(
    speechRate: Float,
    onChangeSpeechRate: (Float) -> Unit
) {
    val theme = LocalReaderTheme.current
    Surface(
        onClick = {
            val next = when {
                speechRate < 1.0f -> 1.0f
                speechRate < 1.25f -> 1.25f
                speechRate < 1.5f -> 1.5f
                speechRate < 1.8f -> 1.8f
                else -> 0.85f
            }
            onChangeSpeechRate(next)
        },
        shape = CircleShape,
        color = theme.primaryContainer,
        modifier = Modifier.heightIn(min = 36.dp)
    ) {
        Text(
            text = "${String.format("%.2g", speechRate)}x",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
            color = theme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun SyncedTranscriptCard(
    paragraphs: List<TranscriptParagraphChunk>,
    activeSegmentRange: IntRange?,
    activeWordRange: IntRange?,
    activeBilingualPhase: String? = null,
    onPlayFromOffset: (Int) -> Unit,
    prominentMode: Boolean = false,
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current
    val listState = rememberLazyListState()

    val activeParagraphIdx = remember(paragraphs, activeSegmentRange, activeWordRange) {
        val anchor = activeWordRange?.first ?: activeSegmentRange?.first
        if (anchor == null) -1
        else paragraphs.indexOfFirst { chunk ->
            anchor in chunk.startOffset..chunk.endOffset
        }
    }

    var viewportTopInRoot by remember { mutableFloatStateOf(0f) }
    var viewportHeightPx by remember { mutableFloatStateOf(0f) }
    var activeTextLayout by remember(paragraphs) { mutableStateOf<TextLayoutResult?>(null) }
    var activeTextCoords by remember(paragraphs) { mutableStateOf<LayoutCoordinates?>(null) }
    var activeTextParaIdx by remember(paragraphs) { mutableStateOf(-1) }
    var lastUserDragAtMs by remember { mutableStateOf(0L) }

    LaunchedEffect(listState.isScrollInProgress) {
        if (listState.isScrollInProgress) {
            lastUserDragAtMs = System.currentTimeMillis()
        }
    }

    val activeAnchorOffset = activeWordRange?.first ?: activeSegmentRange?.first
    LaunchedEffect(
        activeParagraphIdx,
        activeAnchorOffset,
        activeTextLayout,
        activeTextCoords,
        viewportHeightPx,
        paragraphs.size
    ) {
        if (activeParagraphIdx !in paragraphs.indices) return@LaunchedEffect
        val now = System.currentTimeMillis()
        if (listState.isScrollInProgress || (lastUserDragAtMs > 0L && now - lastUserDragAtMs < 2400L)) {
            return@LaunchedEffect
        }
        val isItemVisible = listState.layoutInfo.visibleItemsInfo.any { it.index == activeParagraphIdx }
        if (!isItemVisible) {
            runCatching {
                listState.animateScrollToItem(index = activeParagraphIdx)
            }
            delay(80L)
        }
        val chunk = paragraphs.getOrNull(activeParagraphIdx) ?: return@LaunchedEffect
        val layout = activeTextLayout?.takeIf { activeTextParaIdx == activeParagraphIdx }
        val coords = activeTextCoords?.takeIf { it.isAttached && activeTextParaIdx == activeParagraphIdx }
        if (layout != null && coords != null && viewportHeightPx > 0f && activeAnchorOffset != null && chunk.text.isNotEmpty() && layout.lineCount > 0) {
            val lineMidRootY = runCatching {
                val localOffset = (activeAnchorOffset - chunk.startOffset).coerceIn(0, chunk.text.length - 1)
                val line = layout.getLineForOffset(localOffset).coerceIn(0, layout.lineCount - 1)
                val lineMidLocalY = (layout.getLineTop(line) + layout.getLineBottom(line)) * 0.5f
                coords.localToRoot(Offset(0f, lineMidLocalY)).y
            }.getOrNull()
            if (lineMidRootY != null) {
                val comfortTop = viewportTopInRoot + viewportHeightPx * 0.16f
                val comfortBottom = viewportTopInRoot + viewportHeightPx * 0.62f
                val desiredAnchorY = viewportTopInRoot + viewportHeightPx * 0.34f
                if (lineMidRootY < comfortTop || lineMidRootY > comfortBottom) {
                    val delta = lineMidRootY - desiredAnchorY
                    if (abs(delta) > 8f) {
                        runCatching { listState.animateScrollBy(delta) }
                    }
                }
            }
        }
    }

    Surface(
        color = theme.glassSurface,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, theme.glassBorder),
        modifier = modifier.onGloballyPositioned { coords ->
            viewportTopInRoot = coords.positionInRoot().y
            viewportHeightPx = coords.size.height.toFloat()
        }
    ) {
        if (paragraphs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "Sem texto disponível neste capítulo.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = theme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                itemsIndexed(paragraphs, key = { _, p -> p.index }) { idx, chunk ->
                    val isActivePara = idx == activeParagraphIdx
                    val annotated = remember(chunk, activeSegmentRange, activeWordRange, isActivePara, theme) {
                        buildAnnotatedString {
                            val paraLen = chunk.text.length
                            val segStart = activeSegmentRange?.let { (it.first - chunk.startOffset).coerceIn(0, paraLen) }
                            val segEnd = activeSegmentRange?.let { (it.last + 1 - chunk.startOffset).coerceIn(0, paraLen) }
                            val wordStart = activeWordRange?.let { (it.first - chunk.startOffset).coerceIn(0, paraLen) }
                            val wordEnd = activeWordRange?.let { (it.last + 1 - chunk.startOffset).coerceIn(0, paraLen) }

                            if (isActivePara && segStart != null && segEnd != null && segEnd > segStart) {
                                withStyle(SpanStyle(color = theme.onSurface.copy(alpha = 0.72f))) {
                                    append(chunk.text.substring(0, segStart))
                                }
                                // Segment background highlight + exact word accent
                                if (wordStart != null && wordEnd != null && wordEnd > wordStart && wordStart >= segStart && wordEnd <= segEnd) {
                                    withStyle(
                                        SpanStyle(
                                            background = theme.primary.copy(alpha = 0.16f),
                                            color = theme.onSurface,
                                            fontWeight = FontWeight.Medium
                                        )
                                    ) {
                                        append(chunk.text.substring(segStart, wordStart))
                                    }
                                    withStyle(
                                        SpanStyle(
                                            background = theme.wordHighlightBg.copy(alpha = 0.85f),
                                            color = if (theme.isDark) Color.White else theme.onSurface
                                        )
                                    ) {
                                        append(chunk.text.substring(wordStart, wordEnd))
                                    }
                                    withStyle(
                                        SpanStyle(
                                            background = theme.primary.copy(alpha = 0.16f),
                                            color = theme.onSurface,
                                            fontWeight = FontWeight.Medium
                                        )
                                    ) {
                                        append(chunk.text.substring(wordEnd, segEnd))
                                    }
                                } else {
                                    withStyle(
                                        SpanStyle(
                                            background = theme.primary.copy(alpha = 0.2f),
                                            color = theme.onSurface,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    ) {
                                        append(chunk.text.substring(segStart, segEnd))
                                    }
                                }
                                withStyle(SpanStyle(color = theme.onSurface.copy(alpha = 0.72f))) {
                                    append(chunk.text.substring(segEnd))
                                }
                            } else {
                                append(chunk.text)
                            }
                        }
                    }

                    Surface(
                        color = if (isActivePara) theme.primary.copy(alpha = 0.1f) else Color.Transparent,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onPlayFromOffset(chunk.startOffset) }
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = annotated,
                                style = (if (prominentMode) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium)
                                    .copy(lineHeight = if (prominentMode) 26.sp else 22.sp),
                                color = if (isActivePara) theme.onSurface else theme.onSurfaceVariant,
                                onTextLayout = { result ->
                                    if (isActivePara) {
                                        activeTextLayout = result
                                        activeTextParaIdx = idx
                                    }
                                },
                                modifier = Modifier
                                    .onGloballyPositioned { coords ->
                                        if (isActivePara) {
                                            activeTextCoords = coords
                                            activeTextParaIdx = idx
                                        }
                                    }
                            )
                            val pairedTrans = chunk.translatedText?.takeIf { it.isNotBlank() }
                            if (pairedTrans != null) {
                                val speakingTransHere = isActivePara && activeBilingualPhase == "TRANSLATION"
                                Surface(
                                    color = theme.primaryContainer.copy(alpha = if (speakingTransHere) 0.45f else 0.18f),
                                    shape = RoundedCornerShape(8.dp),
                                    border = BorderStroke(
                                        width = if (speakingTransHere) 1.dp else 0.6.dp,
                                        color = theme.primary.copy(alpha = if (speakingTransHere) 0.72f else 0.25f)
                                    ),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = pairedTrans,
                                        style = (if (prominentMode) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.bodySmall)
                                            .copy(
                                                lineHeight = if (prominentMode) 23.sp else 19.sp,
                                                fontWeight = if (speakingTransHere) FontWeight.SemiBold else FontWeight.Normal
                                            ),
                                        color = theme.onSurface.copy(alpha = if (speakingTransHere) 1f else 0.85f),
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PersistentAudioMiniPlayer(
    activeBook: BookEntity?,
    chapters: List<ChapterEntity>,
    audioState: AudioPlaybackUiState,
    notesAudioState: NotesAudioUiState,
    onOpenReader: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrev: () -> Unit,
    onSkipNext: () -> Unit,
    onStopPlayback: () -> Unit,
    onOpenVoiceSynthesis: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current
    val isNotesMode = notesAudioState.isActive && !audioState.isPlaying
    val isBookMode = !isNotesMode && (
        audioState.isPlaying ||
            (!audioState.activeChapterId.isNullOrBlank() &&
                (audioState.totalSegments > 0 || audioState.isOfflineAudioMode))
        )

    if (!isNotesMode && !isBookMode) return

    val activeChapter = remember(chapters, audioState.activeChapterId) {
        chapters.firstOrNull { it.id == audioState.activeChapterId }
    }
    val title = if (isNotesMode) {
        notesAudioState.currentTitle.ifBlank { "Nota em áudio" }
    } else {
        activeChapter?.title ?: activeBook?.title ?: "Reproduzindo audiolivro"
    }
    val subtitle = if (isNotesMode) {
        "Nota ${notesAudioState.currentIndex + 1}/${notesAudioState.totalCount.coerceAtLeast(1)} • ${notesAudioState.currentText}"
    } else {
        val rate = audioState.speechRate.safeFiniteCoerced(1.0f, 0.5f, 2.5f)
        val chTotalSec = if (audioState.totalDurationSec > 0) {
            audioState.totalDurationSec
        } else {
            (audioState.elapsedDurationSec + audioState.remainingDurationSec).coerceAtLeast(0)
        }
        val chElapsedSec = audioState.elapsedDurationSec.coerceIn(0, chTotalSec.coerceAtLeast(audioState.elapsedDurationSec))
        val (miniElapsedSec, miniTotalSec) = remember(chapters, activeChapter?.id, chElapsedSec, chTotalSec, rate) {
            if (chapters.size > 1 && activeChapter != null) {
                var pastSec = 0
                var futureSec = 0
                var activeEst = 0
                for (ch in chapters) {
                    val sec = com.example.ui.sheets.estimateChapterRealDurationSec(
                        text = ch.contentText,
                        audioFilePath = ch.audioFilePath,
                        speechRate = rate
                    )
                    when {
                        ch.chapterIndex < activeChapter.chapterIndex -> pastSec += sec
                        ch.chapterIndex > activeChapter.chapterIndex -> futureSec += sec
                        else -> activeEst = sec
                    }
                }
                val effChTotal = if (chTotalSec > 0) chTotalSec else activeEst.coerceAtLeast(1)
                val totSec = (pastSec + effChTotal + futureSec).coerceAtLeast(pastSec + chElapsedSec)
                val elSec = (pastSec + chElapsedSec).coerceIn(0, totSec)
                elSec to totSec
            } else {
                chElapsedSec to chTotalSec
            }
        }
        val rateText = String.format("%.2g", rate)
        if (miniTotalSec > 0) {
            "${TtsAudiobookManager.formatMusicClockDuration(miniElapsedSec)} / ${TtsAudiobookManager.formatMusicClockDuration(miniTotalSec)} • ${activeBook?.title ?: "Audiolivro"} • ${rateText}x"
        } else {
            val pct = safeProgressPercent(audioState.currentProgressFraction)
            "${activeBook?.title ?: "Audiolivro"} • $pct% • ${rateText}x"
        }
    }
    val playing = if (isNotesMode) notesAudioState.isPlaying else audioState.isPlaying
    val progress = if (isNotesMode) {
        val total = notesAudioState.totalCount.coerceAtLeast(1)
        safeProgressFraction((notesAudioState.currentIndex + 1).toFloat() / total.toFloat())
    } else {
        safeProgressFraction(audioState.currentProgressFraction)
    }

    Surface(
        color = theme.glassSurfaceStrong,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.2.dp, theme.glowPrimary.copy(alpha = 0.55f)),
        shadowElevation = 12.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .shadow(12.dp, RoundedCornerShape(20.dp), spotColor = theme.glowPrimary)
            .testTag("persistent_audio_mini_player")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !isNotesMode || onOpenVoiceSynthesis != null) {
                        if (isNotesMode) {
                            onOpenVoiceSynthesis?.invoke()
                        } else {
                            onOpenReader()
                        }
                    }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (!isNotesMode && activeBook != null) {
                    BookCoverArt(
                        book = activeBook,
                        compact = true,
                        showTitleOverlay = false,
                        modifier = Modifier.size(44.dp)
                    )
                } else {
                    Surface(
                        color = theme.primaryContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isNotesMode) Icons.Rounded.VolumeUp else Icons.Rounded.Headphones,
                                contentDescription = null,
                                tint = theme.onPrimaryContainer,
                                modifier = Modifier.size(scaledIconSize(22.dp))
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = theme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = theme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                if (onOpenVoiceSynthesis != null) {
                    IconButton(
                        onClick = onOpenVoiceSynthesis,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("mini_player_voice_btn")
                    ) {
                        Icon(
                            Icons.Rounded.RecordVoiceOver,
                            contentDescription = "Alterar voz da narração",
                            tint = theme.primary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                IconButton(
                    onClick = onSkipPrev,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("mini_player_prev_btn")
                ) {
                    Icon(
                        Icons.Rounded.SkipPrevious,
                        contentDescription = "Anterior",
                        modifier = Modifier.size(20.dp)
                    )
                }

                FilledIconButton(
                    onClick = onTogglePlayPause,
                    colors = IconButtonDefaults.filledIconButtonColors(
                        containerColor = theme.primary,
                        contentColor = theme.onPrimary
                    ),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("mini_player_play_pause_btn")
                ) {
                    Icon(
                        imageVector = if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playing) "Pausar" else "Reproduzir",
                        modifier = Modifier.size(22.dp)
                    )
                }

                IconButton(
                    onClick = onSkipNext,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("mini_player_next_btn")
                ) {
                    Icon(
                        Icons.Rounded.SkipNext,
                        contentDescription = "Próximo",
                        modifier = Modifier.size(20.dp)
                    )
                }

                IconButton(
                    onClick = onStopPlayback,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("mini_player_close_btn")
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Parar reprodução",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            LinearProgressIndicator(
                progress = { progress },
                color = theme.primary,
                trackColor = theme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }
    }
}
