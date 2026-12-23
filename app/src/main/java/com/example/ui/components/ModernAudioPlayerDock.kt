package com.example.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.local.ChapterEntity
import com.example.engine.AudioExportEngine
import com.example.engine.AudioPlaybackUiState
import com.example.engine.ChapterRepeatScope
import com.example.engine.ChapterRepeatState
import com.example.engine.SleepTimerUiState
import com.example.engine.TtsAudiobookManager
import com.example.ui.BatchDownloadState
import com.example.ui.theme.LocalLayoutProfile
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.PlayerVisualStyle
import com.example.ui.theme.safeProgressFraction
import com.example.ui.theme.safeProgressPercent
import java.io.File
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

enum class ScrubberVariant {
    SMOOTH_GLOW,
    WAVEFORM,
    SEGMENTED,
    HAIRLINE
}

private val WAVEFORM_PATTERN = floatArrayOf(
    0.26f, 0.48f, 0.72f, 0.38f, 0.88f, 0.62f, 0.44f, 0.94f, 0.70f, 0.34f,
    0.58f, 0.84f, 0.46f, 0.66f, 0.92f, 0.52f, 0.36f, 0.76f, 0.60f, 0.98f,
    0.42f, 0.68f, 0.80f, 0.48f, 0.32f, 0.74f, 0.90f, 0.54f, 0.40f, 0.82f,
    0.64f, 0.38f, 0.72f, 0.86f, 0.46f, 0.58f, 0.40f, 0.28f
)

@Composable
fun ModernAudioScrubber(
    progress: Float,
    onSeekFraction: (Float) -> Unit,
    variant: ScrubberVariant,
    isPlaying: Boolean,
    primaryColor: Color,
    glowColor: Color,
    trackColor: Color,
    modifier: Modifier = Modifier,
    height: Dp = when (variant) {
        ScrubberVariant.WAVEFORM -> 24.dp
        ScrubberVariant.HAIRLINE -> 12.dp
        ScrubberVariant.SEGMENTED -> 18.dp
        ScrubberVariant.SMOOTH_GLOW -> 20.dp
    }
) {
    var dragFraction by remember { mutableStateOf<Float?>(null) }
    val latestOnSeek by rememberUpdatedState(onSeekFraction)
    val effectiveProgress = (dragFraction ?: progress).coerceIn(0f, 1f)
    val isDragging = dragFraction != null

    val infiniteTransition = rememberInfiniteTransition(label = "scrubberWave")
    val animPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wavePhase"
    )
    val activePhase = if (isPlaying) animPhase else 0f

    Canvas(
        modifier = modifier
            .height(height)
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val w = size.width.toFloat().coerceAtLeast(1f)
                    val target = (offset.x / w).coerceIn(0f, 1f)
                    latestOnSeek(target)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        dragFraction = (startOffset.x / w).coerceIn(0f, 1f)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        dragFraction = (change.position.x / w).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        val finalFrac = dragFraction
                        dragFraction = null
                        if (finalFrac != null) {
                            latestOnSeek(finalFrac)
                        }
                    },
                    onDragCancel = {
                        dragFraction = null
                    }
                )
            }
            .testTag("reader_player_progress_slider")
    ) {
        val w = size.width
        val h = size.height
        val centerY = h / 2f
        val thumbPad = if (variant == ScrubberVariant.HAIRLINE) 4.dp.toPx() else 6.dp.toPx()
        val usableW = (w - thumbPad * 2f).coerceAtLeast(1f)
        val activeX = thumbPad + usableW * effectiveProgress

        when (variant) {
            ScrubberVariant.SMOOTH_GLOW -> {
                val trackH = 4.5.dp.toPx()
                val trackTop = centerY - trackH / 2f
                val corner = CornerRadius(trackH / 2f, trackH / 2f)

                drawRoundRect(
                    color = trackColor.copy(alpha = 0.28f),
                    topLeft = Offset(thumbPad, trackTop),
                    size = Size(usableW, trackH),
                    cornerRadius = corner
                )
                val fillW = (activeX - thumbPad).coerceAtLeast(trackH)
                if (effectiveProgress > 0.002f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(
                            colors = listOf(primaryColor.copy(alpha = 0.85f), glowColor),
                            startX = thumbPad,
                            endX = thumbPad + fillW
                        ),
                        topLeft = Offset(thumbPad, trackTop),
                        size = Size(fillW, trackH),
                        cornerRadius = corner
                    )
                }
                // Soft outer halo + crisp circular knob
                val knobR = if (isDragging) 6.5.dp.toPx() else 5.dp.toPx()
                drawCircle(
                    color = glowColor.copy(alpha = if (isDragging) 0.38f else 0.22f),
                    radius = knobR * 1.85f,
                    center = Offset(activeX, centerY)
                )
                drawCircle(
                    color = Color.White,
                    radius = knobR,
                    center = Offset(activeX, centerY)
                )
                drawCircle(
                    color = primaryColor,
                    radius = knobR * 0.68f,
                    center = Offset(activeX, centerY)
                )
            }

            ScrubberVariant.WAVEFORM -> {
                val barCount = WAVEFORM_PATTERN.size
                val slotW = usableW / barCount
                val barW = (slotW * 0.56f).coerceIn(2.dp.toPx(), 4.dp.toPx())
                val maxBarH = (h * 0.86f).coerceAtLeast(6.dp.toPx())

                for (i in 0 until barCount) {
                    val norm = (i + 0.5f) / barCount.toFloat()
                    val isPlayed = norm <= effectiveProgress + 0.01f
                    val baseAmp = WAVEFORM_PATTERN[i]
                    val pulse = if (isPlaying && isPlayed) {
                        0.82f + 0.24f * sin(activePhase + i * 0.55f)
                    } else {
                        1f
                    }
                    val barH = (maxBarH * baseAmp * pulse).coerceIn(3.dp.toPx(), maxBarH)
                    val cx = thumbPad + i * slotW + slotW / 2f
                    val topY = centerY - barH / 2f

                    drawRoundRect(
                        color = if (isPlayed) {
                            if (norm > (effectiveProgress - 0.08f)) glowColor else primaryColor
                        } else {
                            trackColor.copy(alpha = 0.26f)
                        },
                        topLeft = Offset(cx - barW / 2f, topY),
                        size = Size(barW, barH),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }

                // Interactive head marker
                drawLine(
                    color = Color.White.copy(alpha = 0.92f),
                    start = Offset(activeX, centerY - maxBarH * 0.45f),
                    end = Offset(activeX, centerY + maxBarH * 0.45f),
                    strokeWidth = if (isDragging) 2.5.dp.toPx() else 1.8.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }

            ScrubberVariant.SEGMENTED -> {
                val segCount = 14
                val gap = 3.dp.toPx()
                val segW = ((usableW - gap * (segCount - 1)) / segCount).coerceAtLeast(4.dp.toPx())
                val segH = 5.dp.toPx()

                for (i in 0 until segCount) {
                    val segEnd = (i + 1) / segCount.toFloat()
                    val segStart = i / segCount.toFloat()
                    val isFilled = effectiveProgress >= segEnd - 0.01f
                    val isCurrent = effectiveProgress in segStart..segEnd
                    val curH = if (isCurrent) segH * 1.45f else segH
                    val x = thumbPad + i * (segW + gap)
                    drawRoundRect(
                        color = when {
                            isCurrent -> glowColor
                            isFilled -> primaryColor
                            else -> trackColor.copy(alpha = 0.25f)
                        },
                        topLeft = Offset(x, centerY - curH / 2f),
                        size = Size(segW, curH),
                        cornerRadius = CornerRadius(curH / 2f, curH / 2f)
                    )
                }
            }

            ScrubberVariant.HAIRLINE -> {
                val trackH = 2.8.dp.toPx()
                val trackTop = centerY - trackH / 2f
                val corner = CornerRadius(trackH / 2f, trackH / 2f)
                drawRoundRect(
                    color = trackColor.copy(alpha = 0.24f),
                    topLeft = Offset(0f, trackTop),
                    size = Size(w, trackH),
                    cornerRadius = corner
                )
                val fillW = (w * effectiveProgress).coerceAtLeast(0f)
                if (fillW > 1f) {
                    drawRoundRect(
                        brush = Brush.horizontalGradient(listOf(primaryColor, glowColor)),
                        topLeft = Offset(0f, trackTop),
                        size = Size(fillW, trackH),
                        cornerRadius = corner
                    )
                }
                val dotX = fillW.coerceIn(3.dp.toPx(), (w - 3.dp.toPx()).coerceAtLeast(3.dp.toPx()))
                drawCircle(
                    color = glowColor.copy(alpha = 0.35f),
                    radius = if (isDragging) 7.dp.toPx() else 5.dp.toPx(),
                    center = Offset(dotX, centerY)
                )
                drawCircle(
                    color = primaryColor,
                    radius = if (isDragging) 4.dp.toPx() else 3.dp.toPx(),
                    center = Offset(dotX, centerY)
                )
            }
        }
    }
}

@Composable
fun ModernAudiobookDock(
    chapter: ChapterEntity,
    chapterIndex: Int,
    totalChapters: Int,
    chapterScrollFraction: Float,
    bookProgressFraction: Float,
    remainingChapterSec: Int,
    remainingBookSec: Int,
    elapsedBeforeChapterSec: Int? = null,
    bookTotalSec: Int? = null,
    audioState: AudioPlaybackUiState,
    sleepTimerState: SleepTimerUiState,
    batchDownloadState: BatchDownloadState,
    voiceChipLabel: String = "Voz",
    speechRate: Float,
    onOpenVoiceSynthesis: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrev: () -> Unit,
    onSkipNext: () -> Unit,
    onOpenSleepTimer: () -> Unit,
    onOpenDownloadSheet: () -> Unit,
    onCycleRate: () -> Unit,
    repeatState: ChapterRepeatState = ChapterRepeatState(),
    onOpenRepeatSheet: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current
    val layoutProfile = LocalLayoutProfile.current
    val playerIcons = layoutProfile.playerIcons
    val rawStyle = layoutProfile.playerStyle
    val style = if (rawStyle == PlayerVisualStyle.AUTO_BY_LAYOUT) {
        PlayerVisualStyle.APPLE_PODCASTS_GLASS
    } else {
        rawStyle
    }

    val hasOfflineAudio = remember(chapter.id, chapter.audioFilePath) {
        !chapter.audioFilePath.isNullOrBlank() && AudioExportEngine.isValidAudioFile(File(chapter.audioFilePath))
    }
    val isThisChapterAudio = audioState.activeChapterId == chapter.id
    val isOfflineReady = hasOfflineAudio || (isThisChapterAudio && audioState.isOfflineAudioMode)
    val isPlaying = audioState.isPlaying && isThisChapterAudio
    val displayProgress = safeProgressFraction(
        if (isThisChapterAudio && (audioState.isPlaying || audioState.totalSegments > 0)) {
            audioState.currentProgressFraction
        } else {
            chapterScrollFraction
        }
    )

    val bookPct = safeProgressPercent(bookProgressFraction)
    val chapterTotalSec = remember(
        isThisChapterAudio,
        audioState.totalDurationSec,
        audioState.elapsedDurationSec,
        audioState.remainingDurationSec,
        remainingChapterSec,
        displayProgress
    ) {
        if (isThisChapterAudio && audioState.totalDurationSec > 0) {
            audioState.totalDurationSec
        } else if (isThisChapterAudio && audioState.remainingDurationSec > 0) {
            (audioState.elapsedDurationSec + audioState.remainingDurationSec).coerceAtLeast(1)
        } else {
            (remainingChapterSec / (1f - displayProgress).coerceAtLeast(0.05f))
                .roundToInt()
                .coerceAtLeast(remainingChapterSec)
                .coerceAtLeast(1)
        }
    }
    val chapterElapsedSec = if (isThisChapterAudio) {
        audioState.elapsedDurationSec.coerceIn(0, chapterTotalSec)
    } else {
        (chapterTotalSec * displayProgress).roundToInt().coerceIn(0, chapterTotalSec)
    }
    val useContinuousBookClock = totalChapters > 1 && elapsedBeforeChapterSec != null && bookTotalSec != null && bookTotalSec > 0
    val effectiveTotalSec = if (useContinuousBookClock) {
        bookTotalSec.coerceAtLeast(elapsedBeforeChapterSec + chapterTotalSec)
    } else {
        chapterTotalSec
    }
    val effectiveElapsedSec = if (useContinuousBookClock) {
        (elapsedBeforeChapterSec + chapterElapsedSec).coerceIn(0, effectiveTotalSec)
    } else {
        chapterElapsedSec
    }
    val isPerPageChapter = chapter.pdfPageIndex >= 0 || chapter.title.startsWith("Página ", ignoreCase = true)
    val unitPrefix = if (isPerPageChapter) "Pág." else "Cap."
    val musicClockLabel = "${TtsAudiobookManager.formatMusicClockDuration(effectiveElapsedSec)} / ${TtsAudiobookManager.formatMusicClockDuration(effectiveTotalSec)}"
    val positionLabel = if (isThisChapterAudio && audioState.totalSegments > 0) {
        "$unitPrefix ${chapterIndex + 1}/$totalChapters • Seg. ${audioState.currentSegmentIndex + 1}/${audioState.totalSegments}"
    } else {
        "$unitPrefix ${chapterIndex + 1}/$totalChapters • $bookPct%"
    }
    val etaLabel = if (useContinuousBookClock) {
        musicClockLabel
    } else {
        "$musicClockLabel • Livro: ${formatDockDurationHm(remainingBookSec)}"
    }

    @Composable
    fun OfflineReadyBadge(
        bg: Color = theme.primary.copy(alpha = 0.16f),
        fg: Color = theme.primary
    ) {
        val repeatBadgeText = repeatState.compactBadgeLabel()
        if (repeatBadgeText != null) {
            Surface(
                color = bg,
                shape = RoundedCornerShape(7.dp),
                modifier = Modifier.testTag("dock_repeat_active_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = if (repeatState.scope == ChapterRepeatScope.CURRENT_CHAPTER) {
                            Icons.Rounded.RepeatOne
                        } else {
                            Icons.Rounded.Repeat
                        },
                        contentDescription = repeatState.readableSummary(),
                        tint = fg,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = repeatBadgeText,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = fg,
                        maxLines = 1
                    )
                }
            }
        }
        if (isOfflineReady && !batchDownloadState.isDownloading && !audioState.isDownloadingAudio) {
            Surface(
                color = bg,
                shape = RoundedCornerShape(7.dp),
                modifier = Modifier.testTag("dock_offline_ready_badge")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CloudDone,
                        contentDescription = "Áudio offline pronto",
                        tint = fg,
                        modifier = Modifier.size(11.dp)
                    )
                    Text(
                        text = "Offline",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = fg,
                        maxLines = 1
                    )
                }
            }
        }
    }

    @Composable
    fun ModeAndRateChips(
        chipBg: Color = theme.surfaceVariant.copy(alpha = 0.65f),
        textColor: Color = theme.onSurface,
        rateColor: Color = theme.primary
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Surface(
                onClick = onOpenVoiceSynthesis,
                color = chipBg,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("player_voice_synthesis_chip")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.RecordVoiceOver,
                        contentDescription = "Síntese de voz",
                        tint = rateColor,
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = voiceChipLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = textColor,
                        maxLines = 1
                    )
                }
            }
            Surface(
                onClick = onCycleRate,
                color = chipBg,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.testTag("cycle_speech_rate_chip")
            ) {
                Text(
                    text = "${String.format("%.2g", speechRate)}x",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                    color = rateColor,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }

    @Composable
    fun SleepAndDownloadIcons(tintColor: Color = theme.onSurfaceVariant) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onOpenRepeatSheet,
                modifier = Modifier.testTag("dock_repeat_chapters_btn")
            ) {
                Icon(
                    imageVector = if (repeatState.isActive && repeatState.scope == ChapterRepeatScope.CURRENT_CHAPTER) {
                        Icons.Rounded.RepeatOne
                    } else {
                        Icons.Rounded.Repeat
                    },
                    contentDescription = "Repetição de capítulos",
                    tint = if (repeatState.isActive) theme.primary else tintColor,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(
                onClick = onOpenSleepTimer,
                modifier = Modifier
                    .size(30.dp)
                    .testTag("dock_sleep_timer_btn")
            ) {
                Icon(
                    imageVector = if (sleepTimerState.isActive) Icons.Rounded.Timer else Icons.Rounded.Bedtime,
                    contentDescription = "Temporizador de sono",
                    tint = if (sleepTimerState.isActive) theme.primary else tintColor,
                    modifier = Modifier.size(17.dp)
                )
            }
            IconButton(
                onClick = onOpenDownloadSheet,
                modifier = Modifier
                    .size(30.dp)
                    .testTag("download_offline_audio_button")
            ) {
                if (batchDownloadState.isDownloading || audioState.isDownloadingAudio) {
                    CircularProgressIndicator(
                        progress = { audioState.downloadProgress.coerceIn(0.05f, 1f) },
                        modifier = Modifier.size(17.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Icon(
                        imageVector = if (isOfflineReady) Icons.Rounded.CloudDone else playerIcons.downloadIdle,
                        contentDescription = if (isOfflineReady) "Áudio offline pronto" else "Baixar ou exportar áudio",
                        tint = if (isOfflineReady) theme.primary else tintColor,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }
        }
    }

    @Composable
    fun TransportButtons(
        playSize: Dp = 36.dp,
        playShape: androidx.compose.ui.graphics.Shape = CircleShape,
        playBg: Color = theme.primary,
        playFg: Color = theme.onPrimary,
        secondaryTint: Color = theme.onSurface
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            IconButton(onClick = onSkipPrev, modifier = Modifier.size(30.dp)) {
                Icon(playerIcons.prev, contentDescription = "Segmento anterior", tint = secondaryTint, modifier = Modifier.size(19.dp))
            }
            Surface(
                onClick = onTogglePlayPause,
                color = playBg,
                contentColor = playFg,
                shape = playShape,
                shadowElevation = if (isPlaying) 6.dp else 2.dp,
                modifier = Modifier
                    .size(playSize)
                    .testTag("tts_play_pause_button")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isPlaying) playerIcons.pause else playerIcons.play,
                        contentDescription = if (isPlaying) "Pausar narração" else "Reproduzir narração",
                        modifier = Modifier.size(playSize * 0.56f)
                    )
                }
            }
            IconButton(onClick = onSkipNext, modifier = Modifier.size(30.dp)) {
                Icon(playerIcons.next, contentDescription = "Próximo segmento", tint = secondaryTint, modifier = Modifier.size(19.dp))
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .testTag("audiobook_control_dock"),
        contentAlignment = Alignment.Center
    ) {
        when (style) {
            // 1. SPOTIFY_PILL: Floating gradient capsule with edge hairline progress bar inside
            PlayerVisualStyle.SPOTIFY_PILL -> {
                val shape = RoundedCornerShape(22.dp)
                Surface(
                    color = theme.glassSurfaceStrong,
                    shape = shape,
                    border = BorderStroke(1.dp, theme.glowPrimary.copy(alpha = 0.45f)),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                        .shadow(8.dp, shape, spotColor = theme.glowPrimary)
                ) {
                    Column(
                        modifier = Modifier
                            .background(
                                Brush.horizontalGradient(
                                    listOf(
                                        theme.primary.copy(alpha = 0.14f),
                                        Color.Transparent
                                    )
                                )
                            )
                            .padding(start = 12.dp, end = 12.dp, top = 7.dp, bottom = 3.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = positionLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = theme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = etaLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = theme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                ModeAndRateChips()
                                TransportButtons(playSize = 36.dp, playShape = CircleShape)
                                SleepAndDownloadIcons()
                            }
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        ModernAudioScrubber(
                            progress = displayProgress,
                            onSeekFraction = onSeekFraction,
                            variant = ScrubberVariant.HAIRLINE,
                            isPlaying = isPlaying,
                            primaryColor = theme.primary,
                            glowColor = theme.glowPrimary,
                            trackColor = theme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }

            // 2. WAVEFORM_PULSE: Interactive animated audio waveform bars across the dock
            PlayerVisualStyle.WAVEFORM_PULSE -> {
                val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                Surface(
                    color = theme.glassSurfaceStrong,
                    shape = shape,
                    border = BorderStroke(1.dp, theme.glowPrimary.copy(alpha = 0.35f)),
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = theme.glowPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = positionLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = theme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OfflineReadyBadge()
                            Text(
                                text = etaLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = theme.primary,
                                maxLines = 1
                            )
                        }
                        ModernAudioScrubber(
                            progress = displayProgress,
                            onSeekFraction = onSeekFraction,
                            variant = ScrubberVariant.WAVEFORM,
                            isPlaying = isPlaying,
                            primaryColor = theme.primary,
                            glowColor = theme.glowPrimary,
                            trackColor = theme.onSurfaceVariant,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ModeAndRateChips()
                            TransportButtons(playSize = 36.dp, playShape = CircleShape)
                            SleepAndDownloadIcons()
                        }
                    }
                }
            }

            // 3. APPLE_PODCASTS_GLASS: Frosted glass card, balanced transport + smooth glowing bar
            PlayerVisualStyle.APPLE_PODCASTS_GLASS -> {
                val shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
                Surface(
                    color = theme.glassSurfaceStrong,
                    shape = shape,
                    border = BorderStroke(0.9.dp, theme.glassBorder),
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = positionLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = theme.primary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            OfflineReadyBadge()
                            Text(
                                text = etaLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = theme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        ModernAudioScrubber(
                            progress = displayProgress,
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
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ModeAndRateChips()
                            TransportButtons(
                                playSize = 38.dp,
                                playShape = CircleShape,
                                playBg = theme.primary,
                                playFg = theme.onPrimary
                            )
                            SleepAndDownloadIcons()
                        }
                    }
                }
            }

            // 4. DYNAMIC_ISLAND: Sleek dark obsidian floating island with glowing rim
            PlayerVisualStyle.DYNAMIC_ISLAND -> {
                val shape = RoundedCornerShape(28.dp)
                val islandBg = Color(0xFF0C101B)
                val islandFg = Color(0xFFF3F6FF)
                val islandMuted = Color(0xFFA7B4CC)
                Surface(
                    color = islandBg,
                    shape = shape,
                    border = BorderStroke(1.2.dp, theme.glowPrimary.copy(alpha = if (isPlaying) 0.85f else 0.45f)),
                    shadowElevation = 14.dp,
                    modifier = Modifier
                        .widthIn(max = 520.dp)
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 5.dp)
                        .shadow(12.dp, shape, spotColor = theme.glowPrimary)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(7.dp)
                                        .clip(CircleShape)
                                        .background(if (isPlaying) theme.glowPrimary else islandMuted.copy(alpha = 0.5f))
                                )
                                Text(
                                    text = positionLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = islandFg,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OfflineReadyBadge(bg = Color.White.copy(alpha = 0.14f), fg = theme.glowPrimary)
                            Text(
                                text = etaLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = islandMuted,
                                maxLines = 1
                            )
                        }
                        ModernAudioScrubber(
                            progress = displayProgress,
                            onSeekFraction = onSeekFraction,
                            variant = ScrubberVariant.SMOOTH_GLOW,
                            isPlaying = isPlaying,
                            primaryColor = theme.glowPrimary,
                            glowColor = theme.primary,
                            trackColor = islandMuted,
                            height = 16.dp,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ModeAndRateChips(
                                chipBg = Color.White.copy(alpha = 0.10f),
                                textColor = islandFg,
                                rateColor = theme.glowPrimary
                            )
                            TransportButtons(
                                playSize = 34.dp,
                                playShape = CircleShape,
                                playBg = theme.glowPrimary,
                                playFg = islandBg,
                                secondaryTint = islandFg
                            )
                            SleepAndDownloadIcons(tintColor = islandMuted)
                        }
                    }
                }
            }

            // 5. AUDIBLE_DECK: Bold structured deck with squircle primary Play button & ETA pill
            PlayerVisualStyle.AUDIBLE_DECK -> {
                val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                Surface(
                    color = theme.surface,
                    shape = shape,
                    border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.25f)),
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = positionLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = theme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            OfflineReadyBadge()
                            Surface(
                                color = theme.primaryContainer.copy(alpha = 0.65f),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = etaLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.SemiBold,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = theme.onPrimaryContainer,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                                )
                            }
                        }
                        ModernAudioScrubber(
                            progress = displayProgress,
                            onSeekFraction = onSeekFraction,
                            variant = ScrubberVariant.SMOOTH_GLOW,
                            isPlaying = isPlaying,
                            primaryColor = theme.primary,
                            glowColor = theme.secondary,
                            trackColor = theme.onSurfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ModeAndRateChips()
                            TransportButtons(
                                playSize = 38.dp,
                                playShape = RoundedCornerShape(12.dp),
                                playBg = theme.primary,
                                playFg = theme.onPrimary
                            )
                            SleepAndDownloadIcons()
                        }
                    }
                }
            }

            // 6. VINYL_DISC: Animated spinning turntable vinyl badge + warm dock
            PlayerVisualStyle.VINYL_DISC -> {
                val spinTransition = rememberInfiniteTransition(label = "vinylSpin")
                val spinAngle by spinTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = 360f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 3600, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "vinylDeg"
                )
                val shape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
                Surface(
                    color = theme.glassSurfaceStrong,
                    shape = shape,
                    border = BorderStroke(1.dp, theme.secondary.copy(alpha = 0.4f)),
                    shadowElevation = 8.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .size(34.dp)
                                    .graphicsLayer { rotationZ = if (isPlaying) spinAngle else 0f }
                            ) {
                                val r = size.minDimension / 2f
                                drawCircle(color = Color(0xFF171A24), radius = r)
                                drawCircle(
                                    color = Color.White.copy(alpha = 0.22f),
                                    radius = r * 0.72f,
                                    style = Stroke(width = 1.dp.toPx())
                                )
                                drawCircle(
                                    color = theme.primary,
                                    radius = r * 0.40f
                                )
                                drawCircle(
                                    color = Color.White,
                                    radius = r * 0.14f
                                )
                            }

                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = positionLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = theme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OfflineReadyBadge()
                                    Text(
                                        text = etaLabel,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                        color = theme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                                ModernAudioScrubber(
                                    progress = displayProgress,
                                    onSeekFraction = onSeekFraction,
                                    variant = ScrubberVariant.SMOOTH_GLOW,
                                    isPlaying = isPlaying,
                                    primaryColor = theme.primary,
                                    glowColor = theme.secondary,
                                    trackColor = theme.onSurfaceVariant,
                                    height = 16.dp,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ModeAndRateChips()
                            TransportButtons(playSize = 34.dp, playShape = CircleShape)
                            SleepAndDownloadIcons()
                        }
                    }
                }
            }

            // 7. ULTRA_MINIMAL_BAR: Slim edge hairline scrubber + single compact control row
            PlayerVisualStyle.ULTRA_MINIMAL_BAR -> {
                Surface(
                    color = theme.background.copy(alpha = 0.94f),
                    shadowElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        ModernAudioScrubber(
                            progress = displayProgress,
                            onSeekFraction = onSeekFraction,
                            variant = ScrubberVariant.HAIRLINE,
                            isPlaying = isPlaying,
                            primaryColor = theme.primary,
                            glowColor = theme.glowPrimary,
                            trackColor = theme.onSurfaceVariant,
                            height = 10.dp,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "$unitPrefix ${chapterIndex + 1}/$totalChapters • $musicClockLabel",
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontWeight = FontWeight.Medium,
                                        fontFeatureSettings = "tnum"
                                    ),
                                    color = theme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Surface(
                                    onClick = onOpenVoiceSynthesis,
                                    color = theme.surfaceVariant.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.testTag("player_voice_synthesis_chip")
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.RecordVoiceOver,
                                            contentDescription = "Síntese de voz",
                                            tint = theme.primary,
                                            modifier = Modifier.size(12.dp)
                                        )
                                        Text(
                                            text = voiceChipLabel,
                                            style = MaterialTheme.typography.labelSmall
                                        )
                                    }
                                }
                                Surface(
                                    onClick = onCycleRate,
                                    color = theme.surfaceVariant.copy(alpha = 0.5f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.testTag("cycle_speech_rate_chip")
                                ) {
                                    Text(
                                        text = "${String.format("%.2g", speechRate)}x",
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = theme.primary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                                    )
                                }
                                TransportButtons(playSize = 32.dp, playShape = CircleShape)
                                SleepAndDownloadIcons()
                            }
                        }
                    }
                }
            }

            // 8. NEON_EQUALIZER: Neon glowing cyber-ribbon + live equalizer + waveform
            PlayerVisualStyle.NEON_EQUALIZER -> {
                val eqTransition = rememberInfiniteTransition(label = "eqBars")
                val eqWave by eqTransition.animateFloat(
                    initialValue = 0f,
                    targetValue = (2.0 * PI).toFloat(),
                    animationSpec = infiniteRepeatable(
                        animation = tween(durationMillis = 900, easing = LinearEasing),
                        repeatMode = RepeatMode.Restart
                    ),
                    label = "eqPhase"
                )
                val shape = RoundedCornerShape(topStart = 12.dp, topEnd = 22.dp)
                Surface(
                    color = theme.glassSurfaceStrong,
                    shape = shape,
                    border = BorderStroke(1.3.dp, theme.glowPrimary.copy(alpha = 0.72f)),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .shadow(10.dp, shape, spotColor = theme.glowPrimary)
                ) {
                    Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                // Live 4-bar equalizer emblem
                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                    verticalAlignment = Alignment.Bottom,
                                    modifier = Modifier.height(14.dp)
                                ) {
                                    repeat(4) { idx ->
                                        val hFrac = if (isPlaying) {
                                            0.35f + 0.65f * kotlin.math.abs(sin(eqWave + idx * 1.1f))
                                        } else {
                                            0.28f + idx * 0.1f
                                        }
                                        Box(
                                            modifier = Modifier
                                                .width(3.dp)
                                                .height((14f * hFrac).dp)
                                                .clip(CircleShape)
                                                .background(theme.glowPrimary)
                                        )
                                    }
                                }
                                Text(
                                    text = positionLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = theme.glowPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OfflineReadyBadge()
                            Text(
                                text = etaLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                color = theme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                        ModernAudioScrubber(
                            progress = displayProgress,
                            onSeekFraction = onSeekFraction,
                            variant = ScrubberVariant.WAVEFORM,
                            isPlaying = isPlaying,
                            primaryColor = theme.glowPrimary,
                            glowColor = theme.primary,
                            trackColor = theme.onSurfaceVariant,
                            height = 22.dp,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ModeAndRateChips(rateColor = theme.glowPrimary)
                            TransportButtons(
                                playSize = 36.dp,
                                playShape = CircleShape,
                                playBg = theme.glowPrimary,
                                playFg = theme.onPrimary
                            )
                            SleepAndDownloadIcons()
                        }
                    }
                }
            }

            // 9. SPLIT_MORPH: Two distinct floating morph islands (Progress card + detached Play card)
            PlayerVisualStyle.SPLIT_MORPH -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = theme.glassSurfaceStrong,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, theme.glassBorder),
                        shadowElevation = 6.dp,
                        modifier = Modifier.weight(1f)
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = positionLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = theme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                OfflineReadyBadge()
                                Text(
                                    text = musicClockLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = theme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            ModernAudioScrubber(
                                progress = displayProgress,
                                onSeekFraction = onSeekFraction,
                                variant = ScrubberVariant.SEGMENTED,
                                isPlaying = isPlaying,
                                primaryColor = theme.primary,
                                glowColor = theme.glowPrimary,
                                trackColor = theme.onSurfaceVariant,
                                height = 16.dp,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ModeAndRateChips()
                                SleepAndDownloadIcons()
                            }
                        }
                    }

                    Surface(
                        color = theme.primaryContainer,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.45f)),
                        shadowElevation = 8.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            TransportButtons(
                                playSize = 38.dp,
                                playShape = RoundedCornerShape(14.dp),
                                playBg = theme.primary,
                                playFg = theme.onPrimary,
                                secondaryTint = theme.onPrimaryContainer
                            )
                        }
                    }
                }
            }

            // 10. EDITORIAL_PAPER: Crisp bookish flat deck with segmented bar
            PlayerVisualStyle.EDITORIAL_PAPER -> {
                Surface(
                    color = theme.surface,
                    tonalElevation = 1.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        HorizontalDivider(color = theme.outline.copy(alpha = 0.28f))
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = positionLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = theme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                OfflineReadyBadge()
                                Text(
                                    text = etaLabel,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                    color = theme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                            ModernAudioScrubber(
                                progress = displayProgress,
                                onSeekFraction = onSeekFraction,
                                variant = ScrubberVariant.SEGMENTED,
                                isPlaying = isPlaying,
                                primaryColor = theme.primary,
                                glowColor = theme.primary,
                                trackColor = theme.outline,
                                height = 16.dp,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                ModeAndRateChips()
                                TransportButtons(
                                    playSize = 36.dp,
                                    playShape = CircleShape,
                                    playBg = theme.primary,
                                    playFg = theme.onPrimary
                                )
                                SleepAndDownloadIcons()
                            }
                        }
                    }
                }
            }

            PlayerVisualStyle.AUTO_BY_LAYOUT -> Unit
        }
    }
}

private fun formatDockDurationHm(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val hrs = safe / 3600
    val mins = (safe % 3600) / 60
    return when {
        hrs > 0 && mins > 0 -> "${hrs}h ${mins}min"
        hrs > 0 -> "${hrs}h"
        mins >= 1 -> "${mins} min"
        else -> "<1 min"
    }
}
