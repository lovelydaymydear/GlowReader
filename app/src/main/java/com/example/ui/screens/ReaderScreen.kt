package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowDown
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewDay
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import androidx.compose.ui.text.ParagraphStyle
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
import com.example.data.local.PdfWordBox
import com.example.data.local.ReaderLayoutStyle
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderReadingMode
import com.example.data.local.ReaderTextAlign
import com.example.data.local.parseChapterHeadingsJson
import com.example.data.local.parseChapterMediaBlocksJson
import com.example.data.local.parsePdfWordBoxesJson
import com.example.data.remote.DictionaryLookupResult
import com.example.data.remote.SmartBookmarkSuggestion
import com.example.data.remote.SmartChapterInsight
import com.example.data.remote.SmartIndexEntry
import com.example.engine.AudioExportFormat
import com.example.engine.AudioPlaybackUiState
import com.example.engine.NotesAudioUiState
import com.example.engine.SleepTimerMode
import com.example.engine.EpisodeExportFormat
import com.example.engine.SleepTimerUiState
import com.example.ui.AiTaskState
import com.example.ui.BatchDownloadState
import com.example.ui.ChapterSearchMatch
import com.example.ui.GeminiChatMessage
import com.example.ui.PendingScrollTarget
import com.example.ui.components.AudiobookPlayerScreen
import com.example.ui.components.ModernAudiobookDock
import com.example.ui.components.computeSpanLineBounds
import com.example.ui.components.drawHighlightBackgroundOrUnderline
import com.example.ui.components.drawHighlightForegroundOverlay
import com.example.ui.components.icon
import com.example.ui.sheets.ExportBookSheet
import com.example.ui.sheets.InAppGoogleSearchSheet
import com.example.ui.sheets.PlayerSpeechSynthesisSheet
import com.example.ui.sheets.PronunciationRuleEditDialog
import com.example.ui.sheets.SleepTimerSheet
import com.example.ui.sheets.SmartChaptersSheet
import com.example.ui.sheets.SmartIndexAndChaptersSheet
import com.example.ui.theme.AccentColorOption
import com.example.ui.theme.AmbientGlowBackdrop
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

private enum class ReaderInnerTab(val label: String, val tag: String) {
    READ("Leitura", "reader_tab_read"),
    SEARCH("Pesquisar", "reader_tab_search"),
    GEMINI("IA Leitor", "reader_tab_gemini"),
    DEFINITIONS("Definições", "reader_tab_definitions")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderScreen(
    book: BookEntity?,
    chapters: List<ChapterEntity>,
    highlights: List<HighlightEntity>,
    allBookHighlights: List<HighlightEntity>,
    preferences: ReaderPreferences,
    audioState: AudioPlaybackUiState,
    sleepTimerState: SleepTimerUiState = SleepTimerUiState(),
    notesAudioState: NotesAudioUiState = NotesAudioUiState(),
    sleepTimerExpiredEvent: Flow<Unit> = emptyFlow(),
    batchDownloadState: BatchDownloadState,
    smartInsightState: AiTaskState<SmartChapterInsight>,
    smartIndexState: AiTaskState<List<SmartIndexEntry>> = AiTaskState.Idle,
    translationState: AiTaskState<String>,
    dictionaryState: AiTaskState<DictionaryLookupResult>,
    showTranslatedChapter: Boolean,
    isImporting: Boolean,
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
    onDownloadEntireBookAudio: () -> Unit,
    onExportChaptersAudio: (List<Int>, AudioExportFormat) -> Unit = { _, _ -> },
    onExportChaptersAudioToFolder: (List<Int>, AudioExportFormat) -> Unit = { _, _ -> },
    onCancelBatchDownload: () -> Unit,
    onCycleSpeechRate: () -> Unit,
    onSwitchTtsEngine: (String) -> Unit,
    onTtsUseMicrosoftOnlineChange: (Boolean) -> Unit = {},
    onTtsOnlineBackendChange: (String) -> Unit = {},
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
    onPlayerVisualStyleChange: (PlayerVisualStyle) -> Unit = {},
    onAudiobookPlayerModeChange: (Boolean) -> Unit = {},
    onAudiobookPlayerShowTextChange: (Boolean) -> Unit = {},
    onAudiobookPlayerLayoutChange: (AudiobookPlayerLayout) -> Unit = {},
    isAudiobookFullscreen: Boolean = false,
    onAudiobookFullscreenChange: (Boolean) -> Unit = {},
    onAutoHideTabsOnReadChange: (Boolean) -> Unit,
    onTapWordQuickMenuChange: (Boolean) -> Unit,
    onShowPageFrameChange: (Boolean) -> Unit,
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
    onTextAlignChange: (ReaderTextAlign) -> Unit,
    onBoldTextChange: (Boolean) -> Unit,
    onAutoScrollSpeedChange: (Float) -> Unit,
    onAudioNarrationModeChange: (AudioNarrationMode) -> Unit,
    onTranslationLangChange: (String) -> Unit,
    onAnalyzeChapter: () -> Unit,
    onGenerateSmartIndex: () -> Unit = {},
    onCheckBookUpdates: () -> Unit = {},
    onSaveSmartBookmark: (SmartBookmarkSuggestion) -> Unit,
    onTranslateChapter: (String) -> Unit,
    onToggleTranslatedView: (Boolean) -> Unit,
    onLookupDictionary: (String, String) -> Unit,
    onBookSearchQueryChange: (String) -> Unit,
    onSelectSearchMatch: (ChapterSearchMatch) -> Unit,
    onConsumePendingScrollRatio: () -> Unit,
    onSendGeminiMessage: (String) -> Unit,
    onClearGeminiChat: () -> Unit,
    onSelectAiProvider: (AiProviderOption) -> Unit = {},
    onSelectAiModel: (AiProviderOption, String) -> Unit = { _, _ -> },
    onSaveAiApiKey: (AiProviderOption, String) -> Unit = { _, _ -> },
    onPreferredTranslatorEngineChange: (String) -> Unit = {},
    onLookupDictionaryWithSource: (String, String, String?) -> Unit = { t, s, _ -> onLookupDictionary(t, s) },
    onTranslateSelectionInline: (String, String) -> Unit = { _, _ -> },
    onExtractPdfPageOcr: (Bitmap, Int, String, Boolean) -> Unit = { bmp, idx, _, _ -> onExtractPdfPageWithGemini(bmp, idx) },
    onPdfNaturalScrollVerticalChange: (Boolean) -> Unit = {},
    onOcrLanguageChange: (String) -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
    onSaveHighlight: (Int, Int, String, String, String, HighlightMarkStyle, Int?) -> Unit,
    onRemoveHighlightsInRange: (Int, Int, Int) -> Unit = { _, _, _ -> },
    onAddBookmark: (String, String, Int, Int?) -> Unit,
    onExportEpub: () -> Unit,
    onExportPdf: () -> Unit,
    onExportMarkdown: () -> Unit = {},
    onExportTxt: () -> Unit = {},
    onExportAllEpisodesToFolder: (EpisodeExportFormat) -> Unit = {},
    onOpenExternalReader: (Boolean) -> Unit,
    onGoToLibrary: () -> Unit
) {
    if (book == null || chapters.isEmpty()) {
        AmbientGlowBackdrop {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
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
    var showVoiceSynthesisSheet by remember { mutableStateOf(false) }
    var pronunciationTargetWord by remember { mutableStateOf<String?>(null) }
    var googleSearchQuery by remember { mutableStateOf<String?>(null) }
    var activeSelection by remember(book.id) { mutableStateOf<ActiveTextSelection?>(null) }
    var floatingMenuState by remember(book.id) { mutableStateOf<FloatingSelectionMenuState?>(null) }
    var isAutoScrolling by remember(book.id) { mutableStateOf(false) }
    var isReaderChromeHidden by remember(book.id) { mutableStateOf(preferences.autoHideTabsOnRead) }
    var showTopOverflowMenu by remember { mutableStateOf(false) }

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

    val displayedText = remember(currentChapter, showTranslatedChapter, translationState) {
        when {
            showTranslatedChapter && translationState is AiTaskState.Streaming -> translationState.partialText
            showTranslatedChapter && !currentChapter.translatedText.isNullOrBlank() -> currentChapter.translatedText
            else -> currentChapter.contentText
        }
    }

    val isPdfNormalMode = book.format == "PDF" && !book.pdfReflowEnabled && !book.localFilePath.isNullOrBlank()
    val isContinuousMode = preferences.readingMode == ReaderReadingMode.CONTINUOUS_VERTICAL && !isPdfNormalMode

    val continuousRows = remember(isContinuousMode, chapters, showTranslatedChapter) {
        if (isContinuousMode) {
            buildContinuousReaderRows(
                chapters = chapters,
                showTranslatedChapter = showTranslatedChapter,
                maxTextChunkChars = 2200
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
    var userBrowsingAwayFromTts by remember(book.id, audioState.activeChapterId) { mutableStateOf(false) }
    var scrollInteractionTick by remember(book.id) { mutableIntStateOf(0) }
    var narrationPillDismissed by remember(book.id, audioState.activeChapterId) { mutableStateOf(false) }

    LaunchedEffect(currentChapter.id, isPdfNormalMode) {
        if (isPdfNormalMode) {
            val expectedPage = ((currentChapter.pdfPageIndex.takeIf { it >= 0 }) ?: currentChapter.chapterIndex).coerceAtLeast(0)
            pdfCurrentPageIdx = expectedPage
        }
    }

    LaunchedEffect(isUserDraggingScroll, isUserDraggingLazy) {
        if (isUserDraggingScroll || isUserDraggingLazy) {
            if (audioState.isPlaying) {
                userBrowsingAwayFromTts = true
            }
            scrollInteractionTick++
            narrationPillDismissed = false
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

    LaunchedEffect(isContinuousMode, visibleContinuousChapterIdx, pendingScrollTarget) {
        if (isContinuousMode && pendingScrollTarget == null && System.currentTimeMillis() >= suppressPositionSyncUntilMs) {
            delay(280L)
            if (pendingScrollTarget == null && System.currentTimeMillis() >= suppressPositionSyncUntilMs) {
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

    // TTS Highlight Auto-Scroll: automatically follows spoken words, paragraphs, images & tables smoothly
    val activeAudioRange = audioState.activeWordRange ?: audioState.activeSegmentRange
    LaunchedEffect(
        audioState.isPlaying,
        audioState.activeChapterId,
        activeTtsLayoutChapterId,
        activeTtsMediaCoords,
        activeAudioRange,
        isContinuousMode,
        continuousRows.size,
        activeInnerTab
    ) {
        if (!audioState.isPlaying || activeInnerTab != ReaderInnerTab.READ) return@LaunchedEffect
        if (isUserDraggingScroll || isUserDraggingLazy || userBrowsingAwayFromTts) return@LaunchedEffect
        val activeChId = audioState.activeChapterId ?: return@LaunchedEffect

        if (isContinuousMode && continuousRows.isNotEmpty()) {
            val targetIdx = findContinuousRowIndexForAudio(
                rows = continuousRows,
                chapterId = activeChId,
                audioCharOffset = activeAudioRange?.first
            )
            if (targetIdx in continuousRows.indices) {
                val isItemVisible = lazyListState.layoutInfo.visibleItemsInfo.any { it.index == targetIdx }
                if (!isItemVisible) {
                    runCatching { lazyListState.animateScrollToItem(targetIdx) }
                    delay(80L)
                }
            }
        }

        if (activeTtsLayoutChapterId != activeChId || readingViewportHeightPx <= 0f) return@LaunchedEffect
        val range = activeAudioRange ?: return@LaunchedEffect

        val layout = activeTtsTextLayout
        val coords = activeTtsLayoutCoords
        val mediaCoords = activeTtsMediaCoords?.takeIf { it.isAttached }
        val textLen = layout?.layoutInput?.text?.length ?: 0

        val rawMidRootY: Float? = if (
            layout != null &&
            coords != null &&
            coords.isAttached &&
            textLen > 0 &&
            layout.lineCount > 0 &&
            range.first in activeTtsGlobalOffset until (activeTtsGlobalOffset + textLen)
        ) {
            runCatching {
                val localOffset = (range.first - activeTtsGlobalOffset).coerceIn(0, textLen - 1)
                val line = layout.getLineForOffset(localOffset).coerceIn(0, layout.lineCount - 1)
                val lineMidLocalY = (layout.getLineTop(line) + layout.getLineBottom(line)) * 0.5f
                coords.localToRoot(Offset(0f, lineMidLocalY)).y
            }.getOrNull()
        } else if (mediaCoords != null) {
            runCatching {
                mediaCoords.localToRoot(Offset(0f, mediaCoords.size.height * 0.35f)).y
            }.getOrNull()
        } else {
            null
        }
        val lineMidRootY = rawMidRootY ?: return@LaunchedEffect

        val comfortTop = readingViewportTopInRoot + readingViewportHeightPx * 0.14f
        val comfortBottom = readingViewportTopInRoot + readingViewportHeightPx * 0.58f
        val desiredAnchorY = readingViewportTopInRoot + readingViewportHeightPx * 0.28f

        if (lineMidRootY < comfortTop || lineMidRootY > comfortBottom) {
            val delta = lineMidRootY - desiredAnchorY
            if (abs(delta) > 8f) {
                runCatching {
                    if (isContinuousMode) {
                        lazyListState.animateScrollBy(delta)
                    } else {
                        scrollState.animateScrollBy(delta)
                    }
                }
            }
        }
    }

    // Autoscroll loop (works for BOTH By-Chapter AND Continuous Vertical!)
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
            } else {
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
                latestSavePosition(latestChapterIndex, latestCharOffset)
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

    LaunchedEffect(narrationReturnDirection) {
        if (narrationReturnDirection == null && userBrowsingAwayFromTts) {
            delay(900L)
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

    val safeSpeechRate = preferences.ttsSpeechRate.coerceIn(0.5f, 3.0f)
    val chapterWordsMap = remember(chapters) {
        chapters.associate { ch ->
            ch.chapterIndex to countWordsFast(ch.contentText).coerceAtLeast(1)
        }
    }
    val totalBookWords = remember(chapterWordsMap) {
        chapterWordsMap.values.sum().coerceAtLeast(1)
    }
    val chapterWords = remember(displayedText) {
        countWordsFast(displayedText).coerceAtLeast(1)
    }
    val bookProgressFraction = remember(isContinuousMode, currentChapterListIdx, chapters.size, chapterScrollFraction) {
        if (isContinuousMode) chapterScrollFraction
        else ((currentChapterListIdx + chapterScrollFraction) / chapters.size.coerceAtLeast(1)).coerceIn(0f, 1f)
    }
    val currentChapterWordCount = chapterWordsMap[displayChapter.chapterIndex] ?: chapterWords
    val currentChapterLocalFraction = if (audioState.activeChapterId == displayChapter.id &&
        (audioState.isPlaying || audioState.totalSegments > 0)
    ) {
        audioState.currentProgressFraction.coerceIn(0f, 1f)
    } else if (!isContinuousMode) {
        chapterScrollFraction.coerceIn(0f, 1f)
    } else {
        val row = continuousRows.getOrNull(visibleContinuousRowIdx)
        val chLen = displayChapter.contentText.length.coerceAtLeast(1)
        if (row != null && row.chapter.chapterIndex == displayChapter.chapterIndex) {
            (row.approxCharOffset.toFloat() / chLen.toFloat()).coerceIn(0f, 0.99f)
        } else 0f
    }
    val remainingChapterSec = remember(
        audioState.activeChapterId,
        audioState.remainingDurationSec,
        displayChapter.id,
        currentChapterWordCount,
        currentChapterLocalFraction,
        safeSpeechRate
    ) {
        if (audioState.activeChapterId == displayChapter.id && audioState.remainingDurationSec > 0) {
            audioState.remainingDurationSec
        } else {
            val wordsLeft = ((1f - currentChapterLocalFraction) * currentChapterWordCount).roundToInt().coerceAtLeast(0)
            (wordsLeft / (2.583f * safeSpeechRate)).roundToInt().coerceAtLeast(15)
        }
    }
    val remainingBookTtsSec = remember(
        remainingChapterSec,
        displayChapter.chapterIndex,
        chapters,
        chapterWordsMap,
        safeSpeechRate
    ) {
        val futureWords = chapters
            .filter { it.chapterIndex > displayChapter.chapterIndex }
            .sumOf { chapterWordsMap[it.chapterIndex] ?: 0 }
        remainingChapterSec + (futureWords / (2.583f * safeSpeechRate)).roundToInt()
    }

    var rootPositionInWindow by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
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
                .onGloballyPositioned { coords ->
                    rootPositionInWindow = coords.positionInRoot()
                }
        ) {
            val containerWidthPx = with(LocalDensity.current) { maxWidth.toPx() }
            val containerHeightPx = with(LocalDensity.current) { maxHeight.toPx() }

            Column(modifier = Modifier.fillMaxSize()) {
                // Top Header + 4 Tabs (adapts visibly to Layout Style & hides smoothly when reading immersively)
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
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(
                                        horizontal = if (isCompactFocus) 8.dp else 12.dp,
                                        vertical = if (isCompactFocus) 4.dp else 8.dp
                                    ),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                if (preferences.autoHideTabsOnRead) {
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
                                }

                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = book.title,
                                        style = if (isCompactFocus) MaterialTheme.typography.titleSmall else MaterialTheme.typography.titleMedium,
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
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (book.format == "PDF" && !book.localFilePath.isNullOrBlank()) {
                                        FilterChip(
                                            selected = book.pdfReflowEnabled,
                                            onClick = { onTogglePdfReflow(!book.pdfReflowEnabled) },
                                            label = { Text(if (book.pdfReflowEnabled) "Ajustar" else "PDF") },
                                            leadingIcon = {
                                                Icon(
                                                    if (book.pdfReflowEnabled) Icons.Rounded.ViewStream else Icons.Rounded.PictureAsPdf,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(scaledIconSize(16.dp))
                                                )
                                            },
                                            modifier = Modifier.testTag("pdf_mode_toggle")
                                        )
                                    }

                                    FilterChip(
                                        selected = preferences.audiobookPlayerMode,
                                        onClick = {
                                            activeInnerTab = ReaderInnerTab.READ
                                            onAudiobookPlayerModeChange(!preferences.audiobookPlayerMode)
                                        },
                                        label = {
                                            Text(
                                                text = if (preferences.audiobookPlayerMode) "Texto" else "Ouvir",
                                                maxLines = 1
                                            )
                                        },
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (preferences.audiobookPlayerMode) {
                                                    Icons.AutoMirrored.Rounded.MenuBook
                                                } else {
                                                    Icons.Rounded.Headphones
                                                },
                                                contentDescription = if (preferences.audiobookPlayerMode) {
                                                    "Mudar para leitura em texto"
                                                } else {
                                                    "Mudar para modo player de música"
                                                },
                                                modifier = Modifier.size(scaledIconSize(16.dp))
                                            )
                                        },
                                        modifier = Modifier.testTag("audiobook_player_mode_toggle")
                                    )

                                    IconButton(onClick = { showChaptersSheet = true }) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.FormatListBulleted,
                                            contentDescription = "Índice e capítulos",
                                            modifier = Modifier.size(scaledIconSize(22.dp))
                                        )
                                    }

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
                                        }
                                    }
                                }
                            }

                            // 4 In-Reader Tabs shown cleanly unless hidden on reading mode (reachable anytime via 3-dots menu)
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

                // Main Content Area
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
                                if (!isContinuousMode && (showTranslatedChapter || !currentChapter.translatedText.isNullOrBlank())) {
                                    Surface(
                                        color = theme.primaryContainer.copy(alpha = 0.85f),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Translate,
                                                    contentDescription = null,
                                                    tint = theme.onPrimaryContainer,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                                Text(
                                                    text = if (showTranslatedChapter) {
                                                        "Traduzido (${currentChapter.translatedLanguage ?: preferences.translationTargetLang})"
                                                    } else {
                                                        "Tradução salva disponível offline"
                                                    },
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = theme.onPrimaryContainer
                                                )
                                            }
                                            AssistChip(
                                                onClick = { onToggleTranslatedView(!showTranslatedChapter) },
                                                label = { Text(if (showTranslatedChapter) "Ver Original" else "Ver Tradução") }
                                            )
                                        }
                                    }
                                }

                                if (preferences.audiobookPlayerMode) {
                                    AudiobookPlayerScreen(
                                        book = book,
                                        chapter = displayChapter,
                                        allChapters = chapters,
                                        audioState = audioState,
                                        preferences = preferences,
                                        sleepTimerState = sleepTimerState,
                                        batchDownloadState = batchDownloadState,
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
                                        onTogglePlayPause = { onTogglePlayPause(0, displayChapter.chapterIndex) },
                                        onPlayFromOffset = { offset -> onTogglePlayPause(offset, displayChapter.chapterIndex) },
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
                                        modifier = Modifier.weight(1f)
                                    )
                                } else if (book.format == "PDF" && !book.pdfReflowEnabled && !book.localFilePath.isNullOrBlank()) {
                                    PdfNormalViewer(
                                        pdfPath = book.localFilePath,
                                        targetChapterIndex = book.currentChapterIndex,
                                        chapters = chapters,
                                        allBookHighlights = allBookHighlights,
                                        preferences = preferences,
                                        audioState = audioState,
                                        isExtracting = isImporting,
                                        isConvertingPdfToEpub = isConvertingPdfToEpub,
                                        onPageChanged = { pageIdx ->
                                            if (pageIdx != pdfCurrentPageIdx) {
                                                pdfCurrentPageIdx = pageIdx
                                                scrollInteractionTick++
                                                narrationPillDismissed = false
                                            }
                                            val matchCh = chapters.firstOrNull { it.pdfPageIndex == pageIdx } ?: chapters.getOrNull(pageIdx)
                                            if (matchCh != null && System.currentTimeMillis() >= suppressPositionSyncUntilMs) {
                                                onSaveReadingPosition(matchCh.chapterIndex, 0)
                                            }
                                        },
                                        onPdfNaturalScrollVerticalChange = onPdfNaturalScrollVerticalChange,
                                        onOcrLanguageChange = onOcrLanguageChange,
                                        onExtractPageOcr = onExtractPdfPageOcr,
                                        onConvertPdfToEpub = onConvertPdfToEpub,
                                        onApplyPdfHighlight = { chIdx, s, e, txt, note, colorKey, markStyle ->
                                            onSaveHighlight(s, e, txt, note, colorKey, markStyle, chIdx)
                                        },
                                        onRemovePdfHighlights = { chIdx, s, e ->
                                            onRemoveHighlightsInRange(chIdx, s, e)
                                        },
                                        onGoogleSearch = { q -> googleSearchQuery = q },
                                        onSearchInBook = { query ->
                                            activeInnerTab = ReaderInnerTab.SEARCH
                                            isReaderChromeHidden = false
                                            onBookSearchQueryChange(query)
                                        },
                                        onOpenSelectionNote = { chIdx, startOff, endOff, phrase ->
                                            val ch = chapters.firstOrNull { it.chapterIndex == chIdx } ?: currentChapter
                                            activeSelection = ActiveTextSelection(
                                                chapterIndex = ch.chapterIndex,
                                                chapterText = ch.contentText,
                                                selectedText = phrase,
                                                contextSentence = extractSentenceAround(ch.contentText, startOff),
                                                startOffset = startOff.coerceIn(0, ch.contentText.length),
                                                endOffset = endOff.coerceIn(startOff.coerceIn(0, ch.contentText.length), ch.contentText.length),
                                                anchorOffset = startOff.coerceIn(0, ch.contentText.length),
                                                scopeMode = SelectionScopeMode.SENTENCE,
                                                openDictionaryImmediately = false
                                            )
                                        },
                                        onTranslateSelection = { chIdx, startOff, endOff, phrase ->
                                            onTranslateSelectionInline(phrase, preferences.translationTargetLang)
                                            val ch = chapters.firstOrNull { it.chapterIndex == chIdx } ?: currentChapter
                                            activeSelection = ActiveTextSelection(
                                                chapterIndex = ch.chapterIndex,
                                                chapterText = ch.contentText,
                                                selectedText = phrase,
                                                contextSentence = extractSentenceAround(ch.contentText, startOff),
                                                startOffset = startOff.coerceIn(0, ch.contentText.length),
                                                endOffset = endOff.coerceIn(startOff.coerceIn(0, ch.contentText.length), ch.contentText.length),
                                                anchorOffset = startOff.coerceIn(0, ch.contentText.length),
                                                scopeMode = SelectionScopeMode.SENTENCE,
                                                openDictionaryImmediately = true
                                            )
                                        },
                                        onLookupDictionary = { chIdx, startOff, endOff, term, sentence ->
                                            onLookupDictionary(term, sentence)
                                            val ch = chapters.firstOrNull { it.chapterIndex == chIdx } ?: currentChapter
                                            activeSelection = ActiveTextSelection(
                                                chapterIndex = ch.chapterIndex,
                                                chapterText = ch.contentText,
                                                selectedText = term,
                                                contextSentence = sentence,
                                                startOffset = startOff.coerceIn(0, ch.contentText.length),
                                                endOffset = endOff.coerceIn(startOff.coerceIn(0, ch.contentText.length), ch.contentText.length),
                                                anchorOffset = startOff.coerceIn(0, ch.contentText.length),
                                                scopeMode = SelectionScopeMode.WORD,
                                                openDictionaryImmediately = true
                                            )
                                        },
                                        onEditPronunciation = { term -> pronunciationTargetWord = term },
                                        onListenFromPdfChar = { chIdx, charOff ->
                                            onTogglePlayPause(charOff, chIdx)
                                        },
                                        modifier = Modifier.weight(1f)
                                    )
                                } else if (isContinuousMode) {
                                    // CONTINUOUS VERTICAL READING MODE (Flattened virtual rows prevent OOM & compose lag)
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
                                                            val isSliceAudioActive = audioState.activeChapterId == chItem.id &&
                                                                activeAudioChar != null &&
                                                                activeAudioChar in safeStart until safeEnd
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
                                                                    chapterIndex = chItem.chapterIndex,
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
                                                                        val offset = (safeStart + localOffset).coerceIn(0, (chText.length - 1).coerceAtLeast(0))
                                                                        if (preferences.tapWordQuickMenuEnabled) {
                                                                            val hitHighlight = chHighlights.firstOrNull { hl ->
                                                                                offset in hl.startOffset until hl.endOffset
                                                                            }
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
                                                                            } else {
                                                                                val sel = buildSelectionForScope(
                                                                                    chapterIndex = chItem.chapterIndex,
                                                                                    text = chText,
                                                                                    offset = offset,
                                                                                    mode = SelectionScopeMode.WORD
                                                                                )
                                                                                if (sel != null) {
                                                                                    activeSelection = sel
                                                                                }
                                                                            }
                                                                        } else if (preferences.autoHideTabsOnRead) {
                                                                            isReaderChromeHidden = !isReaderChromeHidden
                                                                        }
                                                                    },
                                                                    onTtsTextLayoutUpdate = if (isSliceAudioActive) {
                                                                        { layout, coords, localDelta ->
                                                                            activeTtsMediaCoords = null
                                                                            activeTtsTextLayout = layout
                                                                            activeTtsLayoutCoords = coords
                                                                            activeTtsLayoutChapterId = chItem.id
                                                                            activeTtsGlobalOffset = safeStart + localDelta
                                                                        }
                                                                    } else null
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
                                                                    activeTtsTextLayout = layout
                                                                    activeTtsLayoutCoords = coords
                                                                    activeTtsLayoutChapterId = chItem.id
                                                                    activeTtsGlobalOffset = globalOffset
                                                                }
                                                            } else null
                                                        val ttsMediaCb: ((LayoutCoordinates?) -> Unit)? =
                                                            if (isSpeakingThisBlock) {
                                                                { coords ->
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
                                    // BY-CHAPTER READING MODE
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
                                                    val isTranslatedCurrent = showTranslatedChapter && !currentChapter.translatedText.isNullOrBlank()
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

                                                    val chapterHighlights = if (showTranslatedChapter) emptyList() else highlights
                                                    val chHeadings = remember(currentChapter.id, currentChapter.headingsJson, isTranslatedCurrent) {
                                                        if (isTranslatedCurrent) emptyList() else parseChapterHeadingsJson(currentChapter.headingsJson)
                                                    }
                                                    val chMedia = remember(currentChapter.id, currentChapter.mediaBlocksJson, isTranslatedCurrent) {
                                                        if (isTranslatedCurrent) emptyList() else parseChapterMediaBlocksJson(currentChapter.mediaBlocksJson)
                                                    }

                                                    ChapterBodyWithMedia(
                                                        chapterId = currentChapter.id,
                                                        chapterIndex = currentChapter.chapterIndex,
                                                        text = displayedText,
                                                        bodyStartOffset = bodyStartOffset,
                                                        highlights = chapterHighlights,
                                                        headings = chHeadings,
                                                        mediaBlocks = chMedia,
                                                        describingMediaId = describingMediaId,
                                                        activeSelectionRange = floatingMenuState
                                                            ?.takeIf { it.chapterIndex == currentChapter.chapterIndex }
                                                            ?.let { it.startOffset until it.endOffset }
                                                            ?: activeSelection
                                                                ?.takeIf { it.chapterIndex == currentChapter.chapterIndex }
                                                                ?.let { it.startOffset until it.endOffset },
                                                        activeSegmentRange = if (audioState.activeChapterId == currentChapter.id) {
                                                            audioState.activeSegmentRange
                                                        } else null,
                                                        activeWordRange = if (audioState.activeChapterId == currentChapter.id) {
                                                            audioState.activeWordRange
                                                        } else null,
                                                        preferences = preferences,
                                                        hasOpenSelection = floatingMenuState != null || activeSelection != null,
                                                        onShowCustomMenu = { rect, sOff, eOff ->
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
                                                        },
                                                        onClearSelection = {
                                                            floatingMenuState = null
                                                            activeSelection = null
                                                        },
                                                        onWordTapped = { offset ->
                                                            if (preferences.tapWordQuickMenuEnabled) {
                                                                val hitHighlight = chapterHighlights.firstOrNull { hl ->
                                                                    offset in hl.startOffset until hl.endOffset
                                                                }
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
                                                                } else {
                                                                    val sel = buildSelectionForScope(
                                                                        chapterIndex = currentChapter.chapterIndex,
                                                                        text = displayedText,
                                                                        offset = offset,
                                                                        mode = SelectionScopeMode.WORD
                                                                    )
                                                                    if (sel != null) {
                                                                        activeSelection = sel
                                                                    }
                                                                }
                                                            } else if (preferences.autoHideTabsOnRead) {
                                                                isReaderChromeHidden = !isReaderChromeHidden
                                                            }
                                                        },
                                                        onDescribeMedia = { mediaId ->
                                                            onDescribeChapterMedia(currentChapter.id, mediaId)
                                                        },
                                                        onListenMedia = { mediaId ->
                                                            onListenChapterMedia(currentChapter.id, mediaId)
                                                        },
                                                        onTtsTextLayoutUpdate = if (audioState.activeChapterId == currentChapter.id) {
                                                            { layout, coords, globalOffset ->
                                                                activeTtsTextLayout = layout
                                                                activeTtsLayoutCoords = coords
                                                                activeTtsLayoutChapterId = currentChapter.id
                                                                activeTtsGlobalOffset = globalOffset
                                                            }
                                                        } else null,
                                                        onTtsMediaCoordsUpdate = if (audioState.activeChapterId == currentChapter.id) {
                                                            { coords ->
                                                                activeTtsMediaCoords = coords
                                                                activeTtsLayoutChapterId = currentChapter.id
                                                            }
                                                        } else null
                                                    )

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
                                onPreferredTranslatorEngineChange = onPreferredTranslatorEngineChange,
                                onOpenAiSettings = onOpenAiSettings,
                                onSendMessage = onSendGeminiMessage,
                                onClearChat = onClearGeminiChat,
                                onAnalyzeChapter = onAnalyzeChapter,
                                onSaveSmartBookmark = onSaveSmartBookmark,
                                onTranslateChapter = onTranslateChapter,
                                onToggleTranslatedView = { show ->
                                    onToggleTranslatedView(show)
                                    activeInnerTab = ReaderInnerTab.READ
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
                                onAutoHideTabsOnReadChange = onAutoHideTabsOnReadChange,
                                onTapWordQuickMenuChange = onTapWordQuickMenuChange,
                                onShowPageFrameChange = onShowPageFrameChange,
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
                                onAudioNarrationModeChange = onAudioNarrationModeChange,
                                onTranslationLangChange = onTranslationLangChange,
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
                                                suppressPositionSyncUntilMs = System.currentTimeMillis() + 1000L
                                                onJumpToLocation(targetAudioCh.chapterIndex, targetAudioOffset)
                                                if (isContinuousMode && continuousRows.isNotEmpty()) {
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

                // Bottom Dock (Selection Panel + Compact Player Progress Dock)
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
                                onTogglePlayPause(sel.startOffset, sel.chapterIndex)
                            },
                            onEditPronunciation = {
                                pronunciationTargetWord = sel.selectedText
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
                            if (preferences.ttsUseMicrosoftOnline) {
                                val fallbackName = if (preferences.ttsOnlineBackend == "MICROSOFT") "MS Sync" else "Rust"
                                audioState.availableMsVoices.firstOrNull {
                                    it.shortName == preferences.msNarrationVoiceShortName
                                }?.displayName?.substringBefore(' ')?.take(9) ?: fallbackName
                            } else {
                                "Voz"
                            }
                        }
                        AudiobookAndProgressDock(
                            chapter = displayChapter,
                            chapterIndex = displayChapter.chapterIndex,
                            totalChapters = chapters.size,
                            chapterScrollFraction = chapterScrollFraction,
                            bookProgressFraction = bookProgressFraction,
                            remainingChapterSec = remainingChapterSec,
                            remainingBookSec = remainingBookTtsSec,
                            layoutStyle = layoutStyle,
                            audioState = audioState,
                            sleepTimerState = sleepTimerState,
                            batchDownloadState = batchDownloadState,
                            voiceChipLabel = dockVoiceChipLabel,
                            speechRate = preferences.ttsSpeechRate,
                            onOpenVoiceSynthesis = { showVoiceSynthesisSheet = true },
                            onSeekFraction = { frac ->
                                val isThisChapterAudio = audioState.activeChapterId == displayChapter.id &&
                                    (audioState.isPlaying || audioState.totalSegments > 0)
                                if (isThisChapterAudio) {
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
                                    audioState.activeChapterId == displayChapter.id -> 0
                                    displayChapter.chapterIndex == book.currentChapterIndex && book.currentCharOffset > 60 -> book.currentCharOffset
                                    latestCharOffset > 60 -> latestCharOffset
                                    else -> 0
                                }
                                onTogglePlayPause(resumeOffset, displayChapter.chapterIndex)
                            },
                            onSkipPrev = { onSkipSegment(-1) },
                            onSkipNext = { onSkipSegment(1) },
                            onOpenSleepTimer = { showSleepTimerSheet = true },
                            onOpenDownloadSheet = { showBatchDownloadSheet = true },
                            onCycleRate = onCycleSpeechRate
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
            }

            // Discreet 3-dots floating trigger when chrome is hidden in reading mode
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
                    }
                }
            }

            // Custom Glowing Floating Selection Action Bar (replaces system "Copiar | Selecionar tudo")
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
                                onTogglePlayPause(sel.startOffset, sel.chapterIndex)
                            }
                        },
                        onPronunciation = {
                            val sel = selectionFromFloatingMenu(openDictionary = false)
                            if (sel != null) {
                                pronunciationTargetWord = sel.selectedText
                            }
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
            onPlayerVisualStyleChange = onPlayerVisualStyleChange,
            onAutoHideTabsOnReadChange = onAutoHideTabsOnReadChange,
            onTapWordQuickMenuChange = onTapWordQuickMenuChange,
            onShowPageFrameChange = onShowPageFrameChange,
            onSelectTheme = onSelectTheme,
            onSelectAccentColor = onSelectAccentColor,
            onSelectFont = onSelectFont,
            onFontSizeChange = onFontSizeChange,
            onLineHeightChange = onLineHeightChange,
            onDismiss = { showAppearanceSheet = false }
        )
    }

    if (showBatchDownloadSheet) {
        BatchAudioDownloadSheet(
            bookTitle = book.title,
            chapters = chapters,
            currentChapterIndex = displayChapter.chapterIndex,
            batchDownloadState = batchDownloadState,
            audioState = audioState,
            onDownloadCurrentChapter = onDownloadCurrentChapterAudio,
            onDownloadSelectedChapters = onDownloadChaptersAudio,
            onDownloadEntireBook = onDownloadEntireBookAudio,
            onExportM4a = { indices -> onExportChaptersAudio(indices, AudioExportFormat.M4A) },
            onExportMp3 = { indices -> onExportChaptersAudio(indices, AudioExportFormat.MP3) },
            onExportM4aPerChapterFolder = { indices -> onExportChaptersAudioToFolder(indices, AudioExportFormat.M4A) },
            onExportMp3PerChapterFolder = { indices -> onExportChaptersAudioToFolder(indices, AudioExportFormat.MP3) },
            onCancelDownload = onCancelBatchDownload,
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
            onJumpToLocation = { targetIdx, targetCharOffset ->
                suppressPositionSyncUntilMs = System.currentTimeMillis() + 1400L
                activeInnerTab = ReaderInnerTab.READ
                onJumpToLocation(targetIdx, targetCharOffset)
                if (isContinuousMode && continuousRows.isNotEmpty()) {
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

    if (showVoiceSynthesisSheet) {
        PlayerSpeechSynthesisSheet(
            preferences = preferences,
            audioState = audioState,
            onTtsUseMicrosoftOnlineChange = onTtsUseMicrosoftOnlineChange,
            onTtsOnlineBackendChange = onTtsOnlineBackendChange,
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReaderInnerTabsRow(
    activeInnerTab: ReaderInnerTab,
    onSelectTab: (ReaderInnerTab) -> Unit
) {
    val theme = LocalReaderTheme.current
    val layoutProfile = LocalLayoutProfile.current
    val icons = layoutProfile.readerIcons

    fun tabIcon(tab: ReaderInnerTab) = when (tab) {
        ReaderInnerTab.READ -> icons.read
        ReaderInnerTab.SEARCH -> icons.search
        ReaderInnerTab.GEMINI -> icons.gemini
        ReaderInnerTab.DEFINITIONS -> icons.definitions
    }

    when (layoutProfile.innerTabStyle) {
        ReaderInnerTabVisualStyle.UNDERLINE -> {
            SecondaryTabRow(
                selectedTabIndex = activeInnerTab.ordinal,
                containerColor = Color.Transparent,
                contentColor = theme.primary
            ) {
                ReaderInnerTab.entries.forEach { tab ->
                    Tab(
                        selected = activeInnerTab == tab,
                        onClick = { onSelectTab(tab) },
                        text = { Text(tab.label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        icon = { Icon(tabIcon(tab), contentDescription = tab.label, modifier = Modifier.size(scaledIconSize(18.dp))) },
                        modifier = Modifier.testTag(tab.tag)
                    )
                }
            }
        }

        ReaderInnerTabVisualStyle.PILL_CHIPS -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ReaderInnerTab.entries.forEach { tab ->
                    val selected = activeInnerTab == tab
                    Surface(
                        onClick = { onSelectTab(tab) },
                        color = if (selected) theme.primary else theme.surfaceVariant.copy(alpha = 0.65f),
                        shape = CircleShape,
                        border = BorderStroke(
                            width = 1.dp,
                            color = if (selected) theme.glowPrimary else theme.glassBorder
                        ),
                        modifier = Modifier.testTag(tab.tag)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = tabIcon(tab),
                                contentDescription = tab.label,
                                tint = if (selected) theme.onPrimary else theme.onSurfaceVariant,
                                modifier = Modifier.size(scaledIconSize(16.dp))
                            )
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = if (selected) theme.onPrimary else theme.onSurface,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        ReaderInnerTabVisualStyle.SEGMENTED_CARDS -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ReaderInnerTab.entries.forEach { tab ->
                    val selected = activeInnerTab == tab
                    Surface(
                        onClick = { onSelectTab(tab) },
                        color = if (selected) theme.primaryContainer else theme.background.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 0.8.dp,
                            color = if (selected) theme.primary else theme.glassBorder
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .testTag(tab.tag)
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 6.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(
                                imageVector = tabIcon(tab),
                                contentDescription = tab.label,
                                tint = if (selected) theme.primary else theme.onSurfaceVariant,
                                modifier = Modifier.size(scaledIconSize(17.dp))
                            )
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) theme.onPrimaryContainer else theme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        ReaderInnerTabVisualStyle.MINIMAL_DOTS -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 5.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                ReaderInnerTab.entries.forEach { tab ->
                    val selected = activeInnerTab == tab
                    Column(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onSelectTab(tab) }
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                            .testTag(tab.tag),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            imageVector = tabIcon(tab),
                            contentDescription = tab.label,
                            tint = if (selected) theme.primary else theme.onSurfaceVariant,
                            modifier = Modifier.size(scaledIconSize(19.dp))
                        )
                        Box(
                            modifier = Modifier
                                .size(if (selected) 6.dp else 4.dp)
                                .clip(CircleShape)
                                .background(if (selected) theme.primary else Color.Transparent)
                        )
                    }
                }
            }
        }

        ReaderInnerTabVisualStyle.BOOKMARK_TABS -> {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ReaderInnerTab.entries.forEach { tab ->
                    val selected = activeInnerTab == tab
                    val bookmarkShape = RoundedCornerShape(
                        topStart = 14.dp,
                        topEnd = 4.dp,
                        bottomStart = 4.dp,
                        bottomEnd = 14.dp
                    )
                    Surface(
                        onClick = { onSelectTab(tab) },
                        color = if (selected) theme.primaryContainer else theme.surfaceVariant.copy(alpha = 0.55f),
                        shape = bookmarkShape,
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 0.9.dp,
                            color = if (selected) theme.primary else theme.outline.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier.testTag(tab.tag)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = tabIcon(tab),
                                contentDescription = tab.label,
                                tint = if (selected) theme.onPrimaryContainer else theme.onSurfaceVariant,
                                modifier = Modifier.size(scaledIconSize(16.dp))
                            )
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                ),
                                color = if (selected) theme.onPrimaryContainer else theme.onSurface
                            )
                        }
                    }
                }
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
    val layoutProfile = LocalLayoutProfile.current
    if (!showPageFrame) {
        Box(modifier = Modifier.fillMaxWidth()) {
            content()
        }
        return
    }
    when (layoutStyle) {
        ReaderLayoutStyle.GLOW_GLASS, ReaderLayoutStyle.FLOATING_CAPSULE, ReaderLayoutStyle.SIDE_DOCK -> {
            val shape = RoundedCornerShape(layoutProfile.frameCornerDp)
            Surface(
                color = theme.glassSurface.copy(alpha = if (theme.isDark) 0.54f else 0.74f),
                shape = shape,
                border = BorderStroke(1.1.dp, theme.glowPrimary.copy(alpha = 0.38f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                content()
            }
        }
        ReaderLayoutStyle.EDITORIAL, ReaderLayoutStyle.ZEN_TOP_TABS, ReaderLayoutStyle.MAGAZINE_FOLIO -> {
            Surface(
                color = theme.background.copy(alpha = 0.95f),
                shape = RoundedCornerShape(layoutProfile.frameCornerDp),
                border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.42f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                content()
            }
        }
        ReaderLayoutStyle.TOP_COMMAND, ReaderLayoutStyle.NEON_DECK -> {
            Surface(
                color = theme.glassSurfaceStrong.copy(alpha = 0.78f),
                shape = RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp),
                border = BorderStroke(1.3.dp, theme.primary.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                content()
            }
        }
        ReaderLayoutStyle.RETRO_BOOKSHOP, ReaderLayoutStyle.BENTO_MODULAR -> {
            Surface(
                color = theme.surface.copy(alpha = 0.92f),
                shape = RoundedCornerShape(layoutProfile.frameCornerDp),
                border = BorderStroke(1.4.dp, theme.secondary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                content()
            }
        }
        ReaderLayoutStyle.COMPACT_FOCUS, ReaderLayoutStyle.STUDIO_MINIMAL -> {
            Box(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun ReaderChapterDistinctHeader(
    chapterNumber: Int,
    totalChapters: Int,
    title: String,
    fontFamily: androidx.compose.ui.text.font.FontFamily,
    fontSizeSp: Float = 18f,
    isRepairingReflow: Boolean,
    showRepairChip: Boolean,
    onRepairWithAi: () -> Unit,
    onBookmark: () -> Unit
) {
    val theme = LocalReaderTheme.current
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(
                color = theme.primary.copy(alpha = 0.14f),
                shape = CircleShape
            ) {
                Text(
                    text = "CAPÍTULO $chapterNumber DE $totalChapters",
                    style = MaterialTheme.typography.labelSmall.copy(
                        letterSpacing = 1.2.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = theme.primary,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (showRepairChip) {
                    AssistChip(
                        onClick = onRepairWithAi,
                        enabled = !isRepairingReflow,
                        leadingIcon = {
                            if (isRepairingReflow) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(14.dp))
                            }
                        },
                        label = {
                            Text(
                                text = if (isRepairingReflow) "Organizando..." else "Organizar IA",
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1
                            )
                        },
                        modifier = Modifier.testTag("chapter_repair_ai_chip")
                    )
                }
                IconButton(
                    onClick = onBookmark,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        Icons.Rounded.BookmarkAdd,
                        contentDescription = "Marcar página",
                        tint = theme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        val titleFontSp = (fontSizeSp * 1.32f).coerceIn(20f, 34f).sp
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(
                fontFamily = fontFamily,
                fontSize = titleFontSp,
                lineHeight = titleFontSp * 1.24f,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Start
            ),
            color = theme.onBackground
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(48.dp)
                    .height(3.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.horizontalGradient(
                            listOf(theme.primary, theme.glowPrimary.copy(alpha = 0.25f))
                        )
                    )
            )
            HorizontalDivider(
                modifier = Modifier.weight(1f),
                thickness = 0.6.dp,
                color = theme.outline.copy(alpha = 0.16f)
            )
        }
    }
}

private sealed interface ChapterBodyPart {
    data class TextSlice(val start: Int, val end: Int) : ChapterBodyPart
    data class Media(val block: ChapterMediaBlock) : ChapterBodyPart
}

@Composable
private fun ChapterBodyWithMedia(
    chapterId: String,
    chapterIndex: Int,
    text: String,
    bodyStartOffset: Int = 0,
    highlights: List<HighlightEntity>,
    headings: List<ChapterHeading>,
    mediaBlocks: List<ChapterMediaBlock>,
    describingMediaId: String?,
    activeSelectionRange: IntRange?,
    activeSegmentRange: IntRange?,
    activeWordRange: IntRange?,
    preferences: ReaderPreferences,
    hasOpenSelection: Boolean,
    onShowCustomMenu: (Rect, Int, Int) -> Unit,
    onClearSelection: () -> Unit,
    onWordTapped: (Int) -> Unit,
    onDescribeMedia: (String) -> Unit,
    onListenMedia: (String) -> Unit,
    onTtsTextLayoutUpdate: ((TextLayoutResult?, LayoutCoordinates?, Int) -> Unit)? = null,
    onTtsMediaCoordsUpdate: ((LayoutCoordinates?) -> Unit)? = null
) {
    val safeStart = bodyStartOffset.coerceIn(0, text.length)
    if (mediaBlocks.isEmpty()) {
        val visibleText = if (safeStart > 0) text.substring(safeStart) else text
        ChapterSelectableTextBlock(
            chapterIndex = chapterIndex,
            text = visibleText,
            globalCharOffset = safeStart,
            highlights = highlights,
            headings = headings,
            activeSelectionRange = activeSelectionRange,
            activeSegmentRange = activeSegmentRange,
            activeWordRange = activeWordRange,
            preferences = preferences,
            hasOpenSelection = hasOpenSelection,
            onShowCustomMenu = { rect, localS, localE ->
                onShowCustomMenu(rect, localS + safeStart, localE + safeStart)
            },
            onClearSelection = onClearSelection,
            onWordTapped = { localOffset ->
                onWordTapped(localOffset + safeStart)
            },
            onTtsTextLayoutUpdate = if (onTtsTextLayoutUpdate != null) {
                { layout, coords, localDelta -> onTtsTextLayoutUpdate(layout, coords, safeStart + localDelta) }
            } else null
        )
        return
    }

    val parts = remember(chapterId, text.length, safeStart, mediaBlocks) {
        val sorted = mediaBlocks.sortedBy { it.anchorCharStart }
        val result = mutableListOf<ChapterBodyPart>()
        val firstMediaStart = sorted.firstOrNull()?.anchorCharStart ?: text.length
        var cursor = if (firstMediaStart in 0 until safeStart) 0 else safeStart
        for (block in sorted) {
            val bStart = block.anchorCharStart.coerceIn(cursor, text.length)
            val bEnd = block.anchorCharEnd.coerceIn(bStart, text.length)
            if (bStart > cursor) {
                result.add(ChapterBodyPart.TextSlice(cursor, bStart))
            }
            result.add(ChapterBodyPart.Media(block))
            cursor = bEnd.coerceAtLeast(bStart)
        }
        if (cursor < text.length) {
            result.add(ChapterBodyPart.TextSlice(cursor, text.length))
        }
        result
    }

    val activeAudioChar = (activeWordRange ?: activeSegmentRange)?.first
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        parts.forEach { part ->
            when (part) {
                is ChapterBodyPart.TextSlice -> {
                    val sliceText = text.substring(part.start, part.end)
                    if (sliceText.isNotBlank()) {
                        val isSliceAudioActive = onTtsTextLayoutUpdate != null &&
                            activeAudioChar != null &&
                            activeAudioChar in part.start until part.end
                        ChapterSelectableTextBlock(
                            chapterIndex = chapterIndex,
                            text = sliceText,
                            globalCharOffset = part.start,
                            highlights = highlights,
                            headings = headings,
                            activeSelectionRange = activeSelectionRange,
                            activeSegmentRange = activeSegmentRange,
                            activeWordRange = activeWordRange,
                            preferences = preferences,
                            hasOpenSelection = hasOpenSelection,
                            onShowCustomMenu = { rect, localS, localE ->
                                onShowCustomMenu(rect, localS + part.start, localE + part.start)
                            },
                            onClearSelection = onClearSelection,
                            onWordTapped = { localOffset ->
                                onWordTapped(localOffset + part.start)
                            },
                            onTtsTextLayoutUpdate = if (isSliceAudioActive) {
                                { layout, coords, localDelta ->
                                    onTtsMediaCoordsUpdate?.invoke(null)
                                    onTtsTextLayoutUpdate.invoke(layout, coords, part.start + localDelta)
                                }
                            } else null
                        )
                    }
                }

                is ChapterBodyPart.Media -> {
                    val b = part.block
                    val bStart = b.anchorCharStart.coerceIn(0, text.length)
                    val bEnd = b.anchorCharEnd.coerceIn(bStart, text.length)
                    val anchorSlice = if (bEnd > bStart) text.substring(bStart, bEnd) else ""
                    val segOverlaps = activeSegmentRange != null && bEnd > bStart &&
                        activeSegmentRange.first < bEnd && activeSegmentRange.last >= bStart
                    val wordOverlaps = activeWordRange != null && bEnd > bStart &&
                        activeWordRange.first < bEnd && activeWordRange.last >= bStart
                    val isSpeakingThisBlock = segOverlaps || wordOverlaps

                    if (b.type == ChapterMediaType.TABLE) {
                        ChapterMediaTableCard(
                            block = b,
                            anchorTextSlice = anchorSlice,
                            anchorGlobalStart = bStart,
                            activeSegmentRange = if (isSpeakingThisBlock) activeSegmentRange else null,
                            activeWordRange = if (isSpeakingThisBlock) activeWordRange else null,
                            isTtsActive = isSpeakingThisBlock,
                            onListen = { onListenMedia(b.id) },
                            onTtsTextLayoutUpdate = if (isSpeakingThisBlock) onTtsTextLayoutUpdate else null,
                            onTtsMediaCoordsUpdate = if (isSpeakingThisBlock) onTtsMediaCoordsUpdate else null
                        )
                    } else {
                        ChapterMediaImageCard(
                            block = b,
                            anchorTextSlice = anchorSlice,
                            anchorGlobalStart = bStart,
                            activeSegmentRange = if (isSpeakingThisBlock) activeSegmentRange else null,
                            activeWordRange = if (isSpeakingThisBlock) activeWordRange else null,
                            isTtsActive = isSpeakingThisBlock,
                            isDescribing = describingMediaId == b.id,
                            onDescribeWithAi = { onDescribeMedia(b.id) },
                            onListen = { onListenMedia(b.id) },
                            onTtsTextLayoutUpdate = if (isSpeakingThisBlock) onTtsTextLayoutUpdate else null,
                            onTtsMediaCoordsUpdate = if (isSpeakingThisBlock) onTtsMediaCoordsUpdate else null
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TtsHighlightedMediaText(
    text: String,
    globalCharOffset: Int,
    activeSegmentRange: IntRange?,
    activeWordRange: IntRange?,
    style: androidx.compose.ui.text.TextStyle,
    color: Color,
    modifier: Modifier = Modifier,
    onTtsTextLayoutUpdate: ((TextLayoutResult?, LayoutCoordinates?, Int) -> Unit)? = null
) {
    val theme = LocalReaderTheme.current
    var textLayoutResult by remember(text) { mutableStateOf<TextLayoutResult?>(null) }
    var layoutCoords by remember(text) { mutableStateOf<LayoutCoordinates?>(null) }
    val sliceEnd = globalCharOffset + text.length

    fun remapRange(r: IntRange?): IntRange? {
        if (r == null || text.isEmpty()) return null
        val rEnd = r.last + 1
        if (rEnd <= globalCharOffset || r.first >= sliceEnd) return null
        val s = (r.first - globalCharOffset).coerceIn(0, text.lastIndex)
        val e = (r.last - globalCharOffset).coerceIn(s, text.lastIndex)
        return s..e
    }

    val localSegmentRange = remapRange(activeSegmentRange)
    val localWordRange = remapRange(activeWordRange)
    val hasActiveSpan = localWordRange != null || localSegmentRange != null

    LaunchedEffect(onTtsTextLayoutUpdate != null, hasActiveSpan, textLayoutResult, layoutCoords, globalCharOffset) {
        if (onTtsTextLayoutUpdate != null && hasActiveSpan && textLayoutResult != null && layoutCoords != null) {
            onTtsTextLayoutUpdate(textLayoutResult, layoutCoords, globalCharOffset)
        }
    }

    val annotated = remember(text, localWordRange, theme.isDark, theme.onBackground) {
        buildAnnotatedString {
            append(text)
            if (localWordRange != null && text.isNotEmpty()) {
                val wStart = localWordRange.first.coerceIn(0, text.length)
                val wEnd = (localWordRange.last + 1).coerceIn(wStart, text.length)
                if (wEnd > wStart) {
                    addStyle(
                        style = SpanStyle(
                            color = if (theme.isDark) Color.White else theme.onBackground,
                            fontWeight = FontWeight.Bold
                        ),
                        start = wStart,
                        end = wEnd
                    )
                }
            }
        }
    }

    Text(
        text = annotated,
        style = style,
        color = color,
        onTextLayout = { layout ->
            textLayoutResult = layout
            if (onTtsTextLayoutUpdate != null && hasActiveSpan && layoutCoords != null) {
                onTtsTextLayoutUpdate(layout, layoutCoords, globalCharOffset)
            }
        },
        modifier = modifier
            .drawWithContent {
                val tl = textLayoutResult
                if (tl != null && text.isNotEmpty() && localSegmentRange != null) {
                    val segBounds = computeSpanLineBounds(
                        layout = tl,
                        textLength = text.length,
                        startOffset = localSegmentRange.first.coerceIn(0, text.length - 1),
                        endOffset = (localSegmentRange.last + 1).coerceIn(1, text.length)
                    )
                    val segPadX = 3.dp.toPx()
                    val segCorner = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                    val segColor = theme.primary.copy(alpha = if (theme.isDark) 0.14f else 0.10f)
                    segBounds.forEach { b ->
                        drawRoundRect(
                            color = segColor,
                            topLeft = Offset(b.left - segPadX, b.top + 1.dp.toPx()),
                            size = Size(
                                (b.right - b.left).coerceAtLeast(1f) + segPadX * 2f,
                                (b.bottom - b.top - 2.dp.toPx()).coerceAtLeast(4f)
                            ),
                            cornerRadius = segCorner
                        )
                    }
                }
                if (tl != null && text.isNotEmpty() && localWordRange != null) {
                    val wordBounds = computeSpanLineBounds(
                        layout = tl,
                        textLength = text.length,
                        startOffset = localWordRange.first.coerceIn(0, text.length - 1),
                        endOffset = (localWordRange.last + 1).coerceIn(1, text.length)
                    )
                    val haloPadX = 4.dp.toPx()
                    val pillPadX = 2.5.dp.toPx()
                    val haloCorner = CornerRadius(9.dp.toPx(), 9.dp.toPx())
                    val pillCorner = CornerRadius(7.dp.toPx(), 7.dp.toPx())
                    wordBounds.forEach { b ->
                        val w = (b.right - b.left).coerceAtLeast(1f)
                        val h = (b.bottom - b.top).coerceAtLeast(4f)
                        drawRoundRect(
                            color = theme.glowPrimary.copy(alpha = if (theme.isDark) 0.24f else 0.18f),
                            topLeft = Offset(b.left - haloPadX, b.top),
                            size = Size(w + haloPadX * 2f, h),
                            cornerRadius = haloCorner
                        )
                        drawRoundRect(
                            color = theme.primary.copy(alpha = if (theme.isDark) 0.30f else 0.22f),
                            topLeft = Offset(b.left - pillPadX, b.top + 1.dp.toPx()),
                            size = Size(w + pillPadX * 2f, (h - 2.dp.toPx()).coerceAtLeast(4f)),
                            cornerRadius = pillCorner
                        )
                        drawRoundRect(
                            color = theme.glowPrimary.copy(alpha = 0.80f),
                            topLeft = Offset(b.left - pillPadX, b.top + 1.dp.toPx()),
                            size = Size(w + pillPadX * 2f, (h - 2.dp.toPx()).coerceAtLeast(4f)),
                            cornerRadius = pillCorner,
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
                drawContent()
            }
            .onGloballyPositioned { coords ->
                layoutCoords = coords
                if (onTtsTextLayoutUpdate != null && hasActiveSpan && textLayoutResult != null) {
                    onTtsTextLayoutUpdate(textLayoutResult, coords, globalCharOffset)
                }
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
    var bitmap by remember(block.localImagePath) { mutableStateOf<Bitmap?>(null) }
    var cardCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var showZoomDialog by remember { mutableStateOf(false) }

    LaunchedEffect(block.localImagePath) {
        val path = block.localImagePath ?: return@LaunchedEffect
        bitmap = withContext(Dispatchers.IO) {
            com.example.engine.SafeBitmapDecoder.decodeSampledBitmapFromFile(path, 960, 960)
        }
    }

    DisposableEffect(block.localImagePath) {
        onDispose {
            bitmap = null
        }
    }

    LaunchedEffect(isTtsActive, cardCoords) {
        if (isTtsActive && cardCoords != null) {
            onTtsMediaCoordsUpdate?.invoke(cardCoords)
        }
    }

    val mediaSpeechProgress = remember(isTtsActive, anchorTextSlice, anchorGlobalStart, activeWordRange, activeSegmentRange) {
        if (!isTtsActive || anchorTextSlice.isEmpty()) 0f
        else {
            val activeChar = (activeWordRange ?: activeSegmentRange)?.first ?: anchorGlobalStart
            ((activeChar - anchorGlobalStart).toFloat() / anchorTextSlice.length.coerceAtLeast(1)).coerceIn(0.06f, 1f)
        }
    }
    val activeWordPreview = remember(isTtsActive, anchorTextSlice, anchorGlobalStart, activeWordRange) {
        if (!isTtsActive || activeWordRange == null || anchorTextSlice.isEmpty()) ""
        else {
            val s = (activeWordRange.first - anchorGlobalStart).coerceIn(0, anchorTextSlice.length)
            val e = (activeWordRange.last + 1 - anchorGlobalStart).coerceIn(s, anchorTextSlice.length)
            if (e > s) anchorTextSlice.substring(s, e).trim('[', ']', ' ') else ""
        }
    }

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isTtsActive) {
                theme.primaryContainer.copy(alpha = 0.28f)
            } else {
                theme.surfaceVariant.copy(alpha = 0.55f)
            }
        ),
        border = BorderStroke(
            width = if (isTtsActive) 2.2.dp else 1.dp,
            color = if (isTtsActive) theme.glowPrimary else theme.glassBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                cardCoords = coords
                if (isTtsActive) {
                    onTtsMediaCoordsUpdate?.invoke(coords)
                }
            }
            .testTag("chapter_media_image_${block.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            val bmp = bitmap
            if (bmp != null) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { showZoomDialog = true }
                ) {
                    Image(
                        bitmap = bmp.asImageBitmap(),
                        contentDescription = block.caption.ifBlank { block.altText.ifBlank { "Imagem do capítulo" } },
                        contentScale = ContentScale.FillWidth,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 360.dp)
                    )
                    if (isTtsActive) {
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    Brush.verticalGradient(
                                        colors = listOf(
                                            theme.glowPrimary.copy(alpha = 0.14f),
                                            Color.Transparent,
                                            theme.primary.copy(alpha = 0.22f)
                                        )
                                    )
                                )
                                .border(2.dp, theme.glowPrimary, RoundedCornerShape(12.dp))
                        )
                        Surface(
                            color = theme.primary.copy(alpha = 0.92f),
                            shape = CircleShape,
                            shadowElevation = 6.dp,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.VolumeUp,
                                    contentDescription = "Lendo figura",
                                    tint = theme.onPrimary,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = if (activeWordPreview.isNotBlank()) "Lendo: $activeWordPreview" else "Lendo figura",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = theme.onPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .height(4.dp)
                                .background(Color.Black.copy(alpha = 0.35f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(mediaSpeechProgress)
                                    .height(4.dp)
                                    .background(theme.glowPrimary)
                            )
                        }
                    }
                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                    ) {
                        Icon(
                            Icons.Rounded.ZoomIn,
                            contentDescription = "Ampliar imagem",
                            tint = Color.White,
                            modifier = Modifier
                                .padding(6.dp)
                                .size(18.dp)
                        )
                    }
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Image, contentDescription = null, tint = theme.primary)
                    Text(
                        text = block.caption.ifBlank { block.altText.ifBlank { "Figura do capítulo" } },
                        style = MaterialTheme.typography.titleSmall
                    )
                }
            }

            val labelText = block.caption.ifBlank { block.altText }.trim()
            val aiDesc = block.aiDescription?.trim().orEmpty()
            val labelOffsetInAnchor = remember(anchorTextSlice, labelText) {
                if (labelText.isNotEmpty() && anchorTextSlice.isNotEmpty()) anchorTextSlice.indexOf(labelText) else -1
            }
            val aiDescOffsetInAnchor = remember(anchorTextSlice, aiDesc) {
                if (aiDesc.isNotEmpty() && anchorTextSlice.isNotEmpty()) anchorTextSlice.indexOf(aiDesc) else -1
            }

            if (labelText.isNotEmpty()) {
                if (aiDesc.isEmpty() && labelOffsetInAnchor >= 0) {
                    TtsHighlightedMediaText(
                        text = labelText,
                        globalCharOffset = anchorGlobalStart + labelOffsetInAnchor,
                        activeSegmentRange = activeSegmentRange,
                        activeWordRange = activeWordRange,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = theme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                        onTtsTextLayoutUpdate = onTtsTextLayoutUpdate
                    )
                } else {
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = theme.onSurfaceVariant
                    )
                }
            }

            if (aiDesc.isNotEmpty()) {
                Surface(
                    color = theme.primaryContainer.copy(alpha = if (isTtsActive) 0.88f else 0.72f),
                    shape = RoundedCornerShape(12.dp),
                    border = if (isTtsActive) BorderStroke(1.dp, theme.glowPrimary.copy(alpha = 0.65f)) else null,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Descrição IA:",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = theme.primary
                        )
                        if (aiDescOffsetInAnchor >= 0) {
                            TtsHighlightedMediaText(
                                text = aiDesc,
                                globalCharOffset = anchorGlobalStart + aiDescOffsetInAnchor,
                                activeSegmentRange = activeSegmentRange,
                                activeWordRange = activeWordRange,
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onPrimaryContainer,
                                modifier = Modifier.fillMaxWidth(),
                                onTtsTextLayoutUpdate = onTtsTextLayoutUpdate
                            )
                        } else {
                            Text(
                                text = aiDesc,
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onPrimaryContainer
                            )
                        }
                    }
                }
            } else if (labelText.isEmpty() || (labelOffsetInAnchor < 0 && isTtsActive)) {
                val cleanFallback = anchorTextSlice.removePrefix("[").removeSuffix("]").trim()
                val fbOffset = anchorTextSlice.indexOf(cleanFallback).coerceAtLeast(0)
                if (cleanFallback.isNotEmpty()) {
                    TtsHighlightedMediaText(
                        text = cleanFallback,
                        globalCharOffset = anchorGlobalStart + fbOffset,
                        activeSegmentRange = activeSegmentRange,
                        activeWordRange = activeWordRange,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = if (isTtsActive) theme.onSurface else theme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth(),
                        onTtsTextLayoutUpdate = onTtsTextLayoutUpdate
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = onListen,
                    leadingIcon = { Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Ouvir daqui") }
                )
                AssistChip(
                    onClick = onDescribeWithAi,
                    enabled = !isDescribing,
                    leadingIcon = {
                        if (isDescribing) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    },
                    label = { Text(if (isDescribing) "Descrevendo..." else "Descrever c/ IA") }
                )
            }
        }
    }

    if (showZoomDialog && bitmap != null) {
        Dialog(
            onDismissRequest = { showZoomDialog = false },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                color = Color.Black.copy(alpha = 0.94f),
                modifier = Modifier
                    .fillMaxSize()
                    .clickable { showZoomDialog = false }
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(16.dp)) {
                    Image(
                        bitmap = bitmap!!.asImageBitmap(),
                        contentDescription = block.caption.ifBlank { "Imagem ampliada" },
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                    IconButton(
                        onClick = { showZoomDialog = false },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .statusBarsPadding()
                    ) {
                        Icon(Icons.Rounded.Close, contentDescription = "Fechar zoom", tint = Color.White)
                    }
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
    var cardCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }

    LaunchedEffect(isTtsActive, cardCoords) {
        if (isTtsActive && cardCoords != null) {
            onTtsMediaCoordsUpdate?.invoke(cardCoords)
        }
    }

    val activeAudioChar = (activeWordRange ?: activeSegmentRange)?.first
    val headerGlobalRange = remember(anchorTextSlice, anchorGlobalStart) {
        val colStart = anchorTextSlice.indexOf("Colunas:")
        if (colStart < 0) null
        else {
            val row1Start = anchorTextSlice.indexOf("Linha 1:", startIndex = colStart)
                .takeIf { it >= 0 } ?: anchorTextSlice.length
            (anchorGlobalStart + colStart) until (anchorGlobalStart + row1Start)
        }
    }
    val rowGlobalRanges = remember(anchorTextSlice, anchorGlobalStart, block.tableRows.size) {
        block.tableRows.indices.map { rIdx ->
            val marker = "Linha ${rIdx + 1}:"
            val rStart = anchorTextSlice.indexOf(marker)
            if (rStart < 0) null
            else {
                val nextMarker = "Linha ${rIdx + 2}:"
                val rEnd = anchorTextSlice.indexOf(nextMarker, startIndex = rStart + marker.length)
                    .takeIf { it >= 0 } ?: anchorTextSlice.length
                (anchorGlobalStart + rStart) until (anchorGlobalStart + rEnd)
            }
        }
    }
    val activeWordClean = remember(isTtsActive, activeWordRange, anchorTextSlice, anchorGlobalStart) {
        if (!isTtsActive || activeWordRange == null || anchorTextSlice.isEmpty()) ""
        else {
            val s = (activeWordRange.first - anchorGlobalStart).coerceIn(0, anchorTextSlice.length)
            val e = (activeWordRange.last + 1 - anchorGlobalStart).coerceIn(s, anchorTextSlice.length)
            if (e > s) anchorTextSlice.substring(s, e).trim { !it.isLetterOrDigit() } else ""
        }
    }
    val isHeaderRowActive = isTtsActive &&
        activeAudioChar != null &&
        headerGlobalRange != null &&
        activeAudioChar in headerGlobalRange

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isTtsActive) {
                theme.primaryContainer.copy(alpha = 0.25f)
            } else {
                theme.surfaceVariant.copy(alpha = 0.55f)
            }
        ),
        border = BorderStroke(
            width = if (isTtsActive) 2.2.dp else 1.dp,
            color = if (isTtsActive) theme.glowPrimary else theme.glassBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords ->
                cardCoords = coords
                if (isTtsActive) {
                    onTtsMediaCoordsUpdate?.invoke(coords)
                }
            }
            .testTag("chapter_media_table_${block.id}")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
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
                    Icon(Icons.Rounded.TableChart, contentDescription = null, tint = theme.primary, modifier = Modifier.size(18.dp))
                    val tableTitle = block.caption.ifBlank { "Tabela do livro" }
                    val capOffset = if (anchorTextSlice.isNotEmpty() && block.caption.isNotBlank()) {
                        anchorTextSlice.indexOf(block.caption)
                    } else -1
                    if (capOffset >= 0) {
                        TtsHighlightedMediaText(
                            text = tableTitle,
                            globalCharOffset = anchorGlobalStart + capOffset,
                            activeSegmentRange = activeSegmentRange,
                            activeWordRange = activeWordRange,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = theme.onSurface,
                            onTtsTextLayoutUpdate = onTtsTextLayoutUpdate
                        )
                    } else {
                        Text(
                            text = tableTitle,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = theme.onSurface
                        )
                    }
                }
                AssistChip(
                    onClick = onListen,
                    leadingIcon = { Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("Ouvir daqui") }
                )
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .border(1.dp, theme.outline.copy(alpha = 0.35f), RoundedCornerShape(10.dp))
            ) {
                if (block.tableHeaders.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .background(
                                if (isHeaderRowActive) theme.primary.copy(alpha = 0.28f)
                                else theme.primaryContainer.copy(alpha = 0.6f)
                            )
                            .then(
                                if (isHeaderRowActive) Modifier.border(1.2.dp, theme.glowPrimary) else Modifier
                            )
                            .padding(vertical = 6.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        block.tableHeaders.forEach { header ->
                            val cellWordMatch = isHeaderRowActive &&
                                activeWordClean.length >= 2 &&
                                header.contains(activeWordClean, ignoreCase = true)
                            Text(
                                text = header,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (cellWordMatch) theme.onPrimary else theme.onPrimaryContainer,
                                modifier = Modifier
                                    .widthIn(min = 72.dp, max = 180.dp)
                                    .then(
                                        if (cellWordMatch) {
                                            Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(theme.glowPrimary.copy(alpha = 0.45f))
                                                .padding(horizontal = 4.dp, vertical = 1.dp)
                                        } else Modifier
                                    )
                            )
                        }
                    }
                    HorizontalDivider(color = theme.outline.copy(alpha = 0.3f))
                }

                block.tableRows.forEachIndexed { rIdx, rowCells ->
                    val rRange = rowGlobalRanges.getOrNull(rIdx)
                    val isRowActive = isTtsActive && activeAudioChar != null && rRange != null && activeAudioChar in rRange
                    Row(
                        modifier = Modifier
                            .background(
                                when {
                                    isRowActive -> theme.primary.copy(alpha = 0.24f)
                                    rIdx % 2 == 1 -> theme.background.copy(alpha = 0.35f)
                                    else -> Color.Transparent
                                }
                            )
                            .then(
                                if (isRowActive) Modifier.border(1.2.dp, theme.glowPrimary.copy(alpha = 0.85f)) else Modifier
                            )
                            .padding(vertical = 6.dp, horizontal = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowCells.forEach { cell ->
                            val cellWordMatch = isRowActive &&
                                activeWordClean.length >= 2 &&
                                cell.contains(activeWordClean, ignoreCase = true)
                            Text(
                                text = cell,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = if (cellWordMatch) FontWeight.Bold else FontWeight.Normal
                                ),
                                color = theme.onSurface,
                                modifier = Modifier
                                    .widthIn(min = 72.dp, max = 180.dp)
                                    .then(
                                        if (cellWordMatch) {
                                            Modifier
                                                .clip(RoundedCornerShape(6.dp))
                                                .background(theme.glowPrimary.copy(alpha = 0.35f))
                                                .border(1.dp, theme.glowPrimary, RoundedCornerShape(6.dp))
                                                .padding(horizontal = 4.dp, vertical = 1.dp)
                                        } else Modifier
                                    )
                            )
                        }
                    }
                    if (rIdx < block.tableRows.lastIndex) {
                        HorizontalDivider(color = theme.outline.copy(alpha = 0.16f))
                    }
                }
            }

            if (isTtsActive && anchorTextSlice.isNotEmpty()) {
                val segStartInAnchor = if (activeSegmentRange != null) {
                    (activeSegmentRange.first - anchorGlobalStart).coerceIn(0, anchorTextSlice.length)
                } else 0
                val segEndInAnchor = if (activeSegmentRange != null) {
                    (activeSegmentRange.last + 1 - anchorGlobalStart).coerceIn(segStartInAnchor, anchorTextSlice.length)
                } else anchorTextSlice.length.coerceAtMost(240)
                val segSliceRaw = anchorTextSlice.substring(segStartInAnchor, segEndInAnchor)
                val segClean = segSliceRaw.trim('[', ']', ' ')
                if (segClean.isNotEmpty()) {
                    val cleanOffset = segStartInAnchor + segSliceRaw.indexOf(segClean).coerceAtLeast(0)
                    Surface(
                        color = theme.primaryContainer.copy(alpha = 0.72f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TtsHighlightedMediaText(
                            text = segClean,
                            globalCharOffset = anchorGlobalStart + cleanOffset,
                            activeSegmentRange = activeSegmentRange,
                            activeWordRange = activeWordRange,
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onPrimaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            onTtsTextLayoutUpdate = onTtsTextLayoutUpdate
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ChapterSelectableTextBlock(
    chapterIndex: Int,
    text: String,
    globalCharOffset: Int = 0,
    highlights: List<HighlightEntity>,
    headings: List<ChapterHeading> = emptyList(),
    activeSelectionRange: IntRange?,
    activeSegmentRange: IntRange?,
    activeWordRange: IntRange?,
    preferences: ReaderPreferences,
    hasOpenSelection: Boolean,
    onShowCustomMenu: (Rect, Int, Int) -> Unit,
    onClearSelection: () -> Unit,
    onWordTapped: (Int) -> Unit,
    onTtsTextLayoutUpdate: ((TextLayoutResult?, LayoutCoordinates?, Int) -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    var dragAnchorStart by remember(chapterIndex, globalCharOffset, text) { mutableIntStateOf(0) }
    var dragAnchorEnd by remember(chapterIndex, globalCharOffset, text) { mutableIntStateOf(0) }
    var liveDragRange by remember(chapterIndex, globalCharOffset, text) { mutableStateOf<IntRange?>(null) }

    val sliceEnd = globalCharOffset + text.length
    val localHighlights = remember(highlights, globalCharOffset, text.length) {
        highlights.mapNotNull { hl ->
            if (hl.endOffset <= globalCharOffset || hl.startOffset >= sliceEnd) null
            else hl.copy(
                startOffset = (hl.startOffset - globalCharOffset).coerceIn(0, text.length),
                endOffset = (hl.endOffset - globalCharOffset).coerceIn(0, text.length)
            )
        }
    }
    val localHeadings = remember(headings, globalCharOffset, text.length) {
        headings.mapNotNull { h ->
            if (h.charOffset !in globalCharOffset until sliceEnd) null
            else h.copy(charOffset = (h.charOffset - globalCharOffset).coerceIn(0, (text.length - 1).coerceAtLeast(0)))
        }
    }
    fun remapRange(r: IntRange?): IntRange? {
        if (r == null) return null
        val rEnd = r.last + 1
        if (rEnd <= globalCharOffset || r.first >= sliceEnd) return null
        val s = (r.first - globalCharOffset).coerceIn(0, (text.length - 1).coerceAtLeast(0))
        val e = (r.last - globalCharOffset).coerceIn(s, (text.length - 1).coerceAtLeast(0))
        return s..e
    }
    val localSelectionRange = remapRange(activeSelectionRange)
    val localSegmentRange = remapRange(activeSegmentRange)
    val localWordRange = remapRange(activeWordRange)

    HighlightedChapterText(
        text = text,
        highlights = localHighlights,
        headings = localHeadings,
        activeSelectionRange = liveDragRange ?: localSelectionRange,
        activeSegmentRange = localSegmentRange,
        activeWordRange = localWordRange,
        preferences = preferences,
        hasOpenSelection = hasOpenSelection,
        onTtsParagraphLayoutUpdate = onTtsTextLayoutUpdate,
        onDragStartOffset = { charOff ->
            if (text.isEmpty()) return@HighlightedChapterText
            onClearSelection()
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            val (wStart, wEnd) = wordBoundsAt(text, charOff)
            dragAnchorStart = wStart
            dragAnchorEnd = wEnd
            liveDragRange = wStart until wEnd
        },
        onDragUpdateOffset = { charOff ->
            if (text.isEmpty()) return@HighlightedChapterText
            val (cStart, cEnd) = wordBoundsAt(text, charOff)
            val combinedStart = minOf(dragAnchorStart, cStart)
            val combinedEnd = maxOf(dragAnchorEnd, cEnd)
            if (combinedEnd > combinedStart) {
                liveDragRange = combinedStart until combinedEnd
            }
        },
        onDragEndComputeRect = { resolveRect ->
            val range = liveDragRange
            liveDragRange = null
            if (range != null && range.last >= range.first) {
                val start = range.first.coerceIn(0, text.length)
                val end = (range.last + 1).coerceIn(start, text.length)
                if (end > start) {
                    onShowCustomMenu(resolveRect(start, end), start, end)
                }
            }
        },
        onClearSelection = {
            liveDragRange = null
            onClearSelection()
        },
        onOffsetTapped = onWordTapped
    )
}

@Composable
private fun FloatingCustomSelectionToolbar(
    menuRect: Rect,
    rootPositionInWindow: androidx.compose.ui.geometry.Offset,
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
    onGoogleSearch: () -> Unit = {},
    onListen: () -> Unit,
    onPronunciation: () -> Unit = {},
    onOpenMorePanel: () -> Unit,
    onCopy: () -> Unit,
    onSelectAll: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val density = LocalDensity.current
    val toolbarWidthPx = with(density) { 352.dp.toPx() }
    val toolbarHeightPx = with(density) { 148.dp.toPx() }
    val marginPx = with(density) { 12.dp.toPx() }

    val existingFirst = overlappingHighlights.firstOrNull()
    var selectedStyle by remember(existingFirst?.id, defaultMarkStyle) {
        mutableStateOf(existingFirst?.let { markStyleForId(it.id) } ?: defaultMarkStyle)
    }
    val activeColorKeys = remember(overlappingHighlights) {
        overlappingHighlights.map { it.colorKey.uppercase() }.toSet()
    }

    val localTop = menuRect.top - rootPositionInWindow.y
    val localBottom = menuRect.bottom - rootPositionInWindow.y
    val localCenterX = menuRect.center.x - rootPositionInWindow.x

    val desiredX = (localCenterX - toolbarWidthPx / 2f)
        .coerceIn(marginPx, (containerWidthPx - toolbarWidthPx - marginPx).coerceAtLeast(marginPx))
    val aboveY = localTop - toolbarHeightPx - marginPx
    val belowY = localBottom + marginPx
    val desiredY = if (aboveY >= marginPx) {
        aboveY
    } else {
        belowY.coerceIn(marginPx, (containerHeightPx - toolbarHeightPx - marginPx).coerceAtLeast(marginPx))
    }

    Surface(
        color = theme.glassSurfaceStrong,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.3.dp, theme.glowPrimary.copy(alpha = 0.65f)),
        shadowElevation = 16.dp,
        modifier = Modifier
            .offset { IntOffset(desiredX.roundToInt(), desiredY.roundToInt()) }
            .widthIn(max = 356.dp)
            .shadow(16.dp, RoundedCornerShape(22.dp), spotColor = theme.glowPrimary)
            .testTag("custom_floating_selection_toolbar")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            // Row 1: Markup Style Picker (Pintar, Sublinhar, Duplo, Ondulado, Rasurar, Contorno) + Close X
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    HighlightMarkStyle.entries.forEach { style ->
                        val isSel = selectedStyle == style
                        Surface(
                            onClick = { selectedStyle = style },
                            color = if (isSel) theme.primary else theme.surfaceVariant.copy(alpha = 0.75f),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("floating_style_${style.name}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = style.icon(),
                                    contentDescription = style.labelPt,
                                    tint = if (isSel) theme.onPrimary else theme.onSurface,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = style.shortLabelPt,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = if (isSel) theme.onPrimary else theme.onSurface
                                )
                            }
                        }
                    }
                }

                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("floating_close_btn")
                ) {
                    Icon(
                        Icons.Rounded.Close,
                        contentDescription = "Fechar menu de seleção",
                        tint = theme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp)
                    )
                }
            }

            // Row 2: Remove (X) pill if overlapping + Vivid Colors & Custom Mixed Colors (X on active color removes!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                if (overlappingHighlights.isNotEmpty()) {
                    Surface(
                        onClick = onRemoveHighlights,
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("floating_remove_highlight_btn")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Remover marcação",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Remover",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }

                HighlightInkColor.entries.forEach { ink ->
                    val isUsedHere = ink.key.uppercase() in activeColorKeys
                    val iconTint = if (ink.swatch.luminance() > 0.5f) Color(0xFF10131A) else Color.White
                    Box(
                        modifier = Modifier
                            .size(27.dp)
                            .clip(CircleShape)
                            .background(ink.swatch)
                            .border(
                                width = if (isUsedHere) 2.2.dp else 1.3.dp,
                                color = if (isUsedHere) MaterialTheme.colorScheme.error else Color.White.copy(alpha = 0.72f),
                                shape = CircleShape
                            )
                            .clickable {
                                if (isUsedHere) onRemoveHighlights()
                                else onApplyHighlight(selectedStyle, ink.key)
                            }
                            .testTag("floating_paint_${ink.key}"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isUsedHere) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Remover ${ink.labelPt}",
                                tint = iconTint,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                customColors.forEach { custom ->
                    val isUsedHere = custom.colorKey.uppercase() in activeColorKeys
                    val iconTint = if (custom.swatch.luminance() > 0.5f) Color(0xFF10131A) else Color.White
                    Box(
                        modifier = Modifier
                            .size(27.dp)
                            .clip(CircleShape)
                            .background(custom.swatch)
                            .border(
                                width = if (isUsedHere) 2.2.dp else 1.3.dp,
                                color = if (isUsedHere) MaterialTheme.colorScheme.error else Color.White.copy(alpha = 0.72f),
                                shape = CircleShape
                            )
                            .clickable {
                                if (isUsedHere) onRemoveHighlights()
                                else onApplyHighlight(selectedStyle, custom.colorKey)
                            }
                            .testTag("floating_paint_${custom.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isUsedHere) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Remover ${custom.name}",
                                tint = iconTint,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            // Row 3: Dicionário (no leitor), Pesquisar, Ouvir, Nota, Copiar, Tudo
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FloatingActionPill(
                    icon = Icons.Rounded.MenuBook,
                    label = "Dicionário",
                    highlight = true,
                    onClick = onDictionary,
                    tag = "floating_dictionary_btn"
                )
                FloatingActionPill(
                    icon = Icons.Rounded.Search,
                    label = "No livro",
                    onClick = onSearch,
                    tag = "floating_search_btn"
                )
                FloatingActionPill(
                    icon = Icons.Rounded.Public,
                    label = "Google",
                    onClick = onGoogleSearch,
                    tag = "floating_google_search_btn"
                )
                FloatingActionPill(
                    icon = Icons.Rounded.Headphones,
                    label = "Ouvir",
                    onClick = onListen,
                    tag = "floating_listen_btn"
                )
                FloatingActionPill(
                    icon = Icons.Rounded.RecordVoiceOver,
                    label = "Pronúncia",
                    onClick = onPronunciation,
                    tag = "floating_pronunciation_btn"
                )
                FloatingActionPill(
                    icon = Icons.Rounded.EditNote,
                    label = "Nota",
                    onClick = onOpenMorePanel,
                    tag = "floating_note_btn"
                )
                FloatingActionPill(
                    icon = Icons.Rounded.ContentCopy,
                    label = "Copiar",
                    onClick = onCopy,
                    tag = "floating_copy_btn"
                )
                FloatingActionPill(
                    icon = Icons.Rounded.SelectAll,
                    label = "Tudo",
                    onClick = onSelectAll,
                    tag = "floating_select_all_btn"
                )
            }
        }
    }
}

@Composable
private fun FloatingActionPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    highlight: Boolean = false,
    onClick: () -> Unit,
    tag: String
) {
    val theme = LocalReaderTheme.current
    Surface(
        onClick = onClick,
        color = if (highlight) theme.primary else theme.surfaceVariant.copy(alpha = 0.8f),
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.testTag(tag)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (highlight) theme.onPrimary else theme.onSurface,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (highlight) theme.onPrimary else theme.onSurface
            )
        }
    }
}

private data class TextParagraphSlice(
    val start: Int,
    val end: Int
)

private fun splitChapterTextIntoParagraphSlices(
    text: String,
    headings: List<ChapterHeading>
): List<TextParagraphSlice> {
    if (text.isEmpty()) return emptyList()
    val hasBlankLineSeparator = Regex("\\r?\\n[ \\t]*\\r?\\n").containsMatchIn(text)
    val separatorRegex = if (hasBlankLineSeparator) {
        Regex("\\r?\\n[ \\t]*\\r?\\n+")
    } else {
        Regex("\\r?\\n+")
    }
    val headingSet = headings.map { it.charOffset }.toSet()

    val rawSlices = mutableListOf<TextParagraphSlice>()
    var cursor = 0
    for (match in separatorRegex.findAll(text)) {
        if (match.range.first > cursor) {
            rawSlices.add(TextParagraphSlice(cursor, match.range.first))
        }
        cursor = match.range.last + 1
    }
    if (cursor < text.length) {
        rawSlices.add(TextParagraphSlice(cursor, text.length))
    }

    val result = mutableListOf<TextParagraphSlice>()
    for (slice in rawSlices) {
        // If a heading sits inside a chunk after a single '\n', split right at that '\n' too
        val subText = text.substring(slice.start, slice.end)
        val internalBreaks = mutableListOf<Int>()
        for (i in subText.indices) {
            if (subText[i] == '\n') {
                val nextGlobal = slice.start + i + 1
                if (nextGlobal in headingSet) {
                    internalBreaks.add(i)
                }
            }
        }
        if (internalBreaks.isEmpty()) {
            var s = slice.start
            var e = slice.end
            while (s < e && text[s].isWhitespace()) s++
            while (e > s && text[e - 1].isWhitespace()) e--
            if (e > s) result.add(TextParagraphSlice(s, e))
        } else {
            var subStart = 0
            for (brk in internalBreaks) {
                var s = slice.start + subStart
                var e = slice.start + brk
                while (s < e && text[s].isWhitespace()) s++
                while (e > s && text[e - 1].isWhitespace()) e--
                if (e > s) result.add(TextParagraphSlice(s, e))
                subStart = brk + 1
            }
            var s = slice.start + subStart
            var e = slice.end
            while (s < e && text[s].isWhitespace()) s++
            while (e > s && text[e - 1].isWhitespace()) e--
            if (e > s) result.add(TextParagraphSlice(s, e))
        }
    }
    return result.ifEmpty { listOf(TextParagraphSlice(0, text.length)) }
}

@Composable
private fun HighlightedChapterText(
    text: String,
    highlights: List<HighlightEntity>,
    headings: List<ChapterHeading> = emptyList(),
    activeSelectionRange: IntRange?,
    activeSegmentRange: IntRange?,
    activeWordRange: IntRange?,
    preferences: ReaderPreferences,
    hasOpenSelection: Boolean,
    onTtsParagraphLayoutUpdate: ((TextLayoutResult?, LayoutCoordinates?, Int) -> Unit)? = null,
    onDragStartOffset: (Int) -> Unit,
    onDragUpdateOffset: (Int) -> Unit,
    onDragEndComputeRect: ((Int, Int) -> Rect) -> Unit,
    onClearSelection: () -> Unit,
    onOffsetTapped: (Int) -> Unit
) {
    val theme = LocalReaderTheme.current
    val paragraphs = remember(text, headings) {
        splitChapterTextIntoParagraphSlices(text, headings)
    }
    val paraLayouts = remember(paragraphs) {
        mutableStateMapOf<Int, Pair<TextLayoutResult, LayoutCoordinates>>()
    }
    var containerCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val currentTtsCallback by rememberUpdatedState(onTtsParagraphLayoutUpdate)

    val activeAudioChar = (activeWordRange ?: activeSegmentRange)?.first
    val activeParaIndex = remember(paragraphs, activeAudioChar) {
        if (activeAudioChar == null) -1
        else paragraphs.indexOfFirst { activeAudioChar in it.start until it.end }
    }

    LaunchedEffect(onTtsParagraphLayoutUpdate != null, activeParaIndex, paraLayouts.size) {
        val cb = currentTtsCallback ?: return@LaunchedEffect
        if (activeParaIndex in paragraphs.indices) {
            val pair = paraLayouts[activeParaIndex]
            if (pair != null && pair.second.isAttached) {
                cb(pair.first, pair.second, paragraphs[activeParaIndex].start)
            }
        }
    }

    fun resolveGlobalOffsetFromLocalPos(localPos: Offset): Int {
        if (text.isEmpty() || paragraphs.isEmpty()) return 0
        val colCoords = containerCoords
        val rootPos = if (colCoords != null && colCoords.isAttached) {
            colCoords.localToRoot(localPos)
        } else {
            return 0
        }
        var bestIdx = -1
        var bestDist = Float.MAX_VALUE
        for (i in paragraphs.indices) {
            val (_, pCoords) = paraLayouts[i] ?: continue
            if (!pCoords.isAttached) continue
            val topY = pCoords.localToRoot(Offset.Zero).y
            val bottomY = topY + pCoords.size.height.toFloat()
            if (rootPos.y in topY..bottomY) {
                bestIdx = i
                break
            }
            val dist = if (rootPos.y < topY) topY - rootPos.y else rootPos.y - bottomY
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = i
            }
        }
        if (bestIdx < 0) return 0
        val slice = paragraphs[bestIdx]
        val (pLayout, pCoords) = paraLayouts[bestIdx] ?: return slice.start
        val pLocal = pCoords.localPositionOf(colCoords, localPos)
        val localChar = pLayout.getOffsetForPosition(pLocal)
            .coerceIn(0, (slice.end - slice.start - 1).coerceAtLeast(0))
        return (slice.start + localChar).coerceIn(0, text.lastIndex)
    }

    fun computeSelectionRect(start: Int, end: Int): Rect {
        if (text.isEmpty() || start >= end || paragraphs.isEmpty()) {
            return Rect(0f, 0f, 100f, 100f)
        }
        val safeStart = start.coerceIn(0, text.lastIndex)
        val safeEnd = (end - 1).coerceIn(safeStart, text.lastIndex)
        val startIdx = paragraphs.indexOfFirst { safeStart in it.start until it.end }
            .takeIf { it >= 0 } ?: 0
        val endIdx = paragraphs.indexOfLast { safeEnd in it.start until it.end }
            .takeIf { it >= 0 } ?: startIdx

        val sPair = paraLayouts[startIdx]
        val ePair = paraLayouts[endIdx]
        if (sPair == null || ePair == null || !sPair.second.isAttached || !ePair.second.isAttached) {
            return Rect(0f, 0f, 100f, 100f)
        }
        val sSlice = paragraphs[startIdx]
        val eSlice = paragraphs[endIdx]
        val sLocal = (safeStart - sSlice.start).coerceIn(0, (sSlice.end - sSlice.start - 1).coerceAtLeast(0))
        val eLocal = (safeEnd - eSlice.start).coerceIn(0, (eSlice.end - eSlice.start - 1).coerceAtLeast(0))

        val sBox = sPair.first.getBoundingBox(sLocal)
        val eBox = ePair.first.getBoundingBox(eLocal)
        val sRootTopLeft = sPair.second.localToRoot(Offset(sBox.left, sBox.top))
        val eRootBottomRight = ePair.second.localToRoot(Offset(eBox.right, eBox.bottom))
        return Rect(
            left = minOf(sRootTopLeft.x, eRootBottomRight.x),
            top = minOf(sRootTopLeft.y, eRootBottomRight.y),
            right = maxOf(sRootTopLeft.x, eRootBottomRight.x),
            bottom = maxOf(sRootTopLeft.y, eRootBottomRight.y)
        )
    }

    Column(
        verticalArrangement = Arrangement.spacedBy(preferences.paragraphSpacingDp.coerceIn(2f, 48f).dp),
        modifier = Modifier
            .fillMaxWidth()
            .onGloballyPositioned { coords -> containerCoords = coords }
            .pointerInput(text, hasOpenSelection, paragraphs) {
                detectTapGestures { pos ->
                    if (hasOpenSelection) {
                        onClearSelection()
                        return@detectTapGestures
                    }
                    onOffsetTapped(resolveGlobalOffsetFromLocalPos(pos))
                }
            }
            .pointerInput(text, paragraphs) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { startOffset ->
                        onDragStartOffset(resolveGlobalOffsetFromLocalPos(startOffset))
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        onDragUpdateOffset(resolveGlobalOffsetFromLocalPos(change.position))
                    },
                    onDragEnd = {
                        onDragEndComputeRect { s, e -> computeSelectionRect(s, e) }
                    },
                    onDragCancel = {
                        onDragEndComputeRect { s, e -> computeSelectionRect(s, e) }
                    }
                )
            }
            .testTag("reader_chapter_text")
    ) {
        paragraphs.forEachIndexed { idx, slice ->
            val pText = text.substring(slice.start, slice.end)
            val pLen = pText.length
            val pHighlights = remember(highlights, slice.start, slice.end) {
                highlights.mapNotNull { hl ->
                    if (hl.endOffset <= slice.start || hl.startOffset >= slice.end) null
                    else hl.copy(
                        startOffset = (hl.startOffset - slice.start).coerceIn(0, pLen),
                        endOffset = (hl.endOffset - slice.start).coerceIn(0, pLen)
                    )
                }
            }
            val pHeadings = remember(headings, slice.start, slice.end) {
                headings.mapNotNull { h ->
                    if (h.charOffset !in slice.start until slice.end) null
                    else h.copy(charOffset = (h.charOffset - slice.start).coerceIn(0, (pLen - 1).coerceAtLeast(0)))
                }
            }
            fun remapParaRange(r: IntRange?): IntRange? {
                if (r == null) return null
                val rEnd = r.last + 1
                if (rEnd <= slice.start || r.first >= slice.end) return null
                val s = (r.first - slice.start).coerceIn(0, (pLen - 1).coerceAtLeast(0))
                val e = (r.last - slice.start).coerceIn(s, (pLen - 1).coerceAtLeast(0))
                return s..e
            }
            val pSelRange = remapParaRange(activeSelectionRange)
            val pSegRange = remapParaRange(activeSegmentRange)
            val pWordRange = remapParaRange(activeWordRange)
            var pLayoutResult by remember(slice.start, slice.end, pText) { mutableStateOf<TextLayoutResult?>(null) }

            val safeHeadingSpans = remember(pText, pHeadings) {
                buildSafeHeadingSpans(pText, pHeadings)
            }

            val annotatedParagraph = remember(
                pText,
                safeHeadingSpans,
                preferences.fontSizeSp,
                pSelRange,
                pSegRange,
                pWordRange,
                theme
            ) {
                buildAnnotatedString {
                    append(pText)
                    safeHeadingSpans.forEach { h ->
                        val sizeScale = if (h.level <= 1) 1.24f else if (h.level == 2) 1.14f else 1.07f
                        addStyle(
                            style = SpanStyle(
                                fontWeight = FontWeight.Bold,
                                fontSize = (preferences.fontSizeSp * sizeScale).sp,
                                color = theme.primary,
                                letterSpacing = 0.2.sp
                            ),
                            start = h.start,
                            end = h.end
                        )
                        if (h.applyParagraphStyle) {
                            addStyle(
                                style = ParagraphStyle(textAlign = TextAlign.Start),
                                start = h.start,
                                end = h.end
                            )
                        }
                    }

                    if (pSelRange != null) {
                        val sStart = pSelRange.first.coerceIn(0, pLen)
                        val sEnd = (pSelRange.last + 1).coerceIn(sStart, pLen)
                        if (sEnd > sStart) {
                            addStyle(
                                style = SpanStyle(
                                    background = theme.primary.copy(alpha = 0.28f),
                                    textDecoration = TextDecoration.Underline
                                ),
                                start = sStart,
                                end = sEnd
                            )
                        }
                    }

                    if (pWordRange != null) {
                        val wordStart = pWordRange.first.coerceIn(0, pLen)
                        val wordEnd = (pWordRange.last + 1).coerceIn(wordStart, pLen)
                        if (wordEnd > wordStart) {
                            addStyle(
                                style = SpanStyle(
                                    color = if (theme.isDark) Color.White else theme.onSurface
                                ),
                                start = wordStart,
                                end = wordEnd
                            )
                        }
                    }
                }
            }

            Text(
                text = annotatedParagraph,
                style = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = preferences.fontOption.fontFamily,
                    fontSize = preferences.fontSizeSp.sp,
                    lineHeight = (preferences.fontSizeSp * preferences.lineHeightMultiplier).sp,
                    letterSpacing = preferences.letterSpacingSp.sp,
                    fontWeight = if (preferences.isBoldText) FontWeight.Medium else FontWeight.Normal,
                    textAlign = preferences.textAlign.composeAlign,
                    lineBreak = LineBreak.Paragraph,
                    hyphens = Hyphens.None,
                    color = theme.onBackground
                ),
                onTextLayout = { layout ->
                    pLayoutResult = layout
                    val existingCoords = paraLayouts[idx]?.second
                    if (existingCoords != null) {
                        paraLayouts[idx] = layout to existingCoords
                        if (idx == activeParaIndex && existingCoords.isAttached) {
                            currentTtsCallback?.invoke(layout, existingCoords, slice.start)
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .drawWithContent {
                        val tl = pLayoutResult
                        val renderedList = if (tl != null && pHighlights.isNotEmpty() && pText.isNotEmpty()) {
                            pHighlights.mapNotNull { hl ->
                                val bounds = computeSpanLineBounds(tl, pText.length, hl.startOffset, hl.endOffset)
                                if (bounds.isEmpty()) null
                                else {
                                    val ink = resolveHighlightInk(hl.colorKey, preferences.customHighlightColors)
                                    val markStyle = preferences.markStyleFor(hl.id)
                                    Triple(bounds, markStyle, ink)
                                }
                            }
                        } else emptyList()

                        renderedList.forEach { (bounds, markStyle, ink) ->
                            drawHighlightBackgroundOrUnderline(
                                boundsList = bounds,
                                style = markStyle,
                                swatchColor = ink.swatch,
                                fillBgColor = ink.colorFor(theme.isDark),
                                isDark = theme.isDark,
                                opacityScale = preferences.highlightOpacity
                            )
                        }

                        if (tl != null && pSegRange != null && pText.isNotEmpty()) {
                            val segBounds = computeSpanLineBounds(
                                layout = tl,
                                textLength = pText.length,
                                startOffset = pSegRange.first.coerceIn(0, pText.length - 1),
                                endOffset = (pSegRange.last + 1).coerceIn(1, pText.length)
                            )
                            val segPadX = 3.dp.toPx()
                            val segCorner = CornerRadius(6.dp.toPx(), 6.dp.toPx())
                            val segColor = theme.primary.copy(alpha = if (theme.isDark) 0.11f else 0.08f)
                            segBounds.forEach { b ->
                                drawRoundRect(
                                    color = segColor,
                                    topLeft = Offset(b.left - segPadX, b.top + 1.dp.toPx()),
                                    size = Size(
                                        (b.right - b.left).coerceAtLeast(1f) + segPadX * 2f,
                                        (b.bottom - b.top - 2.dp.toPx()).coerceAtLeast(4f)
                                    ),
                                    cornerRadius = segCorner
                                )
                            }
                        }

                        if (tl != null && pWordRange != null && pText.isNotEmpty()) {
                            val wordBounds = computeSpanLineBounds(
                                layout = tl,
                                textLength = pText.length,
                                startOffset = pWordRange.first.coerceIn(0, pText.length - 1),
                                endOffset = (pWordRange.last + 1).coerceIn(1, pText.length)
                            )
                            val haloPadX = 5.dp.toPx()
                            val pillPadX = 3.dp.toPx()
                            val haloCorner = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                            val pillCorner = CornerRadius(8.dp.toPx(), 8.dp.toPx())
                            wordBounds.forEach { b ->
                                val w = (b.right - b.left).coerceAtLeast(1f)
                                val h = (b.bottom - b.top).coerceAtLeast(4f)
                                drawRoundRect(
                                    color = theme.glowPrimary.copy(alpha = if (theme.isDark) 0.26f else 0.18f),
                                    topLeft = Offset(b.left - haloPadX, b.top),
                                    size = Size(w + haloPadX * 2f, h),
                                    cornerRadius = haloCorner
                                )
                                drawRoundRect(
                                    color = theme.wordHighlightBg.copy(alpha = if (theme.isDark) 0.80f else 0.86f),
                                    topLeft = Offset(b.left - pillPadX, b.top + 1.dp.toPx()),
                                    size = Size(w + pillPadX * 2f, (h - 2.dp.toPx()).coerceAtLeast(4f)),
                                    cornerRadius = pillCorner
                                )
                                drawRoundRect(
                                    color = theme.glowPrimary.copy(alpha = 0.90f),
                                    topLeft = Offset(b.left - pillPadX, b.top + 1.dp.toPx()),
                                    size = Size(w + pillPadX * 2f, (h - 2.dp.toPx()).coerceAtLeast(4f)),
                                    cornerRadius = pillCorner,
                                    style = Stroke(width = 1.4.dp.toPx())
                                )
                            }
                        }

                        drawContent()

                        renderedList.forEach { (bounds, markStyle, ink) ->
                            drawHighlightForegroundOverlay(
                                boundsList = bounds,
                                style = markStyle,
                                swatchColor = ink.swatch
                            )
                        }
                    }
                    .onGloballyPositioned { coords ->
                        val layout = pLayoutResult
                        if (layout != null) {
                            paraLayouts[idx] = layout to coords
                            if (idx == activeParaIndex && coords.isAttached) {
                                currentTtsCallback?.invoke(layout, coords, slice.start)
                            }
                        }
                    }
            )
        }
    }
}

private fun wordBoundsAt(text: String, offset: Int): Pair<Int, Int> {
    if (text.isEmpty()) return 0 to 0
    val safe = offset.coerceIn(0, text.lastIndex)
    var start = safe
    while (start > 0 && !text[start - 1].isWhitespace()) start--
    var end = safe
    while (end < text.length && !text[end].isWhitespace()) end++
    while (start < end && !text[start].isLetterOrDigit()) start++
    while (end > start && !text[end - 1].isLetterOrDigit()) end--
    return if (start < end) start to end else safe to (safe + 1).coerceAtMost(text.length)
}

private fun buildSelectionForScope(
    chapterIndex: Int,
    text: String,
    offset: Int,
    mode: SelectionScopeMode
): ActiveTextSelection? {
    if (text.isBlank()) return null
    val safeOffset = offset.coerceIn(0, text.lastIndex)

    return when (mode) {
        SelectionScopeMode.WORD -> {
            var wStart = safeOffset
            while (wStart > 0 && !text[wStart - 1].isWhitespace()) wStart--
            var wEnd = safeOffset
            while (wEnd < text.length && !text[wEnd].isWhitespace()) wEnd++
            val rawWord = text.substring(wStart, wEnd).trim { !it.isLetterOrDigit() }
            if (rawWord.isBlank()) return null
            ActiveTextSelection(
                chapterIndex = chapterIndex,
                chapterText = text,
                selectedText = rawWord,
                contextSentence = extractSentenceAround(text, safeOffset),
                startOffset = wStart,
                endOffset = wEnd,
                anchorOffset = safeOffset,
                scopeMode = mode
            )
        }
        SelectionScopeMode.SENTENCE -> {
            var sStart = safeOffset
            while (sStart > 0 && text[sStart - 1] !in charArrayOf('.', '!', '?', '\n')) sStart--
            while (sStart < text.length && text[sStart].isWhitespace()) sStart++
            var sEnd = safeOffset
            while (sEnd < text.length && text[sEnd] !in charArrayOf('.', '!', '?', '\n')) sEnd++
            if (sEnd < text.length && text[sEnd] in charArrayOf('.', '!', '?')) sEnd++
            val sentence = text.substring(sStart, sEnd).trim()
            if (sentence.isBlank()) return null
            ActiveTextSelection(
                chapterIndex = chapterIndex,
                chapterText = text,
                selectedText = sentence,
                contextSentence = sentence,
                startOffset = sStart,
                endOffset = sEnd,
                anchorOffset = safeOffset,
                scopeMode = mode
            )
        }
        SelectionScopeMode.PARAGRAPH -> {
            var pStart = safeOffset
            while (pStart > 0 && text[pStart - 1] != '\n') pStart--
            var pEnd = safeOffset
            while (pEnd < text.length && text[pEnd] != '\n') pEnd++
            val para = text.substring(pStart, pEnd).trim()
            if (para.isBlank()) return null
            ActiveTextSelection(
                chapterIndex = chapterIndex,
                chapterText = text,
                selectedText = para,
                contextSentence = para.take(220),
                startOffset = pStart,
                endOffset = pEnd,
                anchorOffset = safeOffset,
                scopeMode = mode
            )
        }
    }
}

private fun expandSelectionByWords(
    text: String,
    current: ActiveTextSelection,
    delta: Int
): ActiveTextSelection {
    if (text.isBlank()) return current
    var newEnd = current.endOffset.coerceIn(0, text.length)
    if (delta > 0) {
        while (newEnd < text.length && text[newEnd].isWhitespace()) newEnd++
        while (newEnd < text.length && !text[newEnd].isWhitespace()) newEnd++
    } else if (delta < 0 && newEnd > current.startOffset + 1) {
        var idx = (newEnd - 1).coerceAtLeast(current.startOffset)
        while (idx > current.startOffset && !text[idx - 1].isWhitespace()) idx--
        while (idx > current.startOffset && text[idx - 1].isWhitespace()) idx--
        if (idx > current.startOffset) newEnd = idx
    }
    val sub = text.substring(current.startOffset, newEnd).trim()
    return if (sub.isBlank()) current else current.copy(
        selectedText = sub,
        endOffset = newEnd
    )
}

private fun extractSentenceAround(text: String, offset: Int): String {
    if (text.isBlank()) return ""
    val safe = offset.coerceIn(0, text.lastIndex)
    var sStart = safe
    while (sStart > 0 && text[sStart - 1] !in charArrayOf('.', '!', '?', '\n')) sStart--
    var sEnd = safe
    while (sEnd < text.length && text[sEnd] !in charArrayOf('.', '!', '?', '\n')) sEnd++
    return text.substring(sStart, sEnd).trim()
}

@Composable
private fun NotesAudioMiniBar(
    state: NotesAudioUiState,
    onTogglePlayPause: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onClose: () -> Unit
) {
    val theme = LocalReaderTheme.current
    Surface(
        color = theme.primaryContainer.copy(alpha = 0.94f),
        shape = RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp),
        border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.45f)),
        shadowElevation = 8.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("notes_audio_mini_bar")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                Icons.Rounded.VolumeUp,
                contentDescription = null,
                tint = theme.primary,
                modifier = Modifier.size(18.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Nota em áudio (${state.currentIndex + 1}/${state.totalCount.coerceAtLeast(1)}) • ${state.currentTitle}",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = theme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (state.currentText.isNotBlank()) {
                    Text(
                        text = state.currentText,
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onPrimaryContainer.copy(alpha = 0.85f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            IconButton(onClick = onPrev, enabled = state.totalCount > 1, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Nota anterior", modifier = Modifier.size(18.dp))
            }
            FilledIconButton(onClick = onTogglePlayPause, modifier = Modifier.size(34.dp)) {
                Icon(
                    if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (state.isPlaying) "Pausar nota" else "Reproduzir nota",
                    modifier = Modifier.size(18.dp)
                )
            }
            IconButton(onClick = onNext, enabled = state.totalCount > 1, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Próxima nota", modifier = Modifier.size(18.dp))
            }
            IconButton(onClick = onClose, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Fechar notas em áudio", modifier = Modifier.size(18.dp))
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
    layoutStyle: ReaderLayoutStyle,
    audioState: AudioPlaybackUiState,
    sleepTimerState: SleepTimerUiState = SleepTimerUiState(),
    batchDownloadState: BatchDownloadState,
    voiceChipLabel: String,
    speechRate: Float,
    onOpenVoiceSynthesis: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrev: () -> Unit,
    onSkipNext: () -> Unit,
    onOpenSleepTimer: () -> Unit = {},
    onOpenDownloadSheet: () -> Unit,
    onCycleRate: () -> Unit
) {
    ModernAudiobookDock(
        chapter = chapter,
        chapterIndex = chapterIndex,
        totalChapters = totalChapters,
        chapterScrollFraction = chapterScrollFraction,
        bookProgressFraction = bookProgressFraction,
        remainingChapterSec = remainingChapterSec,
        remainingBookSec = remainingBookSec,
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
        onCycleRate = onCycleRate
    )
}

@Composable
private fun PdfNormalViewer(
    pdfPath: String,
    targetChapterIndex: Int,
    chapters: List<ChapterEntity>,
    allBookHighlights: List<HighlightEntity>,
    preferences: ReaderPreferences,
    audioState: AudioPlaybackUiState,
    isExtracting: Boolean,
    isConvertingPdfToEpub: Boolean,
    onPageChanged: (Int) -> Unit,
    onPdfNaturalScrollVerticalChange: (Boolean) -> Unit,
    onOcrLanguageChange: (String) -> Unit,
    onExtractPageOcr: (Bitmap, Int, String, Boolean) -> Unit,
    onConvertPdfToEpub: () -> Unit,
    onApplyPdfHighlight: (chapterIndex: Int, startOffset: Int, endOffset: Int, selectedText: String, note: String, colorKey: String, markStyle: HighlightMarkStyle) -> Unit,
    onRemovePdfHighlights: (chapterIndex: Int, startOffset: Int, endOffset: Int) -> Unit,
    onGoogleSearch: (String) -> Unit,
    onSearchInBook: (String) -> Unit,
    onOpenSelectionNote: (chapterIndex: Int, startOffset: Int, endOffset: Int, selectedText: String) -> Unit,
    onTranslateSelection: (chapterIndex: Int, startOffset: Int, endOffset: Int, phrase: String) -> Unit,
    onLookupDictionary: (chapterIndex: Int, startOffset: Int, endOffset: Int, term: String, sentence: String) -> Unit,
    onEditPronunciation: (String) -> Unit,
    onListenFromPdfChar: (chapterIndex: Int, charOffset: Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current
    val haptic = LocalHapticFeedback.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val initialPage = remember(pdfPath) {
        val ch = chapters.firstOrNull { it.chapterIndex == targetChapterIndex } ?: chapters.getOrNull(targetChapterIndex)
        ((ch?.pdfPageIndex?.takeIf { it >= 0 }) ?: targetChapterIndex).coerceAtLeast(0)
    }
    var currentPageIndex by remember(pdfPath) { mutableIntStateOf(initialPage) }
    var pageCount by remember(pdfPath) { mutableIntStateOf(0) }
    var renderedBitmap by remember(pdfPath) { mutableStateOf<Bitmap?>(null) }
    var showOcrMenu by remember { mutableStateOf(false) }
    var showOcrTextView by remember(pdfPath) { mutableStateOf(false) }
    var awaitingOcrOnPage by remember(pdfPath) { mutableStateOf<Int?>(null) }
    var switchToOcrTextOnFinish by remember(pdfPath) { mutableStateOf(true) }
    var sawOcrRunning by remember(pdfPath) { mutableStateOf(false) }
    var ocrBaselineText by remember(pdfPath) { mutableStateOf<String?>(null) }
    var copiedFeedback by remember(pdfPath, currentPageIndex) { mutableStateOf(false) }
    var copiedSelectionFeedback by remember(pdfPath, currentPageIndex) { mutableStateOf(false) }

    // Pinch-to-zoom state
    var zoomScale by remember(pdfPath) { mutableFloatStateOf(1f) }
    var zoomOffset by remember(pdfPath) { mutableStateOf(Offset.Zero) }

    val isVerticalContinuous = preferences.pdfNaturalScrollVertical
    val pdfLazyState = rememberLazyListState(initialFirstVisibleItemIndex = initialPage)

    // Selection state for PDF interactive word overlay & OCR text view
    var selectedPdfStartIdx by remember(pdfPath, currentPageIndex) { mutableStateOf<Int?>(null) }
    var selectedPdfEndIdx by remember(pdfPath, currentPageIndex) { mutableStateOf<Int?>(null) }
    var ocrSelectedCharRange by remember(pdfPath, currentPageIndex) { mutableStateOf<IntRange?>(null) }
    var selectedPdfStyle by remember(preferences.defaultHighlightStyle) { mutableStateOf(preferences.defaultHighlightStyle) }

    val pageCache = remember(pdfPath) {
        object : LruCache<Int, Bitmap>(5) {
            override fun entryRemoved(evicted: Boolean, key: Int, oldValue: Bitmap, newValue: Bitmap?) {
                if (evicted && oldValue !== newValue && !oldValue.isRecycled) {
                    runCatching { oldValue.recycle() }
                }
            }
        }
    }

    // Sync PDF page when jumping via Index / Chapters / Search
    LaunchedEffect(targetChapterIndex, chapters, pageCount, isVerticalContinuous) {
        if (pageCount <= 0) return@LaunchedEffect
        val targetCh = chapters.firstOrNull { it.chapterIndex == targetChapterIndex }
            ?: chapters.getOrNull(targetChapterIndex)
        val desiredPage = ((targetCh?.pdfPageIndex?.takeIf { it >= 0 }) ?: targetChapterIndex)
            .coerceIn(0, pageCount - 1)
        if (desiredPage != currentPageIndex) {
            currentPageIndex = desiredPage
            if (isVerticalContinuous) {
                pdfLazyState.scrollToItem(desiredPage)
            }
        }
    }

    // Track current visible page while scrolling vertically
    val visibleVerticalPage by remember(isVerticalContinuous, pageCount) {
        derivedStateOf {
            if (!isVerticalContinuous || pageCount <= 0) currentPageIndex
            else pdfLazyState.firstVisibleItemIndex.coerceIn(0, pageCount - 1)
        }
    }
    LaunchedEffect(isVerticalContinuous, visibleVerticalPage) {
        if (isVerticalContinuous && pageCount > 0 && visibleVerticalPage != currentPageIndex) {
            currentPageIndex = visibleVerticalPage
        }
    }

    // Auto-follow TTS active page sequentially when close to narrated page (do not yank if user scrolled far ahead)
    LaunchedEffect(audioState.activeChapterId, chapters, isVerticalContinuous) {
        val activeId = audioState.activeChapterId ?: return@LaunchedEffect
        val activeCh = chapters.firstOrNull { it.id == activeId } ?: return@LaunchedEffect
        val targetPage = if (activeCh.pdfPageIndex >= 0) activeCh.pdfPageIndex else activeCh.chapterIndex
        if (targetPage in 0 until pageCount.coerceAtLeast(1) && targetPage != currentPageIndex) {
            val isNearSequentialPage = kotlin.math.abs(currentPageIndex - targetPage) <= 1
            if (isNearSequentialPage) {
                currentPageIndex = targetPage
                if (isVerticalContinuous) {
                    pdfLazyState.animateScrollToItem(targetPage)
                }
            }
        }
    }

    LaunchedEffect(currentPageIndex, pageCount) {
        if (pageCount > 0) {
            onPageChanged(currentPageIndex.coerceIn(0, pageCount - 1))
        }
    }

    val pageChapter = remember(chapters, currentPageIndex) {
        chapters.firstOrNull { it.pdfPageIndex == currentPageIndex } ?: chapters.getOrNull(currentPageIndex)
    }
    val wordBoxes = remember(pageChapter?.id, pageChapter?.pdfWordBoxesJson) {
        parsePdfWordBoxesJson(pageChapter?.pdfWordBoxesJson)
    }
    val pageHighlights = remember(pageChapter?.chapterIndex, allBookHighlights) {
        val chIdx = pageChapter?.chapterIndex ?: -1
        allBookHighlights.filter { it.chapterIndex == chIdx }
    }

    val rendererLock = remember(pdfPath) { Any() }
    val isRendererClosed = remember(pdfPath) { java.util.concurrent.atomic.AtomicBoolean(false) }
    val rendererHolder = remember(pdfPath) {
        runCatching {
            val file = File(pdfPath)
            if (!file.exists()) return@runCatching null
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            pageCount = renderer.pageCount
            pfd to renderer
        }.getOrNull()
    }

    DisposableEffect(rendererHolder) {
        onDispose {
            isRendererClosed.set(true)
            runCatching { pageCache.evictAll() }
            synchronized(rendererLock) {
                runCatching {
                    rendererHolder?.second?.close()
                    rendererHolder?.first?.close()
                }
            }
        }
    }

    suspend fun renderPdfPageBitmap(pageIdx: Int): Bitmap? {
        pageCache.get(pageIdx)?.takeIf { !it.isRecycled }?.let { return it }
        val renderer = rendererHolder?.second ?: return null
        val totalPages = synchronized(rendererLock) {
            if (isRendererClosed.get()) 0 else runCatching { renderer.pageCount }.getOrDefault(0)
        }
        if (pageIdx !in 0 until totalPages) return null
        val bmp = withContext(Dispatchers.IO) {
            synchronized(rendererLock) {
                if (isRendererClosed.get()) return@synchronized null
                runCatching {
                    renderer.openPage(pageIdx).use { page ->
                        val rawW = (page.width * 1.9f).coerceAtLeast(1f)
                        val rawH = (page.height * 1.9f).coerceAtLeast(1f)
                        val maxSide = 1650f
                        val capScale = minOf(1f, maxSide / maxOf(rawW, rawH))
                        val targetW = (rawW * capScale).toInt().coerceIn(220, 1650)
                        val targetH = (rawH * capScale).toInt().coerceIn(220, 1650)
                        val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                        bitmap.eraseColor(android.graphics.Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        bitmap
                    }
                }.getOrNull()
            }
        }
        if (bmp != null && !isRendererClosed.get()) {
            pageCache.put(pageIdx, bmp)
        }
        return bmp
    }

    LaunchedEffect(rendererHolder, currentPageIndex) {
        val bmp = renderPdfPageBitmap(currentPageIndex)
        if (!isRendererClosed.get() && bmp != null) {
            renderedBitmap = bmp
        }
    }

    val pageRawText = pageChapter?.contentText.orEmpty()
    val hasReadablePageText = remember(pageChapter?.id, pageRawText) {
        pageRawText.isNotBlank() &&
            !(pageRawText.startsWith("Página ") && pageRawText.contains("digitalizada")) &&
            !com.example.engine.PdfLayoutExtractor.isLikelyGarbledPdfText(pageRawText)
    }

    LaunchedEffect(isExtracting, awaitingOcrOnPage) {
        if (awaitingOcrOnPage != null && isExtracting) {
            sawOcrRunning = true
        }
    }
    LaunchedEffect(isExtracting, pageChapter?.id, pageRawText, awaitingOcrOnPage, hasReadablePageText, switchToOcrTextOnFinish) {
        val waitingPage = awaitingOcrOnPage ?: return@LaunchedEffect
        if (waitingPage == currentPageIndex && !isExtracting && hasReadablePageText &&
            (pageRawText != ocrBaselineText || sawOcrRunning)
        ) {
            if (switchToOcrTextOnFinish) {
                showOcrTextView = true
            }
            awaitingOcrOnPage = null
            sawOcrRunning = false
        }
    }

    fun triggerOcrForCurrentPage(
        lang: String,
        useAiVision: Boolean,
        pageOverride: Int = currentPageIndex,
        bitmapOverride: Bitmap? = null,
        openTextViewAfter: Boolean = true
    ) {
        awaitingOcrOnPage = pageOverride
        switchToOcrTextOnFinish = openTextViewAfter
        sawOcrRunning = false
        val targetCh = chapters.firstOrNull { it.pdfPageIndex == pageOverride } ?: chapters.getOrNull(pageOverride)
        ocrBaselineText = targetCh?.contentText
        val existingBmp = bitmapOverride?.takeIf { !it.isRecycled }
            ?: if (pageOverride == currentPageIndex) renderedBitmap?.takeIf { !it.isRecycled } else pageCache.get(pageOverride)?.takeIf { !it.isRecycled }
        if (existingBmp != null) {
            onExtractPageOcr(existingBmp, pageOverride, lang, useAiVision)
        } else {
            scope.launch {
                val bmp = renderPdfPageBitmap(pageOverride)
                if (bmp != null && !bmp.isRecycled) {
                    onExtractPageOcr(bmp, pageOverride, lang, useAiVision)
                } else {
                    awaitingOcrOnPage = null
                }
            }
        }
    }

    val activeSelectionBoxes = remember(wordBoxes, selectedPdfStartIdx, selectedPdfEndIdx) {
        val s = selectedPdfStartIdx
        val e = selectedPdfEndIdx
        if (s == null || e == null || wordBoxes.isEmpty()) emptyList()
        else {
            val minIdx = minOf(s, e).coerceIn(0, wordBoxes.lastIndex)
            val maxIdx = maxOf(s, e).coerceIn(minIdx, wordBoxes.lastIndex)
            wordBoxes.subList(minIdx, maxIdx + 1)
        }
    }
    val selectedPdfPhrase = remember(activeSelectionBoxes, ocrSelectedCharRange, showOcrTextView, pageRawText) {
        if (showOcrTextView && ocrSelectedCharRange != null && pageRawText.isNotEmpty()) {
            val s = ocrSelectedCharRange!!.first.coerceIn(0, pageRawText.length)
            val e = (ocrSelectedCharRange!!.last + 1).coerceIn(s, pageRawText.length)
            pageRawText.substring(s, e).trim()
        } else {
            activeSelectionBoxes.joinToString(" ") { it.text }.trim()
        }
    }
    val selectedPdfCharRange = remember(activeSelectionBoxes, ocrSelectedCharRange, showOcrTextView, pageRawText) {
        if (showOcrTextView && ocrSelectedCharRange != null && pageRawText.isNotEmpty()) {
            val s = ocrSelectedCharRange!!.first.coerceIn(0, pageRawText.length)
            val e = (ocrSelectedCharRange!!.last + 1).coerceIn(s, pageRawText.length)
            if (e > s) s to e else null
        } else if (activeSelectionBoxes.isEmpty()) {
            null
        } else {
            val cs = activeSelectionBoxes.minOf { it.chapterCharStart }
            val ce = activeSelectionBoxes.maxOf { it.chapterCharEnd }
            cs to ce
        }
    }
    val overlappingPdfHighlights = remember(selectedPdfCharRange, pageHighlights) {
        val rng = selectedPdfCharRange ?: return@remember emptyList()
        pageHighlights.filter { hl -> hl.startOffset < rng.second && hl.endOffset > rng.first }
    }

    fun findNearestBoxIndex(
        pos: Offset,
        boxW: Float,
        boxH: Float,
        bmp: Bitmap,
        boxes: List<PdfWordBox>
    ): Int? {
        if (boxes.isEmpty() || boxW <= 0f || boxH <= 0f || bmp.width <= 0 || bmp.height <= 0) return null
        val scale = minOf(boxW / bmp.width.toFloat(), boxH / bmp.height.toFloat())
        val imgW = bmp.width * scale
        val imgH = bmp.height * scale
        val left = (boxW - imgW) * 0.5f
        val top = (boxH - imgH) * 0.5f
        val normX = ((pos.x - left) / imgW).coerceIn(0f, 1f)
        val normY = ((pos.y - top) / imgH).coerceIn(0f, 1f)

        val exactIdx = boxes.indexOfFirst { wb ->
            normX in (wb.leftNorm - 0.015f)..(wb.rightNorm + 0.015f) &&
                normY in (wb.topNorm - 0.015f)..(wb.bottomNorm + 0.015f)
        }
        if (exactIdx >= 0) return exactIdx

        var bestIdx = -1
        var bestDist = Float.MAX_VALUE
        boxes.forEachIndexed { idx, wb ->
            val cx = (wb.leftNorm + wb.rightNorm) * 0.5f
            val cy = (wb.topNorm + wb.bottomNorm) * 0.5f
            val dx = cx - normX
            val dy = cy - normY
            val dist = dx * dx + dy * dy
            if (dist < bestDist) {
                bestDist = dist
                bestIdx = idx
            }
        }
        return if (bestIdx >= 0 && bestDist < 0.008f) bestIdx else null
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Pág. ${currentPageIndex + 1}/${pageCount.coerceAtLeast(1)}",
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
            )
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = showOcrTextView,
                    onClick = { showOcrTextView = !showOcrTextView },
                    leadingIcon = {
                        Icon(
                            if (showOcrTextView) Icons.Rounded.PictureAsPdf else Icons.AutoMirrored.Rounded.MenuBook,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    label = {
                        Text(
                            if (showOcrTextView) "Ver PDF" else if (hasReadablePageText) "Texto / OCR" else "Ver OCR",
                            maxLines = 1
                        )
                    },
                    modifier = Modifier.testTag("pdf_view_ocr_text_chip")
                )

                FilterChip(
                    selected = isVerticalContinuous,
                    onClick = {
                        showOcrTextView = false
                        onPdfNaturalScrollVerticalChange(!isVerticalContinuous)
                    },
                    leadingIcon = {
                        Icon(
                            if (isVerticalContinuous) Icons.Rounded.ViewStream else Icons.Rounded.ViewDay,
                            contentDescription = null,
                            modifier = Modifier.size(15.dp)
                        )
                    },
                    label = { Text(if (isVerticalContinuous) "Vertical" else "Página", maxLines = 1) },
                    modifier = Modifier.testTag("pdf_scroll_mode_toggle")
                )

                if (!showOcrTextView && zoomScale > 1.05f) {
                    AssistChip(
                        onClick = {
                            zoomScale = 1f
                            zoomOffset = Offset.Zero
                        },
                        label = { Text("${String.format("%.1fx", zoomScale)} ✕", maxLines = 1) }
                    )
                }

                AssistChip(
                    onClick = onConvertPdfToEpub,
                    enabled = !isConvertingPdfToEpub && !isExtracting,
                    leadingIcon = {
                        if (isConvertingPdfToEpub) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    },
                    label = { Text(if (isConvertingPdfToEpub) "Reflow..." else "Reflow + Img", maxLines = 1) },
                    modifier = Modifier.testTag("pdf_convert_epub_chip")
                )

                Box {
                    OutlinedButton(
                        onClick = { showOcrMenu = true },
                        enabled = !isExtracting && pageCount > 0,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.testTag("pdf_ocr_menu_button")
                    ) {
                        if (isExtracting) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("OCR (${preferences.ocrLanguage.take(3)})", maxLines = 1)
                    }

                    DropdownMenu(
                        expanded = showOcrMenu,
                        onDismissRequest = { showOcrMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = {
                                Text(if (showOcrTextView) "Voltar à página PDF" else "Visualizar texto extraído / OCR")
                            },
                            leadingIcon = {
                                Icon(
                                    if (showOcrTextView) Icons.Rounded.PictureAsPdf else Icons.AutoMirrored.Rounded.MenuBook,
                                    contentDescription = null,
                                    tint = theme.primary
                                )
                            },
                            onClick = {
                                showOcrMenu = false
                                showOcrTextView = !showOcrTextView
                            }
                        )
                        HorizontalDivider()
                        Text(
                            text = "Idioma do OCR:",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.primary,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                        )
                        com.example.engine.OcrPdfEngine.supportedLanguages.forEach { lang ->
                            DropdownMenuItem(
                                text = {
                                    Text(if (preferences.ocrLanguage == lang) "✓ $lang" else lang)
                                },
                                onClick = {
                                    onOcrLanguageChange(lang)
                                    showOcrMenu = false
                                    triggerOcrForCurrentPage(lang, false)
                                }
                            )
                        }
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("OCR Offline Rápido (${preferences.ocrLanguage})") },
                            leadingIcon = { Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = theme.primary) },
                            onClick = {
                                showOcrMenu = false
                                triggerOcrForCurrentPage(preferences.ocrLanguage, false)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("OCR Avançado com IA Visão") },
                            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = theme.primary) },
                            onClick = {
                                showOcrMenu = false
                                triggerOcrForCurrentPage(preferences.ocrLanguage, true)
                            }
                        )
                    }
                }
            }
        }

        if (showOcrTextView) {
            Surface(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .testTag("pdf_ocr_text_viewer"),
                shape = RoundedCornerShape(14.dp),
                color = theme.surface,
                border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.24f))
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    Surface(
                        color = theme.surfaceVariant.copy(alpha = 0.45f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Texto Extraído / OCR • Pág. ${currentPageIndex + 1}",
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                        color = theme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = when {
                                            isExtracting -> "Extraindo texto OCR (${preferences.ocrLanguage})..."
                                            hasReadablePageText && pageChapter?.title?.contains("OCR") == true -> pageChapter.title
                                            hasReadablePageText -> "Camada de texto da página pronta para leitura e voz"
                                            else -> "Página ainda sem texto legível — extraia o OCR abaixo"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = theme.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AssistChip(
                                    onClick = {
                                        onListenFromPdfChar(pageChapter?.chapterIndex ?: currentPageIndex, 0)
                                    },
                                    enabled = !isExtracting,
                                    leadingIcon = { Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                    label = { Text("Ouvir", maxLines = 1) }
                                )
                                AssistChip(
                                    onClick = {
                                        if (hasReadablePageText) {
                                            clipboardManager.setText(AnnotatedString(pageRawText))
                                            copiedFeedback = true
                                        }
                                    },
                                    enabled = hasReadablePageText && !isExtracting,
                                    leadingIcon = {
                                        Icon(
                                            if (copiedFeedback) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
                                            contentDescription = null,
                                            modifier = Modifier.size(15.dp)
                                        )
                                    },
                                    label = { Text(if (copiedFeedback) "Copiado" else "Copiar", maxLines = 1) }
                                )
                                AssistChip(
                                    onClick = { triggerOcrForCurrentPage(preferences.ocrLanguage, false) },
                                    enabled = !isExtracting && pageCount > 0,
                                    leadingIcon = { Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                    label = { Text("Extrair OCR", maxLines = 1) }
                                )
                                AssistChip(
                                    onClick = { showOcrTextView = false },
                                    leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(15.dp)) },
                                    label = { Text("Ver PDF", maxLines = 1) }
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = theme.outline.copy(alpha = 0.16f))

                    if (isExtracting) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                CircularProgressIndicator()
                                Text(
                                    text = "Extraindo texto em ${preferences.ocrLanguage}...",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = theme.onSurfaceVariant
                                )
                            }
                        }
                    } else if (hasReadablePageText && pageChapter != null) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            ChapterSelectableTextBlock(
                                chapterIndex = pageChapter.chapterIndex,
                                text = pageRawText,
                                globalCharOffset = 0,
                                highlights = pageHighlights,
                                headings = emptyList(),
                                activeSelectionRange = ocrSelectedCharRange,
                                activeSegmentRange = if (audioState.activeChapterId == pageChapter.id) {
                                    audioState.activeSegmentRange
                                } else null,
                                activeWordRange = if (audioState.activeChapterId == pageChapter.id) {
                                    audioState.activeWordRange
                                } else null,
                                preferences = preferences,
                                hasOpenSelection = ocrSelectedCharRange != null,
                                onShowCustomMenu = { _, s, e ->
                                    if (e > s) ocrSelectedCharRange = s until e
                                },
                                onClearSelection = { ocrSelectedCharRange = null },
                                onWordTapped = { off ->
                                    val (ws, we) = wordBoundsAt(pageRawText, off)
                                    ocrSelectedCharRange = if (we > ws) ws until we else null
                                }
                            )
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.AutoFixHigh,
                                    contentDescription = null,
                                    tint = theme.primary,
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    text = "Esta página ainda não possui texto OCR legível extraído.",
                                    style = MaterialTheme.typography.titleSmall,
                                    textAlign = TextAlign.Center,
                                    color = theme.onSurface
                                )
                                Text(
                                    text = "Execute o OCR em ${preferences.ocrLanguage} para visualizar, selecionar, copiar e ouvir o texto desta página.",
                                    style = MaterialTheme.typography.bodySmall,
                                    textAlign = TextAlign.Center,
                                    color = theme.onSurfaceVariant
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Button(
                                        onClick = { triggerOcrForCurrentPage(preferences.ocrLanguage, false) },
                                        enabled = pageCount > 0
                                    ) {
                                        Text("Extrair OCR (${preferences.ocrLanguage})")
                                    }
                                    OutlinedButton(onClick = { showOcrTextView = false }) {
                                        Text("Voltar ao PDF")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if (isVerticalContinuous && pageCount > 0) {
            BoxWithConstraints(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(theme.surfaceVariant.copy(alpha = 0.25f))
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (zoomScale * zoom).coerceIn(1f, 3f)
                            zoomScale = newScale
                            zoomOffset = if (newScale > 1.02f) {
                                Offset(
                                    (zoomOffset.x + pan.x).coerceIn(-600f, 600f),
                                    zoomOffset.y
                                )
                            } else {
                                Offset.Zero
                            }
                        }
                    }
            ) {
                val pageSlotHeight = (maxWidth * 1.414f).coerceIn(320.dp, 900.dp)
                LazyColumn(
                    state = pdfLazyState,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = zoomOffset.x
                        }
                        .testTag("pdf_vertical_lazy_column")
                ) {
                    items(pageCount, key = { it }) { pIdx ->
                        var pageBmp by remember(pdfPath, pIdx) { mutableStateOf(pageCache.get(pIdx)) }
                        LaunchedEffect(pdfPath, pIdx) {
                            if (pageBmp == null || pageBmp!!.isRecycled) {
                                val loaded = renderPdfPageBitmap(pIdx)
                                if (!isRendererClosed.get() && loaded != null) {
                                    pageBmp = loaded
                                }
                            }
                        }

                        val ch = remember(chapters, pIdx) {
                            chapters.firstOrNull { it.pdfPageIndex == pIdx } ?: chapters.getOrNull(pIdx)
                        }
                        val pageBoxes = remember(ch?.id, ch?.pdfWordBoxesJson) {
                            parsePdfWordBoxesJson(ch?.pdfWordBoxesJson)
                        }
                        val thisPageHls = remember(ch?.chapterIndex, allBookHighlights) {
                            val chIdx = ch?.chapterIndex ?: -1
                            allBookHighlights.filter { it.chapterIndex == chIdx }
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(pageSlotHeight)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White),
                            contentAlignment = Alignment.Center
                        ) {
                            val bmp = pageBmp?.takeIf { !it.isRecycled }
                            if (bmp != null) {
                                var boxW by remember { mutableFloatStateOf(0f) }
                                var boxH by remember { mutableFloatStateOf(0f) }
                                var dragAnchor by remember { mutableStateOf<Int?>(null) }

                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = "Página PDF ${pIdx + 1}",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .onGloballyPositioned { coords ->
                                            boxW = coords.size.width.toFloat()
                                            boxH = coords.size.height.toFloat()
                                        }
                                        .pointerInput(bmp, pageBoxes, pIdx) {
                                            detectTapGestures(
                                                onDoubleTap = {
                                                    zoomScale = if (zoomScale > 1.1f) 1f else 1.85f
                                                    zoomOffset = Offset.Zero
                                                },
                                                onTap = { pos ->
                                                    currentPageIndex = pIdx
                                                    val hit = findNearestBoxIndex(pos, boxW, boxH, bmp, pageBoxes)
                                                    if (hit == null) {
                                                        selectedPdfStartIdx = null
                                                        selectedPdfEndIdx = null
                                                    } else {
                                                        selectedPdfStartIdx = hit
                                                        selectedPdfEndIdx = hit
                                                    }
                                                }
                                            )
                                        }
                                        .pointerInput(bmp, pageBoxes, pIdx, isExtracting) {
                                            detectDragGesturesAfterLongPress(
                                                onDragStart = { pos ->
                                                    currentPageIndex = pIdx
                                                    val hit = findNearestBoxIndex(pos, boxW, boxH, bmp, pageBoxes)
                                                    if (hit != null) {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        dragAnchor = hit
                                                        selectedPdfStartIdx = hit
                                                        selectedPdfEndIdx = hit
                                                        copiedSelectionFeedback = false
                                                    } else if (pageBoxes.isEmpty() && !isExtracting) {
                                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                        triggerOcrForCurrentPage(
                                                            lang = preferences.ocrLanguage,
                                                            useAiVision = false,
                                                            pageOverride = pIdx,
                                                            bitmapOverride = bmp,
                                                            openTextViewAfter = false
                                                        )
                                                    }
                                                },
                                                onDrag = { change, _ ->
                                                    change.consume()
                                                    val anchor = dragAnchor ?: return@detectDragGesturesAfterLongPress
                                                    val hit = findNearestBoxIndex(change.position, boxW, boxH, bmp, pageBoxes)
                                                    if (hit != null) {
                                                        selectedPdfStartIdx = minOf(anchor, hit)
                                                        selectedPdfEndIdx = maxOf(anchor, hit)
                                                    }
                                                },
                                                onDragEnd = { dragAnchor = null },
                                                onDragCancel = { dragAnchor = null }
                                            )
                                        }
                                )

                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    val bmpW = bmp.width.toFloat().coerceAtLeast(1f)
                                    val bmpH = bmp.height.toFloat().coerceAtLeast(1f)
                                    val scale = minOf(size.width / bmpW, size.height / bmpH)
                                    val imgW = bmpW * scale
                                    val imgH = bmpH * scale
                                    val originX = (size.width - imgW) * 0.5f
                                    val originY = (size.height - imgH) * 0.5f

                                    fun boxRect(wb: PdfWordBox): Pair<Offset, Size> {
                                        val l = originX + wb.leftNorm * imgW
                                        val t = originY + wb.topNorm * imgH
                                        val r = originX + wb.rightNorm * imgW
                                        val b = originY + wb.bottomNorm * imgH
                                        return Offset(l - 2f, t - 2f) to Size((r - l + 4f).coerceAtLeast(6f), (b - t + 4f).coerceAtLeast(8f))
                                    }

                                    pageBoxes.forEach { wb ->
                                        val matchHl = thisPageHls.firstOrNull { hl ->
                                            wb.chapterCharStart < hl.endOffset && wb.chapterCharEnd > hl.startOffset
                                        }
                                        if (matchHl != null) {
                                            val (pos, boxSz) = boxRect(wb)
                                            val ink = resolveHighlightInk(matchHl.colorKey, preferences.customHighlightColors)
                                            when (preferences.markStyleFor(matchHl.id)) {
                                                HighlightMarkStyle.UNDERLINE,
                                                HighlightMarkStyle.DOUBLE_UNDERLINE,
                                                HighlightMarkStyle.DASHED_UNDERLINE,
                                                HighlightMarkStyle.DOTTED_UNDERLINE,
                                                HighlightMarkStyle.WAVY -> {
                                                    drawLine(
                                                        color = ink.swatch,
                                                        start = Offset(pos.x, pos.y + boxSz.height),
                                                        end = Offset(pos.x + boxSz.width, pos.y + boxSz.height),
                                                        strokeWidth = 4f
                                                    )
                                                }
                                                HighlightMarkStyle.STRIKETHROUGH -> {
                                                    drawLine(
                                                        color = ink.swatch,
                                                        start = Offset(pos.x, pos.y + boxSz.height * 0.52f),
                                                        end = Offset(pos.x + boxSz.width, pos.y + boxSz.height * 0.52f),
                                                        strokeWidth = 4f
                                                    )
                                                }
                                                HighlightMarkStyle.OUTLINE, HighlightMarkStyle.BRACKET_SIDE -> {
                                                    drawRoundRect(
                                                        color = ink.swatch,
                                                        topLeft = pos,
                                                        size = boxSz,
                                                        cornerRadius = CornerRadius(6f, 6f),
                                                        style = Stroke(width = 3f)
                                                    )
                                                }
                                                else -> {
                                                    drawRoundRect(
                                                        color = ink.swatch.copy(alpha = (0.38f * preferences.highlightOpacity).coerceIn(0.18f, 0.72f)),
                                                        topLeft = pos,
                                                        size = boxSz,
                                                        cornerRadius = CornerRadius(6f, 6f)
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    if (pIdx == currentPageIndex) {
                                        activeSelectionBoxes.forEach { wb ->
                                            val (pos, boxSz) = boxRect(wb)
                                            drawRoundRect(
                                                color = theme.primary.copy(alpha = 0.28f),
                                                topLeft = pos,
                                                size = boxSz,
                                                cornerRadius = CornerRadius(6f, 6f)
                                            )
                                        }
                                    }

                                    if (ch != null && audioState.activeChapterId == ch.id) {
                                        val segRange = audioState.activeSegmentRange
                                        val wordRange = audioState.activeWordRange
                                        pageBoxes.forEach { wb ->
                                            val inSeg = segRange != null &&
                                                wb.chapterCharStart <= segRange.last && wb.chapterCharEnd >= segRange.first
                                            val inWord = wordRange != null &&
                                                wb.chapterCharStart <= wordRange.last && wb.chapterCharEnd >= wordRange.first
                                            if (inWord || inSeg) {
                                                val (pos, boxSz) = boxRect(wb)
                                                if (inWord) {
                                                    drawRoundRect(
                                                        color = theme.wordHighlightBg.copy(alpha = 0.78f),
                                                        topLeft = pos,
                                                        size = boxSz,
                                                        cornerRadius = CornerRadius(7f, 7f)
                                                    )
                                                } else {
                                                    drawRoundRect(
                                                        color = theme.primary.copy(alpha = 0.16f),
                                                        topLeft = pos,
                                                        size = boxSz,
                                                        cornerRadius = CornerRadius(5f, 5f)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                CircularProgressIndicator(modifier = Modifier.size(28.dp))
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
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color.White)
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val newScale = (zoomScale * zoom).coerceIn(1f, 3f)
                            zoomScale = newScale
                            zoomOffset = if (newScale > 1.02f) {
                                Offset(
                                    (zoomOffset.x + pan.x).coerceIn(-600f, 600f),
                                    (zoomOffset.y + pan.y).coerceIn(-600f, 600f)
                                )
                            } else {
                                Offset.Zero
                            }
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                val bmp = renderedBitmap?.takeIf { !it.isRecycled }
                if (bmp != null) {
                    var boxWidthPx by remember { mutableFloatStateOf(0f) }
                    var boxHeightPx by remember { mutableFloatStateOf(0f) }
                    var dragAnchorIdx by remember { mutableStateOf<Int?>(null) }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = zoomScale
                                scaleY = zoomScale
                                translationX = zoomOffset.x
                                translationY = zoomOffset.y
                            }
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = "Página PDF ${currentPageIndex + 1}",
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .onGloballyPositioned { coords ->
                                    boxWidthPx = coords.size.width.toFloat()
                                    boxHeightPx = coords.size.height.toFloat()
                                }
                                .pointerInput(bmp, wordBoxes) {
                                    detectTapGestures(
                                        onDoubleTap = {
                                            zoomScale = if (zoomScale > 1.1f) 1f else 1.85f
                                            zoomOffset = Offset.Zero
                                        },
                                        onTap = { pos ->
                                            val hitIdx = findNearestBoxIndex(pos, boxWidthPx, boxHeightPx, bmp, wordBoxes)
                                            if (hitIdx == null) {
                                                selectedPdfStartIdx = null
                                                selectedPdfEndIdx = null
                                            } else {
                                                selectedPdfStartIdx = hitIdx
                                                selectedPdfEndIdx = hitIdx
                                            }
                                        }
                                    )
                                }
                                .pointerInput(bmp, wordBoxes, isExtracting) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = { pos ->
                                            val hitIdx = findNearestBoxIndex(pos, boxWidthPx, boxHeightPx, bmp, wordBoxes)
                                            if (hitIdx != null) {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                dragAnchorIdx = hitIdx
                                                selectedPdfStartIdx = hitIdx
                                                selectedPdfEndIdx = hitIdx
                                                copiedSelectionFeedback = false
                                            } else if (wordBoxes.isEmpty() && !isExtracting) {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                triggerOcrForCurrentPage(
                                                    lang = preferences.ocrLanguage,
                                                    useAiVision = false,
                                                    pageOverride = currentPageIndex,
                                                    bitmapOverride = bmp,
                                                    openTextViewAfter = false
                                                )
                                            }
                                        },
                                        onDrag = { change, _ ->
                                            change.consume()
                                            val anchor = dragAnchorIdx ?: return@detectDragGesturesAfterLongPress
                                            val hitIdx = findNearestBoxIndex(change.position, boxWidthPx, boxHeightPx, bmp, wordBoxes)
                                            if (hitIdx != null) {
                                                selectedPdfStartIdx = minOf(anchor, hitIdx)
                                                selectedPdfEndIdx = maxOf(anchor, hitIdx)
                                            }
                                        },
                                        onDragEnd = { dragAnchorIdx = null },
                                        onDragCancel = { dragAnchorIdx = null }
                                    )
                                }
                        )

                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val bmpW = bmp.width.toFloat().coerceAtLeast(1f)
                            val bmpH = bmp.height.toFloat().coerceAtLeast(1f)
                            val scale = minOf(size.width / bmpW, size.height / bmpH)
                            val imgW = bmpW * scale
                            val imgH = bmpH * scale
                            val originX = (size.width - imgW) * 0.5f
                            val originY = (size.height - imgH) * 0.5f

                            fun boxRect(wb: PdfWordBox): Pair<Offset, Size> {
                                val l = originX + wb.leftNorm * imgW
                                val t = originY + wb.topNorm * imgH
                                val r = originX + wb.rightNorm * imgW
                                val b = originY + wb.bottomNorm * imgH
                                return Offset(l - 2f, t - 2f) to Size((r - l + 4f).coerceAtLeast(6f), (b - t + 4f).coerceAtLeast(8f))
                            }

                            wordBoxes.forEach { wb ->
                                val matchHl = pageHighlights.firstOrNull { hl ->
                                    wb.chapterCharStart < hl.endOffset && wb.chapterCharEnd > hl.startOffset
                                }
                                if (matchHl != null) {
                                    val (pos, boxSz) = boxRect(wb)
                                    val ink = resolveHighlightInk(matchHl.colorKey, preferences.customHighlightColors)
                                    val style = preferences.markStyleFor(matchHl.id)
                                    when (style) {
                                        HighlightMarkStyle.UNDERLINE,
                                        HighlightMarkStyle.DOUBLE_UNDERLINE,
                                        HighlightMarkStyle.DASHED_UNDERLINE,
                                        HighlightMarkStyle.DOTTED_UNDERLINE,
                                        HighlightMarkStyle.WAVY -> {
                                            drawLine(
                                                color = ink.swatch,
                                                start = Offset(pos.x, pos.y + boxSz.height),
                                                end = Offset(pos.x + boxSz.width, pos.y + boxSz.height),
                                                strokeWidth = 4f
                                            )
                                        }
                                        HighlightMarkStyle.STRIKETHROUGH -> {
                                            drawLine(
                                                color = ink.swatch,
                                                start = Offset(pos.x, pos.y + boxSz.height * 0.52f),
                                                end = Offset(pos.x + boxSz.width, pos.y + boxSz.height * 0.52f),
                                                strokeWidth = 4f
                                            )
                                        }
                                        HighlightMarkStyle.OUTLINE, HighlightMarkStyle.BRACKET_SIDE -> {
                                            drawRoundRect(
                                                color = ink.swatch,
                                                topLeft = pos,
                                                size = boxSz,
                                                cornerRadius = CornerRadius(6f, 6f),
                                                style = Stroke(width = 3f)
                                            )
                                        }
                                        else -> {
                                            drawRoundRect(
                                                color = ink.swatch.copy(alpha = (0.38f * preferences.highlightOpacity).coerceIn(0.18f, 0.72f)),
                                                topLeft = pos,
                                                size = boxSz,
                                                cornerRadius = CornerRadius(6f, 6f)
                                            )
                                        }
                                    }
                                }
                            }

                            activeSelectionBoxes.forEach { wb ->
                                val (pos, boxSz) = boxRect(wb)
                                drawRoundRect(
                                    color = theme.primary.copy(alpha = 0.28f),
                                    topLeft = pos,
                                    size = boxSz,
                                    cornerRadius = CornerRadius(6f, 6f)
                                )
                                drawRoundRect(
                                    color = theme.primary,
                                    topLeft = pos,
                                    size = boxSz,
                                    cornerRadius = CornerRadius(6f, 6f),
                                    style = Stroke(width = 2.5f)
                                )
                            }

                            if (pageChapter != null && audioState.activeChapterId == pageChapter.id) {
                                val segRange = audioState.activeSegmentRange
                                val wordRange = audioState.activeWordRange
                                wordBoxes.forEach { wb ->
                                    val inSeg = segRange != null &&
                                        wb.chapterCharStart <= segRange.last && wb.chapterCharEnd >= segRange.first
                                    val inWord = wordRange != null &&
                                        wb.chapterCharStart <= wordRange.last && wb.chapterCharEnd >= wordRange.first
                                    if (inWord || inSeg) {
                                        val (pos, boxSz) = boxRect(wb)
                                        if (inWord) {
                                            drawRoundRect(
                                                color = theme.wordHighlightBg.copy(alpha = 0.78f),
                                                topLeft = pos,
                                                size = boxSz,
                                                cornerRadius = CornerRadius(7f, 7f)
                                            )
                                            drawRoundRect(
                                                color = theme.glowPrimary,
                                                topLeft = pos,
                                                size = boxSz,
                                                cornerRadius = CornerRadius(7f, 7f),
                                                style = Stroke(width = 3.2f)
                                            )
                                        } else {
                                            drawRoundRect(
                                                color = theme.primary.copy(alpha = 0.16f),
                                                topLeft = pos,
                                                size = boxSz,
                                                cornerRadius = CornerRadius(5f, 5f)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Text(
                        text = "Não foi possível renderizar o PDF.",
                        color = Color.DarkGray
                    )
                }
            }
        }

        // PDF Selection Action Bar (highlight colors, underline, strike, remove, Traduzir, Google Search, TTS, dictionary)
        AnimatedVisibility(visible = selectedPdfPhrase.isNotBlank() && pageChapter != null) {
            val ch = pageChapter ?: return@AnimatedVisibility
            val charRng = selectedPdfCharRange ?: (0 to 0)
            Surface(
                color = theme.glassSurfaceStrong,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, theme.glowPrimary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("pdf_selection_action_bar")
            ) {
                Column(
                    modifier = Modifier.padding(10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "\"$selectedPdfPhrase\"",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                selectedPdfStartIdx = null
                                selectedPdfEndIdx = null
                                ocrSelectedCharRange = null
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Fechar seleção PDF", modifier = Modifier.size(16.dp))
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf(
                            HighlightMarkStyle.FILL,
                            HighlightMarkStyle.UNDERLINE,
                            HighlightMarkStyle.STRIKETHROUGH,
                            HighlightMarkStyle.OUTLINE
                        ).forEach { style ->
                            FilterChip(
                                selected = selectedPdfStyle == style,
                                onClick = { selectedPdfStyle = style },
                                label = { Text(style.shortLabelPt, style = MaterialTheme.typography.labelSmall) }
                            )
                        }

                        if (overlappingPdfHighlights.isNotEmpty()) {
                            AssistChip(
                                onClick = {
                                    onRemovePdfHighlights(ch.chapterIndex, charRng.first, charRng.second)
                                    selectedPdfStartIdx = null
                                    selectedPdfEndIdx = null
                                    ocrSelectedCharRange = null
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Remover destaque PDF",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(15.dp)
                                    )
                                },
                                label = { Text("Remover", color = MaterialTheme.colorScheme.error) }
                            )
                        }

                        HighlightInkColor.entries.forEach { ink ->
                            val isUsed = overlappingPdfHighlights.any { it.colorKey.equals(ink.key, ignoreCase = true) }
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(ink.swatch)
                                    .border(
                                        width = if (isUsed) 2.dp else 1.dp,
                                        color = if (isUsed) MaterialTheme.colorScheme.error else Color.White.copy(alpha = 0.7f),
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        if (isUsed) {
                                            onRemovePdfHighlights(ch.chapterIndex, charRng.first, charRng.second)
                                        } else {
                                            onApplyPdfHighlight(
                                                ch.chapterIndex,
                                                charRng.first,
                                                charRng.second,
                                                selectedPdfPhrase,
                                                "",
                                                ink.key,
                                                selectedPdfStyle
                                            )
                                        }
                                        selectedPdfStartIdx = null
                                        selectedPdfEndIdx = null
                                        ocrSelectedCharRange = null
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isUsed) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp))
                                }
                            }
                        }

                        preferences.customHighlightColors.forEach { custom ->
                            val isUsed = overlappingPdfHighlights.any { it.colorKey.equals(custom.colorKey, ignoreCase = true) }
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(custom.swatch)
                                    .border(
                                        width = if (isUsed) 2.dp else 1.dp,
                                        color = if (isUsed) MaterialTheme.colorScheme.error else Color.White.copy(alpha = 0.7f),
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        if (isUsed) {
                                            onRemovePdfHighlights(ch.chapterIndex, charRng.first, charRng.second)
                                        } else {
                                            onApplyPdfHighlight(
                                                ch.chapterIndex,
                                                charRng.first,
                                                charRng.second,
                                                selectedPdfPhrase,
                                                "",
                                                custom.colorKey,
                                                selectedPdfStyle
                                            )
                                        }
                                        selectedPdfStartIdx = null
                                        selectedPdfEndIdx = null
                                        ocrSelectedCharRange = null
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                if (isUsed) {
                                    Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp))
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        AssistChip(
                            onClick = {
                                clipboardManager.setText(AnnotatedString(selectedPdfPhrase))
                                copiedSelectionFeedback = true
                            },
                            leadingIcon = {
                                Icon(
                                    if (copiedSelectionFeedback) Icons.Rounded.CheckCircle else Icons.Rounded.ContentCopy,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp)
                                )
                            },
                            label = { Text(if (copiedSelectionFeedback) "Copiado" else "Copiar") },
                            modifier = Modifier.testTag("pdf_selection_copy_chip")
                        )
                        AssistChip(
                            onClick = {
                                onTranslateSelection(ch.chapterIndex, charRng.first, charRng.second, selectedPdfPhrase)
                            },
                            leadingIcon = { Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text("Traduzir") }
                        )
                        AssistChip(
                            onClick = {
                                val ctxSentence = extractSentenceAround(ch.contentText, charRng.first)
                                    .ifBlank { ch.contentText.take(240) }
                                onLookupDictionary(ch.chapterIndex, charRng.first, charRng.second, selectedPdfPhrase, ctxSentence)
                            },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text("Dicionário") }
                        )
                        AssistChip(
                            onClick = {
                                onListenFromPdfChar(ch.chapterIndex, charRng.first)
                                selectedPdfStartIdx = null
                                selectedPdfEndIdx = null
                                ocrSelectedCharRange = null
                            },
                            leadingIcon = { Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text("Ouvir daqui") }
                        )
                        AssistChip(
                            onClick = {
                                onOpenSelectionNote(ch.chapterIndex, charRng.first, charRng.second, selectedPdfPhrase)
                                selectedPdfStartIdx = null
                                selectedPdfEndIdx = null
                                ocrSelectedCharRange = null
                            },
                            leadingIcon = { Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text("Nota") },
                            modifier = Modifier.testTag("pdf_selection_note_chip")
                        )
                        AssistChip(
                            onClick = {
                                onSearchInBook(selectedPdfPhrase)
                                selectedPdfStartIdx = null
                                selectedPdfEndIdx = null
                                ocrSelectedCharRange = null
                            },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text("No livro") }
                        )
                        AssistChip(
                            onClick = { onGoogleSearch(selectedPdfPhrase) },
                            leadingIcon = { Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text("Google") }
                        )
                        AssistChip(
                            onClick = { onEditPronunciation(selectedPdfPhrase) },
                            leadingIcon = { Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text("Pronúncia") }
                        )
                        AssistChip(
                            onClick = {
                                if (showOcrTextView && pageRawText.isNotEmpty()) {
                                    ocrSelectedCharRange = 0 until pageRawText.length
                                } else if (wordBoxes.isNotEmpty()) {
                                    selectedPdfStartIdx = 0
                                    selectedPdfEndIdx = wordBoxes.lastIndex
                                }
                            },
                            leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(15.dp)) },
                            label = { Text("Tudo") }
                        )
                    }
                }
            }
        }

        if (showOcrTextView || !isVerticalContinuous) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(
                    onClick = {
                        if (currentPageIndex > 0) {
                            val nextIdx = currentPageIndex - 1
                            currentPageIndex = nextIdx
                            if (isVerticalContinuous) {
                                scope.launch { pdfLazyState.scrollToItem(nextIdx) }
                            }
                        }
                    },
                    enabled = currentPageIndex > 0,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Anterior")
                }
                if ((wordBoxes.isNotEmpty() || showOcrTextView) && selectedPdfPhrase.isBlank()) {
                    Text(
                        text = if (showOcrTextView) "Toque ou segure no texto OCR para destacar" else "Toque ou segure em palavras para destacar",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 8.dp)
                            .align(Alignment.CenterVertically)
                    )
                }
                Button(
                    onClick = {
                        if (currentPageIndex < pageCount - 1) {
                            val nextIdx = currentPageIndex + 1
                            currentPageIndex = nextIdx
                            if (isVerticalContinuous) {
                                scope.launch { pdfLazyState.scrollToItem(nextIdx) }
                            }
                        }
                    },
                    enabled = currentPageIndex < pageCount - 1,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                ) {
                    Text("Próxima")
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null, modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

internal enum class NarrationReturnDirection {
    UP,
    DOWN
}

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
    if (!isAudioPlaying || activeAudioChapterId.isNullOrBlank() || chapters.isEmpty()) return null
    val audioCh = chapters.firstOrNull { it.id == activeAudioChapterId } ?: return null

    if (isPdfNormalMode) {
        val audioPage = if (audioCh.pdfPageIndex >= 0) audioCh.pdfPageIndex else audioCh.chapterIndex
        return when {
            audioPage < currentPdfPageIndex -> NarrationReturnDirection.UP
            audioPage > currentPdfPageIndex -> NarrationReturnDirection.DOWN
            else -> null
        }
    }

    if (isContinuousMode && continuousRows.isNotEmpty()) {
        val audioRowIdx = findContinuousRowIndexForAudio(
            rows = continuousRows,
            chapterId = activeAudioChapterId,
            audioCharOffset = activeAudioCharOffset
        )
        if (audioRowIdx < 0) return null
        if (audioRowIdx < firstVisibleContinuousRow) return NarrationReturnDirection.UP
        if (audioRowIdx > lastVisibleContinuousRow) return NarrationReturnDirection.DOWN
        if (sameChapterLineMidYInRoot != null && viewportHeightPx > 0f) {
            if (sameChapterLineMidYInRoot < viewportTopInRoot - 36f) return NarrationReturnDirection.UP
            if (sameChapterLineMidYInRoot > viewportTopInRoot + viewportHeightPx + 36f) return NarrationReturnDirection.DOWN
        }
        return null
    }

    if (audioCh.chapterIndex < currentReadingChapterIndex) return NarrationReturnDirection.UP
    if (audioCh.chapterIndex > currentReadingChapterIndex) return NarrationReturnDirection.DOWN

    if (sameChapterLineMidYInRoot != null && viewportHeightPx > 0f) {
        if (sameChapterLineMidYInRoot < viewportTopInRoot - 36f) return NarrationReturnDirection.UP
        if (sameChapterLineMidYInRoot > viewportTopInRoot + viewportHeightPx + 36f) return NarrationReturnDirection.DOWN
    }
    return null
}
