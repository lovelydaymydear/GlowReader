package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowDown
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewDay
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import com.example.ui.sheets.NeuralVoiceActions
import com.example.ui.sheets.TranslationVoiceActions
import com.example.ui.sheets.TranslatorSheet
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.Hyphens
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.data.local.AiProviderOption
import com.example.data.local.AudioNarrationMode
import com.example.data.local.AudiobookPlayerLayout
import com.example.data.local.BookEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.ChapterHeading
import com.example.data.local.ChapterMediaBlock
import com.example.data.local.ChapterMediaType
import com.example.data.local.HighlightEntity
import com.example.data.local.ReaderLayoutStyle
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderReadingMode
import com.example.data.local.TranslationDisplayMode
import com.example.data.local.OfflineAudioDownloadMode
import com.example.data.local.TtsExpressiveness
import com.example.data.local.TtsVoiceQuality
import com.example.data.local.parseChapterHeadingsJson
import com.example.data.local.parseChapterMediaBlocksJson
import com.example.data.local.resolveEffectiveTranslationDisplayMode
import com.example.data.remote.DictionaryLookupResult
import com.example.data.remote.SmartBookmarkSuggestion
import com.example.data.remote.SmartChapterInsight
import com.example.data.remote.SmartIndexEntry
import com.example.engine.AudioExportFormat
import com.example.engine.AudioPlaybackUiState
import com.example.engine.ChapterRepeatActions
import com.example.engine.ChapterRepeatState
import com.example.engine.EpisodeExportFormat
import com.example.engine.NotesAudioUiState
import com.example.engine.OfflineAudioMeta
import com.example.engine.ParagraphRepeatActions
import com.example.engine.ParagraphRepeatState
import com.example.engine.SleepTimerMode
import com.example.engine.SleepTimerUiState
import com.example.ui.AiTaskState
import com.example.ui.BatchDownloadState
import com.example.ui.ChapterSearchMatch
import com.example.ui.GeminiChatMessage
import com.example.ui.PendingScrollTarget
import com.example.ui.components.AudiobookPlayerScreen
import com.example.ui.components.ModernAudiobookDock
import com.example.ui.components.TextLineBounds
import com.example.ui.components.computeSpanLineBounds
import com.example.ui.components.drawHighlightBackgroundOrUnderline
import com.example.ui.components.drawHighlightForegroundOverlay
import com.example.ui.components.icon
import com.example.ui.sheets.ChapterRepeatSheet
import com.example.ui.sheets.ExportBookSheet
import com.example.ui.sheets.InAppGoogleSearchSheet
import com.example.ui.sheets.PlayerSpeechSynthesisSheet
import com.example.ui.sheets.PronunciationRuleEditDialog
import com.example.ui.sheets.SleepTimerSheet
import com.example.ui.sheets.SmartChaptersSheet
import com.example.ui.sheets.SmartIndexAndChaptersSheet
import com.example.ui.theme.AccentColorOption
import com.example.ui.theme.AmbientGlowBackdrop
import com.example.ui.theme.AppBrandIconStyle
import com.example.ui.theme.AppIconPack
import com.example.ui.theme.AppTabPosition
import com.example.ui.theme.CustomHighlightColor
import com.example.ui.theme.HighlightInkColor
import com.example.ui.theme.HighlightMarkStyle
import com.example.ui.theme.LocalLayoutProfile
import com.example.ui.theme.LocalOuterChromeInsets
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.PlayerVisualStyle
import com.example.ui.theme.ReaderFontOption
import com.example.ui.theme.ReaderInnerTabVisualStyle
import com.example.ui.theme.ReaderThemeMode
import com.example.ui.theme.resolveHighlightInk
import com.example.ui.theme.scaledIconSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

private fun DrawScope.drawActiveWordPill(
    boundsList: List<TextLineBounds>,
    haloColor: Color,
    pillFillColor: Color,
    borderColor: Color,
    haloAlpha: Float,
    pillAlpha: Float,
    borderAlpha: Float,
    haloPadDp: Float = 5f,
    pillPadDp: Float = 3f,
    borderWidthDp: Float = 1.4f
) {
    val haloPadX = haloPadDp.dp.toPx()
    val pillPadX = pillPadDp.dp.toPx()
    val haloCorner = CornerRadius((haloPadDp + 5f).dp.toPx(), (haloPadDp + 5f).dp.toPx())
    val pillCorner = CornerRadius((pillPadDp + 5f).dp.toPx(), (pillPadDp + 5f).dp.toPx())
    val strokePx = borderWidthDp.dp.toPx()
    val verticalInset = 1.dp.toPx()
    boundsList.forEach { b ->
        val w = (b.right - b.left).coerceAtLeast(1f)
        val h = (b.bottom - b.top).coerceAtLeast(4f)
        drawRoundRect(
            color = haloColor.copy(alpha = haloAlpha),
            topLeft = Offset(b.left - haloPadX, b.top),
            size = Size(w + haloPadX * 2f, h),
            cornerRadius = haloCorner
        )
        drawRoundRect(
            color = pillFillColor.copy(alpha = pillAlpha),
            topLeft = Offset(b.left - pillPadX, b.top + verticalInset),
            size = Size(w + pillPadX * 2f, (h - verticalInset * 2f).coerceAtLeast(4f)),
            cornerRadius = pillCorner
        )
        drawRoundRect(
            color = borderColor.copy(alpha = borderAlpha),
            topLeft = Offset(b.left - pillPadX, b.top + verticalInset),
            size = Size(w + pillPadX * 2f, (h - verticalInset * 2f).coerceAtLeast(4f)),
            cornerRadius = pillCorner,
            style = Stroke(width = strokePx)
        )
    }
}

private fun matchesWholeWord(container: String, word: String): Boolean {
    if (word.length < 2 || container.isBlank()) return false
    val pattern = Regex(
        "(?<!\\p{L}\\p{N}?)${Regex.escape(word)}(?!\\p{L}\\p{N}?)",
        RegexOption.IGNORE_CASE
    )
    return pattern.containsMatchIn(container)
}

internal fun extractSentenceAround(text: String, offset: Int): String {
    if (text.isEmpty()) return ""
    val safe = offset.coerceIn(0, text.lastIndex)
    var start = safe
    while (start > 0 && text[start - 1] !in charArrayOf('.', '!', '?', '\n')) {
        start--
    }
    var end = safe
    while (end < text.length && text[end] !in charArrayOf('.', '!', '?', '\n')) {
        end++
    }
    if (end < text.length && text[end] in charArrayOf('.', '!', '?')) {
        end++
    }
    return text.substring(start, end).trim()
}

private fun isInternalSelectionConnector(text: String, idx: Int): Boolean {
    if (idx <= 0 || idx + 1 >= text.length) return false
    val ch = text[idx]
    if (ch != '-' && ch != '\'' && ch != '’' && ch != '\u2010' && ch != '\u2011') return false
    return text[idx - 1].isLetterOrDigit() && text[idx + 1].isLetterOrDigit()
}

private fun expandToWordBounds(text: String, offset: Int): IntRange? {
    if (text.isEmpty()) return null
    var idx = offset.coerceIn(0, text.lastIndex)
    if (!text[idx].isLetterOrDigit()) {
        if (idx > 0 && text[idx - 1].isLetterOrDigit()) idx-- else return null
    }
    var start = idx
    while (start > 0 && (text[start - 1].isLetterOrDigit() || isInternalSelectionConnector(text, start - 1))) {
        start--
    }
    var end = idx + 1
    while (end < text.length && (text[end].isLetterOrDigit() || isInternalSelectionConnector(text, end))) {
        end++
    }
    while (start < end && !text[start].isLetterOrDigit()) start++
    while (end > start && !text[end - 1].isLetterOrDigit()) end--
    return if (end > start) start until end else null
}

private fun buildSelectionForScope(
    chapterIndex: Int,
    text: String,
    offset: Int,
    mode: SelectionScopeMode
): ActiveTextSelection? {
    if (text.isEmpty()) return null
    val safeOffset = offset.coerceIn(0, text.lastIndex)
    val range: IntRange = when (mode) {
        SelectionScopeMode.WORD -> {
            expandToWordBounds(text, safeOffset) ?: (safeOffset..(safeOffset + 1).coerceAtMost(text.length))
        }
        SelectionScopeMode.SENTENCE -> {
            var s = safeOffset
            while (s > 0 && text[s - 1] !in charArrayOf('.', '!', '?', '\n')) s--
            while (s < text.length && text[s].isWhitespace()) s++
            var e = safeOffset
            while (e < text.length && text[e] !in charArrayOf('.', '!', '?', '\n')) e++
            if (e < text.length && text[e] in charArrayOf('.', '!', '?')) e++
            if (e <= s) expandToWordBounds(text, safeOffset) ?: (safeOffset..(safeOffset + 1).coerceAtMost(text.length)) else s until e
        }
        SelectionScopeMode.PARAGRAPH -> {
            val s = (text.lastIndexOf('\n', safeOffset - 1).takeIf { it >= 0 }?.plus(1) ?: 0).coerceIn(0, text.length)
            val e = (text.indexOf('\n', safeOffset).takeIf { it >= 0 } ?: text.length).coerceIn(s, text.length)
            if (e <= s) 0 until text.length else s until e
        }
    }
    val s = range.first.coerceIn(0, text.length)
    val e = (range.last + 1).coerceIn(s, text.length)
    if (e <= s) return null
    val selected = text.substring(s, e).trim()
    if (selected.isEmpty()) return null
    return ActiveTextSelection(
        chapterIndex = chapterIndex,
        chapterText = text,
        selectedText = selected,
        contextSentence = extractSentenceAround(text, s),
        startOffset = s,
        endOffset = e,
        anchorOffset = s,
        scopeMode = mode
    )
}

private fun expandSelectionByWords(
    text: String,
    current: ActiveTextSelection,
    deltaWords: Int
): ActiveTextSelection {
    if (text.isEmpty() || deltaWords == 0) return current
    var s = current.startOffset.coerceIn(0, text.length)
    var e = current.endOffset.coerceIn(s, text.length)
    if (deltaWords > 0) {
        var remaining = deltaWords
        var cursor = e
        while (remaining > 0 && cursor < text.length) {
            while (cursor < text.length && !text[cursor].isLetterOrDigit()) cursor++
            if (cursor >= text.length) break
            val w = expandToWordBounds(text, cursor) ?: break
            e = (w.last + 1).coerceIn(s, text.length)
            cursor = e
            remaining--
        }
    } else {
        var remaining = -deltaWords
        var cursor = s - 1
        while (remaining > 0 && cursor >= 0) {
            while (cursor >= 0 && !text[cursor].isLetterOrDigit()) cursor--
            if (cursor < 0) break
            val w = expandToWordBounds(text, cursor) ?: break
            s = w.first
            cursor = w.first - 1
            remaining--
        }
    }
    if (e <= s) return current
    return current.copy(
        selectedText = text.substring(s, e).trim().ifEmpty { current.selectedText },
        startOffset = s,
        endOffset = e,
        contextSentence = extractSentenceAround(text, s)
    )
}

private data class ActiveTextSelection(
    val chapterIndex: Int,
    val chapterText: String,
    val selectedText: String,
    val contextSentence: String,
    val startOffset: Int,
    val endOffset: Int,
    val anchorOffset: Int,
    val scopeMode: SelectionScopeMode,
    val openDictionaryImmediately: Boolean = false
)

private data class FloatingSelectionMenuState(
    val rect: Rect,
    val chapterIndex: Int,
    val chapterText: String,
    val startOffset: Int,
    val endOffset: Int,
    val selectedText: String
)

private data class ChapterTextEditTarget(
    val chapterIndex: Int,
    val startOffset: Int,
    val endOffset: Int,
    val originalText: String,
    val isTranslatedText: Boolean = false
)

private enum class ReaderInnerTab(val label: String, val tag: String) {
    READ("Leitura", "reader_tab_read"),
    SEARCH("Pesquisar", "reader_tab_search"),
    GEMINI("IA Leitor", "reader_tab_gemini"),
    DEFINITIONS("Definições", "reader_tab_definitions")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ReaderScreen(
    book: BookEntity?,
    chapters: List<ChapterEntity>,
    highlights: List<HighlightEntity>,
    allBookHighlights: List<HighlightEntity>,
    preferences: ReaderPreferences,
    audioState: AudioPlaybackUiState,
    sleepTimerState: SleepTimerUiState = SleepTimerUiState(),
    chapterRepeatActions: ChapterRepeatActions = ChapterRepeatActions(),
    paragraphRepeatActions: ParagraphRepeatActions = ParagraphRepeatActions(),
    notesAudioState: NotesAudioUiState = NotesAudioUiState(),
    sleepTimerExpiredEvent: Flow<Unit> = emptyFlow(),
    batchDownloadState: BatchDownloadState,
    smartInsightState: AiTaskState<SmartChapterInsight>,
    smartIndexState: AiTaskState<List<SmartIndexEntry>> = AiTaskState.Idle,
    translationState: AiTaskState<String>,
    dictionaryState: AiTaskState<DictionaryLookupResult>,
    showTranslatedChapter: Boolean,
    isImporting: Boolean,
    isLoadingChapters: Boolean = false,
    isCheckingUpdates: Boolean = false,
    isConvertingPdfToEpub: Boolean = false,
    isRepairingReflow: Boolean = false,
    describingMediaId: String? = null,
    bookSearchQuery: String,
    bookSearchResults: List<ChapterSearchMatch>,
    pendingScrollRatio: Float?,
    pendingScrollTarget: PendingScrollTarget? = null,
    geminiChatMessages: List<GeminiChatMessage>,
    onSelectChapter: (Int) -> Unit,
    onContinuousVisibleChapter: (Int) -> Unit,
    onSaveReadingPosition: (chapterIndex: Int, charOffset: Int) -> Unit = { _, _ -> },
    onJumpToLocation: (chapterIndex: Int, charOffset: Int) -> Unit = { _, _ -> },
    onTogglePdfReflow: (Boolean) -> Unit,
    onExtractPdfPageWithGemini: (Bitmap, Int) -> Unit,
    onConvertPdfToEpub: () -> Unit = {},
    onRepairReflowWithAi: () -> Unit = {},
    onDescribeChapterMedia: (chapterId: String, mediaBlockId: String) -> Unit = { _, _ -> },
    onListenChapterMedia: (chapterId: String, mediaBlockId: String) -> Unit = { _, _ -> },
    onTogglePlayPause: (Int, Int?) -> Unit,
    onSeekAudioFraction: (Float) -> Unit,
    onSkipSegment: (Int) -> Unit,
    onDownloadCurrentChapterAudio: () -> Unit,
    onDownloadChaptersAudio: (List<Int>) -> Unit,
    onDownloadChaptersAudioWithMode: (List<Int>, OfflineAudioDownloadMode, Boolean) -> Unit = { indices, _, _ ->
        onDownloadChaptersAudio(indices)
    },
    onRedownloadChaptersWithCurrentVoice: (List<Int>) -> Unit = onDownloadChaptersAudio,
    onDownloadEntireBookAudio: () -> Unit,
    currentVoiceKey: String = "",
    currentVoiceLabel: String = "",
    offlineAudioMetaByChapterId: Map<String, OfflineAudioMeta> = emptyMap(),
    onOfflineAudioRetentionDaysChange: (Int) -> Unit = {},
    onPreferLiveVoiceOnMismatchChange: (Boolean) -> Unit = {},
    onDeleteChaptersOfflineAudio: (List<Int>) -> Unit = {},
    onDeleteBookOfflineAudio: () -> Unit = {},
    onExportChaptersAudio: (List<Int>, AudioExportFormat) -> Unit = { _, _ -> },
    onExportChaptersAudioWithMode: (List<Int>, AudioExportFormat, OfflineAudioDownloadMode) -> Unit = { indices, fmt, _ ->
        onExportChaptersAudio(indices, fmt)
    },
    onExportChaptersAudioToFolder: (List<Int>, AudioExportFormat) -> Unit = { _, _ -> },
    onExportChaptersAudioToFolderWithMode: (List<Int>, AudioExportFormat, OfflineAudioDownloadMode) -> Unit = { indices, fmt, _ ->
        onExportChaptersAudioToFolder(indices, fmt)
    },
    onCancelBatchDownload: () -> Unit,
    onCancelAndDiscardBatchDownload: () -> Unit = onCancelBatchDownload,
    onResumePausedBatchDownload: () -> Unit = {},
    onDiscardPausedBatchDownload: () -> Unit = {},
    onDismissCancelledBatchDownload: () -> Unit = {},
    onCycleSpeechRate: () -> Unit,
    onSwitchTtsEngine: (String) -> Unit,
    onTtsUseMicrosoftOnlineChange: (Boolean) -> Unit = {},
    onTtsOnlineBackendChange: (String) -> Unit = {},
    onTtsNeuralOfflineChange: (Boolean) -> Unit = {},
    neuralVoiceActions: NeuralVoiceActions = NeuralVoiceActions(),
    translationVoiceActions: TranslationVoiceActions = TranslationVoiceActions(),
    onSelectTtsVoice: (String) -> Unit = {},
    onSelectAndroidDialogueVoice: (String) -> Unit = {},
    onSelectMsNarrationVoice: (String) -> Unit = {},
    onSelectMsDialogueVoice: (String) -> Unit = {},
    onTtsDialogueVoiceEnabledChange: (Boolean) -> Unit = {},
    onRefreshMsVoices: () -> Unit = {},
    onPreviewVoice: (Boolean) -> Unit = {},
    onPreviewMsVoice: (String, String) -> Unit = { _, _ -> },
    onSpeechRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onTtsNotificationChange: (Boolean) -> Unit = {},
    onTtsReadFiguresAndTablesChange: (Boolean) -> Unit = {},
    onTtsVoiceQualityChange: (TtsVoiceQuality) -> Unit = {},
    onTtsExpressivenessChange: (TtsExpressiveness) -> Unit = {},
    onTtsSentencePauseMsChange: (Int) -> Unit = {},
    onTtsPreloadChaptersChange: (Boolean) -> Unit = {},
    onTtsPrefetchThreadsChange: (Int) -> Unit = {},
    onUpsertPronunciationRule: (String, String, Boolean, String?) -> Unit = { _, _, _, _ -> },
    onRemovePronunciationRule: (String) -> Unit = {},
    onPreviewPronunciation: (String) -> Unit = {},
    onStartSleepMinutes: (Int) -> Unit = {},
    onStartSleepChapters: (Int) -> Unit = {},
    onCancelSleepTimer: () -> Unit = {},
    onListenBookNotes: () -> Unit = {},
    onListenNoteText: (String, String) -> Unit = { _, _ -> },
    onToggleNotesAudioPlayPause: () -> Unit = {},
    onSkipNoteAudio: (Int) -> Unit = {},
    onStopNotesAudio: () -> Unit = {},
    onReadingModeChange: (ReaderReadingMode) -> Unit,
    onReaderLayoutStyleChange: (ReaderLayoutStyle) -> Unit,
    onAppTabPositionChange: (AppTabPosition) -> Unit = {},
    onAppIconPackChange: (AppIconPack) -> Unit = {},
    onAppBrandIconStyleChange: (AppBrandIconStyle) -> Unit = {},
    onPlayerVisualStyleChange: (PlayerVisualStyle) -> Unit = {},
    onAudiobookPlayerModeChange: (Boolean) -> Unit = {},
    onAudiobookPlayerShowTextChange: (Boolean) -> Unit = {},
    onAudiobookPlayerLayoutChange: (AudiobookPlayerLayout) -> Unit = {},
    isAudiobookFullscreen: Boolean = false,
    onAudiobookFullscreenChange: (Boolean) -> Unit = {},
    isTtsFocusLockActive: Boolean = false,
    onEnterTtsFocusLock: () -> Unit = {},
    onAutoHideTabsOnReadChange: (Boolean) -> Unit,
    onTapWordQuickMenuChange: (Boolean) -> Unit,
    onShowPageFrameChange: (Boolean) -> Unit,
    onKeepScreenOnWhileReadingChange: (Boolean) -> Unit = {},
    hasOuterBottomBar: Boolean = true,
    onSelectTheme: (ReaderThemeMode) -> Unit,
    onSelectAccentColor: (AccentColorOption) -> Unit,
    onDefaultHighlightStyleChange: (HighlightMarkStyle) -> Unit = {},
    onHighlightOpacityChange: (Float) -> Unit = {},
    onAddCustomHighlightColor: (String, String) -> Unit = { _, _ -> },
    onRemoveCustomHighlightColor: (String) -> Unit = {},
    onSelectFont: (ReaderFontOption) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onLineHeightChange: (Float) -> Unit,
    onLetterSpacingChange: (Float) -> Unit,
    onParagraphSpacingChange: (Float) -> Unit = {},
    onHorizontalPaddingChange: (Float) -> Unit,
    onTextAlignChange: (com.example.data.local.ReaderTextAlign) -> Unit,
    onBoldTextChange: (Boolean) -> Unit,
    onHyphenationChange: (Boolean) -> Unit = {},
    onAutoScrollSpeedChange: (Float) -> Unit,
    onAudioNarrationModeChange: (AudioNarrationMode) -> Unit,
    onTranslationLangChange: (String) -> Unit,
    onAnalyzeChapter: () -> Unit,
    onGenerateSmartIndex: () -> Unit = {},
    onCheckBookUpdates: () -> Unit = {},
    onSaveSmartBookmark: (SmartBookmarkSuggestion) -> Unit,
    onTranslateChapter: (String) -> Unit,
    onToggleTranslatedView: (Boolean) -> Unit,
    onTranslationDisplayModeChange: (TranslationDisplayMode) -> Unit = { mode ->
        onToggleTranslatedView(mode == TranslationDisplayMode.TRANSLATED)
    },
    onLookupDictionary: (String, String) -> Unit,
    onSaveToVocab: (term: String, translation: String, contextSentence: String, chapterIndex: Int) -> Unit = { _, _, _, _ -> },
    onExplainGrammarInStudio: (expression: String, contextSentence: String) -> Unit = { _, _ -> },
    onBookSearchQueryChange: (String) -> Unit,
    onSelectSearchMatch: (ChapterSearchMatch) -> Unit,
    onConsumePendingScrollRatio: () -> Unit,
    onSendGeminiMessage: (String) -> Unit,
    onRegenerateGeminiMessage: (String) -> Unit = {},
    onClearGeminiChat: () -> Unit,
    onSelectAiProvider: (AiProviderOption) -> Unit = {},
    onSelectAiModel: (AiProviderOption, String) -> Unit = { _, _ -> },
    onSaveAiApiKey: (AiProviderOption, String) -> Unit = { _, _ -> },
    onSelectActiveGeminiApiKey: (String) -> Unit = {},
    onPreferredTranslatorEngineChange: (String) -> Unit = {},
    onPreferredWordTranslatorEngineChange: (String) -> Unit = {},
    onBilingualAutoVoiceChange: (Boolean) -> Unit = {},
    bookTranslationProgress: Pair<Int, Int>? = null,
    onTranslateEntireBook: (String) -> Unit = {},
    onRetranslateEntireBook: (String) -> Unit = onTranslateEntireBook,
    onCancelBookTranslation: () -> Unit = {},
    onCancelChapterTranslation: () -> Unit = {},
    backgroundBookTranslations: List<com.example.ui.BookTranslationTask> = emptyList(),
    onCancelBackgroundBookTranslation: (String) -> Unit = {},
    onListenFromHereOffset: (Int, Int) -> Unit = { off, chIdx -> onTogglePlayPause(off, chIdx) },
    onEditChapterTextRange: (Int, Int, Int, String, Boolean, Boolean) -> Unit = { _, _, _, _, _, _ -> },
    canUndoReaderTextEdit: Boolean = false,
    lastReaderTextUndoLabel: String? = null,
    onUndoReaderTextEdit: () -> Unit = {},
    onSkipWordForTts: (String) -> Unit = {},
    onLookupDictionaryWithSource: (String, String, String?) -> Unit = { t, s, _ -> onLookupDictionary(t, s) },
    onTranslateSelectionInline: (String, String) -> Unit = { _, _ -> },
    onExtractPdfPageOcr: (Bitmap, Int, String, Boolean) -> Unit = { bmp, idx, _, _ -> onExtractPdfPageWithGemini(bmp, idx) },
    onCalibratePdfPageBoxes: (Bitmap, Int, String) -> Unit = { _, _, _ -> },
    onPdfNaturalScrollVerticalChange: (Boolean) -> Unit = {},
    onOcrLanguageChange: (String) -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
    onSaveHighlight: (Int, Int, String, String, String, HighlightMarkStyle, Int?) -> Unit,
    onUpdateExistingHighlight: (String, String, String, HighlightMarkStyle?, Int?, Int?, String?) -> Unit = { _, _, _, _, _, _, _ -> },
    onRemoveHighlightsInRange: (Int, Int, Int) -> Unit = { _, _, _ -> },
    onAddBookmark: (String, String, Int, Int?) -> Unit,
    onExportEpub: () -> Unit,
    onExportPdf: () -> Unit,
    onExportMarkdown: () -> Unit = {},
    onExportTxt: () -> Unit = {},
    onExportAllEpisodesToFolder: (EpisodeExportFormat) -> Unit = {},
    onOpenExternalReader: (Boolean) -> Unit,
    onGoToLibrary: () -> Unit,
    onOpenAppMenu: () -> Unit = {}
) {
    if (book == null || chapters.isEmpty()) {
        AmbientGlowBackdrop {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                IconButton(
                    onClick = onOpenAppMenu,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .testTag("open_app_menu_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "Abrir menu de navegação",
                        tint = LocalReaderTheme.current.onSurface,
                        modifier = Modifier.size(scaledIconSize(24.dp))
                    )
                }
                if (book != null && (isLoadingChapters || (isImporting && !book.sourceUrl.isNullOrBlank() && chapters.isEmpty()))) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        CircularProgressIndicator()
                        Text(
                            text = "Carregando páginas de \"${book.title}\"...",
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Nenhum livro aberto no leitor", style = MaterialTheme.typography.titleLarge)
                        Button(onClick = onGoToLibrary) {
                            Text("Escolher na Biblioteca")
                        }
                    }
                }
            }
        }
        return
    }
    val currentChapter = chapters.firstOrNull { it.chapterIndex == book.currentChapterIndex }
        ?: chapters.getOrNull(book.currentChapterIndex)
        ?: chapters.first()
    val currentChapterListIdx = chapters.indexOfFirst { it.chapterIndex == currentChapter.chapterIndex }
        .takeIf { it >= 0 } ?: 0
    val theme = LocalReaderTheme.current
    val scope = rememberCoroutineScope()
    val clipboardManager = LocalClipboardManager.current
    var activeInnerTab by remember(book.id) { mutableStateOf(ReaderInnerTab.READ) }
    var showChaptersSheet by remember { mutableStateOf(false) }
    var showSmartSheet by remember { mutableStateOf(false) }
    var showExportSheet by remember { mutableStateOf(false) }
    var showAppearanceSheet by remember { mutableStateOf(false) }
    var showBatchDownloadSheet by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }
    var showChapterRepeatSheet by remember { mutableStateOf(false) }
    var showVoiceSynthesisSheet by remember { mutableStateOf(false) }
    var showTranslatorSheet by remember { mutableStateOf(false) }
    var showTranslationModeBar by remember(book.id) { mutableStateOf(false) }
    var editTextTarget by remember { mutableStateOf<ChapterTextEditTarget?>(null) }
    var removeTextTarget by remember { mutableStateOf<ChapterTextEditTarget?>(null) }
    var pronunciationTargetWord by remember { mutableStateOf<String?>(null) }
    var googleSearchQuery by remember { mutableStateOf<String?>(null) }
    var activeSelection by remember(book.id) { mutableStateOf<ActiveTextSelection?>(null) }
    var floatingMenuState by remember(book.id) { mutableStateOf<FloatingSelectionMenuState?>(null) }
    var isAutoScrolling by remember(book.id) { mutableStateOf(false) }
    var isReaderChromeHidden by remember(book.id) { mutableStateOf(preferences.autoHideTabsOnRead) }
    var showTopOverflowMenu by remember { mutableStateOf(false) }
    var lastUserTouchTick by remember(book.id) { mutableIntStateOf(0) }

    val anyFocusBlockingOverlayOpen = showChaptersSheet || showSmartSheet || showExportSheet ||
        showAppearanceSheet || showBatchDownloadSheet || showSleepTimerSheet ||
        showChapterRepeatSheet || showVoiceSynthesisSheet || showTranslatorSheet ||
        editTextTarget != null || removeTextTarget != null || pronunciationTargetWord != null ||
        googleSearchQuery != null || floatingMenuState != null || showTopOverflowMenu
    LaunchedEffect(
        preferences.ttsFocusLockAutoEnabled,
        preferences.ttsFocusLockTimeoutSec,
        audioState.isPlaying,
        activeInnerTab,
        isTtsFocusLockActive,
        anyFocusBlockingOverlayOpen,
        lastUserTouchTick
    ) {
        if (preferences.ttsFocusLockAutoEnabled &&
            audioState.isPlaying &&
            activeInnerTab == ReaderInnerTab.READ &&
            !isTtsFocusLockActive &&
            !anyFocusBlockingOverlayOpen
        ) {
            delay(preferences.ttsFocusLockTimeoutSec.coerceIn(5, 120) * 1000L)
            onEnterTtsFocusLock()
        }
    }

    LaunchedEffect(sleepTimerExpiredEvent) {
        sleepTimerExpiredEvent.collect {
            isAutoScrolling = false
        }
    }
    LaunchedEffect(preferences.autoHideTabsOnRead, activeInnerTab) {
        isReaderChromeHidden = if (activeInnerTab == ReaderInnerTab.READ) {
            preferences.autoHideTabsOnRead
        } else {
            false
        }
    }
    val isAudiobookFullActive = preferences.audiobookPlayerMode &&
        isAudiobookFullscreen &&
        activeInnerTab == ReaderInnerTab.READ
    val isTopChromeHidden = isReaderChromeHidden || isAudiobookFullActive

    BackHandler(enabled = isAudiobookFullActive || isReaderChromeHidden || activeInnerTab != ReaderInnerTab.READ) {
        when {
            isAudiobookFullActive -> onAudiobookFullscreenChange(false)
            isReaderChromeHidden -> isReaderChromeHidden = false
            activeInnerTab != ReaderInnerTab.READ -> activeInnerTab = ReaderInnerTab.READ
        }
    }

    val highlightsByChapter = remember(allBookHighlights, highlights, currentChapter.chapterIndex) {
        val grouped = allBookHighlights.groupBy { it.chapterIndex }
        if (grouped.isEmpty() && highlights.isNotEmpty()) {
            mapOf(currentChapter.chapterIndex to highlights)
        } else {
            grouped
        }
    }
    val resolvedDisplayMode = remember(preferences.translationDisplayMode, showTranslatedChapter) {
        resolveEffectiveTranslationDisplayMode(
            prefDisplayMode = preferences.translationDisplayMode,
            showTranslatedChapter = showTranslatedChapter
        )
    }
    val currentTranslatedText = remember(currentChapter, resolvedDisplayMode, translationState) {
        when {
            resolvedDisplayMode != TranslationDisplayMode.ORIGINAL && translationState is AiTaskState.Streaming -> translationState.partialText
            else -> currentChapter.translatedText.orEmpty()
        }
    }
    val isBilingualCurrent = resolvedDisplayMode == TranslationDisplayMode.BILINGUAL &&
        (currentTranslatedText.isNotBlank() || translationState is AiTaskState.Streaming)
    val isTranslatedOnlyCurrent = resolvedDisplayMode == TranslationDisplayMode.TRANSLATED &&
        (currentTranslatedText.isNotBlank() || translationState is AiTaskState.Streaming)
    val displayedText = remember(currentChapter, isTranslatedOnlyCurrent, currentTranslatedText) {
        if (isTranslatedOnlyCurrent) currentTranslatedText else currentChapter.contentText
    }
    val isPdfNormalMode = book.format == "PDF" && !book.pdfReflowEnabled && !book.localFilePath.isNullOrBlank()
    val isContinuousMode = preferences.readingMode == ReaderReadingMode.CONTINUOUS_VERTICAL && !isPdfNormalMode
    val continuousRows = remember(isContinuousMode, chapters, showTranslatedChapter, resolvedDisplayMode) {
        if (isContinuousMode) {
            buildContinuousReaderRows(
                chapters = chapters,
                showTranslatedChapter = showTranslatedChapter,
                maxTextChunkChars = 2200,
                translationDisplayMode = resolvedDisplayMode
            )
        } else {
            emptyList()
        }
    }
    val scrollState = rememberScrollState()
    val lazyListState = rememberLazyListState(
        initialFirstVisibleItemIndex = if (isContinuousMode && continuousRows.isNotEmpty()) {
            findContinuousRowIndexForChapter(continuousRows, currentChapter.chapterIndex, book.currentCharOffset)
                .coerceIn(0, continuousRows.lastIndex)
        } else {
            0
        }
    )
    val isUserDraggingScroll by scrollState.interactionSource.collectIsDraggedAsState()
    val isUserDraggingLazy by lazyListState.interactionSource.collectIsDraggedAsState()
    var suppressPositionSyncUntilMs by remember(book.id) { mutableLongStateOf(System.currentTimeMillis() + 1800L) }
    var pdfCurrentPageIdx by remember(book.id) {
        mutableIntStateOf(((currentChapter.pdfPageIndex.takeIf { it >= 0 }) ?: currentChapter.chapterIndex).coerceAtLeast(0))
    }
    var pdfNarrationJumpTick by remember(book.id) { mutableIntStateOf(0) }
    var userBrowsingAwayFromTts by remember(book.id) { mutableStateOf(false) }
    var scrollInteractionTick by remember(book.id) { mutableIntStateOf(0) }
    var narrationPillDismissed by remember(book.id, audioState.activeChapterId) { mutableStateOf(false) }

    LaunchedEffect(currentChapter.id, isPdfNormalMode) {
        if (isPdfNormalMode) {
            val expectedPage = ((currentChapter.pdfPageIndex.takeIf { it >= 0 }) ?: currentChapter.chapterIndex).coerceAtLeast(0)
            pdfCurrentPageIdx = expectedPage
        }
    }
    val latestAudioIsPlaying by rememberUpdatedState(audioState.isPlaying)
    val latestIsContinuousMode by rememberUpdatedState(isContinuousMode)
    LaunchedEffect(isUserDraggingScroll, isUserDraggingLazy) {
        if (isUserDraggingScroll || isUserDraggingLazy) {
            scrollInteractionTick++
            narrationPillDismissed = false
            if (!latestAudioIsPlaying) return@LaunchedEffect
            val startScrollValue = scrollState.value
            val startLazyIndex = lazyListState.firstVisibleItemIndex
            val startLazyOffset = lazyListState.firstVisibleItemScrollOffset
            val movedMeaningfully = withTimeoutOrNull(10_000L) {
                snapshotFlow {
                    if (latestIsContinuousMode) {
                        lazyListState.firstVisibleItemIndex != startLazyIndex ||
                            abs(lazyListState.firstVisibleItemScrollOffset - startLazyOffset) >= 24
                    } else {
                        abs(scrollState.value - startScrollValue) >= 24
                    }
                }.first { it }
            } == true
            if (movedMeaningfully && latestAudioIsPlaying) {
                userBrowsingAwayFromTts = true
            }
        }
    }

    var readingViewportTopInRoot by remember { mutableFloatStateOf(0f) }
    var readingViewportHeightPx by remember { mutableFloatStateOf(0f) }
    var activeTtsTextLayout by remember(book.id) { mutableStateOf<TextLayoutResult?>(null) }
    var activeTtsLayoutCoords by remember(book.id) { mutableStateOf<LayoutCoordinates?>(null) }
    var activeTtsMediaCoords by remember(book.id) { mutableStateOf<LayoutCoordinates?>(null) }
    var activeTtsLayoutChapterId by remember(book.id) { mutableStateOf<String?>(null) }
    var activeTtsGlobalOffset by remember(book.id) { mutableIntStateOf(0) }

    LaunchedEffect(audioState.activeChapterId) {
        if (audioState.activeChapterId != activeTtsLayoutChapterId) {
            activeTtsTextLayout = null
            activeTtsLayoutCoords = null
            activeTtsMediaCoords = null
            activeTtsLayoutChapterId = null
            activeTtsGlobalOffset = 0
        }
    }
    LaunchedEffect(audioState.isPlaying) {
        if (audioState.isPlaying) {
            isAutoScrolling = false
        } else {
            userBrowsingAwayFromTts = false
        }
    }

    val visibleContinuousRowIdx by remember(isContinuousMode, continuousRows.size) {
        derivedStateOf {
            if (isContinuousMode && continuousRows.isNotEmpty()) {
                lazyListState.firstVisibleItemIndex.coerceIn(0, continuousRows.lastIndex)
            } else {
                0
            }
        }
    }
    val visibleContinuousListIdx by remember(isContinuousMode, continuousRows, visibleContinuousRowIdx, currentChapterListIdx) {
        derivedStateOf {
            if (isContinuousMode && continuousRows.isNotEmpty()) {
                continuousRows.getOrNull(visibleContinuousRowIdx)?.chapterListIdx
                    ?.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
                    ?: currentChapterListIdx.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
            } else {
                currentChapterListIdx.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
            }
        }
    }
    val visibleContinuousChapterIdx = chapters.getOrNull(visibleContinuousListIdx)?.chapterIndex
        ?: currentChapter.chapterIndex

    val activeAudioChapterIdx = remember(chapters, audioState.activeChapterId) {
        audioState.activeChapterId?.let { chId -> chapters.firstOrNull { it.id == chId }?.chapterIndex }
    }

    LaunchedEffect(isContinuousMode, visibleContinuousChapterIdx, pendingScrollTarget, audioState.isPlaying, activeAudioChapterIdx, userBrowsingAwayFromTts) {
        if (isContinuousMode && pendingScrollTarget == null && System.currentTimeMillis() >= suppressPositionSyncUntilMs) {
            if (audioState.isPlaying && (userBrowsingAwayFromTts || (activeAudioChapterIdx != null && visibleContinuousChapterIdx != activeAudioChapterIdx))) {
                return@LaunchedEffect
            }
            delay(280L)
            if (pendingScrollTarget == null && System.currentTimeMillis() >= suppressPositionSyncUntilMs) {
                if (audioState.isPlaying && (userBrowsingAwayFromTts || (activeAudioChapterIdx != null && visibleContinuousChapterIdx != activeAudioChapterIdx))) {
                    return@LaunchedEffect
                }
                onContinuousVisibleChapter(visibleContinuousChapterIdx)
            }
        }
    }

    val chapterScrollFraction by remember(isContinuousMode, continuousRows.size) {
        derivedStateOf {
            if (isContinuousMode && continuousRows.isNotEmpty()) {
                val idx = lazyListState.firstVisibleItemIndex.coerceIn(0, continuousRows.lastIndex)
                val itemInfo = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == idx }
                val sub = if (itemInfo != null && itemInfo.size > 0) {
                    (-itemInfo.offset.toFloat() / itemInfo.size.toFloat()).coerceIn(0f, 0.99f)
                } else 0f
                ((idx + sub) / continuousRows.size.coerceAtLeast(1)).coerceIn(0f, 1f)
            } else {
                if (scrollState.maxValue <= 0) 0f
                else (scrollState.value.toFloat() / scrollState.maxValue.toFloat()).coerceIn(0f, 1f)
            }
        }
    }

    val activeAudioRange = audioState.activeWordRange ?: audioState.activeSegmentRange
    val latestActiveAudioChar by rememberUpdatedState(activeAudioRange?.first)
    val latestActiveAudioRange by rememberUpdatedState(activeAudioRange)
    val latestActiveChapterId by rememberUpdatedState(audioState.activeChapterId)
    val latestActiveTtsLayoutChapterId by rememberUpdatedState(activeTtsLayoutChapterId)
    val latestActiveTtsTextLayout by rememberUpdatedState(activeTtsTextLayout)
    val latestActiveTtsLayoutCoords by rememberUpdatedState(activeTtsLayoutCoords)
    val latestActiveTtsMediaCoords by rememberUpdatedState(activeTtsMediaCoords)
    val latestActiveTtsGlobalOffset by rememberUpdatedState(activeTtsGlobalOffset)
    val latestReadingViewportTop by rememberUpdatedState(readingViewportTopInRoot)
    val latestReadingViewportHeight by rememberUpdatedState(readingViewportHeightPx)
    val latestContinuousRows by rememberUpdatedState(continuousRows)
    val latestCurrentChapterContentLen by rememberUpdatedState(currentChapter.contentText.length)
    val latestUserBrowsingAway by rememberUpdatedState(userBrowsingAwayFromTts)
    val latestIsUserDragging by rememberUpdatedState(isUserDraggingScroll || isUserDraggingLazy)

    LaunchedEffect(audioState.isPlaying, activeInnerTab, isContinuousMode, isPdfNormalMode) {
        if (isPdfNormalMode || !audioState.isPlaying || activeInnerTab != ReaderInnerTab.READ) {
            return@LaunchedEffect
        }
        var activeAutoScrollJob: Job? = null
        var fallbackScrollJob: Job? = null
        var activeScrollDirection = 0
        var activeScrollTargetDelta = 0f
        var activeScrollChapterId: String? = null
        var activeFallbackRangeKey: Pair<String, Int>? = null

        fun cancelActiveScroll() {
            activeAutoScrollJob?.cancel()
            activeAutoScrollJob = null
            activeScrollDirection = 0
            activeScrollTargetDelta = 0f
        }

        fun cancelFallbackScroll() {
            fallbackScrollJob?.cancel()
            fallbackScrollJob = null
            activeFallbackRangeKey = null
        }

        fun launchSmoothDelta(chapterId: String, delta: Float) {
            val dir = if (delta >= 0f) 1 else -1
            val currentJob = activeAutoScrollJob
            if (currentJob?.isActive == true && activeScrollChapterId == chapterId) {
                if (dir == activeScrollDirection && abs(delta - activeScrollTargetDelta) <= 120f) {
                    return
                }
            }
            currentJob?.cancel()
            activeScrollDirection = dir
            activeScrollTargetDelta = delta
            activeScrollChapterId = chapterId
            activeAutoScrollJob = launch {
                try {
                    if (isContinuousMode) {
                        lazyListState.animateScrollBy(
                            value = delta,
                            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                        )
                    } else {
                        scrollState.animateScrollBy(
                            value = delta,
                            animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                        )
                    }
                } finally {
                    if (activeAutoScrollJob === coroutineContext[Job]) {
                        activeAutoScrollJob = null
                        activeScrollDirection = 0
                        activeScrollTargetDelta = 0f
                    }
                }
            }
        }

        fun launchScrollToItem(chapterId: String, targetIdx: Int) {
            val currentJob = activeAutoScrollJob
            if (currentJob?.isActive == true && activeScrollChapterId == chapterId) {
                return
            }
            currentJob?.cancel()
            activeScrollDirection = 0
            activeScrollTargetDelta = 0f
            activeScrollChapterId = chapterId
            activeAutoScrollJob = launch {
                try {
                    lazyListState.animateScrollToItem(targetIdx)
                } finally {
                    if (activeAutoScrollJob === coroutineContext[Job]) {
                        activeAutoScrollJob = null
                        activeScrollDirection = 0
                        activeScrollTargetDelta = 0f
                    }
                }
            }
        }

        fun launchScrollToOffset(chapterId: String, targetOffset: Int) {
            val currentJob = activeAutoScrollJob
            if (currentJob?.isActive == true && activeScrollChapterId == chapterId) {
                return
            }
            currentJob?.cancel()
            activeScrollDirection = 0
            activeScrollTargetDelta = 0f
            activeScrollChapterId = chapterId
            activeAutoScrollJob = launch {
                try {
                    scrollState.animateScrollTo(
                        value = targetOffset,
                        animationSpec = tween(durationMillis = 280, easing = FastOutSlowInEasing)
                    )
                } finally {
                    if (activeAutoScrollJob === coroutineContext[Job]) {
                        activeAutoScrollJob = null
                        activeScrollDirection = 0
                        activeScrollTargetDelta = 0f
                    }
                }
            }
        }

        try {
            snapshotFlow {
                val activeChId = latestActiveChapterId
                val range = latestActiveAudioRange
                val viewportTop = latestReadingViewportTop
                val viewportH = latestReadingViewportHeight
                val browsingAway = latestUserBrowsingAway
                val dragging = latestIsUserDragging
                val layoutChId = latestActiveTtsLayoutChapterId
                val layout = latestActiveTtsTextLayout
                val coords = latestActiveTtsLayoutCoords
                val mediaCoords = latestActiveTtsMediaCoords
                val globalOffset = latestActiveTtsGlobalOffset
                val rowsSize = latestContinuousRows.size
                Triple(
                    Triple(activeChId, range?.first, dragging || browsingAway),
                    Triple(layoutChId, globalOffset, rowsSize),
                    Triple(viewportTop, viewportH, Triple(layout, coords, mediaCoords))
                )
            }.collect {
                if (latestIsUserDragging || latestUserBrowsingAway) {
                    cancelActiveScroll()
                    cancelFallbackScroll()
                    return@collect
                }
                val activeChId = latestActiveChapterId ?: return@collect
                val range = latestActiveAudioRange
                val viewportTop = latestReadingViewportTop
                val viewportH = latestReadingViewportHeight
                val rows = latestContinuousRows
                val targetIdx = if (isContinuousMode && rows.isNotEmpty()) {
                    findContinuousRowIndexForAudio(
                        rows = rows,
                        chapterId = activeChId,
                        audioCharOffset = range?.first
                    )
                } else -1

                if (isContinuousMode && targetIdx in rows.indices) {
                    val isItemVisible = lazyListState.layoutInfo.visibleItemsInfo.any { it.index == targetIdx }
                    if (!isItemVisible) {
                        cancelFallbackScroll()
                        launchScrollToItem(activeChId, targetIdx)
                        return@collect
                    }
                }

                if (viewportH <= 0f) return@collect

                val layoutChId = latestActiveTtsLayoutChapterId
                val layout = latestActiveTtsTextLayout
                val coords = latestActiveTtsLayoutCoords
                val mediaCoords = latestActiveTtsMediaCoords?.takeIf { it.isAttached }
                val globalOffset = latestActiveTtsGlobalOffset
                val textLen = layout?.layoutInput?.text?.length ?: 0
                val rawMidRootY: Float? = if (layoutChId == activeChId && range != null) {
                    when {
                        layout != null &&
                            coords != null &&
                            coords.isAttached &&
                            textLen > 0 &&
                            layout.lineCount > 0 &&
                            range.first in globalOffset..(globalOffset + textLen) -> {
                            runCatching {
                                val localOffset = (range.first - globalOffset).coerceIn(0, textLen - 1)
                                val line = layout.getLineForOffset(localOffset).coerceIn(0, layout.lineCount - 1)
                                val lineMidLocalY = (layout.getLineTop(line) + layout.getLineBottom(line)) * 0.5f
                                coords.localToRoot(Offset(0f, lineMidLocalY)).y
                            }.getOrNull()
                        }
                        mediaCoords != null -> runCatching {
                            mediaCoords.localToRoot(Offset(0f, mediaCoords.size.height * 0.35f)).y
                        }.getOrNull()
                        else -> null
                    }
                } else null

                if (rawMidRootY != null) {
                    cancelFallbackScroll()
                    val comfortTop = viewportTop + viewportH * 0.12f
                    val comfortBottom = viewportTop + viewportH * 0.56f
                    val desiredAnchorY = viewportTop + viewportH * 0.26f
                    if (rawMidRootY < comfortTop || rawMidRootY > comfortBottom) {
                        val delta = rawMidRootY - desiredAnchorY
                        if (abs(delta) > 8f) {
                            launchSmoothDelta(activeChId, delta)
                        }
                    }
                } else if (range != null) {
                    val key = activeChId to range.first
                    if (activeFallbackRangeKey != key || fallbackScrollJob?.isActive != true) {
                        cancelFallbackScroll()
                        activeFallbackRangeKey = key
                        fallbackScrollJob = launch {
                            delay(180L)
                            if (latestIsUserDragging || latestUserBrowsingAway || latestActiveChapterId != activeChId) {
                                return@launch
                            }
                            if (isContinuousMode) {
                                val currentRows = latestContinuousRows
                                val fallbackIdx = findContinuousRowIndexForAudio(
                                    rows = currentRows,
                                    chapterId = activeChId,
                                    audioCharOffset = range.first
                                )
                                if (fallbackIdx in currentRows.indices) {
                                    val itemInfo = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == fallbackIdx }
                                    val viewportBottomPx = lazyListState.layoutInfo.viewportEndOffset
                                    val itemClippedOrOff = itemInfo == null ||
                                        itemInfo.offset < 0 ||
                                        (itemInfo.offset + itemInfo.size) > (viewportBottomPx * 0.65f).roundToInt()
                                    if (itemClippedOrOff) {
                                        launchScrollToItem(activeChId, fallbackIdx)
                                    }
                                }
                            } else if (scrollState.maxValue > 0) {
                                val contentLen = latestCurrentChapterContentLen.coerceAtLeast(1)
                                val approxOffset = ((range.first.toFloat() / contentLen) * scrollState.maxValue)
                                    .roundToInt()
                                    .coerceIn(0, scrollState.maxValue)
                                val currentVpH = latestReadingViewportHeight.coerceAtLeast(1f)
                                if (abs(approxOffset - scrollState.value) > (currentVpH * 0.35f).roundToInt()) {
                                    launchScrollToOffset(activeChId, approxOffset)
                                }
                            }
                        }
                    }
                }
            }
        } finally {
            cancelFallbackScroll()
            cancelActiveScroll()
        }
    }

    LaunchedEffect(isAutoScrolling, preferences.autoScrollSpeed, activeInnerTab, currentChapter.id, isContinuousMode) {
        if (!isAutoScrolling || activeInnerTab != ReaderInnerTab.READ) return@LaunchedEffect
        while (isActive && isAutoScrolling) {
            val scrolled = if (isContinuousMode) {
                if (lazyListState.canScrollForward) {
                    lazyListState.scrollBy(1.15f * preferences.autoScrollSpeed)
                    true
                } else false
            } else {
                if (scrollState.canScrollForward) {
                    scrollState.scrollBy(1.15f * preferences.autoScrollSpeed)
                    true
                } else false
            }
            if (scrolled) {
                delay(16L)
            } else {
                isAutoScrolling = false
                break
            }
        }
    }

    LaunchedEffect(book.id, currentChapter.id, pendingScrollRatio, pendingScrollTarget, isContinuousMode, continuousRows.size) {
        val target = pendingScrollTarget
        val ratio = target?.ratio ?: pendingScrollRatio
        if (target != null) {
            suppressPositionSyncUntilMs = System.currentTimeMillis() + 1400L
            if (isContinuousMode && continuousRows.isNotEmpty()) {
                val targetCh = chapters.firstOrNull { it.chapterIndex == target.chapterIndex }
                val resolvedOffset = when {
                    target.charOffset > 0 -> target.charOffset
                    ratio != null && targetCh != null && targetCh.contentText.isNotEmpty() ->
                        (targetCh.contentText.length * ratio.coerceIn(0f, 0.99f)).roundToInt()
                    else -> 0
                }
                val targetRowIdx = findContinuousRowIndexForChapter(
                    rows = continuousRows,
                    chapterIndex = target.chapterIndex,
                    charOffset = resolvedOffset
                ).coerceIn(0, continuousRows.lastIndex)
                runCatching { lazyListState.scrollToItem(targetRowIdx) }
                val targetRow = continuousRows.getOrNull(targetRowIdx)
                if (targetRow is ContinuousReaderRow.TextChunk && resolvedOffset > targetRow.startOffset) {
                    val spanLen = (targetRow.endOffset - targetRow.startOffset).coerceAtLeast(1)
                    val subFrac = ((resolvedOffset - targetRow.startOffset).toFloat() / spanLen.toFloat()).coerceIn(0f, 0.92f)
                    if (subFrac > 0.05f) {
                        val itemSize = withTimeoutOrNull(450L) {
                            snapshotFlow {
                                lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetRowIdx }?.size ?: 0
                            }.first { it > 0 }
                        } ?: 0
                        if (itemSize > 0) {
                            runCatching {
                                lazyListState.scrollToItem(targetRowIdx, (itemSize * subFrac).roundToInt())
                            }
                        }
                    }
                }
                onConsumePendingScrollRatio()
            } else if (!isContinuousMode && currentChapter.chapterIndex == target.chapterIndex) {
                val charFrac = if (currentChapter.contentText.isNotEmpty() && target.charOffset > 0) {
                    (target.charOffset.toFloat() / currentChapter.contentText.length.toFloat()).coerceIn(0f, 1f)
                } else {
                    ratio?.coerceIn(0f, 1f) ?: 0f
                }
                if (charFrac > 0.002f) {
                    val max = if (scrollState.maxValue > 0) scrollState.maxValue else {
                        withTimeoutOrNull(450L) {
                            snapshotFlow { scrollState.maxValue }.first { it > 0 }
                        } ?: 0
                    }
                    if (max > 0) {
                        scrollState.scrollTo((max * charFrac).roundToInt().coerceIn(0, max))
                    }
                } else {
                    scrollState.scrollTo(0)
                }
                onConsumePendingScrollRatio()
            }
        } else if (isContinuousMode && continuousRows.isNotEmpty()) {
            if (ratio != null) {
                val targetCh = chapters.firstOrNull { it.chapterIndex == book.currentChapterIndex }
                val resolvedOffset = if (targetCh != null && targetCh.contentText.isNotEmpty()) {
                    (targetCh.contentText.length * ratio.coerceIn(0f, 0.99f)).roundToInt()
                } else {
                    0
                }
                val targetRowIdx = findContinuousRowIndexForChapter(
                    rows = continuousRows,
                    chapterIndex = book.currentChapterIndex,
                    charOffset = resolvedOffset
                ).coerceIn(0, continuousRows.lastIndex)
                runCatching { lazyListState.scrollToItem(targetRowIdx) }
                onConsumePendingScrollRatio()
            }
        } else {
            if (ratio != null) {
                val max = if (scrollState.maxValue > 0) scrollState.maxValue else {
                    withTimeoutOrNull(450L) {
                        snapshotFlow { scrollState.maxValue }.first { it > 0 }
                    } ?: 0
                }
                if (max > 0) {
                    scrollState.scrollTo((max * ratio).roundToInt().coerceIn(0, max))
                }
                onConsumePendingScrollRatio()
            } else if (!isUserDraggingScroll && !(audioState.isPlaying && userBrowsingAwayFromTts)) {
                scrollState.scrollTo(0)
            }
        }
    }

    val latestSavePosition by rememberUpdatedState(onSaveReadingPosition)
    val latestChapterIndex by rememberUpdatedState(
        if (isContinuousMode) visibleContinuousChapterIdx else currentChapter.chapterIndex
    )
    val latestCharOffset by rememberUpdatedState(
        if (isContinuousMode && continuousRows.isNotEmpty()) {
            val rowIdx = visibleContinuousRowIdx.coerceIn(0, continuousRows.lastIndex)
            val row = continuousRows[rowIdx]
            val itemInfo = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == rowIdx }
            val sub = if (itemInfo != null && itemInfo.size > 0) {
                (-itemInfo.offset.toFloat() / itemInfo.size.toFloat()).coerceIn(0f, 0.99f)
            } else 0f
            when (row) {
                is ContinuousReaderRow.TextChunk -> {
                    val span = (row.endOffset - row.startOffset).coerceAtLeast(0)
                    (row.startOffset + (span * sub).roundToInt()).coerceAtLeast(0)
                }
                is ContinuousReaderRow.BilingualBlock -> {
                    val span = (row.endOffset - row.startOffset).coerceAtLeast(0)
                    (row.startOffset + (span * sub).roundToInt()).coerceAtLeast(0)
                }
                else -> row.approxCharOffset
            }
        } else {
            val frac = if (scrollState.maxValue > 0) {
                (scrollState.value.toFloat() / scrollState.maxValue.toFloat()).coerceIn(0f, 1f)
            } else 0f
            (currentChapter.contentText.length * frac).roundToInt()
        }
    )

    LaunchedEffect(book.id, isContinuousMode, isPdfNormalMode, preferences.audiobookPlayerMode, activeInnerTab) {
        if (isPdfNormalMode || preferences.audiobookPlayerMode || activeInnerTab != ReaderInnerTab.READ) {
            return@LaunchedEffect
        }
        var lastSavedCh = -1
        var lastSavedOff = -1
        snapshotFlow { latestChapterIndex to latestCharOffset }
            .collectLatest { (chIdx, charOff) ->
                delay(650L)
                if (pendingScrollTarget != null || System.currentTimeMillis() < suppressPositionSyncUntilMs) {
                    return@collectLatest
                }
                if (audioState.isPlaying && (userBrowsingAwayFromTts || (activeAudioChapterIdx != null && chIdx != activeAudioChapterIdx))) {
                    return@collectLatest
                }
                if (chIdx != lastSavedCh || abs(charOff - lastSavedOff) > 40) {
                    lastSavedCh = chIdx
                    lastSavedOff = charOff
                    latestSavePosition(chIdx, charOff)
                }
            }
    }

    DisposableEffect(book.id, isPdfNormalMode) {
        onDispose {
            if (!isPdfNormalMode && System.currentTimeMillis() >= suppressPositionSyncUntilMs) {
                val skipForBrowse = audioState.isPlaying &&
                    (userBrowsingAwayFromTts || (activeAudioChapterIdx != null && latestChapterIndex != activeAudioChapterIdx))
                if (!skipForBrowse) {
                    latestSavePosition(latestChapterIndex, latestCharOffset)
                }
            }
        }
    }

    val currentAudioLineMidYInRoot = remember(
        activeTtsTextLayout,
        activeTtsLayoutCoords,
        activeTtsMediaCoords,
        activeTtsLayoutChapterId,
        audioState.activeChapterId,
        activeAudioRange,
        activeTtsGlobalOffset,
        scrollState.value,
        lazyListState.firstVisibleItemIndex,
        lazyListState.firstVisibleItemScrollOffset
    ) {
        if (activeTtsLayoutChapterId != audioState.activeChapterId) null
        else {
            val range = activeAudioRange
            val layout = activeTtsTextLayout
            val coords = activeTtsLayoutCoords
            val mediaCoords = activeTtsMediaCoords?.takeIf { it.isAttached }
            val textLen = layout?.layoutInput?.text?.length ?: 0
            when {
                range != null && layout != null && coords != null && coords.isAttached &&
                    textLen > 0 && layout.lineCount > 0 &&
                    range.first in activeTtsGlobalOffset until (activeTtsGlobalOffset + textLen) -> {
                    runCatching {
                        val localOffset = (range.first - activeTtsGlobalOffset).coerceIn(0, textLen - 1)
                        val line = layout.getLineForOffset(localOffset).coerceIn(0, layout.lineCount - 1)
                        val lineMidLocalY = (layout.getLineTop(line) + layout.getLineBottom(line)) * 0.5f
                        coords.localToRoot(Offset(0f, lineMidLocalY)).y
                    }.getOrNull()
                }
                mediaCoords != null -> runCatching {
                    mediaCoords.localToRoot(Offset(0f, mediaCoords.size.height * 0.35f)).y
                }.getOrNull()
                else -> null
            }
        }
    }

    val visibleContinuousIndices by remember(isContinuousMode, continuousRows.size) {
        derivedStateOf {
            if (!isContinuousMode || continuousRows.isEmpty()) 0 to 0
            else {
                val items = lazyListState.layoutInfo.visibleItemsInfo
                if (items.isEmpty()) {
                    val f = lazyListState.firstVisibleItemIndex.coerceIn(0, continuousRows.lastIndex)
                    f to f
                } else {
                    items.first().index to items.last().index
                }
            }
        }
    }

    val narrationReturnDirection = computeNarrationReturnIndicator(
        isAudioPlaying = audioState.isPlaying,
        activeAudioChapterId = audioState.activeChapterId,
        chapters = chapters,
        currentReadingChapterIndex = if (isContinuousMode) visibleContinuousChapterIdx else currentChapter.chapterIndex,
        isContinuousMode = isContinuousMode,
        continuousRows = continuousRows,
        firstVisibleContinuousRow = visibleContinuousIndices.first,
        lastVisibleContinuousRow = visibleContinuousIndices.second,
        activeAudioCharOffset = activeAudioRange?.first,
        isPdfNormalMode = isPdfNormalMode,
        currentPdfPageIndex = pdfCurrentPageIdx,
        sameChapterLineMidYInRoot = currentAudioLineMidYInRoot,
        viewportTopInRoot = readingViewportTopInRoot,
        viewportHeightPx = readingViewportHeightPx
    )

    LaunchedEffect(narrationReturnDirection, isUserDraggingScroll, isUserDraggingLazy) {
        if (narrationReturnDirection == null && userBrowsingAwayFromTts && !isUserDraggingScroll && !isUserDraggingLazy) {
            delay(600L)
            if (!isUserDraggingScroll && !isUserDraggingLazy) {
                userBrowsingAwayFromTts = false
            }
        }
    }

    var showNarrationPillTransient by remember(book.id, audioState.activeChapterId) { mutableStateOf(false) }
    LaunchedEffect(narrationReturnDirection, scrollInteractionTick, narrationPillDismissed, audioState.isPlaying) {
        if (narrationReturnDirection != null && !narrationPillDismissed && audioState.isPlaying) {
            showNarrationPillTransient = true
            delay(6500L)
            showNarrationPillTransient = false
        } else {
            showNarrationPillTransient = false
        }
    }

    val displayChapter = if (isContinuousMode) {
        chapters.getOrNull(visibleContinuousListIdx) ?: currentChapter
    } else {
        currentChapter
    }
    val playerChapter = remember(
        audioState.activeChapterId,
        audioState.isPlaying,
        audioState.totalSegments,
        chapters,
        displayChapter
    ) {
        val activeChId = audioState.activeChapterId
        if (!activeChId.isNullOrBlank() && (audioState.isPlaying || audioState.totalSegments > 0)) {
            chapters.firstOrNull { it.id == activeChId } ?: displayChapter
        } else {
            displayChapter
        }
    }
    val safeSpeechRate = preferences.ttsSpeechRate.coerceIn(0.5f, 3.0f)
    val chapterWordsMap = remember(chapters) {
        chapters.associate { ch ->
            ch.chapterIndex to countWordsFast(ch.contentText).coerceAtLeast(1)
        }
    }
    val chapterWords = remember(displayedText) {
        countWordsFast(displayedText).coerceAtLeast(1)
    }
    val bookProgressFraction = remember(isContinuousMode, currentChapterListIdx, chapters.size, chapterScrollFraction) {
        if (isContinuousMode) chapterScrollFraction
        else ((currentChapterListIdx + chapterScrollFraction) / chapters.size.coerceAtLeast(1)).coerceIn(0f, 1f)
    }
    val currentChapterWordCount = chapterWordsMap[playerChapter.chapterIndex] ?: chapterWords
    val currentChapterLocalFraction = if (audioState.activeChapterId == playerChapter.id &&
        (audioState.isPlaying || audioState.totalSegments > 0)
    ) {
        audioState.currentProgressFraction.coerceIn(0f, 1f)
    } else if (!isContinuousMode) {
        chapterScrollFraction.coerceIn(0f, 1f)
    } else {
        val row = continuousRows.getOrNull(visibleContinuousRowIdx)
        val chLen = playerChapter.contentText.length.coerceAtLeast(1)
        if (row != null && row.chapter.chapterIndex == playerChapter.chapterIndex) {
            (row.approxCharOffset.toFloat() / chLen.toFloat()).coerceIn(0f, 0.99f)
        } else 0f
    }
    val remainingChapterSec = remember(
        audioState.activeChapterId,
        audioState.remainingDurationSec,
        playerChapter.id,
        currentChapterWordCount,
        currentChapterLocalFraction,
        safeSpeechRate
    ) {
        if (audioState.activeChapterId == playerChapter.id && audioState.remainingDurationSec > 0) {
            audioState.remainingDurationSec
        } else {
            val wordsLeft = ((1f - currentChapterLocalFraction) * currentChapterWordCount).roundToInt().coerceAtLeast(0)
            (wordsLeft / (2.583f * safeSpeechRate)).roundToInt().coerceAtLeast(15)
        }
    }
    val remainingBookTtsSec = remember(
        remainingChapterSec,
        playerChapter.chapterIndex,
        chapters,
        chapterWordsMap,
        safeSpeechRate
    ) {
        val futureWords = chapters
            .filter { it.chapterIndex > playerChapter.chapterIndex }
            .sumOf { chapterWordsMap[it.chapterIndex] ?: 0 }
        remainingChapterSec + (futureWords / (2.583f * safeSpeechRate)).roundToInt()
    }
    val elapsedBeforeChapterTtsSec = remember(
        playerChapter.chapterIndex,
        chapters,
        chapterWordsMap,
        safeSpeechRate
    ) {
        val pastWords = chapters
            .filter { it.chapterIndex < playerChapter.chapterIndex }
            .sumOf { chapterWordsMap[it.chapterIndex] ?: 0 }
        (pastWords / (2.583f * safeSpeechRate)).roundToInt().coerceAtLeast(0)
    }
    val totalBookTtsSec = remember(
        chapterWordsMap,
        safeSpeechRate,
        remainingBookTtsSec,
        elapsedBeforeChapterTtsSec
    ) {
        val allWords = chapterWordsMap.values.sum()
        (allWords / (2.583f * safeSpeechRate))
            .roundToInt()
            .coerceAtLeast(remainingBookTtsSec)
            .coerceAtLeast(elapsedBeforeChapterTtsSec)
    }

    var rootPositionInWindow by remember { mutableStateOf(Offset.Zero) }
    val layoutStyle = preferences.readerLayoutStyle
    val layoutProfile = LocalLayoutProfile.current
    val outerInsets = LocalOuterChromeInsets.current
    val isGlassStyle = layoutStyle == ReaderLayoutStyle.GLOW_GLASS ||
        layoutStyle == ReaderLayoutStyle.FLOATING_CAPSULE ||
        layoutStyle == ReaderLayoutStyle.BENTO_MODULAR ||
        layoutStyle == ReaderLayoutStyle.NEON_DECK
    val isCompactFocus = layoutStyle == ReaderLayoutStyle.COMPACT_FOCUS ||
        layoutStyle == ReaderLayoutStyle.ZEN_TOP_TABS ||
        layoutStyle == ReaderLayoutStyle.STUDIO_MINIMAL
    val topBarColor = when (layoutStyle) {
        ReaderLayoutStyle.GLOW_GLASS, ReaderLayoutStyle.FLOATING_CAPSULE, ReaderLayoutStyle.SIDE_DOCK, ReaderLayoutStyle.BENTO_MODULAR -> theme.glassSurface
        ReaderLayoutStyle.EDITORIAL, ReaderLayoutStyle.RETRO_BOOKSHOP, ReaderLayoutStyle.MAGAZINE_FOLIO -> theme.surface
        ReaderLayoutStyle.COMPACT_FOCUS, ReaderLayoutStyle.ZEN_TOP_TABS, ReaderLayoutStyle.STUDIO_MINIMAL -> theme.background.copy(alpha = 0.88f)
        ReaderLayoutStyle.TOP_COMMAND, ReaderLayoutStyle.NEON_DECK -> theme.glassSurfaceStrong
    }

    fun selectionFromFloatingMenu(openDictionary: Boolean): ActiveTextSelection? {
        val menu = floatingMenuState ?: return null
        val selected = menu.selectedText.trim()
        floatingMenuState = null
        if (selected.isBlank()) return null
        val wordCount = selected.split(Regex("\\s+")).count { it.isNotBlank() }
        val inferredMode = when {
            wordCount <= 1 -> SelectionScopeMode.WORD
            selected.contains('\n') -> SelectionScopeMode.PARAGRAPH
            else -> SelectionScopeMode.SENTENCE
        }
        return ActiveTextSelection(
            chapterIndex = menu.chapterIndex,
            chapterText = menu.chapterText,
            selectedText = selected,
            contextSentence = extractSentenceAround(menu.chapterText, menu.startOffset),
            startOffset = menu.startOffset,
            endOffset = menu.endOffset,
            anchorOffset = menu.startOffset,
            scopeMode = inferredMode,
            openDictionaryImmediately = openDictionary
        )
    }

    AmbientGlowBackdrop(intensity = layoutProfile.glowIntensity) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(book.id) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            if (event.changes.any { it.pressed }) {
                                lastUserTouchTick++
                            }
                        }
                    }
                }
                .onGloballyPositioned { coords ->
                    rootPositionInWindow = coords.positionInRoot()
                }
        ) {
            val availableWidthDp = maxWidth
            val containerWidthPx = with(LocalDensity.current) { availableWidthDp.toPx() }
            val containerHeightPx = with(LocalDensity.current) { maxHeight.toPx() }
            Column(modifier = Modifier.fillMaxSize()) {
                AnimatedVisibility(
                    visible = !isTopChromeHidden,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Surface(
                        color = topBarColor,
                        border = if (isGlassStyle || layoutStyle == ReaderLayoutStyle.TOP_COMMAND) {
                            BorderStroke(0.8.dp, theme.glassBorder)
                        } else null,
                        shape = if (isGlassStyle) {
                            RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp)
                        } else {
                            RoundedCornerShape(0.dp)
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = if (!outerInsets.hasOuterTopBar) Modifier.statusBarsPadding() else Modifier
                        ) {
                            val hasPdfToggle = book.format == "PDF" && !book.localFilePath.isNullOrBlank()
                            val showInlineChapters = availableWidthDp >= 410.dp || !hasPdfToggle || !preferences.autoHideTabsOnRead
                            val showInlinePalette = availableWidthDp >= 460.dp || (!hasPdfToggle && !preferences.autoHideTabsOnRead && availableWidthDp >= 390.dp)
                            val useCompactTopChips = availableWidthDp < 430.dp
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        horizontal = if (isCompactFocus || useCompactTopChips) 6.dp else 12.dp,
                                        vertical = if (isCompactFocus) 4.dp else 8.dp
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                IconButton(
                                    onClick = onGoToLibrary,
                                    modifier = Modifier.testTag("reader_back_to_library_btn")
                                ) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.ArrowBack,
                                        contentDescription = "Voltar à Biblioteca",
                                        tint = theme.onSurface,
                                        modifier = Modifier.size(scaledIconSize(22.dp))
                                    )
                                }
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(end = 4.dp)
                                ) {
                                    Text(
                                        text = book.title,
                                        style = if (isCompactFocus || useCompactTopChips) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
                                        color = theme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!isCompactFocus) {
                                        Text(
                                            text = "${cleanChapterDisplayTitle(displayChapter.title)} • ${displayChapter.chapterIndex + 1}/${chapters.size}" +
                                                if (isContinuousMode) " (Contínuo)" else "",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = theme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(if (useCompactTopChips) 4.dp else 2.dp)
                                ) {
                                    if (hasPdfToggle) {
                                        val pdfLabel = if (book.pdfReflowEnabled) "Ajustar" else "PDF"
                                        Surface(
                                            color = if (book.pdfReflowEnabled) theme.primaryContainer else Color.Transparent,
                                            shape = RoundedCornerShape(10.dp),
                                            border = BorderStroke(
                                                1.dp,
                                                if (book.pdfReflowEnabled) theme.primary else theme.outline.copy(alpha = 0.55f)
                                            ),
                                            modifier = Modifier
                                                .minimumInteractiveComponentSize()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable { onTogglePdfReflow(!book.pdfReflowEnabled) }
                                                .testTag("pdf_mode_toggle")
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                                modifier = Modifier.padding(
                                                    horizontal = if (useCompactTopChips) 8.dp else 10.dp,
                                                    vertical = 6.dp
                                                )
                                            ) {
                                                Icon(
                                                    if (book.pdfReflowEnabled) Icons.Rounded.ViewStream else Icons.Rounded.PictureAsPdf,
                                                    contentDescription = null,
                                                    tint = if (book.pdfReflowEnabled) theme.onPrimaryContainer else theme.onSurface,
                                                    modifier = Modifier.size(scaledIconSize(15.dp))
                                                )
                                                Text(
                                                    text = pdfLabel,
                                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Medium),
                                                    color = if (book.pdfReflowEnabled) theme.onPrimaryContainer else theme.onSurface,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                    }
                                    if (canUndoReaderTextEdit) {
                                        IconButton(
                                            onClick = onUndoReaderTextEdit,
                                            modifier = Modifier.testTag("reader_top_undo_edit_button")
                                        ) {
                                            Icon(
                                                Icons.AutoMirrored.Rounded.Undo,
                                                contentDescription = lastReaderTextUndoLabel?.let { "Desfazer: $it" } ?: "Desfazer alteração no texto",
                                                tint = theme.primary,
                                                modifier = Modifier.size(scaledIconSize(21.dp))
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = { showChaptersSheet = true },
                                        modifier = Modifier.testTag("reader_top_chapters_button")
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.FormatListBulleted,
                                            contentDescription = "Índice e capítulos",
                                            modifier = Modifier.size(scaledIconSize(22.dp))
                                        )
                                    }
                                    val translatorHaptics = LocalHapticFeedback.current
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .combinedClickable(
                                                onClick = { showTranslationModeBar = !showTranslationModeBar },
                                                onLongClick = {
                                                    translatorHaptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    showTranslatorSheet = true
                                                }
                                            )
                                            .testTag("reader_top_translator_button")
                                    ) {
                                        Icon(
                                            Icons.Rounded.Translate,
                                            contentDescription = "Alternar barra de tradução. Pressione e segure para abrir os ajustes de tradução.",
                                            tint = if (showTranslationModeBar || resolvedDisplayMode != TranslationDisplayMode.ORIGINAL) theme.primary else theme.onSurface,
                                            modifier = Modifier.size(scaledIconSize(21.dp))
                                        )
                                    }
                                    if (showInlinePalette) {
                                        IconButton(
                                            onClick = { showAppearanceSheet = true },
                                            modifier = Modifier.testTag("quick_appearance_button")
                                        ) {
                                            Icon(
                                                Icons.Rounded.Palette,
                                                contentDescription = "Fontes, temas e player",
                                                modifier = Modifier.size(scaledIconSize(22.dp))
                                            )
                                        }
                                    }
                                    IconButton(
                                        onClick = onOpenAppMenu,
                                        modifier = Modifier.testTag("open_app_menu_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Menu,
                                            contentDescription = "Abrir menu de navegação",
                                            tint = theme.onSurface,
                                            modifier = Modifier.size(scaledIconSize(21.dp))
                                        )
                                    }
                                    Box {
                                        IconButton(
                                            onClick = { showTopOverflowMenu = true },
                                            modifier = Modifier.testTag("reader_top_more_menu")
                                        ) {
                                            if (isRepairingReflow) {
                                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            } else {
                                                Icon(
                                                    Icons.Rounded.MoreVert,
                                                    contentDescription = "Mais opções do leitor",
                                                    modifier = Modifier.size(scaledIconSize(22.dp))
                                                )
                                            }
                                        }
                                        DropdownMenu(
                                            expanded = showTopOverflowMenu,
                                            onDismissRequest = { showTopOverflowMenu = false }
                                        ) {
                                            if (canUndoReaderTextEdit) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            lastReaderTextUndoLabel?.let { "Desfazer ($it)" }
                                                                ?: "Desfazer última alteração",
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    },
                                                    leadingIcon = {
                                                        Icon(
                                                            Icons.AutoMirrored.Rounded.Undo,
                                                            contentDescription = null,
                                                            tint = theme.primary
                                                        )
                                                    },
                                                    onClick = {
                                                        showTopOverflowMenu = false
                                                        onUndoReaderTextEdit()
                                                    },
                                                    modifier = Modifier.testTag("reader_overflow_undo_edit_btn")
                                                )
                                            }
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        if (preferences.audiobookPlayerMode) {
                                                            "Mudar para leitura em texto"
                                                        } else {
                                                            "Ouvir (modo player)"
                                                        }
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = if (preferences.audiobookPlayerMode) {
                                                            Icons.AutoMirrored.Rounded.MenuBook
                                                        } else {
                                                            Icons.Rounded.Headphones
                                                        },
                                                        contentDescription = null,
                                                        tint = theme.primary
                                                    )
                                                },
                                                onClick = {
                                                    showTopOverflowMenu = false
                                                    activeInnerTab = ReaderInnerTab.READ
                                                    onAudiobookPlayerModeChange(!preferences.audiobookPlayerMode)
                                                },
                                                modifier = Modifier.testTag("audiobook_player_mode_toggle")
                                            )
                                            if (!showInlinePalette) {
                                                DropdownMenuItem(
                                                    text = { Text("Fontes, temas e player") },
                                                    leadingIcon = {
                                                        Icon(Icons.Rounded.Palette, contentDescription = null, tint = theme.primary)
                                                    },
                                                    onClick = {
                                                        showTopOverflowMenu = false
                                                        showAppearanceSheet = true
                                                    },
                                                    modifier = Modifier.testTag("reader_overflow_appearance_button")
                                                )
                                            }
                                            if (!(book.format == "PDF" && !book.pdfReflowEnabled)) {
                                                DropdownMenuItem(
                                                    text = {
                                                        Text(
                                                            if (isRepairingReflow) "Organizando com IA..." else "Organizar texto e mídia (IA)"
                                                        )
                                                    },
                                                    leadingIcon = {
                                                        Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = theme.primary)
                                                    },
                                                    enabled = !isRepairingReflow,
                                                    onClick = {
                                                        showTopOverflowMenu = false
                                                        onRepairReflowWithAi()
                                                    },
                                                    modifier = Modifier.testTag("repair_reflow_ai_btn")
                                                )
                                            }
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        if (preferences.readingMode == ReaderReadingMode.CONTINUOUS_VERTICAL) {
                                                            "Mudar para Capítulos"
                                                        } else {
                                                            "Mudar para Leitura Contínua"
                                                        }
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = if (preferences.readingMode == ReaderReadingMode.CONTINUOUS_VERTICAL) {
                                                            Icons.Rounded.ViewDay
                                                        } else {
                                                            Icons.Rounded.ViewStream
                                                        },
                                                        contentDescription = null,
                                                        tint = theme.primary
                                                    )
                                                },
                                                onClick = {
                                                    showTopOverflowMenu = false
                                                    val nextMode = if (preferences.readingMode == ReaderReadingMode.BY_CHAPTER) {
                                                        ReaderReadingMode.CONTINUOUS_VERTICAL
                                                    } else {
                                                        ReaderReadingMode.BY_CHAPTER
                                                    }
                                                    onReadingModeChange(nextMode)
                                                },
                                                modifier = Modifier.testTag("quick_reading_mode_toggle")
                                            )
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        if (showTranslationModeBar) "Ocultar barra de tradução"
                                                        else "Mostrar barra de tradução"
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(Icons.Rounded.Translate, contentDescription = null, tint = theme.primary)
                                                },
                                                onClick = {
                                                    showTopOverflowMenu = false
                                                    showTranslationModeBar = !showTranslationModeBar
                                                },
                                                modifier = Modifier.testTag("reader_overflow_translator_button")
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Capítulos Inteligentes (IA)") },
                                                leadingIcon = {
                                                    Icon(layoutProfile.readerIcons.gemini, contentDescription = null, tint = theme.primary)
                                                },
                                                onClick = {
                                                    showTopOverflowMenu = false
                                                    showSmartSheet = true
                                                },
                                                modifier = Modifier.testTag("smart_chapters_button")
                                            )
                                            if (allBookHighlights.isNotEmpty()) {
                                                DropdownMenuItem(
                                                    text = { Text("Ouvir notas sem sair da leitura") },
                                                    leadingIcon = {
                                                        Icon(
                                                            Icons.Rounded.VolumeUp,
                                                            contentDescription = null,
                                                            tint = if (notesAudioState.isActive) theme.primary else theme.onSurface
                                                        )
                                                    },
                                                    onClick = {
                                                        showTopOverflowMenu = false
                                                        onListenBookNotes()
                                                    },
                                                    modifier = Modifier.testTag("listen_notes_top_btn")
                                                )
                                            }
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        text = if (preferences.autoHideTabsOnRead) "Mostrar barra fixa" else "Ocultar abas ao ler"
                                                    )
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        if (preferences.autoHideTabsOnRead) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                                        contentDescription = null
                                                    )
                                                },
                                                onClick = {
                                                    showTopOverflowMenu = false
                                                    onAutoHideTabsOnReadChange(!preferences.autoHideTabsOnRead)
                                                },
                                                modifier = Modifier.testTag("toggle_immersive_tabs_btn")
                                            )
                                            HorizontalDivider()
                                            DropdownMenuItem(
                                                text = { Text("Pesquisar no livro") },
                                                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                                onClick = {
                                                    showTopOverflowMenu = false
                                                    activeInnerTab = ReaderInnerTab.SEARCH
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Assistente IA & Tradutor") },
                                                leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = theme.primary) },
                                                onClick = {
                                                    showTopOverflowMenu = false
                                                    activeInnerTab = ReaderInnerTab.GEMINI
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Definições do Leitor") },
                                                leadingIcon = { Icon(Icons.Rounded.Tune, contentDescription = null) },
                                                onClick = {
                                                    showTopOverflowMenu = false
                                                    activeInnerTab = ReaderInnerTab.DEFINITIONS
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Modo Foco (Ecrã Bloqueado)") },
                                                leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = theme.primary) },
                                                onClick = {
                                                    showTopOverflowMenu = false
                                                    onEnterTtsFocusLock()
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Exportar ou abrir externo") },
                                                leadingIcon = {
                                                    Icon(Icons.Rounded.IosShare, contentDescription = null)
                                                },
                                                onClick = {
                                                    showTopOverflowMenu = false
                                                    showExportSheet = true
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Voltar à Biblioteca") },
                                                leadingIcon = {
                                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                                                },
                                                onClick = {
                                                    showTopOverflowMenu = false
                                                    onGoToLibrary()
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Menu principal (≡)") },
                                                leadingIcon = {
                                                    Icon(Icons.Rounded.Menu, contentDescription = null, tint = theme.primary)
                                                },
                                                onClick = {
                                                    showTopOverflowMenu = false
                                                    onOpenAppMenu()
                                                },
                                                modifier = Modifier.testTag("reader_overflow_open_app_menu_btn")
                                            )
                                        }
                                    }
                                }
                            }
                            AnimatedVisibility(
                                visible = !preferences.autoHideTabsOnRead || activeInnerTab != ReaderInnerTab.READ
                            ) {
                                ReaderInnerTabsRow(
                                    activeInnerTab = activeInnerTab,
                                    onSelectTab = { activeInnerTab = it }
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                ) {
                    when (activeInnerTab) {
                        ReaderInnerTab.READ -> {
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(if (isTopChromeHidden) Modifier.statusBarsPadding() else Modifier)
                                    .then(if (isTopChromeHidden && !hasOuterBottomBar) Modifier.navigationBarsPadding() else Modifier)
                                    .pointerInput(floatingMenuState != null, activeSelection != null, preferences.autoHideTabsOnRead) {
                                        detectTapGestures {
                                            when {
                                                floatingMenuState != null || activeSelection != null -> {
                                                    floatingMenuState = null
                                                    activeSelection = null
                                                }
                                                preferences.autoHideTabsOnRead -> {
                                                    isReaderChromeHidden = !isReaderChromeHidden
                                                }
                                            }
                                        }
                                    }
                            ) {
                                val activeBannerChapter = if (isContinuousMode) displayChapter else currentChapter
                                val bannerHasTranslation = !activeBannerChapter.translatedText.isNullOrBlank() ||
                                    (isContinuousMode && chapters.any { !it.translatedText.isNullOrBlank() })
                                val isStreamingNow = translationState is AiTaskState.Streaming
                                if (!preferences.audiobookPlayerMode && showTranslationModeBar) {
                                    BilingualTranslationModeBanner(
                                        displayMode = resolvedDisplayMode,
                                        hasTranslatedText = bannerHasTranslation,
                                        isStreaming = isStreamingNow,
                                        targetLang = activeBannerChapter.translatedLanguage?.takeIf { it.isNotBlank() }
                                            ?: preferences.translationTargetLang,
                                        onSelectDisplayMode = onTranslationDisplayModeChange,
                                        onOpenTranslatorSheet = {
                                            showTranslationModeBar = false
                                            showTranslatorSheet = true
                                        },
                                        onClose = { showTranslationModeBar = false }
                                    )
                                }

                                if (preferences.audiobookPlayerMode) {
                                    AudiobookPlayerScreen(
                                        book = book,
                                        chapter = playerChapter,
                                        allChapters = chapters,
                                        audioState = audioState,
                                        preferences = preferences,
                                        sleepTimerState = sleepTimerState,
                                        batchDownloadState = batchDownloadState,
                                        currentVoiceKey = currentVoiceKey,
                                        offlineAudioMeta = offlineAudioMetaByChapterId[playerChapter.id],
                                        isFullscreen = isAudiobookFullscreen,
                                        onToggleFullscreen = {
                                            onAudiobookFullscreenChange(!isAudiobookFullscreen)
                                        },
                                        onOpenVoiceSynthesis = { showVoiceSynthesisSheet = true },
                                        onSwitchToTextReader = {
                                            if (isAudiobookFullscreen) {
                                                onAudiobookFullscreenChange(false)
                                            }
                                            onAudiobookPlayerModeChange(false)
                                        },
                                        onTogglePlayPause = { onTogglePlayPause(0, playerChapter.chapterIndex) },
                                        onPlayFromOffset = { offset -> onListenFromHereOffset(offset, playerChapter.chapterIndex) },
                                        onSeekFraction = { frac -> onSeekAudioFraction(frac) },
                                        onSkipSegment = { delta -> onSkipSegment(delta) },
                                        onPreviousChapter = {
                                            val curIdx = chapters.indexOfFirst { it.chapterIndex == displayChapter.chapterIndex }
                                            if (curIdx > 0) {
                                                val prevCh = chapters[curIdx - 1]
                                                onSelectChapter(prevCh.chapterIndex)
                                            }
                                        },
                                        onNextChapter = {
                                            val curIdx = chapters.indexOfFirst { it.chapterIndex == displayChapter.chapterIndex }
                                            if (curIdx in 0 until chapters.lastIndex) {
                                                val nextCh = chapters[curIdx + 1]
                                                onSelectChapter(nextCh.chapterIndex)
                                            }
                                        },
                                        onSelectChapter = { idx -> onSelectChapter(idx) },
                                        onChangeSpeechRate = onSpeechRateChange,
                                        onSelectLayout = onAudiobookPlayerLayoutChange,
                                        onToggleShowText = onAudiobookPlayerShowTextChange,
                                        onOpenDownloadSheet = { showBatchDownloadSheet = true },
                                        onOpenSleepTimer = { showSleepTimerSheet = true },
                                        onOpenChaptersSheet = { showChaptersSheet = true },
                                        repeatState = chapterRepeatActions.state,
                                        paragraphRepeatState = paragraphRepeatActions.state,
                                        onOpenRepeatSheet = { showChapterRepeatSheet = true },
                                        modifier = Modifier
                                            .weight(1f)
                                            .then(if (!isTopChromeHidden && !hasOuterBottomBar) Modifier.navigationBarsPadding() else Modifier)
                                    )
                                } else if (book.format == "PDF" && !book.pdfReflowEnabled && !book.localFilePath.isNullOrBlank()) {
                                    PdfNormalViewer(
                                        pdfPath = book.localFilePath,
                                        targetChapterIndex = book.currentChapterIndex,
                                        jumpToPageTick = pdfNarrationJumpTick,
                                        chapters = chapters,
                                        allBookHighlights = allBookHighlights,
                                        preferences = preferences,
                                        audioState = audioState,
                                        isExtracting = isImporting,
                                        isConvertingPdfToEpub = isConvertingPdfToEpub,
                                        isReaderChromeHidden = isReaderChromeHidden,
                                        onToggleReaderChrome = {
                                            when {
                                                floatingMenuState != null || activeSelection != null -> {
                                                    floatingMenuState = null
                                                    activeSelection = null
                                                }
                                                preferences.autoHideTabsOnRead -> {
                                                    isReaderChromeHidden = !isReaderChromeHidden
                                                }
                                            }
                                        },
                                        onPageChanged = { pageIdx: Int ->
                                            if (pageIdx != pdfCurrentPageIdx) {
                                                pdfCurrentPageIdx = pageIdx
                                                scrollInteractionTick++
                                                narrationPillDismissed = false
                                            }
                                            val matchCh = chapters.firstOrNull { it.pdfPageIndex == pageIdx } ?: chapters.getOrNull(pageIdx)
                                            val browsingAwayDuringAudio = audioState.isPlaying && matchCh != null && matchCh.id != audioState.activeChapterId
                                            if (browsingAwayDuringAudio) {
                                                userBrowsingAwayFromTts = true
                                            } else if (matchCh != null && System.currentTimeMillis() >= suppressPositionSyncUntilMs) {
                                                onSaveReadingPosition(matchCh.chapterIndex, 0)
                                            }
                                        },
                                        onPdfNaturalScrollVerticalChange = onPdfNaturalScrollVerticalChange,
                                        onOcrLanguageChange = onOcrLanguageChange,
                                        onExtractPageOcr = onExtractPdfPageOcr,
                                        onCalibratePdfPageBoxes = onCalibratePdfPageBoxes,
                                        onConvertPdfToEpub = onConvertPdfToEpub,
                                        onApplyPdfHighlight = { chIdx: Int, s: Int, e: Int, txt: String, note: String, colorKey: String, markStyle: HighlightMarkStyle ->
                                            onSaveHighlight(s, e, txt, note, colorKey, markStyle, chIdx)
                                        },
                                        onUpdatePdfHighlight = { hlId: String, note: String, colorKey: String, markStyle: HighlightMarkStyle, s: Int, e: Int, txt: String ->
                                            onUpdateExistingHighlight(hlId, note, colorKey, markStyle, s, e, txt)
                                        },
                                        onRemovePdfHighlights = { chIdx: Int, s: Int, e: Int ->
                                            onRemoveHighlightsInRange(chIdx, s, e)
                                        },
                                        onGoogleSearch = { q: String -> googleSearchQuery = q },
                                        onSearchInBook = { query: String ->
                                            activeInnerTab = ReaderInnerTab.SEARCH
                                            isReaderChromeHidden = false
                                            onBookSearchQueryChange(query)
                                        },
                                        onOpenSelectionNote = { chIdx: Int, startOff: Int, endOff: Int, phrase: String ->
                                            val ch = chapters.firstOrNull { it.chapterIndex == chIdx } ?: currentChapter
                                            val safeS = startOff.coerceIn(0, ch.contentText.length)
                                            val safeE = endOff.coerceIn(safeS, ch.contentText.length)
                                            activeSelection = ActiveTextSelection(
                                                chapterIndex = ch.chapterIndex,
                                                chapterText = ch.contentText,
                                                selectedText = phrase,
                                                contextSentence = extractSentenceAround(ch.contentText, safeS),
                                                startOffset = safeS,
                                                endOffset = safeE,
                                                anchorOffset = safeS,
                                                scopeMode = SelectionScopeMode.SENTENCE,
                                                openDictionaryImmediately = false
                                            )
                                        },
                                        onTranslateSelection = { chIdx: Int, startOff: Int, endOff: Int, phrase: String ->
                                            onTranslateSelectionInline(phrase, preferences.translationTargetLang)
                                            val ch = chapters.firstOrNull { it.chapterIndex == chIdx } ?: currentChapter
                                            val safeS = startOff.coerceIn(0, ch.contentText.length)
                                            val safeE = endOff.coerceIn(safeS, ch.contentText.length)
                                            activeSelection = ActiveTextSelection(
                                                chapterIndex = ch.chapterIndex,
                                                chapterText = ch.contentText,
                                                selectedText = phrase,
                                                contextSentence = extractSentenceAround(ch.contentText, safeS),
                                                startOffset = safeS,
                                                endOffset = safeE,
                                                anchorOffset = safeS,
                                                scopeMode = SelectionScopeMode.SENTENCE,
                                                openDictionaryImmediately = true
                                            )
                                        },
                                        onLookupDictionary = { chIdx: Int, startOff: Int, endOff: Int, term: String, sentence: String ->
                                            onLookupDictionary(term, sentence)
                                            val ch = chapters.firstOrNull { it.chapterIndex == chIdx } ?: currentChapter
                                            val safeS = startOff.coerceIn(0, ch.contentText.length)
                                            val safeE = endOff.coerceIn(safeS, ch.contentText.length)
                                            activeSelection = ActiveTextSelection(
                                                chapterIndex = ch.chapterIndex,
                                                chapterText = ch.contentText,
                                                selectedText = term,
                                                contextSentence = sentence,
                                                startOffset = safeS,
                                                endOffset = safeE,
                                                anchorOffset = safeS,
                                                scopeMode = SelectionScopeMode.WORD,
                                                openDictionaryImmediately = true
                                            )
                                        },
                                        onEditPronunciation = { term: String -> pronunciationTargetWord = term },
                                        onListenFromPdfChar = { chIdx: Int, charOff: Int ->
                                            onListenFromHereOffset(charOff, chIdx)
                                        },
                                        onEditPdfText = { chIdx, startOff, endOff, txt ->
                                            editTextTarget = ChapterTextEditTarget(
                                                chapterIndex = chIdx,
                                                startOffset = startOff,
                                                endOffset = endOff,
                                                originalText = txt,
                                                isTranslatedText = false
                                            )
                                        },
                                        onSkipWordForTts = { word ->
                                            onSkipWordForTts(word)
                                        },
                                        onRemovePdfTextRange = { chIdx, startOff, endOff, txt ->
                                            removeTextTarget = ChapterTextEditTarget(
                                                chapterIndex = chIdx,
                                                startOffset = startOff,
                                                endOffset = endOff,
                                                originalText = txt,
                                                isTranslatedText = false
                                            )
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                    val pdfPageCh = chapters.firstOrNull { it.pdfPageIndex == pdfCurrentPageIdx }
                                        ?: chapters.getOrNull(pdfCurrentPageIdx)
                                        ?: currentChapter
                                    val pdfPaneTrans = if (pdfPageCh.id == currentChapter.id && translationState is AiTaskState.Streaming) {
                                        translationState.partialText
                                    } else {
                                        pdfPageCh.translatedText.orEmpty()
                                    }
                                    PdfTranslationCompanionPane(
                                        chapter = pdfPageCh,
                                        displayMode = resolvedDisplayMode,
                                        translatedText = pdfPaneTrans,
                                        activeSegmentRange = if (audioState.activeChapterId == pdfPageCh.id) {
                                            audioState.activeSegmentRange
                                        } else null,
                                        activeBilingualPhase = if (audioState.activeChapterId == pdfPageCh.id) {
                                            audioState.activeBilingualPhase
                                        } else null,
                                        preferences = preferences
                                    )
                                } else if (isContinuousMode) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .onGloballyPositioned { coords ->
                                                if (coords.isAttached) {
                                                    readingViewportTopInRoot = coords.positionInRoot().y
                                                    readingViewportHeightPx = coords.size.height.toFloat()
                                                }
                                            },
                                        contentAlignment = Alignment.TopCenter
                                    ) {
                                        val rowHorizontalPad = if (isCompactFocus) 10.dp else preferences.horizontalPaddingDp.dp
                                        val activeAudioChar = (audioState.activeWordRange ?: audioState.activeSegmentRange)?.first
                                        LazyColumn(
                                            state = lazyListState,
                                            contentPadding = PaddingValues(
                                                horizontal = if (isCompactFocus) 10.dp else 14.dp,
                                                vertical = 14.dp
                                            ),
                                            verticalArrangement = Arrangement.spacedBy(10.dp),
                                            modifier = Modifier
                                                .widthIn(max = 720.dp)
                                                .fillMaxSize()
                                                .testTag("continuous_vertical_reader_list")
                                        ) {
                                            itemsIndexed(
                                                items = continuousRows,
                                                key = { rowIdx, row -> "${row.stableKey}_$rowIdx" }
                                            ) { _, row ->
                                                when (row) {
                                                    is ContinuousReaderRow.Header -> {
                                                        val chItem = row.chapter
                                                        ReaderLayoutChapterFrame(
                                                            layoutStyle = layoutStyle,
                                                            showPageFrame = preferences.showPageFrame
                                                        ) {
                                                            Box(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .padding(horizontal = rowHorizontalPad, vertical = 14.dp)
                                                            ) {
                                                                ReaderChapterDistinctHeader(
                                                                    chapterNumber = row.chapterListIdx + 1,
                                                                    totalChapters = chapters.size,
                                                                    title = cleanChapterDisplayTitle(chItem.title),
                                                                    fontFamily = preferences.fontOption.fontFamily,
                                                                    fontSizeSp = preferences.fontSizeSp,
                                                                    isRepairingReflow = false,
                                                                    showRepairChip = false,
                                                                    onRepairWithAi = {},
                                                                    onBookmark = {
                                                                        onAddBookmark(
                                                                            chItem.title,
                                                                            chItem.contentText.take(120),
                                                                            0,
                                                                            chItem.chapterIndex
                                                                        )
                                                                    }
                                                                )
                                                            }
                                                        }
                                                    }
                                                    is ContinuousReaderRow.TextChunk -> {
                                                        val chItem = row.chapter
                                                        val chText = row.fullText
                                                        val safeStart = row.startOffset.coerceIn(0, chText.length)
                                                        val safeEnd = row.endOffset.coerceIn(safeStart, chText.length)
                                                        if (safeEnd > safeStart) {
                                                            val sliceText = chText.substring(safeStart, safeEnd)
                                                            val chHighlights = if (row.isTranslated) {
                                                                emptyList()
                                                            } else {
                                                                highlightsByChapter[chItem.chapterIndex].orEmpty()
                                                            }
                                                            val chHeadings = remember(chItem.id, chItem.headingsJson, row.isTranslated) {
                                                                if (row.isTranslated) emptyList() else parseChapterHeadingsJson(chItem.headingsJson)
                                                            }
                                                            val segForSlice = if (audioState.activeChapterId == chItem.id) audioState.activeSegmentRange else null
                                                            val wordForSlice = if (audioState.activeChapterId == chItem.id) audioState.activeWordRange else null
                                                            val isSliceAudioActive = audioState.activeChapterId == chItem.id && (
                                                                (wordForSlice != null && wordForSlice.first < safeEnd && wordForSlice.last >= safeStart) ||
                                                                    (segForSlice != null && segForSlice.first < safeEnd && segForSlice.last >= safeStart) ||
                                                                    (activeAudioChar != null && activeAudioChar in safeStart..safeEnd)
                                                                )
                                                            val activeSelForCh = floatingMenuState
                                                                ?.takeIf { it.chapterIndex == chItem.chapterIndex }
                                                                ?.let { it.startOffset until it.endOffset }
                                                                ?: activeSelection
                                                                    ?.takeIf { it.chapterIndex == chItem.chapterIndex }
                                                                    ?.let { it.startOffset until it.endOffset }
                                                            Box(
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .padding(horizontal = rowHorizontalPad, vertical = 2.dp)
                                                            ) {
                                                                ChapterSelectableTextBlock(
                                                                    text = sliceText,
                                                                    globalCharOffset = safeStart,
                                                                    highlights = chHighlights,
                                                                    headings = chHeadings,
                                                                    activeSelectionRange = activeSelForCh,
                                                                    activeSegmentRange = if (audioState.activeChapterId == chItem.id) {
                                                                        audioState.activeSegmentRange
                                                                    } else null,
                                                                    activeWordRange = if (audioState.activeChapterId == chItem.id) {
                                                                        audioState.activeWordRange
                                                                    } else null,
                                                                    preferences = preferences,
                                                                    hasOpenSelection = floatingMenuState != null || activeSelection != null,
                                                                    isReaderChromeHidden = isReaderChromeHidden,
                                                                    onShowCustomMenu = { rect, localS, localE ->
                                                                        val gS = (safeStart + localS).coerceIn(0, chText.length)
                                                                        val gE = (safeStart + localE).coerceIn(gS, chText.length)
                                                                        val sub = chText.substring(gS, gE)
                                                                        if (sub.isNotBlank()) {
                                                                            activeSelection = null
                                                                            floatingMenuState = FloatingSelectionMenuState(
                                                                                rect = rect,
                                                                                chapterIndex = chItem.chapterIndex,
                                                                                chapterText = chText,
                                                                                startOffset = gS,
                                                                                endOffset = gE,
                                                                                selectedText = sub
                                                                            )
                                                                        }
                                                                    },
                                                                    onClearSelection = {
                                                                        floatingMenuState = null
                                                                        activeSelection = null
                                                                    },
                                                                    onWordTapped = { localOffset ->
                                                                        val hasGlyphHit = localOffset >= 0
                                                                        val offset = if (hasGlyphHit) {
                                                                            (safeStart + localOffset).coerceIn(0, (chText.length - 1).coerceAtLeast(0))
                                                                        } else -1
                                                                        val hitHighlight = if (hasGlyphHit) {
                                                                            chHighlights.firstOrNull { hl ->
                                                                                offset in hl.startOffset until hl.endOffset
                                                                            }
                                                                        } else null
                                                                        when (
                                                                            resolveReaderTextTapOutcome(
                                                                                hasOpenSelection = floatingMenuState != null || activeSelection != null,
                                                                                autoHideTabsOnRead = preferences.autoHideTabsOnRead,
                                                                                isReaderChromeHidden = isReaderChromeHidden,
                                                                                tapWordQuickMenuEnabled = preferences.tapWordQuickMenuEnabled,
                                                                                hasHitHighlight = hitHighlight != null,
                                                                                hasHitWordOrGlyph = hasGlyphHit
                                                                            )
                                                                        ) {
                                                                            ReaderTextTapOutcome.DISMISS_SELECTION -> {
                                                                                floatingMenuState = null
                                                                                activeSelection = null
                                                                            }
                                                                            ReaderTextTapOutcome.REVEAL_CHROME -> {
                                                                                isReaderChromeHidden = false
                                                                            }
                                                                            ReaderTextTapOutcome.HIDE_CHROME -> {
                                                                                isReaderChromeHidden = true
                                                                            }
                                                                            ReaderTextTapOutcome.OPEN_HIGHLIGHT_OR_WORD_MENU -> {
                                                                                if (hitHighlight != null) {
                                                                                    val s = hitHighlight.startOffset.coerceIn(0, chText.length)
                                                                                    val e = hitHighlight.endOffset.coerceIn(s, chText.length)
                                                                                    if (e > s) {
                                                                                        activeSelection = ActiveTextSelection(
                                                                                            chapterIndex = chItem.chapterIndex,
                                                                                            chapterText = chText,
                                                                                            selectedText = chText.substring(s, e),
                                                                                            contextSentence = extractSentenceAround(chText, s),
                                                                                            startOffset = s,
                                                                                            endOffset = e,
                                                                                            anchorOffset = s,
                                                                                            scopeMode = SelectionScopeMode.SENTENCE
                                                                                        )
                                                                                    }
                                                                                } else if (hasGlyphHit) {
                                                                                    val sel = buildSelectionForScope(
                                                                                        chapterIndex = chItem.chapterIndex,
                                                                                        text = chText,
                                                                                        offset = offset,
                                                                                        mode = SelectionScopeMode.WORD
                                                                                    )
                                                                                    if (sel != null) {
                                                                                        activeSelection = sel
                                                                                    } else if (preferences.autoHideTabsOnRead) {
                                                                                        isReaderChromeHidden = !isReaderChromeHidden
                                                                                    }
                                                                                }
                                                                            }
                                                                            ReaderTextTapOutcome.NO_OP -> Unit
                                                                        }
                                                                    },
                                                                    onTtsTextLayoutUpdate = if (isSliceAudioActive) {
                                                                        { layout, coords, localDelta ->
                                                                            val newGlobalStart = safeStart + localDelta
                                                                            val newLen = layout?.layoutInput?.text?.length ?: 0
                                                                            val curChar = latestActiveAudioChar
                                                                            val newCoversChar = curChar != null && newLen > 0 &&
                                                                                curChar in newGlobalStart..(newGlobalStart + newLen)
                                                                            val existingLen = activeTtsTextLayout?.layoutInput?.text?.length ?: 0
                                                                            val existingCoversChar = curChar != null &&
                                                                                activeTtsLayoutChapterId == chItem.id &&
                                                                                activeTtsLayoutCoords?.isAttached == true &&
                                                                                existingLen > 0 &&
                                                                                curChar in activeTtsGlobalOffset..(activeTtsGlobalOffset + existingLen)
                                                                            if (newCoversChar || !existingCoversChar) {
                                                                                activeTtsMediaCoords = null
                                                                                activeTtsTextLayout = layout
                                                                                activeTtsLayoutCoords = coords
                                                                                activeTtsLayoutChapterId = chItem.id
                                                                                activeTtsGlobalOffset = newGlobalStart
                                                                            }
                                                                        }
                                                                    } else null
                                                                )
                                                            }
                                                        }
                                                    }
                                                    is ContinuousReaderRow.BilingualBlock -> {
                                                        val chItem = row.chapter
                                                        val chText = row.originalFullText
                                                        val safeStart = row.startOffset.coerceIn(0, chText.length)
                                                        val safeEnd = row.endOffset.coerceIn(safeStart, chText.length)
                                                        if (safeEnd > safeStart) {
                                                            val sliceText = chText.substring(safeStart, safeEnd)
                                                            val chHighlights = highlightsByChapter[chItem.chapterIndex].orEmpty()
                                                            val chHeadings = remember(chItem.id, chItem.headingsJson) {
                                                                parseChapterHeadingsJson(chItem.headingsJson)
                                                            }
                                                            val segForSlice = if (audioState.activeChapterId == chItem.id) audioState.activeSegmentRange else null
                                                            val wordForSlice = if (audioState.activeChapterId == chItem.id) audioState.activeWordRange else null
                                                            val isSliceAudioActive = audioState.activeChapterId == chItem.id && (
                                                                (wordForSlice != null && wordForSlice.first < safeEnd && wordForSlice.last >= safeStart) ||
                                                                    (segForSlice != null && segForSlice.first < safeEnd && segForSlice.last >= safeStart) ||
                                                                    (activeAudioChar != null && activeAudioChar in safeStart..safeEnd)
                                                                )
                                                            val isSpeakingTranslation = audioState.activeChapterId == chItem.id &&
                                                                audioState.activeBilingualPhase == "TRANSLATION" &&
                                                                audioState.activeSegmentRange != null &&
                                                                audioState.activeSegmentRange.first < safeEnd &&
                                                                audioState.activeSegmentRange.last >= safeStart
                                                            val activeSelForCh = floatingMenuState
                                                                ?.takeIf { it.chapterIndex == chItem.chapterIndex }
                                                                ?.let { it.startOffset until it.endOffset }
                                                                ?: activeSelection
                                                                    ?.takeIf { it.chapterIndex == chItem.chapterIndex }
                                                                    ?.let { it.startOffset until it.endOffset }
                                                            Column(
                                                                verticalArrangement = Arrangement.spacedBy(6.dp),
                                                                modifier = Modifier
                                                                    .fillMaxWidth()
                                                                    .padding(horizontal = rowHorizontalPad, vertical = 4.dp)
                                                            ) {
                                                                ChapterSelectableTextBlock(
                                                                    text = sliceText,
                                                                    globalCharOffset = safeStart,
                                                                    highlights = chHighlights,
                                                                    headings = chHeadings,
                                                                    activeSelectionRange = activeSelForCh,
                                                                    activeSegmentRange = if (audioState.activeChapterId == chItem.id) {
                                                                        audioState.activeSegmentRange
                                                                    } else null,
                                                                    activeWordRange = if (audioState.activeChapterId == chItem.id) {
                                                                        audioState.activeWordRange
                                                                    } else null,
                                                                    preferences = preferences,
                                                                    hasOpenSelection = floatingMenuState != null || activeSelection != null,
                                                                    isReaderChromeHidden = isReaderChromeHidden,
                                                                    onShowCustomMenu = { rect, localS, localE ->
                                                                        val gS = (safeStart + localS).coerceIn(0, chText.length)
                                                                        val gE = (safeStart + localE).coerceIn(gS, chText.length)
                                                                        val sub = chText.substring(gS, gE)
                                                                        if (sub.isNotBlank()) {
                                                                            activeSelection = null
                                                                            floatingMenuState = FloatingSelectionMenuState(
                                                                                rect = rect,
                                                                                chapterIndex = chItem.chapterIndex,
                                                                                chapterText = chText,
                                                                                startOffset = gS,
                                                                                endOffset = gE,
                                                                                selectedText = sub
                                                                            )
                                                                        }
                                                                    },
                                                                    onClearSelection = {
                                                                        floatingMenuState = null
                                                                        activeSelection = null
                                                                    },
                                                                    onWordTapped = { localOffset ->
                                                                        val hasGlyphHit = localOffset >= 0
                                                                        val offset = if (hasGlyphHit) {
                                                                            (safeStart + localOffset).coerceIn(0, (chText.length - 1).coerceAtLeast(0))
                                                                        } else -1
                                                                        val hitHighlight = if (hasGlyphHit) {
                                                                            chHighlights.firstOrNull { hl ->
                                                                                offset in hl.startOffset until hl.endOffset
                                                                            }
                                                                        } else null
                                                                        when (
                                                                            resolveReaderTextTapOutcome(
                                                                                hasOpenSelection = floatingMenuState != null || activeSelection != null,
                                                                                autoHideTabsOnRead = preferences.autoHideTabsOnRead,
                                                                                isReaderChromeHidden = isReaderChromeHidden,
                                                                                tapWordQuickMenuEnabled = preferences.tapWordQuickMenuEnabled,
                                                                                hasHitHighlight = hitHighlight != null,
                                                                                hasHitWordOrGlyph = hasGlyphHit
                                                                            )
                                                                        ) {
                                                                            ReaderTextTapOutcome.DISMISS_SELECTION -> {
                                                                                floatingMenuState = null
                                                                                activeSelection = null
                                                                            }
                                                                            ReaderTextTapOutcome.REVEAL_CHROME -> {
                                                                                isReaderChromeHidden = false
                                                                            }
                                                                            ReaderTextTapOutcome.HIDE_CHROME -> {
                                                                                isReaderChromeHidden = true
                                                                            }
                                                                            ReaderTextTapOutcome.OPEN_HIGHLIGHT_OR_WORD_MENU -> {
                                                                                if (hitHighlight != null) {
                                                                                    val s = hitHighlight.startOffset.coerceIn(0, chText.length)
                                                                                    val e = hitHighlight.endOffset.coerceIn(s, chText.length)
                                                                                    if (e > s) {
                                                                                        activeSelection = ActiveTextSelection(
                                                                                            chapterIndex = chItem.chapterIndex,
                                                                                            chapterText = chText,
                                                                                            selectedText = chText.substring(s, e),
                                                                                            contextSentence = extractSentenceAround(chText, s),
                                                                                            startOffset = s,
                                                                                            endOffset = e,
                                                                                            anchorOffset = s,
                                                                                            scopeMode = SelectionScopeMode.SENTENCE
                                                                                        )
                                                                                    }
                                                                                } else if (hasGlyphHit) {
                                                                                    val sel = buildSelectionForScope(
                                                                                        chapterIndex = chItem.chapterIndex,
                                                                                        text = chText,
                                                                                        offset = offset,
                                                                                        mode = SelectionScopeMode.WORD
                                                                                    )
                                                                                    if (sel != null) {
                                                                                        activeSelection = sel
                                                                                    } else if (preferences.autoHideTabsOnRead) {
                                                                                        isReaderChromeHidden = !isReaderChromeHidden
                                                                                    }
                                                                                }
                                                                            }
                                                                            ReaderTextTapOutcome.NO_OP -> Unit
                                                                        }
                                                                    },
                                                                    onTtsTextLayoutUpdate = if (isSliceAudioActive) {
                                                                        { layout, coords, localDelta ->
                                                                            val newGlobalStart = safeStart + localDelta
                                                                            val newLen = layout?.layoutInput?.text?.length ?: 0
                                                                            val curChar = latestActiveAudioChar
                                                                            val newCoversChar = curChar != null && newLen > 0 &&
                                                                                curChar in newGlobalStart..(newGlobalStart + newLen)
                                                                            val existingLen = activeTtsTextLayout?.layoutInput?.text?.length ?: 0
                                                                            val existingCoversChar = curChar != null &&
                                                                                activeTtsLayoutChapterId == chItem.id &&
                                                                                activeTtsLayoutCoords?.isAttached == true &&
                                                                                existingLen > 0 &&
                                                                                curChar in activeTtsGlobalOffset..(activeTtsGlobalOffset + existingLen)
                                                                            if (newCoversChar || !existingCoversChar) {
                                                                                activeTtsMediaCoords = null
                                                                                activeTtsTextLayout = layout
                                                                                activeTtsLayoutCoords = coords
                                                                                activeTtsLayoutChapterId = chItem.id
                                                                                activeTtsGlobalOffset = newGlobalStart
                                                                            }
                                                                        }
                                                                    } else null
                                                                )
                                                                BilingualTranslatedBlockCard(
                                                                    translatedText = row.translatedText,
                                                                    targetLang = chItem.translatedLanguage?.takeIf { it.isNotBlank() }
                                                                        ?: preferences.translationTargetLang,
                                                                    isSpeakingTranslation = isSpeakingTranslation,
                                                                    showLanguageLabel = row.pairIndex == 0,
                                                                    preferences = preferences
                                                                )
                                                            }
                                                        }
                                                    }
                                                    is ContinuousReaderRow.MediaBlockRow -> {
                                                        val chItem = row.chapter
                                                        val chText = row.fullText
                                                        val b = row.block
                                                        val bStart = b.anchorCharStart.coerceIn(0, chText.length)
                                                        val bEnd = b.anchorCharEnd.coerceIn(bStart, chText.length)
                                                        val anchorSlice = if (bEnd > bStart) chText.substring(bStart, bEnd) else ""
                                                        val segRange = if (audioState.activeChapterId == chItem.id) audioState.activeSegmentRange else null
                                                        val wordRange = if (audioState.activeChapterId == chItem.id) audioState.activeWordRange else null
                                                        val segOverlaps = segRange != null && bEnd > bStart &&
                                                            segRange.first < bEnd && segRange.last >= bStart
                                                        val wordOverlaps = wordRange != null && bEnd > bStart &&
                                                            wordRange.first < bEnd && wordRange.last >= bStart
                                                        val isSpeakingThisBlock = segOverlaps || wordOverlaps
                                                        val ttsLayoutCb: ((TextLayoutResult?, LayoutCoordinates?, Int) -> Unit)? =
                                                            if (isSpeakingThisBlock) {
                                                                { layout, coords, globalOffset ->
                                                                    val newLen = layout?.layoutInput?.text?.length ?: 0
                                                                    val curChar = latestActiveAudioChar
                                                                    val newCoversChar = curChar != null && newLen > 0 &&
                                                                        curChar in globalOffset..(globalOffset + newLen)
                                                                    val existingLen = activeTtsTextLayout?.layoutInput?.text?.length ?: 0
                                                                    val existingCoversChar = curChar != null &&
                                                                        activeTtsLayoutChapterId == chItem.id &&
                                                                        activeTtsLayoutCoords?.isAttached == true &&
                                                                        existingLen > 0 &&
                                                                        curChar in activeTtsGlobalOffset..(activeTtsGlobalOffset + existingLen)
                                                                    if (newCoversChar || !existingCoversChar) {
                                                                        activeTtsMediaCoords = null
                                                                        activeTtsTextLayout = layout
                                                                        activeTtsLayoutCoords = coords
                                                                        activeTtsLayoutChapterId = chItem.id
                                                                        activeTtsGlobalOffset = globalOffset
                                                                    }
                                                                }
                                                            } else null
                                                        val ttsMediaCb: ((LayoutCoordinates?) -> Unit)? =
                                                            if (isSpeakingThisBlock) {
                                                                { coords ->
                                                                    activeTtsTextLayout = null
                                                                    activeTtsLayoutCoords = null
                                                                    activeTtsMediaCoords = coords
                                                                    activeTtsLayoutChapterId = chItem.id
                                                                }
                                                            } else null
                                                        Box(
                                                            modifier = Modifier
                                                                .fillMaxWidth()
                                                                .padding(horizontal = rowHorizontalPad, vertical = 4.dp)
                                                        ) {
                                                            if (b.type == ChapterMediaType.TABLE) {
                                                                ChapterMediaTableCard(
                                                                    block = b,
                                                                    anchorTextSlice = anchorSlice,
                                                                    anchorGlobalStart = bStart,
                                                                    activeSegmentRange = if (isSpeakingThisBlock) segRange else null,
                                                                    activeWordRange = if (isSpeakingThisBlock) wordRange else null,
                                                                    isTtsActive = isSpeakingThisBlock,
                                                                    onListen = { onListenChapterMedia(chItem.id, b.id) },
                                                                    onTtsTextLayoutUpdate = ttsLayoutCb,
                                                                    onTtsMediaCoordsUpdate = ttsMediaCb
                                                                )
                                                            } else {
                                                                ChapterMediaImageCard(
                                                                    block = b,
                                                                    anchorTextSlice = anchorSlice,
                                                                    anchorGlobalStart = bStart,
                                                                    activeSegmentRange = if (isSpeakingThisBlock) segRange else null,
                                                                    activeWordRange = if (isSpeakingThisBlock) wordRange else null,
                                                                    isTtsActive = isSpeakingThisBlock,
                                                                    isDescribing = describingMediaId == b.id,
                                                                    onDescribeWithAi = { onDescribeChapterMedia(chItem.id, b.id) },
                                                                    onListen = { onListenChapterMedia(chItem.id, b.id) },
                                                                    onTtsTextLayoutUpdate = ttsLayoutCb,
                                                                    onTtsMediaCoordsUpdate = ttsMediaCb
                                                                )
                                                            }
                                                        }
                                                    }
                                                    is ContinuousReaderRow.Divider -> {
                                                        HorizontalDivider(
                                                            color = theme.outline.copy(alpha = 0.2f),
                                                            modifier = Modifier.padding(top = 12.dp, bottom = 6.dp)
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxWidth()
                                            .onGloballyPositioned { coords ->
                                                if (coords.isAttached) {
                                                    readingViewportTopInRoot = coords.positionInRoot().y
                                                    readingViewportHeightPx = coords.size.height.toFloat()
                                                }
                                            },
                                        contentAlignment = Alignment.TopCenter
                                    ) {
                                        Column(
                                            modifier = Modifier
                                                .widthIn(max = 720.dp)
                                                .fillMaxSize()
                                                .verticalScroll(scrollState)
                                                .padding(
                                                    horizontal = if (isCompactFocus) 8.dp else 14.dp,
                                                    vertical = 14.dp
                                                )
                                        ) {
                                            ReaderLayoutChapterFrame(
                                                layoutStyle = layoutStyle,
                                                showPageFrame = preferences.showPageFrame
                                            ) {
                                                Column(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(
                                                            horizontal = if (isCompactFocus) 10.dp else preferences.horizontalPaddingDp.dp,
                                                            vertical = 20.dp
                                                        )
                                                ) {
                                                    val isTranslatedCurrent = isTranslatedOnlyCurrent
                                                    val cleanDisplayTitle = remember(currentChapter.id, currentChapter.title) {
                                                        cleanChapterDisplayTitle(currentChapter.title)
                                                    }
                                                    val bodyStartOffset = remember(currentChapter.id, currentChapter.title, displayedText, isTranslatedCurrent) {
                                                        if (isTranslatedCurrent) 0
                                                        else computeLeadingDuplicateTitleEndOffset(currentChapter.title, displayedText)
                                                    }
                                                    ReaderChapterDistinctHeader(
                                                        chapterNumber = currentChapterListIdx + 1,
                                                        totalChapters = chapters.size,
                                                        title = cleanDisplayTitle,
                                                        fontFamily = preferences.fontOption.fontFamily,
                                                        fontSizeSp = preferences.fontSizeSp,
                                                        isRepairingReflow = isRepairingReflow,
                                                        showRepairChip = true,
                                                        onRepairWithAi = onRepairReflowWithAi,
                                                        onBookmark = {
                                                            onAddBookmark(
                                                                cleanDisplayTitle,
                                                                displayedText.drop(bodyStartOffset).take(120),
                                                                bodyStartOffset,
                                                                currentChapter.chapterIndex
                                                            )
                                                        }
                                                    )
                                                    Spacer(modifier = Modifier.height(16.dp))
                                                    val chapterHighlights = if (isTranslatedOnlyCurrent) emptyList() else highlights
                                                    val chHeadings = remember(currentChapter.id, currentChapter.headingsJson, isTranslatedCurrent) {
                                                        if (isTranslatedCurrent) emptyList() else parseChapterHeadingsJson(currentChapter.headingsJson)
                                                    }
                                                    val chMedia = remember(currentChapter.id, currentChapter.mediaBlocksJson, isTranslatedCurrent) {
                                                        if (isTranslatedCurrent) emptyList() else parseChapterMediaBlocksJson(currentChapter.mediaBlocksJson)
                                                    }
                                                    val activeSelRange = floatingMenuState
                                                        ?.takeIf { it.chapterIndex == currentChapter.chapterIndex }
                                                        ?.let { it.startOffset until it.endOffset }
                                                        ?: activeSelection
                                                            ?.takeIf { it.chapterIndex == currentChapter.chapterIndex }
                                                            ?.let { it.startOffset until it.endOffset }
                                                    val activeSegForCh = if (audioState.activeChapterId == currentChapter.id) {
                                                        audioState.activeSegmentRange
                                                    } else null
                                                    val activeWordForCh = if (audioState.activeChapterId == currentChapter.id) {
                                                        audioState.activeWordRange
                                                    } else null
                                                    val onCustomMenuChapter: (Rect, Int, Int) -> Unit = { rect, sOff, eOff ->
                                                        val safeS = sOff.coerceIn(0, displayedText.length)
                                                        val safeE = eOff.coerceIn(safeS, displayedText.length)
                                                        val sub = displayedText.substring(safeS, safeE)
                                                        if (sub.isNotBlank()) {
                                                            activeSelection = null
                                                            floatingMenuState = FloatingSelectionMenuState(
                                                                rect = rect,
                                                                chapterIndex = currentChapter.chapterIndex,
                                                                chapterText = displayedText,
                                                                startOffset = safeS,
                                                                endOffset = safeE,
                                                                selectedText = sub
                                                            )
                                                        }
                                                    }
                                                    val onWordTappedChapter: (Int) -> Unit = { offset ->
                                                        val hasGlyphHit = offset >= 0
                                                        val hitHighlight = if (hasGlyphHit) {
                                                            chapterHighlights.firstOrNull { hl ->
                                                                offset in hl.startOffset until hl.endOffset
                                                            }
                                                        } else null
                                                        when (
                                                            resolveReaderTextTapOutcome(
                                                                hasOpenSelection = floatingMenuState != null || activeSelection != null,
                                                                autoHideTabsOnRead = preferences.autoHideTabsOnRead,
                                                                isReaderChromeHidden = isReaderChromeHidden,
                                                                tapWordQuickMenuEnabled = preferences.tapWordQuickMenuEnabled,
                                                                hasHitHighlight = hitHighlight != null,
                                                                hasHitWordOrGlyph = hasGlyphHit
                                                            )
                                                        ) {
                                                            ReaderTextTapOutcome.DISMISS_SELECTION -> {
                                                                floatingMenuState = null
                                                                activeSelection = null
                                                            }
                                                            ReaderTextTapOutcome.REVEAL_CHROME -> {
                                                                isReaderChromeHidden = false
                                                            }
                                                            ReaderTextTapOutcome.HIDE_CHROME -> {
                                                                isReaderChromeHidden = true
                                                            }
                                                            ReaderTextTapOutcome.OPEN_HIGHLIGHT_OR_WORD_MENU -> {
                                                                if (hitHighlight != null) {
                                                                    val s = hitHighlight.startOffset.coerceIn(0, displayedText.length)
                                                                    val e = hitHighlight.endOffset.coerceIn(s, displayedText.length)
                                                                    if (e > s) {
                                                                        activeSelection = ActiveTextSelection(
                                                                            chapterIndex = currentChapter.chapterIndex,
                                                                            chapterText = displayedText,
                                                                            selectedText = displayedText.substring(s, e),
                                                                            contextSentence = extractSentenceAround(displayedText, s),
                                                                            startOffset = s,
                                                                            endOffset = e,
                                                                            anchorOffset = s,
                                                                            scopeMode = SelectionScopeMode.SENTENCE
                                                                        )
                                                                    }
                                                                } else if (hasGlyphHit) {
                                                                    val sel = buildSelectionForScope(
                                                                        chapterIndex = currentChapter.chapterIndex,
                                                                        text = displayedText,
                                                                        offset = offset,
                                                                        mode = SelectionScopeMode.WORD
                                                                    )
                                                                    if (sel != null) {
                                                                        activeSelection = sel
                                                                    } else if (preferences.autoHideTabsOnRead) {
                                                                        isReaderChromeHidden = !isReaderChromeHidden
                                                                    }
                                                                }
                                                            }
                                                            ReaderTextTapOutcome.NO_OP -> Unit
                                                        }
                                                    }
                                                    val onTtsLayoutCh: ((TextLayoutResult?, LayoutCoordinates?, Int) -> Unit)? =
                                                        if (audioState.activeChapterId == currentChapter.id) {
                                                            { layout, coords, globalOffset ->
                                                                val newLen = layout?.layoutInput?.text?.length ?: 0
                                                                val curChar = latestActiveAudioChar
                                                                val newCoversChar = curChar != null && newLen > 0 &&
                                                                    curChar in globalOffset..(globalOffset + newLen)
                                                                val existingLen = activeTtsTextLayout?.layoutInput?.text?.length ?: 0
                                                                val existingCoversChar = curChar != null &&
                                                                    activeTtsLayoutChapterId == currentChapter.id &&
                                                                    activeTtsLayoutCoords?.isAttached == true &&
                                                                    existingLen > 0 &&
                                                                    curChar in activeTtsGlobalOffset..(activeTtsGlobalOffset + existingLen)
                                                                if (newCoversChar || !existingCoversChar) {
                                                                    activeTtsMediaCoords = null
                                                                    activeTtsTextLayout = layout
                                                                    activeTtsLayoutCoords = coords
                                                                    activeTtsLayoutChapterId = currentChapter.id
                                                                    activeTtsGlobalOffset = globalOffset
                                                                }
                                                            }
                                                        } else null
                                                    val onTtsMediaCh: ((LayoutCoordinates?) -> Unit)? =
                                                        if (audioState.activeChapterId == currentChapter.id) {
                                                            { coords ->
                                                                activeTtsTextLayout = null
                                                                activeTtsLayoutCoords = null
                                                                activeTtsMediaCoords = coords
                                                                activeTtsLayoutChapterId = currentChapter.id
                                                            }
                                                        } else null
                                                    if (isBilingualCurrent) {
                                                        BilingualChapterBody(
                                                            originalText = currentChapter.contentText,
                                                            translatedText = currentTranslatedText,
                                                            targetLang = currentChapter.translatedLanguage?.takeIf { it.isNotBlank() }
                                                                ?: preferences.translationTargetLang,
                                                            bodyStartOffset = bodyStartOffset,
                                                            highlights = chapterHighlights,
                                                            headings = chHeadings,
                                                            mediaBlocks = chMedia,
                                                            describingMediaId = describingMediaId,
                                                            activeSelectionRange = activeSelRange,
                                                            activeSegmentRange = activeSegForCh,
                                                            activeWordRange = activeWordForCh,
                                                            activeBilingualPhase = if (audioState.activeChapterId == currentChapter.id) {
                                                                audioState.activeBilingualPhase
                                                            } else null,
                                                            activeTranslatedSnippet = if (audioState.activeChapterId == currentChapter.id) {
                                                                audioState.activeTranslatedSnippet
                                                            } else null,
                                                            activeTranslatedWordRange = if (audioState.activeChapterId == currentChapter.id) {
                                                                audioState.activeTranslatedWordRange
                                                            } else null,
                                                            preferences = preferences,
                                                            hasOpenSelection = floatingMenuState != null || activeSelection != null,
                                                            isReaderChromeHidden = isReaderChromeHidden,
                                                            onShowCustomMenu = onCustomMenuChapter,
                                                            onClearSelection = {
                                                                floatingMenuState = null
                                                                activeSelection = null
                                                            },
                                                            onWordTapped = onWordTappedChapter,
                                                            onDescribeMedia = { mediaId ->
                                                                onDescribeChapterMedia(currentChapter.id, mediaId)
                                                            },
                                                            onListenMedia = { mediaId ->
                                                                onListenChapterMedia(currentChapter.id, mediaId)
                                                            },
                                                            onTtsTextLayoutUpdate = onTtsLayoutCh,
                                                            onTtsMediaCoordsUpdate = onTtsMediaCh
                                                        )
                                                    } else {
                                                        ChapterBodyWithMedia(
                                                            text = displayedText,
                                                            bodyStartOffset = bodyStartOffset,
                                                            highlights = chapterHighlights,
                                                            headings = chHeadings,
                                                            mediaBlocks = chMedia,
                                                            describingMediaId = describingMediaId,
                                                            activeSelectionRange = activeSelRange,
                                                            activeSegmentRange = activeSegForCh,
                                                            activeWordRange = activeWordForCh,
                                                            preferences = preferences,
                                                            hasOpenSelection = floatingMenuState != null || activeSelection != null,
                                                            isReaderChromeHidden = isReaderChromeHidden,
                                                            onShowCustomMenu = onCustomMenuChapter,
                                                            onClearSelection = {
                                                                floatingMenuState = null
                                                                activeSelection = null
                                                            },
                                                            onWordTapped = onWordTappedChapter,
                                                            onDescribeMedia = { mediaId ->
                                                                onDescribeChapterMedia(currentChapter.id, mediaId)
                                                            },
                                                            onListenMedia = { mediaId ->
                                                                onListenChapterMedia(currentChapter.id, mediaId)
                                                            },
                                                            onTtsTextLayoutUpdate = onTtsLayoutCh,
                                                            onTtsMediaCoordsUpdate = onTtsMediaCh
                                                        )
                                                    }
                                                    Spacer(modifier = Modifier.height(28.dp))
                                                    val prevChapter = chapters.getOrNull(currentChapterListIdx - 1)
                                                    val nextChapter = chapters.getOrNull(currentChapterListIdx + 1)
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        OutlinedButton(
                                                            onClick = { prevChapter?.let { onSelectChapter(it.chapterIndex) } },
                                                            enabled = prevChapter != null,
                                                            shape = RoundedCornerShape(14.dp)
                                                        ) {
                                                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                                                            Spacer(modifier = Modifier.width(6.dp))
                                                            Text("Anterior")
                                                        }
                                                        Button(
                                                            onClick = { nextChapter?.let { onSelectChapter(it.chapterIndex) } },
                                                            enabled = nextChapter != null,
                                                            shape = RoundedCornerShape(14.dp)
                                                        ) {
                                                            Text("Próximo Capítulo")
                                                            Spacer(modifier = Modifier.width(6.dp))
                                                            Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
                                                        }
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(16.dp))
                                        }
                                    }
                                }
                            }
                        }

                        ReaderInnerTab.SEARCH -> {
                            ReaderSearchTab(
                                bookTitle = book.title,
                                searchQuery = bookSearchQuery,
                                searchResults = bookSearchResults,
                                dictionaryState = dictionaryState,
                                onSearchQueryChange = onBookSearchQueryChange,
                                onSelectMatch = { match ->
                                    suppressPositionSyncUntilMs = System.currentTimeMillis() + 1400L
                                    onSelectSearchMatch(match)
                                    activeInnerTab = ReaderInnerTab.READ
                                    if (isContinuousMode && continuousRows.isNotEmpty()) {
                                        val targetRowIdx = findContinuousRowIndexForChapter(
                                            rows = continuousRows,
                                            chapterIndex = match.chapterIndex,
                                            charOffset = match.matchOffset
                                        ).coerceIn(0, continuousRows.lastIndex)
                                        scope.launch {
                                            runCatching { lazyListState.scrollToItem(targetRowIdx) }
                                        }
                                    }
                                },
                                onLookupTermWithGemini = { term ->
                                    onLookupDictionary(term, "")
                                },
                                onTranslateTermDirect = { term ->
                                    onTranslateSelectionInline(term, preferences.translationTargetLang)
                                }
                            )
                        }

                        ReaderInnerTab.GEMINI -> {
                            ReaderGeminiTab(
                                bookTitle = book.title,
                                chapter = displayChapter,
                                chatMessages = geminiChatMessages,
                                smartInsightState = smartInsightState,
                                translationState = translationState,
                                selectedTargetLang = preferences.translationTargetLang,
                                showTranslated = showTranslatedChapter,
                                aiSettings = preferences.aiSettings,
                                preferredTranslatorEngine = preferences.preferredTranslatorEngine,
                                onSelectAiProvider = onSelectAiProvider,
                                onSelectAiModel = onSelectAiModel,
                                onSaveAiApiKey = onSaveAiApiKey,
                                onSelectActiveGeminiApiKey = onSelectActiveGeminiApiKey,
                                onPreferredTranslatorEngineChange = onPreferredTranslatorEngineChange,
                                onOpenAiSettings = onOpenAiSettings,
                                onSendMessage = onSendGeminiMessage,
                                onRegenerateMessage = onRegenerateGeminiMessage,
                                onClearChat = onClearGeminiChat,
                                onAnalyzeChapter = onAnalyzeChapter,
                                onSaveSmartBookmark = onSaveSmartBookmark,
                                onTranslateChapter = onTranslateChapter,
                                onToggleTranslatedView = { show ->
                                    onToggleTranslatedView(show)
                                    activeInnerTab = ReaderInnerTab.READ
                                },
                                translationDisplayMode = resolvedDisplayMode,
                                onSelectTranslationDisplayMode = { mode ->
                                    onTranslationDisplayModeChange(mode)
                                    activeInnerTab = ReaderInnerTab.READ
                                },
                                isAiAudioPlaying = notesAudioState.isActive && notesAudioState.isPlaying,
                                activeAiAudioText = notesAudioState.currentText,
                                onListenAiResponse = onListenNoteText,
                                onStopAiAudio = onStopNotesAudio,
                                onSaveResponseAsNote = { questionPrompt, answerText ->
                                    val firstLine = displayChapter.contentText
                                        .lineSequence()
                                        .firstOrNull { it.isNotBlank() }
                                        ?.trim()
                                        ?.take(80)
                                        .orEmpty()
                                    val startOff = if (firstLine.isNotEmpty()) {
                                        displayChapter.contentText.indexOf(firstLine).coerceAtLeast(0)
                                    } else 0
                                    val endOff = if (firstLine.isNotEmpty()) {
                                        (startOff + firstLine.length).coerceAtMost(displayChapter.contentText.length)
                                    } else 0
                                    val noteBody = buildString {
                                        if (questionPrompt.isNotBlank()) {
                                            append("Pergunta: ").append(questionPrompt.trim()).append("\n\n")
                                        }
                                        append(answerText.trim())
                                    }
                                    onSaveHighlight(
                                        startOff,
                                        endOff,
                                        firstLine.ifBlank { displayChapter.title },
                                        noteBody,
                                        HighlightInkColor.SKY.key,
                                        HighlightMarkStyle.BRACKET_SIDE,
                                        displayChapter.chapterIndex
                                    )
                                }
                            )
                        }

                        ReaderInnerTab.DEFINITIONS -> {
                            ReaderDefinitionsTab(
                                preferences = preferences,
                                audioState = audioState,
                                activeBookCoverHex = book.coverColorHex,
                                sleepTimerState = sleepTimerState,
                                isAutoScrolling = isAutoScrolling,
                                onToggleAutoScroll = { isAutoScrolling = it },
                                onAutoScrollSpeedChange = onAutoScrollSpeedChange,
                                onReadingModeChange = onReadingModeChange,
                                onReaderLayoutStyleChange = onReaderLayoutStyleChange,
                                onAppTabPositionChange = onAppTabPositionChange,
                                onAppIconPackChange = onAppIconPackChange,
                                onAppBrandIconStyleChange = onAppBrandIconStyleChange,
                                onAutoHideTabsOnReadChange = onAutoHideTabsOnReadChange,
                                onTapWordQuickMenuChange = onTapWordQuickMenuChange,
                                onShowPageFrameChange = onShowPageFrameChange,
                                onKeepScreenOnWhileReadingChange = onKeepScreenOnWhileReadingChange,
                                onTextAlignChange = onTextAlignChange,
                                onSelectTheme = onSelectTheme,
                                onSelectAccentColor = onSelectAccentColor,
                                onDefaultHighlightStyleChange = onDefaultHighlightStyleChange,
                                onHighlightOpacityChange = onHighlightOpacityChange,
                                onAddCustomHighlightColor = onAddCustomHighlightColor,
                                onRemoveCustomHighlightColor = onRemoveCustomHighlightColor,
                                onSelectFont = onSelectFont,
                                onFontSizeChange = onFontSizeChange,
                                onLineHeightChange = onLineHeightChange,
                                onLetterSpacingChange = onLetterSpacingChange,
                                onParagraphSpacingChange = onParagraphSpacingChange,
                                onHorizontalPaddingChange = onHorizontalPaddingChange,
                                onBoldTextChange = onBoldTextChange,
                                onHyphenationChange = onHyphenationChange,
                                onAudioNarrationModeChange = onAudioNarrationModeChange,
                                onTranslationLangChange = onTranslationLangChange,
                                translationVoiceActions = translationVoiceActions,
                                onSwitchTtsEngine = onSwitchTtsEngine,
                                onSpeechRateChange = onSpeechRateChange,
                                onPitchChange = onPitchChange,
                                onTtsNotificationChange = onTtsNotificationChange,
                                onTtsReadFiguresAndTablesChange = onTtsReadFiguresAndTablesChange,
                                onUpsertPronunciationRule = onUpsertPronunciationRule,
                                onRemovePronunciationRule = onRemovePronunciationRule,
                                onPreviewPronunciation = onPreviewPronunciation,
                                onStartSleepMinutes = onStartSleepMinutes,
                                onStartSleepChapters = onStartSleepChapters,
                                onCancelSleepTimer = onCancelSleepTimer,
                                onOpenBatchDownloadSheet = { showBatchDownloadSheet = true }
                            )
                        }
                    }

                    if (
                        activeInnerTab == ReaderInnerTab.READ &&
                        !preferences.audiobookPlayerMode &&
                        !isAudiobookFullActive &&
                        !(book.format == "PDF" && !book.pdfReflowEnabled) &&
                        (!isReaderChromeHidden || activeSelection != null)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(34.dp)
                                .align(Alignment.BottomCenter)
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            Color.Transparent,
                                            theme.background.copy(alpha = 0.92f)
                                        )
                                    )
                                )
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = activeInnerTab == ReaderInnerTab.READ &&
                            !preferences.audiobookPlayerMode &&
                            !isAudiobookFullActive &&
                            showNarrationPillTransient &&
                            narrationReturnDirection != null,
                        enter = fadeIn(),
                        exit = fadeOut(),
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .then(if (isReaderChromeHidden && !hasOuterBottomBar) Modifier.navigationBarsPadding() else Modifier)
                            .padding(end = 12.dp, bottom = 10.dp)
                    ) {
                        val targetAudioCh = chapters.firstOrNull { it.id == audioState.activeChapterId }
                        val targetAudioOffset = (audioState.activeWordRange ?: audioState.activeSegmentRange)?.first?.coerceAtLeast(0) ?: 0
                        val directionIcon = if (narrationReturnDirection == NarrationReturnDirection.UP) {
                            Icons.Rounded.ArrowUpward
                        } else {
                            Icons.Rounded.ArrowDownward
                        }
                        Surface(
                            color = theme.glassSurfaceStrong.copy(alpha = 0.90f),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.45f)),
                            shadowElevation = 6.dp,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                                    modifier = Modifier
                                        .clickable {
                                            if (targetAudioCh != null) {
                                                userBrowsingAwayFromTts = false
                                                narrationPillDismissed = false
                                                showNarrationPillTransient = false
                                                suppressPositionSyncUntilMs = System.currentTimeMillis() + 1400L
                                                onJumpToLocation(targetAudioCh.chapterIndex, targetAudioOffset)
                                                if (isPdfNormalMode) {
                                                    val targetPage = (targetAudioCh.pdfPageIndex.takeIf { it >= 0 } ?: targetAudioCh.chapterIndex)
                                                        .coerceAtLeast(0)
                                                    pdfCurrentPageIdx = targetPage
                                                    pdfNarrationJumpTick++
                                                } else if (isContinuousMode && continuousRows.isNotEmpty()) {
                                                    val targetRowIdx = findContinuousRowIndexForAudio(
                                                        rows = continuousRows,
                                                        chapterId = targetAudioCh.id,
                                                        audioCharOffset = targetAudioOffset
                                                    ).coerceIn(0, continuousRows.lastIndex)
                                                    scope.launch {
                                                        runCatching { lazyListState.animateScrollToItem(targetRowIdx) }
                                                    }
                                                } else if (!isPdfNormalMode && targetAudioCh.id == currentChapter.id && scrollState.maxValue > 0) {
                                                    val frac = (targetAudioOffset.toFloat() / targetAudioCh.contentText.length.coerceAtLeast(1).toFloat())
                                                        .coerceIn(0f, 1f)
                                                    scope.launch {
                                                        scrollState.animateScrollTo((scrollState.maxValue * frac).roundToInt())
                                                    }
                                                }
                                            }
                                        }
                                        .padding(start = 12.dp, end = 6.dp, top = 10.dp, bottom = 10.dp)
                                        .testTag("return_to_narration_btn")
                                ) {
                                    Icon(
                                        directionIcon,
                                        contentDescription = "Voltar ao trecho narrado",
                                        tint = theme.primary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Icon(
                                        Icons.Rounded.GraphicEq,
                                        contentDescription = null,
                                        tint = theme.primary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                    Text(
                                        text = "Narração",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = theme.onSurface,
                                        maxLines = 1
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .clickable {
                                            narrationPillDismissed = true
                                            showNarrationPillTransient = false
                                        }
                                        .padding(start = 4.dp, end = 10.dp, top = 12.dp, bottom = 12.dp)
                                        .testTag("dismiss_narration_pill_btn")
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Ocultar atalho de narração",
                                        tint = theme.onSurfaceVariant,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = activeInnerTab == ReaderInnerTab.READ && (!isReaderChromeHidden || activeSelection != null),
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(if (!hasOuterBottomBar) Modifier.navigationBarsPadding() else Modifier)
                    ) {
                        activeSelection?.let { sel ->
                            val overlapping = remember(sel, highlightsByChapter) {
                                highlightsByChapter[sel.chapterIndex].orEmpty().filter { hl ->
                                    hl.startOffset < sel.endOffset && hl.endOffset > sel.startOffset
                                }
                            }
                            InReaderSelectionPanel(
                                selectedText = sel.selectedText,
                                contextSentence = sel.contextSentence,
                                scopeMode = sel.scopeMode,
                                initialShowDictionary = sel.openDictionaryImmediately,
                                overlappingHighlights = overlapping,
                                defaultMarkStyle = preferences.defaultHighlightStyle,
                                customColors = preferences.customHighlightColors,
                                markStyleForId = { preferences.markStyleFor(it) },
                                dictionaryState = dictionaryState,
                                preferredDictionarySource = preferences.preferredDictionarySource,
                                onChangeScope = { newMode ->
                                    val updated = buildSelectionForScope(
                                        chapterIndex = sel.chapterIndex,
                                        text = sel.chapterText,
                                        offset = sel.anchorOffset,
                                        mode = newMode
                                    )
                                    if (updated != null) activeSelection = updated
                                },
                                onExpandWordDelta = { delta ->
                                    activeSelection = expandSelectionByWords(sel.chapterText, sel, delta)
                                },
                                onLookupDictionary = {
                                    onLookupDictionary(sel.selectedText, sel.contextSentence)
                                },
                                onLookupDictionaryWithSource = { src ->
                                    onLookupDictionaryWithSource(sel.selectedText, sel.contextSentence, src)
                                },
                                onTranslateSelection = {
                                    onTranslateSelectionInline(sel.selectedText, preferences.translationTargetLang)
                                },
                                onSearchInBook = {
                                    onBookSearchQueryChange(sel.selectedText)
                                    activeSelection = null
                                    activeInnerTab = ReaderInnerTab.SEARCH
                                },
                                onGoogleSearch = {
                                    googleSearchQuery = sel.selectedText
                                },
                                onListenFromHere = {
                                    onListenFromHereOffset(sel.startOffset, sel.chapterIndex)
                                },
                                onRepeatParagraphHere = {
                                    val ch = chapters.firstOrNull { it.chapterIndex == sel.chapterIndex }
                                    val isTrans = ch != null && sel.chapterText != ch.contentText && sel.chapterText == ch.translatedText
                                    paragraphRepeatActions.onRepeatFromSelection(
                                        sel.chapterIndex,
                                        sel.startOffset,
                                        sel.endOffset,
                                        isTrans
                                    )
                                },
                                onSaveToVocab = {
                                    val maybeTranslation = (dictionaryState as? AiTaskState.Success)
                                        ?.data?.takeIf { it.term.equals(sel.selectedText, ignoreCase = true) }
                                        ?.translation.orEmpty()
                                    onSaveToVocab(
                                        sel.selectedText,
                                        maybeTranslation,
                                        sel.contextSentence,
                                        sel.chapterIndex
                                    )
                                },
                                onExplainGrammar = {
                                    onExplainGrammarInStudio(sel.selectedText, sel.contextSentence)
                                },
                                onEditPronunciation = {
                                    pronunciationTargetWord = sel.selectedText
                                },
                                onEditSelectedText = {
                                    val ch = chapters.firstOrNull { it.chapterIndex == sel.chapterIndex }
                                    val isTrans = ch != null && sel.chapterText != ch.contentText && sel.chapterText == ch.translatedText
                                    editTextTarget = ChapterTextEditTarget(
                                        chapterIndex = sel.chapterIndex,
                                        startOffset = sel.startOffset,
                                        endOffset = sel.endOffset,
                                        originalText = sel.selectedText,
                                        isTranslatedText = isTrans
                                    )
                                },
                                onSkipWordForTts = {
                                    onSkipWordForTts(sel.selectedText)
                                    activeSelection = null
                                },
                                onRemoveSelectedText = {
                                    val ch = chapters.firstOrNull { it.chapterIndex == sel.chapterIndex }
                                    val isTrans = ch != null && sel.chapterText != ch.contentText && sel.chapterText == ch.translatedText
                                    removeTextTarget = ChapterTextEditTarget(
                                        chapterIndex = sel.chapterIndex,
                                        startOffset = sel.startOffset,
                                        endOffset = sel.endOffset,
                                        originalText = sel.selectedText,
                                        isTranslatedText = isTrans
                                    )
                                    activeSelection = null
                                },
                                onCopySelectedText = {
                                    clipboardManager.setText(AnnotatedString(sel.selectedText))
                                },
                                onListenNoteText = onListenNoteText,
                                onAddBookmarkHere = {
                                    onAddBookmark(sel.selectedText.take(60), sel.contextSentence, sel.startOffset, sel.chapterIndex)
                                },
                                onSaveHighlight = { note, colorKey, markStyle ->
                                    onSaveHighlight(
                                        sel.startOffset,
                                        sel.endOffset,
                                        sel.selectedText,
                                        note,
                                        colorKey,
                                        markStyle,
                                        sel.chapterIndex
                                    )
                                },
                                onUpdateHighlight = { hlId, note, colorKey, markStyle ->
                                    onUpdateExistingHighlight(
                                        hlId,
                                        note,
                                        colorKey,
                                        markStyle,
                                        sel.startOffset,
                                        sel.endOffset,
                                        sel.selectedText
                                    )
                                },
                                onRemoveHighlights = {
                                    onRemoveHighlightsInRange(sel.chapterIndex, sel.startOffset, sel.endOffset)
                                },
                                onDismiss = { activeSelection = null }
                            )
                        }
                        AnimatedVisibility(visible = notesAudioState.isActive) {
                            NotesAudioMiniBar(
                                state = notesAudioState,
                                onTogglePlayPause = onToggleNotesAudioPlayPause,
                                onPrev = { onSkipNoteAudio(-1) },
                                onNext = { onSkipNoteAudio(1) },
                                onOpenVoiceSynthesis = { showVoiceSynthesisSheet = true },
                                onClose = onStopNotesAudio
                            )
                        }
                        if (!preferences.audiobookPlayerMode) {
                            val dockVoiceChipLabel = remember(
                                preferences.ttsUseMicrosoftOnline,
                                preferences.ttsOnlineBackend,
                                preferences.msNarrationVoiceShortName,
                                audioState.availableMsVoices
                            ) {
                                when {
                                    preferences.ttsUseMicrosoftOnline -> {
                                        val fallbackName = if (preferences.ttsOnlineBackend == "MICROSOFT") "MS Sync" else "Rust"
                                        audioState.availableMsVoices.firstOrNull {
                                            it.shortName == preferences.msNarrationVoiceShortName
                                        }?.displayName?.substringBefore(' ')?.take(9) ?: fallbackName
                                    }
                                    else -> "Voz"
                                }
                            }
                            AudiobookAndProgressDock(
                                chapter = playerChapter,
                                chapterIndex = playerChapter.chapterIndex,
                                totalChapters = chapters.size,
                                chapterScrollFraction = chapterScrollFraction,
                                bookProgressFraction = bookProgressFraction,
                                remainingChapterSec = remainingChapterSec,
                                remainingBookSec = remainingBookTtsSec,
                                elapsedBeforeChapterSec = elapsedBeforeChapterTtsSec,
                                bookTotalSec = totalBookTtsSec,
                                layoutStyle = layoutStyle,
                                audioState = audioState,
                                sleepTimerState = sleepTimerState,
                                batchDownloadState = batchDownloadState,
                                voiceChipLabel = dockVoiceChipLabel,
                                speechRate = preferences.ttsSpeechRate,
                                onOpenVoiceSynthesis = { showVoiceSynthesisSheet = true },
                                onSeekFraction = { frac ->
                                    val isThisChapterAudio = audioState.activeChapterId == playerChapter.id &&
                                        (audioState.isPlaying || audioState.totalSegments > 0)
                                    if (isThisChapterAudio) {
                                        userBrowsingAwayFromTts = false
                                        onSeekAudioFraction(frac)
                                    } else if (isContinuousMode && continuousRows.isNotEmpty()) {
                                        val targetIdx = (frac * continuousRows.lastIndex.coerceAtLeast(0))
                                            .roundToInt()
                                            .coerceIn(0, continuousRows.lastIndex)
                                        scope.launch {
                                            runCatching { lazyListState.animateScrollToItem(targetIdx) }
                                        }
                                    } else if (scrollState.maxValue > 0) {
                                        scope.launch {
                                            scrollState.animateScrollTo((scrollState.maxValue * frac).roundToInt())
                                        }
                                    }
                                },
                                onTogglePlayPause = {
                                    val resumeOffset = when {
                                        audioState.isPlaying || audioState.activeChapterId == playerChapter.id -> 0
                                        playerChapter.chapterIndex == book.currentChapterIndex && book.currentCharOffset > 60 -> book.currentCharOffset
                                        latestCharOffset > 60 -> latestCharOffset
                                        else -> 0
                                    }
                                    onTogglePlayPause(resumeOffset, playerChapter.chapterIndex)
                                },
                                onSkipPrev = {
                                    userBrowsingAwayFromTts = false
                                    onSkipSegment(-1)
                                },
                                onSkipNext = {
                                    userBrowsingAwayFromTts = false
                                    onSkipSegment(1)
                                },
                                onOpenSleepTimer = { showSleepTimerSheet = true },
                                onOpenDownloadSheet = { showBatchDownloadSheet = true },
                                onCycleRate = onCycleSpeechRate,
                                repeatState = chapterRepeatActions.state,
                                paragraphRepeatState = paragraphRepeatActions.state,
                                onOpenRepeatSheet = { showChapterRepeatSheet = true }
                            )
                        }
                    }
                }
            }

            if (isAutoScrolling && activeInnerTab == ReaderInnerTab.READ) {
                Surface(
                    onClick = { isAutoScrolling = false },
                    color = theme.primaryContainer.copy(alpha = 0.9f),
                    shape = CircleShape,
                    shadowElevation = 6.dp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(top = 10.dp, start = 12.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Rounded.KeyboardDoubleArrowDown,
                            contentDescription = null,
                            tint = theme.onPrimaryContainer,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "Parar Autoscroll",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = theme.onPrimaryContainer
                        )
                    }
                }
            } else if (audioState.isPlaying && activeInnerTab == ReaderInnerTab.READ && !isTtsFocusLockActive) {
                Surface(
                    onClick = onEnterTtsFocusLock,
                    color = theme.glassSurfaceStrong.copy(alpha = 0.84f),
                    shape = CircleShape,
                    border = BorderStroke(0.8.dp, theme.primary.copy(alpha = 0.45f)),
                    shadowElevation = 4.dp,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(top = 10.dp, start = 12.dp)
                        .testTag("enter_tts_focus_lock_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = "Ativar Modo Foco",
                            tint = theme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Text(
                            text = "Modo Foco",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = theme.onSurface
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = isReaderChromeHidden && !isAudiobookFullActive && activeInnerTab == ReaderInnerTab.READ,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 8.dp, end = 10.dp)
            ) {
                var showFloatingReaderMenu by remember { mutableStateOf(false) }
                Box {
                    Surface(
                        onClick = { showFloatingReaderMenu = true },
                        color = theme.glassSurfaceStrong.copy(alpha = 0.72f),
                        shape = CircleShape,
                        border = BorderStroke(0.8.dp, theme.glassBorder),
                        shadowElevation = 4.dp,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("show_hidden_tabs_pill")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = "Menu rápido do leitor",
                                tint = theme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = showFloatingReaderMenu,
                        onDismissRequest = { showFloatingReaderMenu = false }
                    ) {
                        ReaderInnerTab.entries.forEach { tab ->
                            DropdownMenuItem(
                                text = { Text(tab.label) },
                                leadingIcon = {
                                    Icon(
                                        when (tab) {
                                            ReaderInnerTab.READ -> Icons.AutoMirrored.Rounded.MenuBook
                                            ReaderInnerTab.SEARCH -> Icons.Rounded.Search
                                            ReaderInnerTab.GEMINI -> Icons.Rounded.AutoAwesome
                                            ReaderInnerTab.DEFINITIONS -> Icons.Rounded.Tune
                                        },
                                        contentDescription = null,
                                        tint = if (activeInnerTab == tab) theme.primary else theme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    showFloatingReaderMenu = false
                                    activeInnerTab = tab
                                    isReaderChromeHidden = false
                                }
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Mostrar barra do leitor") },
                            leadingIcon = { Icon(Icons.Rounded.FullscreenExit, contentDescription = null, tint = theme.primary) },
                            onClick = {
                                showFloatingReaderMenu = false
                                isReaderChromeHidden = false
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Modo Foco (Ecrã Bloqueado)") },
                            leadingIcon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = theme.primary) },
                            onClick = {
                                showFloatingReaderMenu = false
                                onEnterTtsFocusLock()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Índice e capítulos") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = null) },
                            onClick = {
                                showFloatingReaderMenu = false
                                showChaptersSheet = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Voltar à Biblioteca") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) },
                            onClick = {
                                showFloatingReaderMenu = false
                                onGoToLibrary()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Menu principal (≡)") },
                            leadingIcon = { Icon(Icons.Rounded.Menu, contentDescription = null, tint = theme.primary) },
                            onClick = {
                                showFloatingReaderMenu = false
                                onOpenAppMenu()
                            }
                        )
                    }
                }
            }

            AnimatedVisibility(
                visible = floatingMenuState != null && activeInnerTab == ReaderInnerTab.READ,
                enter = fadeIn(),
                exit = fadeOut()
            ) {
                floatingMenuState?.let { menu ->
                    val overlapping = remember(menu, highlightsByChapter) {
                        highlightsByChapter[menu.chapterIndex].orEmpty().filter { hl ->
                            hl.startOffset < menu.endOffset && hl.endOffset > menu.startOffset
                        }
                    }
                    FloatingCustomSelectionToolbar(
                        menuRect = menu.rect,
                        rootPositionInWindow = rootPositionInWindow,
                        containerWidthPx = containerWidthPx,
                        containerHeightPx = containerHeightPx,
                        overlappingHighlights = overlapping,
                        defaultMarkStyle = preferences.defaultHighlightStyle,
                        customColors = preferences.customHighlightColors,
                        markStyleForId = { preferences.markStyleFor(it) },
                        onApplyHighlight = { markStyle, colorKey ->
                            val sel = selectionFromFloatingMenu(openDictionary = false)
                            if (sel != null) {
                                val singleExisting = overlapping.singleOrNull()
                                if (singleExisting != null) {
                                    onUpdateExistingHighlight(
                                        singleExisting.id,
                                        singleExisting.noteText,
                                        colorKey,
                                        markStyle,
                                        sel.startOffset,
                                        sel.endOffset,
                                        sel.selectedText
                                    )
                                } else {
                                    onSaveHighlight(
                                        sel.startOffset,
                                        sel.endOffset,
                                        sel.selectedText,
                                        "",
                                        colorKey,
                                        markStyle,
                                        sel.chapterIndex
                                    )
                                }
                            }
                        },
                        onRemoveHighlights = {
                            onRemoveHighlightsInRange(menu.chapterIndex, menu.startOffset, menu.endOffset)
                            floatingMenuState = null
                            activeSelection = null
                        },
                        onDictionary = {
                            val sel = selectionFromFloatingMenu(openDictionary = true)
                            if (sel != null) {
                                onLookupDictionary(sel.selectedText, sel.contextSentence)
                                activeSelection = sel
                            }
                        },
                        onSearch = {
                            val sel = selectionFromFloatingMenu(openDictionary = false)
                            if (sel != null) {
                                onBookSearchQueryChange(sel.selectedText)
                                activeInnerTab = ReaderInnerTab.SEARCH
                            }
                        },
                        onGoogleSearch = {
                            val sel = selectionFromFloatingMenu(openDictionary = false)
                            if (sel != null) {
                                googleSearchQuery = sel.selectedText
                            }
                        },
                        onListen = {
                            val sel = selectionFromFloatingMenu(openDictionary = false)
                            if (sel != null) {
                                onListenFromHereOffset(sel.startOffset, sel.chapterIndex)
                            }
                        },
                        onRepeatParagraph = {
                            val ch = chapters.firstOrNull { it.chapterIndex == menu.chapterIndex }
                            val isTrans = ch != null && menu.chapterText != ch.contentText && menu.chapterText == ch.translatedText
                            paragraphRepeatActions.onRepeatFromSelection(
                                menu.chapterIndex,
                                menu.startOffset,
                                menu.endOffset,
                                isTrans
                            )
                            floatingMenuState = null
                        },
                        onPronunciation = {
                            val sel = selectionFromFloatingMenu(openDictionary = false)
                            if (sel != null) {
                                pronunciationTargetWord = sel.selectedText
                            }
                        },
                        onEditText = {
                            val ch = chapters.firstOrNull { it.chapterIndex == menu.chapterIndex }
                            val isTrans = ch != null && menu.chapterText != ch.contentText && menu.chapterText == ch.translatedText
                            editTextTarget = ChapterTextEditTarget(
                                chapterIndex = menu.chapterIndex,
                                startOffset = menu.startOffset,
                                endOffset = menu.endOffset,
                                originalText = menu.selectedText,
                                isTranslatedText = isTrans
                            )
                            floatingMenuState = null
                        },
                        onSkipWord = {
                            onSkipWordForTts(menu.selectedText)
                            floatingMenuState = null
                        },
                        onRemoveText = {
                            val ch = chapters.firstOrNull { it.chapterIndex == menu.chapterIndex }
                            val isTrans = ch != null && menu.chapterText != ch.contentText && menu.chapterText == ch.translatedText
                            removeTextTarget = ChapterTextEditTarget(
                                chapterIndex = menu.chapterIndex,
                                startOffset = menu.startOffset,
                                endOffset = menu.endOffset,
                                originalText = menu.selectedText,
                                isTranslatedText = isTrans
                            )
                            floatingMenuState = null
                        },
                        onOpenMorePanel = {
                            val sel = selectionFromFloatingMenu(openDictionary = false)
                            if (sel != null) {
                                activeSelection = sel
                            }
                        },
                        onCopy = {
                            clipboardManager.setText(AnnotatedString(menu.selectedText))
                            floatingMenuState = null
                        },
                        onSelectAll = {
                            floatingMenuState = menu.copy(
                                startOffset = 0,
                                endOffset = menu.chapterText.length,
                                selectedText = menu.chapterText
                            )
                        },
                        onDismiss = {
                            floatingMenuState = null
                            activeSelection = null
                        }
                    )
                }
            }
        }
    }

    if (showAppearanceSheet) {
        QuickAppearanceSheet(
            preferences = preferences,
            activeBookCoverHex = book.coverColorHex,
            onReadingModeChange = onReadingModeChange,
            onReaderLayoutStyleChange = onReaderLayoutStyleChange,
            onAppTabPositionChange = onAppTabPositionChange,
            onAppIconPackChange = onAppIconPackChange,
            onAppBrandIconStyleChange = onAppBrandIconStyleChange,
            onPlayerVisualStyleChange = onPlayerVisualStyleChange,
            onAutoHideTabsOnReadChange = onAutoHideTabsOnReadChange,
            onTapWordQuickMenuChange = onTapWordQuickMenuChange,
            onShowPageFrameChange = onShowPageFrameChange,
            onKeepScreenOnWhileReadingChange = onKeepScreenOnWhileReadingChange,
            onSelectTheme = onSelectTheme,
            onSelectAccentColor = onSelectAccentColor,
            onSelectFont = onSelectFont,
            onFontSizeChange = onFontSizeChange,
            onLineHeightChange = onLineHeightChange,
            onDismiss = { showAppearanceSheet = false }
        )
    }
    if (showBatchDownloadSheet) {
        val activeDownloadChapterIdx = if (isPdfNormalMode) {
            chapters.firstOrNull { it.pdfPageIndex == pdfCurrentPageIdx }?.chapterIndex
                ?: displayChapter.chapterIndex
        } else {
            displayChapter.chapterIndex
        }
        val activeDownloadChapter = chapters.firstOrNull { it.chapterIndex == activeDownloadChapterIdx } ?: displayChapter
        val hasHighlightedSnippetForDownload =
            (paragraphRepeatActions.state.hasValidSelection && paragraphRepeatActions.state.chapterId == activeDownloadChapter.id) ||
                highlightsByChapter[activeDownloadChapterIdx].orEmpty().isNotEmpty() ||
                (audioState.activeChapterId == activeDownloadChapter.id &&
                    (audioState.activeSegmentRange != null || !audioState.activeTranslatedSnippet.isNullOrBlank()))
        val defaultAudioDownloadMode = when {
            resolvedDisplayMode == TranslationDisplayMode.TRANSLATED && !activeDownloadChapter.translatedText.isNullOrBlank() ->
                OfflineAudioDownloadMode.TRANSLATION
            resolvedDisplayMode == TranslationDisplayMode.BILINGUAL && !activeDownloadChapter.translatedText.isNullOrBlank() ->
                OfflineAudioDownloadMode.BILINGUAL
            else -> OfflineAudioDownloadMode.ORIGINAL
        }
        BatchAudioDownloadSheet(
            bookTitle = book.title,
            chapters = chapters,
            currentChapterIndex = activeDownloadChapterIdx,
            batchDownloadState = batchDownloadState,
            audioState = audioState,
            currentVoiceKey = currentVoiceKey,
            currentVoiceLabel = currentVoiceLabel,
            offlineAudioMetaByChapterId = offlineAudioMetaByChapterId,
            offlineAudioRetentionDays = preferences.offlineAudioRetentionDays,
            preferLiveVoiceOnMismatch = preferences.preferLiveVoiceOnMismatch,
            speechRate = preferences.ttsSpeechRate,
            sentencePauseMs = preferences.ttsSentencePauseMs,
            onRetentionDaysChange = onOfflineAudioRetentionDaysChange,
            onPreferLiveVoiceOnMismatchChange = onPreferLiveVoiceOnMismatchChange,
            onDownloadCurrentChapter = { onDownloadChaptersAudio(listOf(activeDownloadChapterIdx)) },
            onDownloadSelectedChapters = onDownloadChaptersAudio,
            onRedownloadSelectedWithCurrentVoice = onRedownloadChaptersWithCurrentVoice,
            onDownloadEntireBook = onDownloadEntireBookAudio,
            hasHighlightedSnippetInCurrentChapter = hasHighlightedSnippetForDownload,
            defaultDownloadMode = defaultAudioDownloadMode,
            onDownloadChaptersWithMode = onDownloadChaptersAudioWithMode,
            onExportM4aWithMode = { indices, mode -> onExportChaptersAudioWithMode(indices, AudioExportFormat.M4A, mode) },
            onExportMp3WithMode = { indices, mode -> onExportChaptersAudioWithMode(indices, AudioExportFormat.MP3, mode) },
            onExportM4aPerChapterFolderWithMode = { indices, mode -> onExportChaptersAudioToFolderWithMode(indices, AudioExportFormat.M4A, mode) },
            onExportMp3PerChapterFolderWithMode = { indices, mode -> onExportChaptersAudioToFolderWithMode(indices, AudioExportFormat.MP3, mode) },
            onDeleteSelectedChaptersAudio = onDeleteChaptersOfflineAudio,
            onDeleteBookOfflineAudio = onDeleteBookOfflineAudio,
            onExportM4a = { indices -> onExportChaptersAudio(indices, AudioExportFormat.M4A) },
            onExportMp3 = { indices -> onExportChaptersAudio(indices, AudioExportFormat.MP3) },
            onExportM4aPerChapterFolder = { indices -> onExportChaptersAudioToFolder(indices, AudioExportFormat.M4A) },
            onExportMp3PerChapterFolder = { indices -> onExportChaptersAudioToFolder(indices, AudioExportFormat.MP3) },
            onCancelDownload = onCancelBatchDownload,
            onCancelAndDiscardDownload = onCancelAndDiscardBatchDownload,
            onResumePausedDownload = onResumePausedBatchDownload,
            onDiscardPausedDownload = onDiscardPausedBatchDownload,
            onDismissCancelledMessage = onDismissCancelledBatchDownload,
            onDismiss = { showBatchDownloadSheet = false }
        )
    }
    if (showChaptersSheet) {
        SmartIndexAndChaptersSheet(
            book = book,
            chapters = chapters,
            currentChapterIndex = displayChapter.chapterIndex,
            smartIndexState = smartIndexState,
            isCheckingUpdates = isCheckingUpdates,
            speechRate = preferences.ttsSpeechRate,
            downloadingChapterId = if (batchDownloadState.isDownloading) batchDownloadState.downloadingChapterId else null,
            currentVoiceKey = currentVoiceKey,
            offlineAudioMetaByChapterId = offlineAudioMetaByChapterId,
            onJumpToLocation = { targetIdx, targetCharOffset ->
                suppressPositionSyncUntilMs = System.currentTimeMillis() + 1400L
                activeInnerTab = ReaderInnerTab.READ
                onJumpToLocation(targetIdx, targetCharOffset)
                if (isPdfNormalMode) {
                    val targetCh = chapters.firstOrNull { it.chapterIndex == targetIdx } ?: chapters.getOrNull(targetIdx)
                    val targetPage = (targetCh?.pdfPageIndex?.takeIf { it >= 0 } ?: targetIdx).coerceAtLeast(0)
                    pdfCurrentPageIdx = targetPage
                    pdfNarrationJumpTick++
                } else if (isContinuousMode && continuousRows.isNotEmpty()) {
                    val targetRowIdx = findContinuousRowIndexForChapter(
                        rows = continuousRows,
                        chapterIndex = targetIdx,
                        charOffset = targetCharOffset
                    ).coerceIn(0, continuousRows.lastIndex)
                    scope.launch {
                        runCatching { lazyListState.scrollToItem(targetRowIdx) }
                    }
                }
            },
            onGenerateSmartIndex = onGenerateSmartIndex,
            onCheckUpdates = onCheckBookUpdates,
            onDismiss = { showChaptersSheet = false }
        )
    }
    if (showSmartSheet) {
        SmartChaptersSheet(
            chapter = displayChapter,
            smartInsightState = smartInsightState,
            translationState = translationState,
            selectedTargetLang = preferences.translationTargetLang,
            showTranslated = showTranslatedChapter,
            onAnalyzeChapter = onAnalyzeChapter,
            onSaveSmartBookmark = onSaveSmartBookmark,
            onTranslateChapter = onTranslateChapter,
            onToggleTranslatedView = onToggleTranslatedView,
            translationDisplayMode = resolvedDisplayMode,
            onSelectTranslationDisplayMode = { mode ->
                onTranslationDisplayModeChange(mode)
                activeInnerTab = ReaderInnerTab.READ
            },
            onDismiss = { showSmartSheet = false }
        )
    }
    if (showExportSheet) {
        ExportBookSheet(
            book = book,
            isConvertingPdfToEpub = isConvertingPdfToEpub,
            isAudioExporting = batchDownloadState.isDownloading,
            onExportEpub = onExportEpub,
            onExportPdf = onExportPdf,
            onExportMarkdown = onExportMarkdown,
            onExportTxt = onExportTxt,
            onExportAllEpisodesTxtFolder = { onExportAllEpisodesToFolder(EpisodeExportFormat.TXT) },
            onExportAllEpisodesMdFolder = { onExportAllEpisodesToFolder(EpisodeExportFormat.MARKDOWN) },
            onExportAllEpisodesHtmlFolder = { onExportAllEpisodesToFolder(EpisodeExportFormat.HTML) },
            onExportM4a = {
                onExportChaptersAudio(chapters.map { it.chapterIndex }, AudioExportFormat.M4A)
            },
            onExportMp3 = {
                onExportChaptersAudio(chapters.map { it.chapterIndex }, AudioExportFormat.MP3)
            },
            onConvertPdfToEpub = onConvertPdfToEpub,
            onOpenExternalEpub = { onOpenExternalReader(false) },
            onOpenExternalPdf = { onOpenExternalReader(true) },
            onDismiss = { showExportSheet = false }
        )
    }
    if (showSleepTimerSheet) {
        SleepTimerSheet(
            sleepTimerState = sleepTimerState,
            onStartMinutes = onStartSleepMinutes,
            onStartChapters = onStartSleepChapters,
            onCancelTimer = onCancelSleepTimer,
            onDismiss = { showSleepTimerSheet = false }
        )
    }
    if (showChapterRepeatSheet) {
        val isShowingTransForRepeat = resolvedDisplayMode == TranslationDisplayMode.TRANSLATED &&
            !displayChapter.translatedText.isNullOrBlank()
        ChapterRepeatSheet(
            chapters = chapters,
            currentChapterIndex = displayChapter.chapterIndex,
            repeatState = chapterRepeatActions.state,
            speechRate = preferences.ttsSpeechRate,
            sentencePauseMs = preferences.ttsSentencePauseMs,
            isTranslatedChapter = isShowingTransForRepeat,
            paragraphRepeatState = paragraphRepeatActions.state,
            onApplyRepeat = { scope, selectedIndices, maxPasses, startNow ->
                if (paragraphRepeatActions.state.hasValidSelection) {
                    paragraphRepeatActions.onClear()
                }
                chapterRepeatActions.onConfigure(
                    scope,
                    selectedIndices,
                    maxPasses,
                    startNow,
                    displayChapter.chapterIndex
                )
            },
            onDisableRepeat = chapterRepeatActions.onClear,
            onApplyParagraphRepeat = paragraphRepeatActions.onConfigure,
            onDisableParagraphRepeat = paragraphRepeatActions.onClear,
            onDismiss = { showChapterRepeatSheet = false }
        )
    }
    if (showVoiceSynthesisSheet) {
        PlayerSpeechSynthesisSheet(
            preferences = preferences,
            audioState = audioState,
            onTtsUseMicrosoftOnlineChange = onTtsUseMicrosoftOnlineChange,
            onTtsOnlineBackendChange = onTtsOnlineBackendChange,
            onTtsNeuralOfflineChange = onTtsNeuralOfflineChange,
            neuralVoiceActions = neuralVoiceActions,
            translationVoiceActions = translationVoiceActions,
            onSwitchTtsEngine = onSwitchTtsEngine,
            onSelectTtsVoice = onSelectTtsVoice,
            onSelectAndroidDialogueVoice = onSelectAndroidDialogueVoice,
            onSelectMsNarrationVoice = onSelectMsNarrationVoice,
            onSelectMsDialogueVoice = onSelectMsDialogueVoice,
            onTtsDialogueVoiceEnabledChange = onTtsDialogueVoiceEnabledChange,
            onRefreshMsVoices = onRefreshMsVoices,
            onPreviewVoice = onPreviewVoice,
            onPreviewMsVoice = onPreviewMsVoice,
            onSpeechRateChange = onSpeechRateChange,
            onPitchChange = onPitchChange,
            onTtsReadFiguresAndTablesChange = onTtsReadFiguresAndTablesChange,
            onTtsVoiceQualityChange = onTtsVoiceQualityChange,
            onTtsExpressivenessChange = onTtsExpressivenessChange,
            onTtsSentencePauseMsChange = onTtsSentencePauseMsChange,
            onTtsPreloadChaptersChange = onTtsPreloadChaptersChange,
            onTtsPrefetchThreadsChange = onTtsPrefetchThreadsChange,
            onDismiss = { showVoiceSynthesisSheet = false }
        )
    }
    googleSearchQuery?.let { query ->
        InAppGoogleSearchSheet(
            initialQuery = query,
            onDismiss = { googleSearchQuery = null }
        )
    }
    pronunciationTargetWord?.let { targetWord ->
        val existingRule = remember(targetWord, preferences.pronunciationRules) {
            preferences.pronunciationRules.firstOrNull {
                it.original.equals(targetWord.trim(), ignoreCase = true)
            }
        }
        PronunciationRuleEditDialog(
            initialOriginal = existingRule?.original ?: targetWord.trim(),
            initialReplacement = existingRule?.replacement ?: "",
            initialMatchCase = existingRule?.matchCase ?: false,
            isEdit = existingRule != null,
            onPreview = onPreviewPronunciation,
            onSave = { orig, repl, mc ->
                onUpsertPronunciationRule(orig, repl, mc, existingRule?.id)
            },
            onDismiss = { pronunciationTargetWord = null }
        )
    }
    if (showTranslatorSheet) {
        TranslatorSheet(
            chapter = displayChapter,
            totalChapters = chapters.size,
            preferences = preferences,
            audioState = audioState,
            translationState = translationState,
            bookTranslationProgress = bookTranslationProgress,
            showTranslated = showTranslatedChapter,
            onSelectTargetLang = onTranslationLangChange,
            onSelectTextEngine = onPreferredTranslatorEngineChange,
            onSelectWordEngine = onPreferredWordTranslatorEngineChange,
            onBilingualAutoVoiceChange = onBilingualAutoVoiceChange,
            translationVoiceActions = translationVoiceActions,
            onTranslateChapter = onTranslateChapter,
            onCancelChapterTranslation = onCancelChapterTranslation,
            onTranslateEntireBook = onTranslateEntireBook,
            onRetranslateEntireBook = onRetranslateEntireBook,
            onCancelBookTranslation = onCancelBookTranslation,
            backgroundBookTranslations = backgroundBookTranslations,
            onCancelBackgroundBookTranslation = onCancelBackgroundBookTranslation,
            onToggleTranslatedView = { show ->
                onToggleTranslatedView(show)
                showTranslatorSheet = false
                activeInnerTab = ReaderInnerTab.READ
            },
            onSelectTranslationDisplayMode = { mode ->
                onTranslationDisplayModeChange(mode)
                showTranslatorSheet = false
                activeInnerTab = ReaderInnerTab.READ
            },
            onListenBilingual = {
                onTranslationDisplayModeChange(TranslationDisplayMode.BILINGUAL)
                showTranslatorSheet = false
                activeInnerTab = ReaderInnerTab.READ
                onListenFromHereOffset(0, displayChapter.chapterIndex)
            },
            onDismiss = { showTranslatorSheet = false }
        )
    }
    editTextTarget?.let { target ->
        var editedValue by remember(target) { mutableStateOf(target.originalText) }
        var applyToAllInChapter by remember(target) { mutableStateOf(false) }
        val chapterObj = remember(target.chapterIndex, chapters) {
            chapters.firstOrNull { it.chapterIndex == target.chapterIndex }
        }
        val sourceText = remember(chapterObj, target.isTranslatedText) {
            if (target.isTranslatedText) chapterObj?.translatedText.orEmpty() else chapterObj?.contentText.orEmpty()
        }
        val occurrenceCount = remember(sourceText, target) {
            val s = target.startOffset.coerceIn(0, sourceText.length)
            val e = target.endOffset.coerceIn(s, sourceText.length)
            val slice = sourceText.substring(s, e)
            if (slice.isNotBlank() && !slice.contains('\n') && slice.length <= 80) {
                com.example.engine.findChapterTextMatchRanges(sourceText, slice).size
            } else 1
        }
        AlertDialog(
            onDismissRequest = { editTextTarget = null },
            title = { Text("Editar trecho do texto") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = editedValue,
                        onValueChange = { editedValue = it },
                        label = { Text("Texto corrigido") },
                        minLines = 2,
                        maxLines = 6,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("edit_chapter_text_input")
                    )
                    Text(
                        text = if (applyToAllInChapter && occurrenceCount > 1) {
                            "Substituirá todas as $occurrenceCount ocorrências iguais neste capítulo. Você poderá desfazer logo depois."
                        } else {
                            "Altera apenas esta seleção no parágrafo. Você poderá desfazer logo depois."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (occurrenceCount > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { applyToAllInChapter = !applyToAllInChapter }
                                .padding(vertical = 4.dp)
                                .testTag("edit_chapter_apply_all_toggle"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = applyToAllInChapter,
                                onCheckedChange = { applyToAllInChapter = it }
                            )
                            Text(
                                text = "Aplicar a todas as $occurrenceCount ocorrências neste capítulo",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onEditChapterTextRange(
                            target.chapterIndex,
                            target.startOffset,
                            target.endOffset,
                            editedValue,
                            applyToAllInChapter,
                            target.isTranslatedText
                        )
                        editTextTarget = null
                        activeSelection = null
                    },
                    modifier = Modifier.testTag("edit_chapter_text_save_btn")
                ) {
                    Text("Salvar")
                }
            },
            dismissButton = {
                TextButton(onClick = { editTextTarget = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
    removeTextTarget?.let { target ->
        var applyToAllInChapter by remember(target) { mutableStateOf(false) }
        val chapterObj = remember(target.chapterIndex, chapters) {
            chapters.firstOrNull { it.chapterIndex == target.chapterIndex }
        }
        val sourceText = remember(chapterObj, target.isTranslatedText) {
            if (target.isTranslatedText) chapterObj?.translatedText.orEmpty() else chapterObj?.contentText.orEmpty()
        }
        val occurrenceCount = remember(sourceText, target) {
            val s = target.startOffset.coerceIn(0, sourceText.length)
            val e = target.endOffset.coerceIn(s, sourceText.length)
            val slice = sourceText.substring(s, e)
            if (slice.isNotBlank() && !slice.contains('\n') && slice.length <= 80) {
                com.example.engine.findChapterTextMatchRanges(sourceText, slice).size
            } else 1
        }
        AlertDialog(
            onDismissRequest = { removeTextTarget = null },
            title = { Text("Remover trecho?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val snippet = "${target.originalText.take(80)}${if (target.originalText.length > 80) "…" else ""}"
                    Text(
                        text = if (applyToAllInChapter && occurrenceCount > 1) {
                            "Todas as $occurrenceCount ocorrências de \"$snippet\" serão removidas deste capítulo e da narração. Você poderá desfazer logo depois."
                        } else {
                            "Apenas esta ocorrência de \"$snippet\" no parágrafo será removida do texto e da narração. Você poderá desfazer logo depois."
                        }
                    )
                    if (occurrenceCount > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .minimumInteractiveComponentSize()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { applyToAllInChapter = !applyToAllInChapter }
                                .padding(vertical = 4.dp)
                                .testTag("remove_chapter_apply_all_toggle"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = applyToAllInChapter,
                                onCheckedChange = { applyToAllInChapter = it }
                            )
                            Text(
                                text = "Remover todas as $occurrenceCount ocorrências neste capítulo",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onEditChapterTextRange(
                            target.chapterIndex,
                            target.startOffset,
                            target.endOffset,
                            "",
                            applyToAllInChapter,
                            target.isTranslatedText
                        )
                        removeTextTarget = null
                        activeSelection = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    modifier = Modifier.testTag("remove_chapter_text_confirm_btn")
                ) {
                    Text("Remover")
                }
            },
            dismissButton = {
                TextButton(onClick = { removeTextTarget = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderInnerTabsRow(
    activeInnerTab: ReaderInnerTab,
    onSelectTab: (ReaderInnerTab) -> Unit
) {
    val theme = LocalReaderTheme.current
    val layoutProfile = LocalLayoutProfile.current
    val tabStyle = layoutProfile.innerTabStyle
    val selectedIndex = ReaderInnerTab.entries.indexOf(activeInnerTab).coerceAtLeast(0)
    if (tabStyle == ReaderInnerTabVisualStyle.PILL_CHIPS ||
        tabStyle == ReaderInnerTabVisualStyle.SEGMENTED_CARDS ||
        tabStyle == ReaderInnerTabVisualStyle.BOOKMARK_TABS
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ReaderInnerTab.entries.forEach { tab ->
                val selected = tab == activeInnerTab
                Surface(
                    onClick = { onSelectTab(tab) },
                    shape = RoundedCornerShape(
                        if (tabStyle == ReaderInnerTabVisualStyle.BOOKMARK_TABS) 10.dp else 14.dp
                    ),
                    color = if (selected) theme.primaryContainer else Color.Transparent,
                    border = if (selected) BorderStroke(1.dp, theme.primary.copy(alpha = 0.45f)) else null,
                    modifier = Modifier.testTag(tab.tag)
                ) {
                    Text(
                        text = tab.label,
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                        ),
                        color = if (selected) theme.onPrimaryContainer else theme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }
    } else {
        SecondaryTabRow(
            selectedTabIndex = selectedIndex,
            containerColor = Color.Transparent,
            contentColor = theme.primary,
            modifier = Modifier.fillMaxWidth()
        ) {
            ReaderInnerTab.entries.forEach { tab ->
                val selected = tab == activeInnerTab
                Tab(
                    selected = selected,
                    onClick = { onSelectTab(tab) },
                    text = {
                        Text(
                            text = tab.label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    modifier = Modifier.testTag(tab.tag)
                )
            }
        }
    }
}

@Composable
private fun ReaderLayoutChapterFrame(
    layoutStyle: ReaderLayoutStyle,
    showPageFrame: Boolean,
    content: @Composable () -> Unit
) {
    val theme = LocalReaderTheme.current
    val shape = when (layoutStyle) {
        ReaderLayoutStyle.EDITORIAL, ReaderLayoutStyle.RETRO_BOOKSHOP, ReaderLayoutStyle.MAGAZINE_FOLIO ->
            RoundedCornerShape(10.dp)
        ReaderLayoutStyle.GLOW_GLASS, ReaderLayoutStyle.FLOATING_CAPSULE, ReaderLayoutStyle.BENTO_MODULAR, ReaderLayoutStyle.NEON_DECK ->
            RoundedCornerShape(24.dp)
        ReaderLayoutStyle.COMPACT_FOCUS, ReaderLayoutStyle.ZEN_TOP_TABS, ReaderLayoutStyle.STUDIO_MINIMAL, ReaderLayoutStyle.TOP_COMMAND, ReaderLayoutStyle.SIDE_DOCK ->
            RoundedCornerShape(18.dp)
    }
    val containerColor = when {
        !showPageFrame && (layoutStyle == ReaderLayoutStyle.COMPACT_FOCUS || layoutStyle == ReaderLayoutStyle.STUDIO_MINIMAL) ->
            Color.Transparent
        layoutStyle == ReaderLayoutStyle.GLOW_GLASS || layoutStyle == ReaderLayoutStyle.FLOATING_CAPSULE || layoutStyle == ReaderLayoutStyle.BENTO_MODULAR ->
            theme.glassSurface
        layoutStyle == ReaderLayoutStyle.NEON_DECK ->
            theme.glassSurfaceStrong
        else ->
            theme.surface.copy(alpha = if (showPageFrame) 0.96f else 0.72f)
    }
    val border = when {
        layoutStyle == ReaderLayoutStyle.GLOW_GLASS || layoutStyle == ReaderLayoutStyle.FLOATING_CAPSULE || layoutStyle == ReaderLayoutStyle.BENTO_MODULAR ->
            BorderStroke(0.9.dp, theme.glassBorder)
        layoutStyle == ReaderLayoutStyle.NEON_DECK ->
            BorderStroke(1.dp, theme.primary.copy(alpha = 0.45f))
        showPageFrame ->
            BorderStroke(0.8.dp, theme.outline.copy(alpha = 0.25f))
        else -> null
    }
    Surface(
        color = containerColor,
        shape = shape,
        border = border,
        modifier = Modifier.fillMaxWidth()
    ) {
        content()
    }
}

@Composable
private fun ReaderChapterDistinctHeader(
    chapterNumber: Int,
    totalChapters: Int,
    title: String,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    fontSizeSp: Float,
    isRepairingReflow: Boolean,
    showRepairChip: Boolean,
    onRepairWithAi: () -> Unit,
    onBookmark: () -> Unit
) {
    val theme = LocalReaderTheme.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "CAPÍTULO $chapterNumber DE $totalChapters",
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp
                ),
                color = theme.primary.copy(alpha = 0.85f)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                if (showRepairChip) {
                    AssistChip(
                        onClick = onRepairWithAi,
                        enabled = !isRepairingReflow,
                        label = {
                            Text(if (isRepairingReflow) "Organizando..." else "Reflow IA")
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.AutoFixHigh,
                                contentDescription = null,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    )
                }
                IconButton(
                    onClick = onBookmark,
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        Icons.Rounded.BookmarkAdd,
                        contentDescription = "Marcar capítulo",
                        tint = theme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontFamily = fontFamily,
                fontSize = (fontSizeSp + 5f).sp,
                lineHeight = ((fontSizeSp + 5f) * 1.25f).sp,
                fontWeight = FontWeight.Bold
            ),
            color = theme.onSurface
        )
        Spacer(modifier = Modifier.height(2.dp))
        HorizontalDivider(color = theme.outline.copy(alpha = 0.22f), thickness = 0.8.dp)
    }
}

@Composable
private fun ChapterBodyWithMedia(
    text: String,
    bodyStartOffset: Int,
    highlights: List<HighlightEntity>,
    headings: List<ChapterHeading>,
    mediaBlocks: List<ChapterMediaBlock>,
    describingMediaId: String?,
    activeSelectionRange: IntRange?,
    activeSegmentRange: IntRange?,
    activeWordRange: IntRange?,
    preferences: ReaderPreferences,
    hasOpenSelection: Boolean,
    isReaderChromeHidden: Boolean = false,
    onShowCustomMenu: (Rect, Int, Int) -> Unit,
    onClearSelection: () -> Unit,
    onWordTapped: (Int) -> Unit,
    onDescribeMedia: (String) -> Unit,
    onListenMedia: (String) -> Unit,
    onTtsTextLayoutUpdate: ((TextLayoutResult?, LayoutCoordinates?, Int) -> Unit)?,
    onTtsMediaCoordsUpdate: ((LayoutCoordinates?) -> Unit)?
) {
    val start = bodyStartOffset.coerceIn(0, text.length)
    if (mediaBlocks.isEmpty()) {
        ChapterSelectableTextBlock(
            text = text.substring(start),
            globalCharOffset = start,
            highlights = highlights,
            headings = headings,
            activeSelectionRange = activeSelectionRange,
            activeSegmentRange = activeSegmentRange,
            activeWordRange = activeWordRange,
            preferences = preferences,
            hasOpenSelection = hasOpenSelection,
            isReaderChromeHidden = isReaderChromeHidden,
            onShowCustomMenu = { rect, s, e -> onShowCustomMenu(rect, start + s, start + e) },
            onClearSelection = onClearSelection,
            onWordTapped = { localOff -> if (localOff < 0) onWordTapped(-1) else onWordTapped(start + localOff) },
            onTtsTextLayoutUpdate = onTtsTextLayoutUpdate?.let { cb ->
                { layout, coords, localDelta -> cb(layout, coords, start + localDelta) }
            }
        )
        return
    }
    val sortedMedia = remember(mediaBlocks, start, text.length) {
        mediaBlocks
            .filter { it.anchorCharEnd > start }
            .sortedBy { it.anchorCharStart }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        var cursor = start
        sortedMedia.forEach { block ->
            val bStart = block.anchorCharStart.coerceIn(cursor, text.length)
            val bEnd = block.anchorCharEnd.coerceIn(bStart, text.length)
            if (bStart > cursor) {
                val segStart = cursor
                val segEnd = bStart
                ChapterSelectableTextBlock(
                    text = text.substring(segStart, segEnd),
                    globalCharOffset = segStart,
                    highlights = highlights,
                    headings = headings,
                    activeSelectionRange = activeSelectionRange,
                    activeSegmentRange = activeSegmentRange,
                    activeWordRange = activeWordRange,
                    preferences = preferences,
                    hasOpenSelection = hasOpenSelection,
                    isReaderChromeHidden = isReaderChromeHidden,
                    onShowCustomMenu = { rect, s, e -> onShowCustomMenu(rect, segStart + s, segStart + e) },
                    onClearSelection = onClearSelection,
                    onWordTapped = { localOff -> if (localOff < 0) onWordTapped(-1) else onWordTapped(segStart + localOff) },
                    onTtsTextLayoutUpdate = onTtsTextLayoutUpdate?.let { cb ->
                        { layout, coords, localDelta -> cb(layout, coords, segStart + localDelta) }
                    }
                )
            }
            val anchorSlice = if (bEnd > bStart) text.substring(bStart, bEnd) else ""
            val isSpeakingBlock = (activeSegmentRange != null && bEnd > bStart &&
                activeSegmentRange.first < bEnd && activeSegmentRange.last >= bStart) ||
                (activeWordRange != null && bEnd > bStart &&
                    activeWordRange.first < bEnd && activeWordRange.last >= bStart)
            if (block.type == ChapterMediaType.TABLE) {
                ChapterMediaTableCard(
                    block = block,
                    anchorTextSlice = anchorSlice,
                    anchorGlobalStart = bStart,
                    activeSegmentRange = if (isSpeakingBlock) activeSegmentRange else null,
                    activeWordRange = if (isSpeakingBlock) activeWordRange else null,
                    isTtsActive = isSpeakingBlock,
                    onListen = { onListenMedia(block.id) },
                    onTtsTextLayoutUpdate = if (isSpeakingBlock) onTtsTextLayoutUpdate else null,
                    onTtsMediaCoordsUpdate = if (isSpeakingBlock) onTtsMediaCoordsUpdate else null
                )
            } else {
                ChapterMediaImageCard(
                    block = block,
                    anchorTextSlice = anchorSlice,
                    anchorGlobalStart = bStart,
                    activeSegmentRange = if (isSpeakingBlock) activeSegmentRange else null,
                    activeWordRange = if (isSpeakingBlock) activeWordRange else null,
                    isTtsActive = isSpeakingBlock,
                    isDescribing = describingMediaId == block.id,
                    onDescribeWithAi = { onDescribeMedia(block.id) },
                    onListen = { onListenMedia(block.id) },
                    onTtsTextLayoutUpdate = if (isSpeakingBlock) onTtsTextLayoutUpdate else null,
                    onTtsMediaCoordsUpdate = if (isSpeakingBlock) onTtsMediaCoordsUpdate else null
                )
            }
            cursor = maxOf(cursor, bEnd)
        }
        if (cursor < text.length) {
            val tailStart = cursor
            ChapterSelectableTextBlock(
                text = text.substring(tailStart),
                globalCharOffset = tailStart,
                highlights = highlights,
                headings = headings,
                activeSelectionRange = activeSelectionRange,
                activeSegmentRange = activeSegmentRange,
                activeWordRange = activeWordRange,
                preferences = preferences,
                hasOpenSelection = hasOpenSelection,
                isReaderChromeHidden = isReaderChromeHidden,
                onShowCustomMenu = { rect, s, e -> onShowCustomMenu(rect, tailStart + s, tailStart + e) },
                onClearSelection = onClearSelection,
                onWordTapped = { localOff -> if (localOff < 0) onWordTapped(-1) else onWordTapped(tailStart + localOff) },
                onTtsTextLayoutUpdate = onTtsTextLayoutUpdate?.let { cb ->
                    { layout, coords, localDelta -> cb(layout, coords, tailStart + localDelta) }
                }
            )
        }
    }
}

@Composable
private fun BilingualChapterBody(
    originalText: String,
    translatedText: String,
    targetLang: String,
    bodyStartOffset: Int,
    highlights: List<HighlightEntity>,
    headings: List<ChapterHeading>,
    mediaBlocks: List<ChapterMediaBlock>,
    describingMediaId: String?,
    activeSelectionRange: IntRange?,
    activeSegmentRange: IntRange?,
    activeWordRange: IntRange?,
    activeBilingualPhase: String?,
    activeTranslatedSnippet: String? = null,
    activeTranslatedWordRange: IntRange? = null,
    preferences: ReaderPreferences,
    hasOpenSelection: Boolean,
    isReaderChromeHidden: Boolean = false,
    onShowCustomMenu: (Rect, Int, Int) -> Unit,
    onClearSelection: () -> Unit,
    onWordTapped: (Int) -> Unit,
    onDescribeMedia: (String) -> Unit,
    onListenMedia: (String) -> Unit,
    onTtsTextLayoutUpdate: ((TextLayoutResult?, LayoutCoordinates?, Int) -> Unit)?,
    onTtsMediaCoordsUpdate: ((LayoutCoordinates?) -> Unit)?
) {
    val start = bodyStartOffset.coerceIn(0, originalText.length)
    val pairs = remember(originalText, translatedText, start) {
        alignBilingualParagraphs(
            originalText = originalText,
            translatedText = translatedText,
            originalStartOffset = start
        )
    }
    val sortedMedia = remember(mediaBlocks, start, originalText.length) {
        mediaBlocks
            .filter { it.anchorCharEnd > start }
            .sortedBy { it.anchorCharStart }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        var mediaIdx = 0
        pairs.forEachIndexed { idx, pair ->
            while (mediaIdx < sortedMedia.size && sortedMedia[mediaIdx].anchorCharStart <= pair.originalStartOffset) {
                val block = sortedMedia[mediaIdx]
                val bStart = block.anchorCharStart.coerceIn(0, originalText.length)
                val bEnd = block.anchorCharEnd.coerceIn(bStart, originalText.length)
                val anchorSlice = if (bEnd > bStart) originalText.substring(bStart, bEnd) else ""
                val isSpeakingBlock = (activeSegmentRange != null && bEnd > bStart &&
                    activeSegmentRange.first < bEnd && activeSegmentRange.last >= bStart) ||
                    (activeWordRange != null && bEnd > bStart &&
                        activeWordRange.first < bEnd && activeWordRange.last >= bStart)
                if (block.type == ChapterMediaType.TABLE) {
                    ChapterMediaTableCard(
                        block = block,
                        anchorTextSlice = anchorSlice,
                        anchorGlobalStart = bStart,
                        activeSegmentRange = if (isSpeakingBlock) activeSegmentRange else null,
                        activeWordRange = if (isSpeakingBlock) activeWordRange else null,
                        isTtsActive = isSpeakingBlock,
                        onListen = { onListenMedia(block.id) },
                        onTtsTextLayoutUpdate = if (isSpeakingBlock) onTtsTextLayoutUpdate else null,
                        onTtsMediaCoordsUpdate = if (isSpeakingBlock) onTtsMediaCoordsUpdate else null
                    )
                } else {
                    ChapterMediaImageCard(
                        block = block,
                        anchorTextSlice = anchorSlice,
                        anchorGlobalStart = bStart,
                        activeSegmentRange = if (isSpeakingBlock) activeSegmentRange else null,
                        activeWordRange = if (isSpeakingBlock) activeWordRange else null,
                        isTtsActive = isSpeakingBlock,
                        isDescribing = describingMediaId == block.id,
                        onDescribeWithAi = { onDescribeMedia(block.id) },
                        onListen = { onListenMedia(block.id) },
                        onTtsTextLayoutUpdate = if (isSpeakingBlock) onTtsTextLayoutUpdate else null,
                        onTtsMediaCoordsUpdate = if (isSpeakingBlock) onTtsMediaCoordsUpdate else null
                    )
                }
                mediaIdx++
            }
            val pStart = pair.originalStartOffset.coerceIn(0, originalText.length)
            val isSpeakingTranslation = activeBilingualPhase == "TRANSLATION" &&
                activeSegmentRange != null &&
                activeSegmentRange.first < pair.originalEndOffset &&
                activeSegmentRange.last >= pair.originalStartOffset
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                ChapterSelectableTextBlock(
                    text = pair.originalText,
                    globalCharOffset = pStart,
                    highlights = highlights,
                    headings = headings,
                    activeSelectionRange = activeSelectionRange,
                    activeSegmentRange = activeSegmentRange,
                    activeWordRange = activeWordRange,
                    preferences = preferences,
                    hasOpenSelection = hasOpenSelection,
                    isReaderChromeHidden = isReaderChromeHidden,
                    onShowCustomMenu = { rect, s, e -> onShowCustomMenu(rect, pStart + s, pStart + e) },
                    onClearSelection = onClearSelection,
                    onWordTapped = { localOff -> if (localOff < 0) onWordTapped(-1) else onWordTapped(pStart + localOff) },
                    onTtsTextLayoutUpdate = onTtsTextLayoutUpdate?.let { cb ->
                        { layout, coords, localDelta -> cb(layout, coords, pStart + localDelta) }
                    }
                )
                BilingualTranslatedBlockCard(
                    translatedText = pair.translatedText,
                    targetLang = targetLang,
                    isSpeakingTranslation = isSpeakingTranslation,
                    showLanguageLabel = idx == 0,
                    preferences = preferences,
                    activeTranslatedSnippet = if (isSpeakingTranslation) activeTranslatedSnippet else null,
                    activeTranslatedWordRange = if (isSpeakingTranslation) activeTranslatedWordRange else null
                )
            }
        }
        while (mediaIdx < sortedMedia.size) {
            val block = sortedMedia[mediaIdx]
            val bStart = block.anchorCharStart.coerceIn(0, originalText.length)
            val bEnd = block.anchorCharEnd.coerceIn(bStart, originalText.length)
            val anchorSlice = if (bEnd > bStart) originalText.substring(bStart, bEnd) else ""
            val isSpeakingBlock = (activeSegmentRange != null && bEnd > bStart &&
                activeSegmentRange.first < bEnd && activeSegmentRange.last >= bStart) ||
                (activeWordRange != null && bEnd > bStart &&
                    activeWordRange.first < bEnd && activeWordRange.last >= bStart)
            if (block.type == ChapterMediaType.TABLE) {
                ChapterMediaTableCard(
                    block = block,
                    anchorTextSlice = anchorSlice,
                    anchorGlobalStart = bStart,
                    activeSegmentRange = if (isSpeakingBlock) activeSegmentRange else null,
                    activeWordRange = if (isSpeakingBlock) activeWordRange else null,
                    isTtsActive = isSpeakingBlock,
                    onListen = { onListenMedia(block.id) },
                    onTtsTextLayoutUpdate = if (isSpeakingBlock) onTtsTextLayoutUpdate else null,
                    onTtsMediaCoordsUpdate = if (isSpeakingBlock) onTtsMediaCoordsUpdate else null
                )
            } else {
                ChapterMediaImageCard(
                    block = block,
                    anchorTextSlice = anchorSlice,
                    anchorGlobalStart = bStart,
                    activeSegmentRange = if (isSpeakingBlock) activeSegmentRange else null,
                    activeWordRange = if (isSpeakingBlock) activeWordRange else null,
                    isTtsActive = isSpeakingBlock,
                    isDescribing = describingMediaId == block.id,
                    onDescribeWithAi = { onDescribeMedia(block.id) },
                    onListen = { onListenMedia(block.id) },
                    onTtsTextLayoutUpdate = if (isSpeakingBlock) onTtsTextLayoutUpdate else null,
                    onTtsMediaCoordsUpdate = if (isSpeakingBlock) onTtsMediaCoordsUpdate else null
                )
            }
            mediaIdx++
        }
    }
}

@Composable
private fun TtsHighlightedMediaText(
    text: String,
    globalStartOffset: Int,
    activeSegmentRange: IntRange?,
    activeWordRange: IntRange?,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
    modifier: Modifier = Modifier,
    onTextLayoutUpdate: ((TextLayoutResult?, LayoutCoordinates?, Int) -> Unit)? = null
) {
    val theme = LocalReaderTheme.current
    if (text.isBlank()) return
    val globalEndOffset = globalStartOffset + text.length
    val localSegRange: IntRange? = remember(text, globalStartOffset, activeSegmentRange) {
        if (activeSegmentRange == null || activeSegmentRange.first >= globalEndOffset || activeSegmentRange.last < globalStartOffset) {
            null
        } else {
            val s = (activeSegmentRange.first - globalStartOffset).coerceIn(0, (text.length - 1).coerceAtLeast(0))
            val e = (activeSegmentRange.last - globalStartOffset).coerceIn(s, (text.length - 1).coerceAtLeast(0))
            s..e
        }
    }
    val localWordRange: IntRange? = remember(text, globalStartOffset, activeWordRange) {
        if (activeWordRange == null || activeWordRange.first >= globalEndOffset || activeWordRange.last < globalStartOffset) {
            null
        } else {
            val s = (activeWordRange.first - globalStartOffset).coerceIn(0, (text.length - 1).coerceAtLeast(0))
            val e = (activeWordRange.last - globalStartOffset).coerceIn(s, (text.length - 1).coerceAtLeast(0))
            s..e
        }
    }
    val annotated = remember(text, color, localSegRange, localWordRange, theme) {
        buildAnnotatedString {
            append(text)
            addStyle(SpanStyle(color = color), 0, text.length)
            localSegRange?.let { r ->
                val s = r.first.coerceIn(0, text.length)
                val e = (r.last + 1).coerceIn(s, text.length)
                if (e > s) {
                    addStyle(
                        SpanStyle(
                            background = theme.primary.copy(alpha = if (theme.isDark) 0.16f else 0.11f),
                            color = color
                        ),
                        s,
                        e
                    )
                }
            }
            localWordRange?.let { r ->
                val s = r.first.coerceIn(0, text.length)
                val e = (r.last + 1).coerceIn(s, text.length)
                if (e > s) {
                    addStyle(
                        SpanStyle(
                            color = if (theme.isDark) Color.White else theme.onSurface,
                            fontWeight = FontWeight.Bold
                        ),
                        s,
                        e
                    )
                }
            }
        }
    }
    var textLayout by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    var layoutCoords by remember(text) { mutableStateOf<LayoutCoordinates?>(null) }
    LaunchedEffect(textLayout, layoutCoords, localSegRange, localWordRange, onTextLayoutUpdate) {
        if (onTextLayoutUpdate != null && textLayout != null && layoutCoords?.isAttached == true) {
            onTextLayoutUpdate(textLayout, layoutCoords, globalStartOffset)
        }
    }
    Text(
        text = annotated,
        style = style,
        maxLines = maxLines,
        overflow = overflow,
        onTextLayout = { result ->
            textLayout = result
            if (onTextLayoutUpdate != null && layoutCoords?.isAttached == true) {
                onTextLayoutUpdate(result, layoutCoords, globalStartOffset)
            }
        },
        modifier = modifier
            .onGloballyPositioned { coords ->
                layoutCoords = coords
                if (onTextLayoutUpdate != null && textLayout != null && coords.isAttached) {
                    onTextLayoutUpdate(textLayout, coords, globalStartOffset)
                }
            }
            .drawWithContent {
                val tl = textLayout
                if (tl != null && text.isNotEmpty() && localWordRange != null) {
                    val wordBounds = computeSpanLineBounds(
                        layout = tl,
                        textLength = text.length,
                        startOffset = localWordRange.first.coerceIn(0, text.length - 1),
                        endOffset = (localWordRange.last + 1).coerceIn(1, text.length),
                        trimWordEdgePunctuation = true
                    )
                    drawActiveWordPill(
                        boundsList = wordBounds,
                        haloColor = theme.glowPrimary,
                        pillFillColor = theme.primary,
                        borderColor = theme.glowPrimary,
                        haloAlpha = if (theme.isDark) 0.24f else 0.18f,
                        pillAlpha = if (theme.isDark) 0.30f else 0.22f,
                        borderAlpha = 0.80f,
                        haloPadDp = 4f,
                        pillPadDp = 2.5f,
                        borderWidthDp = 1f
                    )
                }
                drawContent()
            }
    )
}

@Composable
private fun ChapterMediaImageCard(
    block: ChapterMediaBlock,
    anchorTextSlice: String,
    anchorGlobalStart: Int,
    activeSegmentRange: IntRange?,
    activeWordRange: IntRange?,
    isTtsActive: Boolean,
    isDescribing: Boolean,
    onDescribeWithAi: () -> Unit,
    onListen: () -> Unit,
    onTtsTextLayoutUpdate: ((TextLayoutResult?, LayoutCoordinates?, Int) -> Unit)? = null,
    onTtsMediaCoordsUpdate: ((LayoutCoordinates?) -> Unit)? = null
) {
    val theme = LocalReaderTheme.current
    var fullscreenOpen by remember { mutableStateOf(false) }
    val bitmap by produceFileBitmap(block.localImagePath)
    val labelText = block.altText.ifBlank {
        if (block.type == ChapterMediaType.FIGURE) "Figura" else "Imagem"
    }
    val descriptionText = block.caption.ifBlank {
        block.aiDescription ?: anchorTextSlice.trim()
    }
    val hasDescription = descriptionText.isNotBlank()
    Card(
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            width = if (isTtsActive) 1.6.dp else 1.dp,
            color = if (isTtsActive) theme.primary else theme.glassBorder
        ),
        colors = CardDefaults.cardColors(
            containerColor = if (isTtsActive) {
                theme.primaryContainer.copy(alpha = 0.34f)
            } else {
                theme.glassSurface
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                if (isTtsActive) {
                    onTtsMediaCoordsUpdate?.invoke(coords)
                }
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Rounded.Image,
                        contentDescription = null,
                        tint = theme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    TtsHighlightedMediaText(
                        text = labelText,
                        globalStartOffset = anchorGlobalStart,
                        activeSegmentRange = activeSegmentRange,
                        activeWordRange = activeWordRange,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = theme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayoutUpdate = onTtsTextLayoutUpdate
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onListen, modifier = Modifier.size(34.dp)) {
                        Icon(
                            Icons.Rounded.VolumeUp,
                            contentDescription = "Ouvir figura",
                            tint = if (isTtsActive) theme.primary else theme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    if (!hasDescription) {
                        AssistChip(
                            onClick = onDescribeWithAi,
                            enabled = !isDescribing,
                            label = {
                                Text(if (isDescribing) "Descrevendo..." else "Descrever IA")
                            },
                            leadingIcon = {
                                if (isDescribing) {
                                    CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                                } else {
                                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                                }
                            }
                        )
                    }
                }
            }
            if (bitmap != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 140.dp, max = 260.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(theme.surfaceVariant.copy(alpha = 0.45f))
                        .clickable { fullscreenOpen = true }
                ) {
                    Image(
                        bitmap = bitmap!!.asImageBitmap(),
                        contentDescription = labelText,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 140.dp, max = 250.dp)
                    )
                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(Icons.Rounded.ZoomIn, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                            Text("Ampliar", style = MaterialTheme.typography.labelSmall, color = Color.White)
                        }
                    }
                }
            }
            if (hasDescription) {
                val descStart = if (anchorTextSlice.contains(descriptionText)) {
                    anchorGlobalStart + anchorTextSlice.indexOf(descriptionText)
                } else {
                    anchorGlobalStart
                }
                TtsHighlightedMediaText(
                    text = descriptionText,
                    globalStartOffset = descStart,
                    activeSegmentRange = activeSegmentRange,
                    activeWordRange = activeWordRange,
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.onSurfaceVariant,
                    onTextLayoutUpdate = onTtsTextLayoutUpdate
                )
            }
        }
    }
    if (fullscreenOpen && bitmap != null) {
        Dialog(
            onDismissRequest = { fullscreenOpen = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            var zoom by remember { mutableFloatStateOf(1f) }
            var panX by remember { mutableFloatStateOf(0f) }
            var panY by remember { mutableFloatStateOf(0f) }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.94f))
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, gestureZoom, _ ->
                            val nextZoom = (zoom * gestureZoom).coerceIn(1f, 4f)
                            zoom = nextZoom
                            if (nextZoom > 1f) {
                                panX += pan.x
                                panY += pan.y
                            } else {
                                panX = 0f
                                panY = 0f
                            }
                        }
                    }
            ) {
                Image(
                    bitmap = bitmap!!.asImageBitmap(),
                    contentDescription = labelText,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp)
                        .graphicsLayer(
                            scaleX = zoom,
                            scaleY = zoom,
                            translationX = panX,
                            translationY = panY
                        )
                )
                IconButton(
                    onClick = { fullscreenOpen = false },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .statusBarsPadding()
                        .padding(12.dp)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Fechar", tint = Color.White)
                }
            }
        }
    }
}

@Composable
private fun ChapterMediaTableCard(
    block: ChapterMediaBlock,
    anchorTextSlice: String,
    anchorGlobalStart: Int,
    activeSegmentRange: IntRange?,
    activeWordRange: IntRange?,
    isTtsActive: Boolean,
    onListen: () -> Unit,
    onTtsTextLayoutUpdate: ((TextLayoutResult?, LayoutCoordinates?, Int) -> Unit)? = null,
    onTtsMediaCoordsUpdate: ((LayoutCoordinates?) -> Unit)? = null
) {
    val theme = LocalReaderTheme.current
    val headers = block.tableHeaders
    val rows = block.tableRows
    val activeAudioRange = activeWordRange ?: activeSegmentRange
    val activeWordClean = remember(anchorTextSlice, anchorGlobalStart, activeAudioRange) {
        val r = activeAudioRange ?: return@remember ""
        if (anchorTextSlice.isEmpty() || r.first < anchorGlobalStart || r.first >= anchorGlobalStart + anchorTextSlice.length) {
            ""
        } else {
            val s = (r.first - anchorGlobalStart).coerceIn(0, anchorTextSlice.length - 1)
            val e = ((r.last + 1) - anchorGlobalStart).coerceIn(s + 1, anchorTextSlice.length)
            anchorTextSlice.substring(s, e).trim()
        }
    }
    Card(
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(
            width = if (isTtsActive) 1.6.dp else 1.dp,
            color = if (isTtsActive) theme.primary else theme.glassBorder
        ),
        colors = CardDefaults.cardColors(
            containerColor = if (isTtsActive) {
                theme.primaryContainer.copy(alpha = 0.34f)
            } else {
                theme.glassSurface
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                if (isTtsActive) {
                    onTtsMediaCoordsUpdate?.invoke(coords)
                }
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        Icons.Rounded.TableChart,
                        contentDescription = null,
                        tint = theme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    TtsHighlightedMediaText(
                        text = block.altText.ifBlank { "Tabela" },
                        globalStartOffset = anchorGlobalStart,
                        activeSegmentRange = activeSegmentRange,
                        activeWordRange = activeWordRange,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = theme.onSurface,
                        onTextLayoutUpdate = onTtsTextLayoutUpdate
                    )
                }
                IconButton(onClick = onListen, modifier = Modifier.size(34.dp)) {
                    Icon(
                        Icons.Rounded.VolumeUp,
                        contentDescription = "Ouvir tabela",
                        tint = if (isTtsActive) theme.primary else theme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (block.caption.isNotBlank()) {
                val capStart = if (anchorTextSlice.contains(block.caption)) {
                    anchorGlobalStart + anchorTextSlice.indexOf(block.caption)
                } else {
                    anchorGlobalStart
                }
                TtsHighlightedMediaText(
                    text = block.caption,
                    globalStartOffset = capStart,
                    activeSegmentRange = activeSegmentRange,
                    activeWordRange = activeWordRange,
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.onSurfaceVariant,
                    onTextLayoutUpdate = onTtsTextLayoutUpdate
                )
            }
            if (headers.isNotEmpty() || rows.isNotEmpty()) {
                val hScroll = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(hScroll)
                        .clip(RoundedCornerShape(12.dp))
                        .border(0.8.dp, theme.outline.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                ) {
                    if (headers.isNotEmpty()) {
                        val headerJoined = headers.joinToString(" ")
                        val isHeaderRowActive = isTtsActive && (
                            activeWordClean.isNotBlank() && matchesWholeWord(headerJoined, activeWordClean) ||
                                activeAudioRange?.let { r ->
                                    val hStart = if (anchorTextSlice.contains(headers.first())) {
                                        anchorGlobalStart + anchorTextSlice.indexOf(headers.first())
                                    } else anchorGlobalStart
                                    val hEnd = hStart + headerJoined.length
                                    r.first < hEnd && r.last >= hStart
                                } == true
                            )
                        Row(
                            modifier = Modifier
                                .background(
                                    if (isHeaderRowActive) theme.primary.copy(alpha = 0.34f)
                                    else theme.primaryContainer.copy(alpha = 0.65f)
                                )
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            headers.forEach { header ->
                                val cellWordMatch = isHeaderRowActive && matchesWholeWord(header, activeWordClean)
                                Text(
                                    text = header,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = if (cellWordMatch) theme.onSurface else theme.onPrimaryContainer,
                                    modifier = Modifier
                                        .widthIn(min = 90.dp, max = 180.dp)
                                        .then(
                                            if (cellWordMatch) {
                                                Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(theme.wordHighlightBg.copy(alpha = 0.85f))
                                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                                            } else Modifier
                                        )
                                )
                            }
                        }
                    }
                    rows.forEachIndexed { rIdx, row ->
                        val rowJoined = row.joinToString(" ")
                        val isRowActive = isTtsActive && activeWordClean.isNotBlank() && matchesWholeWord(rowJoined, activeWordClean)
                        Row(
                            modifier = Modifier
                                .background(
                                    when {
                                        isRowActive -> theme.primary.copy(alpha = 0.26f)
                                        rIdx % 2 == 0 -> theme.surface.copy(alpha = 0.55f)
                                        else -> theme.surfaceVariant.copy(alpha = 0.35f)
                                    }
                                )
                                .padding(horizontal = 10.dp, vertical = 7.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            row.forEach { cell ->
                                val cellWordMatch = isRowActive && matchesWholeWord(cell, activeWordClean)
                                Text(
                                    text = cell,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        fontWeight = if (cellWordMatch) FontWeight.Bold else FontWeight.Normal
                                    ),
                                    color = if (cellWordMatch) theme.onSurface else theme.onSurface,
                                    modifier = Modifier
                                        .widthIn(min = 90.dp, max = 180.dp)
                                        .then(
                                            if (cellWordMatch) {
                                                Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(theme.wordHighlightBg.copy(alpha = 0.85f))
                                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                                            } else Modifier
                                        )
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
private fun produceFileBitmap(path: String?): androidx.compose.runtime.State<Bitmap?> {
    val state = remember(path) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(path) {
        if (path.isNullOrBlank()) {
            state.value = null
            return@LaunchedEffect
        }
        state.value = withContext(Dispatchers.IO) {
            runCatching {
                val file = File(path)
                if (!file.exists() || file.length() <= 0L) return@runCatching null
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.absolutePath, bounds)
                var sample = 1
                while (bounds.outWidth / sample > 1600 || bounds.outHeight / sample > 1600) {
                    sample *= 2
                }
                BitmapFactory.decodeFile(file.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
            }.getOrNull()
        }
    }
    return state
}

@Composable
private fun ChapterSelectableTextBlock(
    text: String,
    globalCharOffset: Int,
    highlights: List<HighlightEntity>,
    headings: List<ChapterHeading>,
    activeSelectionRange: IntRange?,
    activeSegmentRange: IntRange?,
    activeWordRange: IntRange?,
    preferences: ReaderPreferences,
    hasOpenSelection: Boolean,
    isReaderChromeHidden: Boolean = false,
    onShowCustomMenu: (Rect, Int, Int) -> Unit,
    onClearSelection: () -> Unit,
    onWordTapped: (Int) -> Unit,
    onTtsTextLayoutUpdate: ((TextLayoutResult?, LayoutCoordinates?, Int) -> Unit)? = null
) {
    val haptics = LocalHapticFeedback.current
    val composeAlign = preferences.textAlign.composeAlign
    val fontWeight = if (preferences.isBoldText) FontWeight.SemiBold else FontWeight.Normal
    val lineHeightSp = preferences.fontSizeSp * preferences.lineHeightMultiplier
    val visibleHighlights = remember(highlights, globalCharOffset, text.length) {
        val localEnd = globalCharOffset + text.length
        highlights.filter { it.endOffset > globalCharOffset && it.startOffset < localEnd }
    }
    val paragraphRanges = remember(text, preferences.paragraphSpacingDp) {
        val list = mutableListOf<IntRange>()
        var idx = 0
        while (idx < text.length) {
            val nl = text.indexOf('\n', idx)
            val end = if (nl >= 0) nl else text.length
            if (end > idx) {
                list.add(idx until end)
            }
            idx = if (nl >= 0) nl + 1 else text.length
        }
        if (list.isEmpty() && text.isNotEmpty()) {
            list.add(0 until text.length)
        }
        list
    }
    Column(
        verticalArrangement = Arrangement.spacedBy(preferences.paragraphSpacingDp.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        paragraphRanges.forEach { pRange ->
            val pText = text.substring(pRange.first, pRange.last + 1)
            val pGlobalStart = globalCharOffset + pRange.first
            val pGlobalEnd = globalCharOffset + pRange.last + 1
            val pHighlights = remember(visibleHighlights, pGlobalStart, pGlobalEnd) {
                visibleHighlights.mapNotNull { hl ->
                    val s = (hl.startOffset - pGlobalStart).coerceAtLeast(0)
                    val e = (hl.endOffset - pGlobalStart).coerceAtMost(pText.length)
                    if (e > s) hl to (s until e) else null
                }
            }
            val pSelRange: IntRange? = remember(activeSelectionRange, pGlobalStart, pGlobalEnd) {
                val r = activeSelectionRange ?: return@remember null
                val s = (r.first - pGlobalStart).coerceAtLeast(0)
                val e = (r.last - pGlobalStart).coerceAtMost(pText.length)
                if (e > s) s until e else null
            }
            val pSegRange: IntRange? = remember(activeSegmentRange, pGlobalStart, pGlobalEnd) {
                val r = activeSegmentRange ?: return@remember null
                if (r.first >= pGlobalEnd || r.last < pGlobalStart) null
                else {
                    val s = (r.first - pGlobalStart).coerceIn(0, (pText.length - 1).coerceAtLeast(0))
                    val e = (r.last - pGlobalStart).coerceIn(s, (pText.length - 1).coerceAtLeast(0))
                    s..e
                }
            }
            val pWordRange: IntRange? = remember(activeWordRange, pGlobalStart, pGlobalEnd) {
                val r = activeWordRange ?: return@remember null
                if (r.first >= pGlobalEnd || r.last < pGlobalStart) null
                else {
                    val s = (r.first - pGlobalStart).coerceIn(0, (pText.length - 1).coerceAtLeast(0))
                    val e = (r.last - pGlobalStart).coerceIn(s, (pText.length - 1).coerceAtLeast(0))
                    s..e
                }
            }
            val isParagraphAudioActive = (pSegRange != null || pWordRange != null) && pText.isNotEmpty()
            val pSelStart = pSelRange?.first ?: -1
            val pSelEnd = pSelRange?.last ?: -1
            var dragRange by remember(pRange.first, pSelStart, pSelEnd) {
                mutableStateOf<IntRange?>(pSelRange)
            }
            var textLayout by remember(pRange.first, pText) {
                mutableStateOf<TextLayoutResult?>(null)
            }
            var layoutCoords by remember(pRange.first, pText) {
                mutableStateOf<LayoutCoordinates?>(null)
            }
            LaunchedEffect(isParagraphAudioActive, textLayout, layoutCoords, pRange.first, onTtsTextLayoutUpdate) {
                if (isParagraphAudioActive && onTtsTextLayoutUpdate != null && textLayout != null && layoutCoords?.isAttached == true) {
                    onTtsTextLayoutUpdate(textLayout, layoutCoords, pRange.first)
                }
            }
            val currentTextLayout by rememberUpdatedState(textLayout)
            val currentLayoutCoords by rememberUpdatedState(layoutCoords)
            val currentHasOpenSelection by rememberUpdatedState(hasOpenSelection)
            val currentAutoHideTabsOnRead by rememberUpdatedState(preferences.autoHideTabsOnRead)
            val currentIsReaderChromeHidden by rememberUpdatedState(isReaderChromeHidden)
            val currentPSelRange by rememberUpdatedState(pSelRange)
            val currentOnWordTapped by rememberUpdatedState(onWordTapped)
            val currentOnShowCustomMenu by rememberUpdatedState(onShowCustomMenu)
            val currentOnClearSelection by rememberUpdatedState(onClearSelection)
            HighlightedChapterText(
                pText = pText,
                pHighlights = pHighlights,
                pSelRange = dragRange ?: pSelRange,
                pSegRange = pSegRange,
                pWordRange = pWordRange,
                preferences = preferences,
                lineHeightSp = lineHeightSp,
                fontWeight = fontWeight,
                composeAlign = composeAlign,
                onTextLayoutReady = { layout ->
                    textLayout = layout
                    if (isParagraphAudioActive && onTtsTextLayoutUpdate != null && layoutCoords?.isAttached == true) {
                        onTtsTextLayoutUpdate(layout, layoutCoords, pRange.first)
                    }
                },
                onCoordsReady = { coords ->
                    layoutCoords = coords
                    if (isParagraphAudioActive && onTtsTextLayoutUpdate != null && textLayout != null && coords.isAttached) {
                        onTtsTextLayoutUpdate(textLayout, coords, pRange.first)
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(pText, pRange.first) {
                        detectTapGestures(
                            onTap = { tapOffset ->
                                if (currentHasOpenSelection || currentPSelRange != null) {
                                    dragRange = null
                                    currentOnClearSelection()
                                    return@detectTapGestures
                                }
                                if (currentAutoHideTabsOnRead && currentIsReaderChromeHidden) {
                                    currentOnWordTapped(-1)
                                    return@detectTapGestures
                                }
                                val tl = currentTextLayout
                                if (tl == null || pText.isEmpty()) {
                                    currentOnWordTapped(-1)
                                    return@detectTapGestures
                                }
                                val off = tl.getOffsetForPosition(tapOffset).coerceIn(0, pText.length - 1)
                                val charBox = runCatching { tl.getBoundingBox(off) }.getOrNull()
                                val isNearRenderedGlyph = charBox != null &&
                                    tapOffset.x >= charBox.left - 24f &&
                                    tapOffset.x <= charBox.right + 24f &&
                                    tapOffset.y >= charBox.top - 16f &&
                                    tapOffset.y <= charBox.bottom + 16f
                                if (isNearRenderedGlyph) {
                                    currentOnWordTapped(pRange.first + off)
                                } else {
                                    currentOnWordTapped(-1)
                                }
                            },
                            onDoubleTap = { doubleTapOffset ->
                                if (currentAutoHideTabsOnRead && currentIsReaderChromeHidden &&
                                    !currentHasOpenSelection && currentPSelRange == null
                                ) {
                                    currentOnWordTapped(-1)
                                    return@detectTapGestures
                                }
                                val tl = currentTextLayout
                                val coords = currentLayoutCoords
                                if (tl != null && pText.isNotEmpty() && coords != null && coords.isAttached) {
                                    val centerOff = tl.getOffsetForPosition(doubleTapOffset).coerceIn(0, pText.length - 1)
                                    val charBox = runCatching { tl.getBoundingBox(centerOff) }.getOrNull()
                                    val isNearRenderedGlyph = charBox != null &&
                                        doubleTapOffset.x >= charBox.left - 28f &&
                                        doubleTapOffset.x <= charBox.right + 28f
                                    val word = if (isNearRenderedGlyph) expandToWordBounds(pText, centerOff) else null
                                    if (word != null) {
                                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        val wordBounds = computeSpanLineBounds(tl, pText.length, word.first, word.last + 1)
                                        val localLeft = wordBounds.minOfOrNull { it.left } ?: tl.getBoundingBox(word.first).left
                                        val localTop = wordBounds.minOfOrNull { it.top } ?: tl.getBoundingBox(word.first).top
                                        val localRight = wordBounds.maxOfOrNull { it.right } ?: tl.getBoundingBox(word.last.coerceIn(word.first, pText.length - 1)).right
                                        val localBottom = wordBounds.maxOfOrNull { it.bottom } ?: tl.getBoundingBox(word.last.coerceIn(word.first, pText.length - 1)).bottom
                                        val topLeftRoot = coords.localToRoot(Offset(localLeft, localTop))
                                        val bottomRightRoot = coords.localToRoot(Offset(localRight, localBottom))
                                        val rect = Rect(topLeftRoot.x, topLeftRoot.y, bottomRightRoot.x, bottomRightRoot.y)
                                        dragRange = word
                                        currentOnShowCustomMenu(rect, pRange.first + word.first, pRange.first + word.last + 1)
                                    }
                                }
                            }
                        )
                    }
                    .pointerInput(pText, pRange.first) {
                        var anchorWordStart = -1
                        var anchorWordEndInc = -1
                        detectDragGesturesAfterLongPress(
                            onDragStart = { startOffset ->
                                val tl = currentTextLayout ?: return@detectDragGesturesAfterLongPress
                                if (pText.isEmpty()) return@detectDragGesturesAfterLongPress
                                val hit = tl.getOffsetForPosition(startOffset).coerceIn(0, pText.length - 1)
                                val word = expandToWordBounds(pText, hit) ?: (hit..hit)
                                anchorWordStart = word.first
                                anchorWordEndInc = word.last
                                dragRange = anchorWordStart..anchorWordEndInc
                                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            },
                            onDrag = { change, _ ->
                                change.consume()
                                val tl = currentTextLayout ?: return@detectDragGesturesAfterLongPress
                                if (anchorWordStart < 0 || pText.isEmpty()) return@detectDragGesturesAfterLongPress
                                val curOff = tl.getOffsetForPosition(change.position).coerceIn(0, pText.length - 1)
                                val wordAtCur = expandToWordBounds(pText, curOff) ?: (curOff..curOff)
                                val s = minOf(anchorWordStart, wordAtCur.first).coerceIn(0, pText.length - 1)
                                val eInc = maxOf(anchorWordEndInc, wordAtCur.last).coerceIn(s, pText.length - 1)
                                dragRange = s..eInc
                            },
                            onDragEnd = {
                                val r = dragRange
                                val tl = currentTextLayout
                                val coords = currentLayoutCoords
                                if (r != null && r.last >= r.first && tl != null && coords != null && coords.isAttached && pText.isNotEmpty()) {
                                    val s = r.first.coerceIn(0, pText.length - 1)
                                    val e = (r.last + 1).coerceIn(s + 1, pText.length)
                                    val spanBounds = computeSpanLineBounds(tl, pText.length, s, e)
                                    val localLeft = spanBounds.minOfOrNull { it.left } ?: tl.getBoundingBox(s).left
                                    val localTop = spanBounds.minOfOrNull { it.top } ?: tl.getBoundingBox(s).top
                                    val localRight = spanBounds.maxOfOrNull { it.right } ?: tl.getBoundingBox(e - 1).right
                                    val localBottom = spanBounds.maxOfOrNull { it.bottom } ?: tl.getBoundingBox(e - 1).bottom
                                    val topLeftRoot = coords.localToRoot(Offset(localLeft, localTop))
                                    val bottomRightRoot = coords.localToRoot(Offset(localRight, localBottom))
                                    val rect = Rect(topLeftRoot.x, topLeftRoot.y, bottomRightRoot.x, bottomRightRoot.y)
                                    currentOnShowCustomMenu(rect, pRange.first + s, pRange.first + e)
                                }
                                anchorWordStart = -1
                                anchorWordEndInc = -1
                            },
                            onDragCancel = {
                                dragRange = currentPSelRange
                                anchorWordStart = -1
                                anchorWordEndInc = -1
                            }
                        )
                    }
            )
        }
    }
}

@Composable
private fun HighlightedChapterText(
    pText: String,
    pHighlights: List<Pair<HighlightEntity, IntRange>>,
    pSelRange: IntRange?,
    pSegRange: IntRange?,
    pWordRange: IntRange?,
    preferences: ReaderPreferences,
    lineHeightSp: Float,
    fontWeight: FontWeight,
    composeAlign: TextAlign,
    onTextLayoutReady: (TextLayoutResult) -> Unit,
    onCoordsReady: (LayoutCoordinates) -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current
    val annotated = remember(pText, pHighlights, pSelRange, pSegRange, pWordRange, theme, preferences) {
        buildAnnotatedString {
            append(pText)
            addStyle(SpanStyle(color = theme.onSurface), 0, pText.length)
            pHighlights.forEach { (hl, r) ->
                val s = r.first.coerceIn(0, pText.length)
                val e = (r.last + 1).coerceIn(s, pText.length)
                if (e > s) {
                    val style = preferences.markStyleFor(hl.id)
                    val resolved = resolveHighlightInk(
                        colorKey = hl.colorKey,
                        customColors = preferences.customHighlightColors
                    )
                    val fillBg = resolved.colorFor(theme.isDark)
                    val usesLightFill = when (style) {
                        HighlightMarkStyle.FILL,
                        HighlightMarkStyle.NEON_GLOW,
                        HighlightMarkStyle.GRADIENT_WASH,
                        HighlightMarkStyle.CALLIGRAPHY_TAPE -> true
                        HighlightMarkStyle.SOFT_PILL,
                        HighlightMarkStyle.UNDERLINE,
                        HighlightMarkStyle.DOUBLE_UNDERLINE,
                        HighlightMarkStyle.DASHED_UNDERLINE,
                        HighlightMarkStyle.DOTTED_UNDERLINE,
                        HighlightMarkStyle.WAVY,
                        HighlightMarkStyle.OUTLINE,
                        HighlightMarkStyle.BRACKET_SIDE,
                        HighlightMarkStyle.STRIKETHROUGH -> false
                    }
                    if (style == HighlightMarkStyle.STRIKETHROUGH) {
                        addStyle(
                            SpanStyle(
                                color = theme.onSurface.copy(alpha = 0.72f),
                                textDecoration = TextDecoration.LineThrough
                            ),
                            s,
                            e
                        )
                    } else if (usesLightFill && fillBg.luminance() > 0.6f && preferences.highlightOpacity > 0.65f) {
                        addStyle(SpanStyle(color = Color(0xFF12151E)), s, e)
                    } else if (theme.isDark && usesLightFill) {
                        addStyle(SpanStyle(color = Color.White), s, e)
                    }
                }
            }
            pSegRange?.let { r ->
                val s = r.first.coerceIn(0, pText.length)
                val e = (r.last + 1).coerceIn(s, pText.length)
                if (e > s) {
                    addStyle(
                        SpanStyle(
                            background = theme.primary.copy(alpha = if (theme.isDark) 0.14f else 0.09f),
                            color = theme.onSurface
                        ),
                        s,
                        e
                    )
                }
            }
            pSelRange?.let { r ->
                val s = r.first.coerceIn(0, pText.length)
                val e = (r.last + 1).coerceIn(s, pText.length)
                if (e > s) {
                    addStyle(
                        SpanStyle(
                            background = theme.primary.copy(alpha = 0.28f),
                            color = theme.onSurface
                        ),
                        s,
                        e
                    )
                }
            }
            pWordRange?.let { r ->
                val s = r.first.coerceIn(0, pText.length)
                val e = (r.last + 1).coerceIn(s, pText.length)
                if (e > s) {
                    addStyle(
                        SpanStyle(
                            color = if (theme.isDark) Color.White else theme.onSurface
                        ),
                        s,
                        e
                    )
                }
            }
        }
    }
    var textLayout by remember(pText) {
        mutableStateOf<TextLayoutResult?>(null)
    }
    Text(
        text = annotated,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontFamily = preferences.fontOption.fontFamily,
            fontSize = preferences.fontSizeSp.sp,
            lineHeight = lineHeightSp.sp,
            letterSpacing = preferences.letterSpacingSp.sp,
            fontWeight = fontWeight,
            textAlign = composeAlign,
            lineBreak = LineBreak.Paragraph,
            hyphens = if (preferences.hyphenationEnabled) Hyphens.Auto else Hyphens.None
        ),
        onTextLayout = { result ->
            textLayout = result
            onTextLayoutReady(result)
        },
        modifier = modifier
            .onGloballyPositioned { coords -> onCoordsReady(coords) }
            .drawWithContent {
                val tl = textLayout
                if (tl != null && pText.isNotEmpty()) {
                    pHighlights.forEach { (hl, r) ->
                        val s = r.first.coerceIn(0, pText.length)
                        val e = (r.last + 1).coerceIn(s, pText.length)
                        if (e > s) {
                            val bounds = computeSpanLineBounds(tl, pText.length, s, e)
                            val style = preferences.markStyleFor(hl.id)
                            val resolved = resolveHighlightInk(
                                colorKey = hl.colorKey,
                                customColors = preferences.customHighlightColors
                            )
                            drawHighlightBackgroundOrUnderline(
                                boundsList = bounds,
                                style = style,
                                swatchColor = resolved.swatch,
                                fillBgColor = resolved.colorFor(theme.isDark),
                                isDark = theme.isDark,
                                opacityScale = preferences.highlightOpacity
                            )
                        }
                    }
                    if (pWordRange != null) {
                        val wordBounds = computeSpanLineBounds(
                            layout = tl,
                            textLength = pText.length,
                            startOffset = pWordRange.first.coerceIn(0, pText.length - 1),
                            endOffset = (pWordRange.last + 1).coerceIn(1, pText.length),
                            trimWordEdgePunctuation = true
                        )
                        drawActiveWordPill(
                            boundsList = wordBounds,
                            haloColor = theme.glowPrimary,
                            pillFillColor = theme.wordHighlightBg,
                            borderColor = theme.glowPrimary,
                            haloAlpha = if (theme.isDark) 0.26f else 0.18f,
                            pillAlpha = if (theme.isDark) 0.80f else 0.86f,
                            borderAlpha = 0.90f,
                            haloPadDp = 5f,
                            pillPadDp = 3f,
                            borderWidthDp = 1.4f
                        )
                    }
                }
                drawContent()
                if (tl != null && pText.isNotEmpty()) {
                    pHighlights.forEach { (hl, r) ->
                        val s = r.first.coerceIn(0, pText.length)
                        val e = (r.last + 1).coerceIn(s, pText.length)
                        if (e > s) {
                            val style = preferences.markStyleFor(hl.id)
                            val bounds = computeSpanLineBounds(tl, pText.length, s, e)
                            val resolved = resolveHighlightInk(
                                colorKey = hl.colorKey,
                                customColors = preferences.customHighlightColors
                            )
                            drawHighlightForegroundOverlay(
                                boundsList = bounds,
                                style = style,
                                swatchColor = resolved.swatch
                            )
                        }
                    }
                }
            }
    )
}

@Composable
private fun FloatingCustomSelectionToolbar(
    menuRect: Rect,
    rootPositionInWindow: Offset,
    containerWidthPx: Float,
    containerHeightPx: Float,
    overlappingHighlights: List<HighlightEntity>,
    defaultMarkStyle: HighlightMarkStyle,
    customColors: List<CustomHighlightColor>,
    markStyleForId: (String) -> HighlightMarkStyle,
    onApplyHighlight: (HighlightMarkStyle, String) -> Unit,
    onRemoveHighlights: () -> Unit,
    onDictionary: () -> Unit,
    onSearch: () -> Unit,
    onGoogleSearch: () -> Unit,
    onListen: () -> Unit,
    onRepeatParagraph: () -> Unit = {},
    onPronunciation: () -> Unit,
    onEditText: () -> Unit,
    onSkipWord: () -> Unit,
    onRemoveText: () -> Unit,
    onOpenMorePanel: () -> Unit,
    onCopy: () -> Unit,
    onSelectAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val density = LocalDensity.current
    val marginPx = with(density) { 12.dp.toPx() }
    val toolbarHeightPx = with(density) { 152.dp.toPx() }
    val toolbarWidthPx = with(density) { (containerWidthPx - 24.dp.toPx()).coerceAtLeast(220f) }
    val localTop = menuRect.top - rootPositionInWindow.y
    val localBottom = menuRect.bottom - rootPositionInWindow.y
    val localCenterX = ((menuRect.left + menuRect.right) * 0.5f) - rootPositionInWindow.x
    val placeAbove = localTop - toolbarHeightPx - marginPx >= marginPx
    val targetY = if (placeAbove) {
        (localTop - toolbarHeightPx - marginPx).coerceIn(marginPx, (containerHeightPx - toolbarHeightPx - marginPx).coerceAtLeast(marginPx))
    } else {
        (localBottom + marginPx).coerceIn(marginPx, (containerHeightPx - toolbarHeightPx - marginPx).coerceAtLeast(marginPx))
    }
    val targetX = (localCenterX - toolbarWidthPx * 0.5f)
        .coerceIn(marginPx, (containerWidthPx - toolbarWidthPx - marginPx).coerceAtLeast(marginPx))
    val activeColorKey = overlappingHighlights.lastOrNull()?.colorKey ?: HighlightInkColor.AMBER.key
    var selectedColorKey by remember(activeColorKey) { mutableStateOf(activeColorKey) }
    var selectedMarkStyle by remember(activeColorKey, defaultMarkStyle) {
        mutableStateOf(
            overlappingHighlights.lastOrNull()?.let { markStyleForId(it.id) } ?: defaultMarkStyle
        )
    }
    val colorChoices = remember(customColors) {
        HighlightInkColor.entries.map { ink ->
            ink.key to ink.swatch
        } + customColors.map { c ->
            c.colorKey to c.swatch
        }
    }
    Surface(
        color = theme.glassSurfaceStrong,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, theme.glassBorder),
        shadowElevation = 10.dp,
        modifier = Modifier
            .offset { IntOffset(targetX.roundToInt(), targetY.roundToInt()) }
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .testTag("floating_selection_toolbar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                colorChoices.forEach { (key, swatchColor) ->
                    val isSelected = selectedColorKey.equals(key, ignoreCase = true)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(swatchColor)
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) theme.onSurface else Color.White.copy(alpha = 0.65f),
                                shape = CircleShape
                            )
                            .clickable {
                                selectedColorKey = key
                                onApplyHighlight(selectedMarkStyle, key)
                            }
                    ) {
                        if (isSelected) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (swatchColor.luminance() > 0.5f) Color.Black else Color.White)
                            )
                        }
                    }
                }
                if (overlappingHighlights.isNotEmpty()) {
                    AssistChip(
                        onClick = onRemoveHighlights,
                        label = { Text("Limpar", maxLines = 1) },
                        modifier = Modifier.testTag("floating_clear_highlight_chip")
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HighlightMarkStyle.entries.forEach { style ->
                    FilterChip(
                        selected = selectedMarkStyle == style,
                        onClick = {
                            selectedMarkStyle = style
                            onApplyHighlight(style, selectedColorKey)
                        },
                        leadingIcon = {
                            Icon(style.icon(), contentDescription = null, modifier = Modifier.size(15.dp))
                        },
                        label = { Text(style.shortLabelPt, maxLines = 1) },
                        modifier = Modifier.testTag("floating_style_${style.name.lowercase()}")
                    )
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                AssistChip(
                    onClick = onEditText,
                    label = { Text("Editar", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("floating_edit_text_chip")
                )
                AssistChip(
                    onClick = onRemoveText,
                    label = { Text("Remover", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("floating_remove_text_chip")
                )
                AssistChip(
                    onClick = onSkipWord,
                    label = { Text("Pular ao ler", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("floating_skip_word_chip")
                )
                AssistChip(
                    onClick = onDictionary,
                    label = { Text("Dicionário", maxLines = 1) },
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("floating_dictionary_chip")
                )
                AssistChip(
                    onClick = onListen,
                    label = { Text("Ouvir", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("floating_listen_chip")
                )
                AssistChip(
                    onClick = onRepeatParagraph,
                    label = { Text("Repetir §", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Rounded.Repeat, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("floating_repeat_paragraph_chip")
                )
                AssistChip(
                    onClick = onSearch,
                    label = { Text("Pesquisar", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("floating_search_chip")
                )
                AssistChip(
                    onClick = onGoogleSearch,
                    label = { Text("Google", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("floating_google_chip")
                )
                AssistChip(
                    onClick = onPronunciation,
                    label = { Text("Pronúncia", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("floating_pronunciation_chip")
                )
                AssistChip(
                    onClick = onOpenMorePanel,
                    label = { Text("Nota & IA", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("floating_more_panel_chip")
                )
                AssistChip(
                    onClick = onCopy,
                    label = { Text("Copiar", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("floating_copy_chip")
                )
                AssistChip(
                    onClick = onSelectAll,
                    label = { Text("Tudo", maxLines = 1) },
                    leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    modifier = Modifier.testTag("floating_select_all_chip")
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Fechar menu", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

internal enum class NarrationReturnDirection { UP, DOWN }

internal fun computeNarrationReturnIndicator(
    isAudioPlaying: Boolean,
    activeAudioChapterId: String?,
    chapters: List<ChapterEntity>,
    currentReadingChapterIndex: Int,
    isContinuousMode: Boolean,
    continuousRows: List<ContinuousReaderRow>,
    firstVisibleContinuousRow: Int,
    lastVisibleContinuousRow: Int,
    activeAudioCharOffset: Int?,
    isPdfNormalMode: Boolean,
    currentPdfPageIndex: Int,
    sameChapterLineMidYInRoot: Float?,
    viewportTopInRoot: Float,
    viewportHeightPx: Float
): NarrationReturnDirection? {
    if (!isAudioPlaying || activeAudioChapterId == null) return null
    val audioCh = chapters.firstOrNull { it.id == activeAudioChapterId } ?: return null
    if (isContinuousMode && continuousRows.isNotEmpty()) {
        val targetIdx = findContinuousRowIndexForAudio(
            rows = continuousRows,
            chapterId = activeAudioChapterId,
            audioCharOffset = activeAudioCharOffset
        ).coerceIn(0, continuousRows.lastIndex)
        return when {
            targetIdx < firstVisibleContinuousRow -> NarrationReturnDirection.UP
            targetIdx > lastVisibleContinuousRow -> NarrationReturnDirection.DOWN
            else -> null
        }
    }
    if (isPdfNormalMode) {
        val audioPage = audioCh.pdfPageIndex.takeIf { it >= 0 } ?: audioCh.chapterIndex
        return when {
            audioPage < currentPdfPageIndex -> NarrationReturnDirection.UP
            audioPage > currentPdfPageIndex -> NarrationReturnDirection.DOWN
            else -> null
        }
    }
    if (audioCh.chapterIndex < currentReadingChapterIndex) return NarrationReturnDirection.UP
    if (audioCh.chapterIndex > currentReadingChapterIndex) return NarrationReturnDirection.DOWN
    val lineY = sameChapterLineMidYInRoot ?: return null
    if (viewportHeightPx <= 0f) return null
    val topBound = viewportTopInRoot + viewportHeightPx * 0.08f
    val bottomBound = viewportTopInRoot + viewportHeightPx * 0.92f
    return when {
        lineY < topBound -> NarrationReturnDirection.UP
        lineY > bottomBound -> NarrationReturnDirection.DOWN
        else -> null
    }
}

@Composable
private fun NotesAudioMiniBar(
    state: NotesAudioUiState,
    onTogglePlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onOpenVoiceSynthesis: () -> Unit = {},
    onClose: () -> Unit
) {
    val theme = LocalReaderTheme.current
    Surface(
        color = theme.primaryContainer,
        tonalElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .testTag("notes_audio_mini_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                Icons.Rounded.VolumeUp,
                contentDescription = null,
                tint = theme.onPrimaryContainer,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f).padding(start = 4.dp)) {
                Text(
                    text = state.currentTitle.ifBlank { "Ouvindo notas" },
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = theme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (state.totalCount > 0) "Nota ${state.currentIndex + 1}/${state.totalCount}" else "Reproduzindo",
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onPrimaryContainer.copy(alpha = 0.8f),
                    maxLines = 1
                )
            }
            IconButton(
                onClick = onOpenVoiceSynthesis,
                modifier = Modifier.testTag("notes_mini_bar_voice_btn")
            ) {
                Icon(
                    Icons.Rounded.RecordVoiceOver,
                    contentDescription = "Alterar voz das notas",
                    tint = theme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onPrev) {
                Icon(
                    Icons.Rounded.SkipPrevious,
                    contentDescription = "Nota anterior",
                    tint = theme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
            FilledIconButton(
                onClick = onTogglePlayPause,
                modifier = Modifier.size(48.dp)
            ) {
                Icon(
                    if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pausar notas" else "Reproduzir notas",
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(onClick = onNext) {
                Icon(
                    Icons.Rounded.SkipNext,
                    contentDescription = "Próxima nota",
                    tint = theme.onPrimaryContainer,
                    modifier = Modifier.size(20.dp)
                )
            }
            IconButton(onClick = onClose) {
                Icon(
                    Icons.Rounded.Close,
                    contentDescription = "Fechar áudio das notas",
                    tint = theme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun AudiobookAndProgressDock(
    chapter: ChapterEntity,
    chapterIndex: Int,
    totalChapters: Int,
    chapterScrollFraction: Float,
    bookProgressFraction: Float,
    remainingChapterSec: Int,
    remainingBookSec: Int,
    elapsedBeforeChapterSec: Int,
    bookTotalSec: Int,
    layoutStyle: ReaderLayoutStyle,
    audioState: AudioPlaybackUiState,
    sleepTimerState: SleepTimerUiState,
    batchDownloadState: BatchDownloadState,
    voiceChipLabel: String,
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
    paragraphRepeatState: ParagraphRepeatState = ParagraphRepeatState(),
    onOpenRepeatSheet: () -> Unit = {}
) {
    ModernAudiobookDock(
        chapter = chapter,
        chapterIndex = chapterIndex,
        totalChapters = totalChapters,
        chapterScrollFraction = chapterScrollFraction,
        bookProgressFraction = bookProgressFraction,
        remainingChapterSec = remainingChapterSec,
        remainingBookSec = remainingBookSec,
        elapsedBeforeChapterSec = elapsedBeforeChapterSec,
        bookTotalSec = bookTotalSec,
        audioState = audioState,
        sleepTimerState = sleepTimerState,
        batchDownloadState = batchDownloadState,
        voiceChipLabel = voiceChipLabel,
        speechRate = speechRate,
        onOpenVoiceSynthesis = onOpenVoiceSynthesis,
        onSeekFraction = onSeekFraction,
        onTogglePlayPause = onTogglePlayPause,
        onSkipPrev = onSkipPrev,
        onSkipNext = onSkipNext,
        onOpenSleepTimer = onOpenSleepTimer,
        onOpenDownloadSheet = onOpenDownloadSheet,
        onCycleRate = onCycleRate,
        repeatState = repeatState,
        paragraphRepeatState = paragraphRepeatState,
        onOpenRepeatSheet = onOpenRepeatSheet
    )
}

internal enum class ReaderTextTapOutcome {
    DISMISS_SELECTION,
    REVEAL_CHROME,
    OPEN_HIGHLIGHT_OR_WORD_MENU,
    HIDE_CHROME,
    NO_OP
}

internal fun resolveReaderTextTapOutcome(
    hasOpenSelection: Boolean,
    autoHideTabsOnRead: Boolean,
    isReaderChromeHidden: Boolean,
    tapWordQuickMenuEnabled: Boolean,
    hasHitHighlight: Boolean,
    hasHitWordOrGlyph: Boolean,
    allowHighlightWhenQuickMenuOff: Boolean = false
): ReaderTextTapOutcome {
    if (hasOpenSelection) return ReaderTextTapOutcome.DISMISS_SELECTION
    if (autoHideTabsOnRead && isReaderChromeHidden) return ReaderTextTapOutcome.REVEAL_CHROME
    if (hasHitHighlight && (tapWordQuickMenuEnabled || allowHighlightWhenQuickMenuOff)) {
        return ReaderTextTapOutcome.OPEN_HIGHLIGHT_OR_WORD_MENU
    }
    if (hasHitWordOrGlyph && tapWordQuickMenuEnabled) {
        return ReaderTextTapOutcome.OPEN_HIGHLIGHT_OR_WORD_MENU
    }
    if (autoHideTabsOnRead) return ReaderTextTapOutcome.HIDE_CHROME
    return ReaderTextTapOutcome.NO_OP
}

