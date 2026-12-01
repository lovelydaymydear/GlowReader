package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.material.icons.rounded.AutoAwesome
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
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowDown
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewDay
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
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
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AudioNarrationMode
import com.example.data.local.BookEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.ReaderLayoutStyle
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderReadingMode
import com.example.data.local.ReaderTextAlign
import com.example.data.remote.DictionaryLookupResult
import com.example.data.remote.SmartBookmarkSuggestion
import com.example.data.remote.SmartChapterInsight
import com.example.data.remote.SmartIndexEntry
import com.example.engine.AudioPlaybackUiState
import com.example.engine.NotesAudioUiState
import com.example.engine.SleepTimerMode
import com.example.engine.SleepTimerUiState
import com.example.ui.AiTaskState
import com.example.ui.BatchDownloadState
import com.example.ui.ChapterSearchMatch
import com.example.ui.GeminiChatMessage
import com.example.ui.components.computeSpanLineBounds
import com.example.ui.components.drawHighlightBackgroundOrUnderline
import com.example.ui.components.drawHighlightForegroundOverlay
import com.example.ui.components.icon
import com.example.ui.sheets.ExportBookSheet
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
    GEMINI("Gemini IA", "reader_tab_gemini"),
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
    bookSearchQuery: String,
    bookSearchResults: List<ChapterSearchMatch>,
    pendingScrollRatio: Float?,
    geminiChatMessages: List<GeminiChatMessage>,
    onSelectChapter: (Int) -> Unit,
    onContinuousVisibleChapter: (Int) -> Unit,
    onSaveReadingPosition: (chapterIndex: Int, charOffset: Int) -> Unit = { _, _ -> },
    onJumpToLocation: (chapterIndex: Int, charOffset: Int) -> Unit = { _, _ -> },
    onTogglePdfReflow: (Boolean) -> Unit,
    onExtractPdfPageWithGemini: (Bitmap, Int) -> Unit,
    onTogglePlayPause: (Int, Int?) -> Unit,
    onSeekAudioFraction: (Float) -> Unit,
    onSkipSegment: (Int) -> Unit,
    onDownloadCurrentChapterAudio: () -> Unit,
    onDownloadChaptersAudio: (List<Int>) -> Unit,
    onDownloadEntireBookAudio: () -> Unit,
    onCancelBatchDownload: () -> Unit,
    onCycleSpeechRate: () -> Unit,
    onSwitchTtsEngine: (String) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onPitchChange: (Float) -> Unit,
    onTtsNotificationChange: (Boolean) -> Unit = {},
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
    onSaveHighlight: (Int, Int, String, String, String, HighlightMarkStyle, Int?) -> Unit,
    onRemoveHighlightsInRange: (Int, Int, Int) -> Unit = { _, _, _ -> },
    onAddBookmark: (String, String, Int, Int?) -> Unit,
    onExportEpub: () -> Unit,
    onExportPdf: () -> Unit,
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

    val currentChapter = chapters.getOrNull(book.currentChapterIndex) ?: chapters.first()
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
    var pronunciationTargetWord by remember { mutableStateOf<String?>(null) }
    var activeSelection by remember(book.id) { mutableStateOf<ActiveTextSelection?>(null) }
    var floatingMenuState by remember(book.id) { mutableStateOf<FloatingSelectionMenuState?>(null) }
    var isAutoScrolling by remember(book.id) { mutableStateOf(false) }
    var isReaderChromeHidden by remember(book.id) { mutableStateOf(preferences.autoHideTabsOnRead) }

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

    BackHandler(enabled = isReaderChromeHidden || activeInnerTab != ReaderInnerTab.READ) {
        when {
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

    val isContinuousMode = preferences.readingMode == ReaderReadingMode.CONTINUOUS_VERTICAL &&
        !(book.format == "PDF" && !book.pdfReflowEnabled && !book.localFilePath.isNullOrBlank())

    val scrollState = rememberScrollState()
    val lazyListState = rememberLazyListState(
        initialFirstVisibleItemIndex = book.currentChapterIndex.coerceIn(0, chapters.lastIndex)
    )
    val isUserDraggingScroll by scrollState.interactionSource.collectIsDraggedAsState()
    val isUserDraggingLazy by lazyListState.interactionSource.collectIsDraggedAsState()

    var readingViewportTopInRoot by remember { mutableFloatStateOf(0f) }
    var readingViewportHeightPx by remember { mutableFloatStateOf(0f) }
    var activeTtsTextLayout by remember(book.id) { mutableStateOf<TextLayoutResult?>(null) }
    var activeTtsLayoutCoords by remember(book.id) { mutableStateOf<LayoutCoordinates?>(null) }
    var activeTtsLayoutChapterId by remember(book.id) { mutableStateOf<String?>(null) }

    LaunchedEffect(audioState.activeChapterId) {
        if (audioState.activeChapterId != activeTtsLayoutChapterId) {
            activeTtsTextLayout = null
            activeTtsLayoutCoords = null
            activeTtsLayoutChapterId = null
        }
    }

    LaunchedEffect(audioState.isPlaying) {
        if (audioState.isPlaying) {
            isAutoScrolling = false
        }
    }

    val visibleContinuousChapterIdx by remember(isContinuousMode, chapters.size) {
        derivedStateOf {
            if (isContinuousMode) {
                lazyListState.firstVisibleItemIndex.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
            } else {
                book.currentChapterIndex
            }
        }
    }

    LaunchedEffect(isContinuousMode, visibleContinuousChapterIdx) {
        if (isContinuousMode) {
            delay(280L)
            onContinuousVisibleChapter(visibleContinuousChapterIdx)
        }
    }

    val chapterScrollFraction by remember(isContinuousMode, chapters.size) {
        derivedStateOf {
            if (isContinuousMode) {
                val idx = lazyListState.firstVisibleItemIndex.coerceIn(0, (chapters.size - 1).coerceAtLeast(0))
                val itemInfo = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == idx }
                val sub = if (itemInfo != null && itemInfo.size > 0) {
                    (-itemInfo.offset.toFloat() / itemInfo.size.toFloat()).coerceIn(0f, 0.99f)
                } else 0f
                ((idx + sub) / chapters.size.coerceAtLeast(1)).coerceIn(0f, 1f)
            } else {
                if (scrollState.maxValue <= 0) 0f
                else (scrollState.value.toFloat() / scrollState.maxValue.toFloat()).coerceIn(0f, 1f)
            }
        }
    }

    // TTS Highlight Auto-Scroll: automatically follows spoken words & paragraphs smoothly
    val activeAudioRange = audioState.activeWordRange ?: audioState.activeSegmentRange
    LaunchedEffect(
        audioState.isPlaying,
        audioState.activeChapterId,
        activeTtsLayoutChapterId,
        activeAudioRange,
        isContinuousMode,
        activeInnerTab
    ) {
        if (!audioState.isPlaying || activeInnerTab != ReaderInnerTab.READ) return@LaunchedEffect
        if (isUserDraggingScroll || isUserDraggingLazy) return@LaunchedEffect
        val activeChId = audioState.activeChapterId ?: return@LaunchedEffect

        if (isContinuousMode) {
            val targetIdx = chapters.indexOfFirst { it.id == activeChId }
            if (targetIdx >= 0) {
                val isItemVisible = lazyListState.layoutInfo.visibleItemsInfo.any { it.index == targetIdx }
                if (!isItemVisible) {
                    lazyListState.animateScrollToItem(targetIdx)
                    delay(80L)
                }
            }
        }

        if (activeTtsLayoutChapterId != activeChId) return@LaunchedEffect
        val layout = activeTtsTextLayout ?: return@LaunchedEffect
        val coords = activeTtsLayoutCoords ?: return@LaunchedEffect
        if (!coords.isAttached || readingViewportHeightPx <= 0f) return@LaunchedEffect

        val range = activeAudioRange ?: return@LaunchedEffect
        val textLen = layout.layoutInput.text.length
        if (textLen <= 0) return@LaunchedEffect

        val charOffset = range.first.coerceIn(0, textLen - 1)
        val line = layout.getLineForOffset(charOffset)
        val lineMidLocalY = (layout.getLineTop(line) + layout.getLineBottom(line)) * 0.5f
        val lineMidRootY = coords.localToRoot(Offset(0f, lineMidLocalY)).y

        val comfortTop = readingViewportTopInRoot + readingViewportHeightPx * 0.14f
        val comfortBottom = readingViewportTopInRoot + readingViewportHeightPx * 0.58f
        val desiredAnchorY = readingViewportTopInRoot + readingViewportHeightPx * 0.28f

        if (lineMidRootY < comfortTop || lineMidRootY > comfortBottom) {
            val delta = lineMidRootY - desiredAnchorY
            if (abs(delta) > 8f) {
                if (isContinuousMode) {
                    lazyListState.animateScrollBy(delta)
                } else {
                    scrollState.animateScrollBy(delta)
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

    LaunchedEffect(book.id, currentChapter.id, pendingScrollRatio, isContinuousMode) {
        val ratio = pendingScrollRatio
        if (isContinuousMode) {
            if (ratio != null) {
                val targetIdx = book.currentChapterIndex.coerceIn(0, chapters.lastIndex)
                lazyListState.scrollToItem(targetIdx)
                val itemSize = withTimeoutOrNull(450L) {
                    snapshotFlow {
                        lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetIdx }?.size ?: 0
                    }.first { it > 0 }
                } ?: 0
                if (itemSize > 0 && ratio > 0f) {
                    lazyListState.scrollToItem(targetIdx, (itemSize * ratio).roundToInt())
                }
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
        if (isContinuousMode) visibleContinuousChapterIdx else book.currentChapterIndex
    )
    val latestCharOffset by rememberUpdatedState(
        if (isContinuousMode) {
            val chIdx = visibleContinuousChapterIdx.coerceIn(0, chapters.lastIndex)
            val ch = chapters.getOrNull(chIdx)
            val itemInfo = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == chIdx }
            val sub = if (itemInfo != null && itemInfo.size > 0) {
                (-itemInfo.offset.toFloat() / itemInfo.size.toFloat()).coerceIn(0f, 0.99f)
            } else 0f
            ((ch?.contentText?.length ?: 0) * sub).roundToInt()
        } else {
            val frac = if (scrollState.maxValue > 0) {
                (scrollState.value.toFloat() / scrollState.maxValue.toFloat()).coerceIn(0f, 1f)
            } else 0f
            (currentChapter.contentText.length * frac).roundToInt()
        }
    )

    LaunchedEffect(book.id, isContinuousMode) {
        var lastSavedCh = -1
        var lastSavedOff = -1
        snapshotFlow { latestChapterIndex to latestCharOffset }
            .collectLatest { (chIdx, charOff) ->
                delay(650L)
                if (chIdx != lastSavedCh || abs(charOff - lastSavedOff) > 40) {
                    lastSavedCh = chIdx
                    lastSavedOff = charOff
                    latestSavePosition(chIdx, charOff)
                }
            }
    }

    DisposableEffect(book.id) {
        onDispose {
            latestSavePosition(latestChapterIndex, latestCharOffset)
        }
    }

    val totalBookWords = remember(chapters) {
        chapters.sumOf { ch ->
            ch.contentText.trim().split(Regex("\\s+")).count { it.isNotBlank() }
        }.coerceAtLeast(1)
    }
    val chapterWords = remember(displayedText) {
        displayedText.trim().split(Regex("\\s+")).count { it.isNotBlank() }.coerceAtLeast(1)
    }
    val bookProgressFraction = remember(isContinuousMode, book.currentChapterIndex, chapters.size, chapterScrollFraction) {
        if (isContinuousMode) chapterScrollFraction
        else ((book.currentChapterIndex + chapterScrollFraction) / chapters.size.coerceAtLeast(1)).coerceIn(0f, 1f)
    }
    val remainingMin = remember(isContinuousMode, chapterWords, totalBookWords, chapterScrollFraction, bookProgressFraction) {
        val wordsLeft = if (isContinuousMode) {
            ((1f - bookProgressFraction) * totalBookWords).roundToInt()
        } else {
            ((1f - chapterScrollFraction) * chapterWords).roundToInt()
        }
        (wordsLeft / 190f).roundToInt().coerceAtLeast(1)
    }

    val displayChapter = if (isContinuousMode) {
        chapters.getOrNull(visibleContinuousChapterIdx) ?: currentChapter
    } else {
        currentChapter
    }

    var rootPositionInWindow by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    val layoutStyle = preferences.readerLayoutStyle
    val layoutProfile = LocalLayoutProfile.current
    val outerInsets = LocalOuterChromeInsets.current
    val isGlassStyle = layoutStyle == ReaderLayoutStyle.GLOW_GLASS || layoutStyle == ReaderLayoutStyle.FLOATING_CAPSULE
    val isCompactFocus = layoutStyle == ReaderLayoutStyle.COMPACT_FOCUS || layoutStyle == ReaderLayoutStyle.ZEN_TOP_TABS

    val topBarColor = when (layoutStyle) {
        ReaderLayoutStyle.GLOW_GLASS, ReaderLayoutStyle.FLOATING_CAPSULE, ReaderLayoutStyle.SIDE_DOCK -> theme.glassSurface
        ReaderLayoutStyle.EDITORIAL, ReaderLayoutStyle.RETRO_BOOKSHOP -> theme.surface
        ReaderLayoutStyle.COMPACT_FOCUS, ReaderLayoutStyle.ZEN_TOP_TABS -> theme.background.copy(alpha = 0.88f)
        ReaderLayoutStyle.TOP_COMMAND -> theme.glassSurfaceStrong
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
                    visible = !isReaderChromeHidden,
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
                                            tint = theme.onSurface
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
                                            text = "${displayChapter.title} • ${displayChapter.chapterIndex + 1}/${chapters.size}" +
                                                if (isContinuousMode) " (Contínuo)" else "",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = theme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    if (book.format == "PDF" && !book.localFilePath.isNullOrBlank()) {
                                        FilterChip(
                                            selected = book.pdfReflowEnabled,
                                            onClick = { onTogglePdfReflow(!book.pdfReflowEnabled) },
                                            label = { Text(if (book.pdfReflowEnabled) "Ajustar" else "PDF") },
                                            leadingIcon = {
                                                Icon(
                                                    if (book.pdfReflowEnabled) Icons.Rounded.ViewStream else Icons.Rounded.PictureAsPdf,
                                                    contentDescription = null,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            },
                                            modifier = Modifier.testTag("pdf_mode_toggle")
                                        )
                                    }

                                    IconButton(
                                        onClick = {
                                            val nextMode = if (preferences.readingMode == ReaderReadingMode.BY_CHAPTER) {
                                                ReaderReadingMode.CONTINUOUS_VERTICAL
                                            } else {
                                                ReaderReadingMode.BY_CHAPTER
                                            }
                                            onReadingModeChange(nextMode)
                                        },
                                        modifier = Modifier.testTag("quick_reading_mode_toggle")
                                    ) {
                                        Icon(
                                            imageVector = if (preferences.readingMode == ReaderReadingMode.CONTINUOUS_VERTICAL) {
                                                Icons.Rounded.ViewStream
                                            } else {
                                                Icons.Rounded.ViewDay
                                            },
                                            contentDescription = "Alternar leitura por capítulo ou vertical contínua",
                                            tint = theme.primary
                                        )
                                    }

                                    if (!isCompactFocus) {
                                        IconButton(
                                            onClick = { showSmartSheet = true },
                                            modifier = Modifier.testTag("smart_chapters_button")
                                        ) {
                                            Icon(layoutProfile.readerIcons.gemini, contentDescription = "Capítulos Inteligentes", tint = theme.primary)
                                        }
                                    }

                                    IconButton(onClick = { showChaptersSheet = true }) {
                                        Icon(Icons.AutoMirrored.Rounded.FormatListBulleted, contentDescription = "Índice e capítulos")
                                    }

                                    if (allBookHighlights.isNotEmpty()) {
                                        IconButton(
                                            onClick = onListenBookNotes,
                                            modifier = Modifier.testTag("listen_notes_top_btn")
                                        ) {
                                            Icon(
                                                Icons.Rounded.VolumeUp,
                                                contentDescription = "Ouvir notas sem sair da leitura",
                                                tint = if (notesAudioState.isActive) theme.primary else theme.onSurface
                                            )
                                        }
                                    }

                                    IconButton(
                                        onClick = { showAppearanceSheet = true },
                                        modifier = Modifier.testTag("quick_appearance_button")
                                    ) {
                                        Icon(Icons.Rounded.Palette, contentDescription = "Fontes, temas e layout")
                                    }

                                    IconButton(
                                        onClick = { onAutoHideTabsOnReadChange(!preferences.autoHideTabsOnRead) },
                                        modifier = Modifier.testTag("toggle_immersive_tabs_btn")
                                    ) {
                                        Icon(
                                            imageVector = if (preferences.autoHideTabsOnRead) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                                            contentDescription = if (preferences.autoHideTabsOnRead) "Mostrar sempre as abas" else "Ocultar abas ao ler",
                                            tint = if (preferences.autoHideTabsOnRead) theme.primary else theme.onSurface
                                        )
                                    }

                                    if (!isCompactFocus) {
                                        IconButton(onClick = { showExportSheet = true }) {
                                            Icon(Icons.Rounded.IosShare, contentDescription = "Exportar ou abrir externo")
                                        }
                                    }
                                }
                            }

                            // 4 In-Reader Tabs adapting to layoutProfile.innerTabStyle & readerIcons
                            ReaderInnerTabsRow(
                                activeInnerTab = activeInnerTab,
                                onSelectTab = { activeInnerTab = it }
                            )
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
                                    .then(if (isReaderChromeHidden) Modifier.statusBarsPadding() else Modifier)
                                    .then(if (isReaderChromeHidden && !hasOuterBottomBar) Modifier.navigationBarsPadding() else Modifier)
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

                                if (book.format == "PDF" && !book.pdfReflowEnabled && !book.localFilePath.isNullOrBlank()) {
                                    PdfNormalViewer(
                                        pdfPath = book.localFilePath,
                                        isExtracting = isImporting,
                                        onExtractPageWithGemini = onExtractPdfPageWithGemini,
                                        modifier = Modifier.weight(1f)
                                    )
                                } else if (isContinuousMode) {
                                    // CONTINUOUS VERTICAL READING MODE (All chapters in one smooth vertical flow!)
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
                                        LazyColumn(
                                            state = lazyListState,
                                            contentPadding = PaddingValues(
                                                horizontal = if (isCompactFocus) 12.dp else 14.dp,
                                                vertical = 14.dp
                                            ),
                                            verticalArrangement = Arrangement.spacedBy(18.dp),
                                            modifier = Modifier
                                                .widthIn(max = 720.dp)
                                                .fillMaxSize()
                                                .testTag("continuous_vertical_reader_list")
                                        ) {
                                            itemsIndexed(chapters, key = { _, ch -> ch.id }) { idx, chapterItem ->
                                                val chText = if (showTranslatedChapter && !chapterItem.translatedText.isNullOrBlank()) {
                                                    chapterItem.translatedText
                                                } else {
                                                    chapterItem.contentText
                                                }
                                                val chHighlights = if (showTranslatedChapter) {
                                                    emptyList()
                                                } else {
                                                    highlightsByChapter[chapterItem.chapterIndex].orEmpty()
                                                }

                                                ReaderLayoutChapterFrame(
                                                    layoutStyle = layoutStyle,
                                                    showPageFrame = preferences.showPageFrame
                                                ) {
                                                    Column(
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .padding(
                                                                horizontal = if (isCompactFocus) 10.dp else preferences.horizontalPaddingDp.dp,
                                                                vertical = 18.dp
                                                            )
                                                    ) {
                                                        Row(
                                                            modifier = Modifier.fillMaxWidth(),
                                                            horizontalArrangement = Arrangement.SpaceBetween,
                                                            verticalAlignment = Alignment.CenterVertically
                                                        ) {
                                                            Column(modifier = Modifier.weight(1f)) {
                                                                Text(
                                                                    text = "CAPÍTULO ${idx + 1} DE ${chapters.size}",
                                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                                        fontWeight = FontWeight.Bold,
                                                                        letterSpacing = 1.1.sp
                                                                    ),
                                                                    color = theme.primary
                                                                )
                                                                Text(
                                                                    text = chapterItem.title,
                                                                    style = MaterialTheme.typography.headlineSmall.copy(
                                                                        fontFamily = preferences.fontOption.fontFamily,
                                                                        textAlign = preferences.textAlign.composeAlign
                                                                    ),
                                                                    color = theme.onBackground
                                                                )
                                                            }
                                                            IconButton(
                                                                onClick = {
                                                                    onAddBookmark(
                                                                        chapterItem.title,
                                                                        chText.take(120),
                                                                        0,
                                                                        chapterItem.chapterIndex
                                                                    )
                                                                }
                                                            ) {
                                                                Icon(
                                                                    Icons.Rounded.BookmarkAdd,
                                                                    contentDescription = "Marcar capítulo",
                                                                    tint = theme.primary
                                                                )
                                                            }
                                                        }

                                                        Spacer(modifier = Modifier.height(6.dp))
                                                        HorizontalDivider(color = theme.outline.copy(alpha = 0.22f))
                                                        Spacer(modifier = Modifier.height(14.dp))

                                                        ChapterSelectableTextBlock(
                                                            chapterIndex = chapterItem.chapterIndex,
                                                            text = chText,
                                                            highlights = chHighlights,
                                                            activeSelectionRange = floatingMenuState
                                                                ?.takeIf { it.chapterIndex == chapterItem.chapterIndex }
                                                                ?.let { it.startOffset until it.endOffset }
                                                                ?: activeSelection
                                                                    ?.takeIf { it.chapterIndex == chapterItem.chapterIndex }
                                                                    ?.let { it.startOffset until it.endOffset },
                                                            activeSegmentRange = if (audioState.activeChapterId == chapterItem.id) {
                                                                audioState.activeSegmentRange
                                                            } else null,
                                                            activeWordRange = if (audioState.activeChapterId == chapterItem.id) {
                                                                audioState.activeWordRange
                                                            } else null,
                                                            preferences = preferences,
                                                            hasOpenSelection = floatingMenuState != null || activeSelection != null,
                                                            onShowCustomMenu = { rect, sOff, eOff ->
                                                                val safeS = sOff.coerceIn(0, chText.length)
                                                                val safeE = eOff.coerceIn(safeS, chText.length)
                                                                val sub = chText.substring(safeS, safeE)
                                                                if (sub.isNotBlank()) {
                                                                    activeSelection = null
                                                                    floatingMenuState = FloatingSelectionMenuState(
                                                                        rect = rect,
                                                                        chapterIndex = chapterItem.chapterIndex,
                                                                        chapterText = chText,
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
                                                                    val hitHighlight = chHighlights.firstOrNull { hl ->
                                                                        offset in hl.startOffset until hl.endOffset
                                                                    }
                                                                    if (hitHighlight != null) {
                                                                        val s = hitHighlight.startOffset.coerceIn(0, chText.length)
                                                                        val e = hitHighlight.endOffset.coerceIn(s, chText.length)
                                                                        if (e > s) {
                                                                            activeSelection = ActiveTextSelection(
                                                                                chapterIndex = chapterItem.chapterIndex,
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
                                                                            chapterIndex = chapterItem.chapterIndex,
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
                                                            onTtsTextLayoutUpdate = if (audioState.activeChapterId == chapterItem.id) {
                                                                { layout, coords ->
                                                                    activeTtsTextLayout = layout
                                                                    activeTtsLayoutCoords = coords
                                                                    activeTtsLayoutChapterId = chapterItem.id
                                                                }
                                                            } else null
                                                        )
                                                    }
                                                }
                                                if (!preferences.showPageFrame && idx < chapters.lastIndex) {
                                                    HorizontalDivider(
                                                        color = theme.outline.copy(alpha = 0.18f),
                                                        modifier = Modifier.padding(top = 8.dp)
                                                    )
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
                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween,
                                                        verticalAlignment = Alignment.CenterVertically
                                                    ) {
                                                        Column(modifier = Modifier.weight(1f)) {
                                                            if (layoutStyle == ReaderLayoutStyle.EDITORIAL) {
                                                                Text(
                                                                    text = "CAPÍTULO ${book.currentChapterIndex + 1}",
                                                                    style = MaterialTheme.typography.labelSmall.copy(
                                                                        letterSpacing = 1.4.sp,
                                                                        fontWeight = FontWeight.Bold
                                                                    ),
                                                                    color = theme.primary
                                                                )
                                                            }
                                                            Text(
                                                                text = currentChapter.title,
                                                                style = MaterialTheme.typography.headlineMedium.copy(
                                                                    fontFamily = preferences.fontOption.fontFamily,
                                                                    textAlign = preferences.textAlign.composeAlign
                                                                ),
                                                                color = theme.onBackground
                                                            )
                                                        }
                                                        IconButton(
                                                            onClick = {
                                                                onAddBookmark(
                                                                    currentChapter.title,
                                                                    displayedText.take(120),
                                                                    0,
                                                                    currentChapter.chapterIndex
                                                                )
                                                            }
                                                        ) {
                                                            Icon(
                                                                Icons.Rounded.BookmarkAdd,
                                                                contentDescription = "Marcar página",
                                                                tint = theme.primary
                                                            )
                                                        }
                                                    }

                                                    Spacer(modifier = Modifier.height(6.dp))
                                                    HorizontalDivider(color = theme.outline.copy(alpha = 0.24f))
                                                    Spacer(modifier = Modifier.height(16.dp))

                                                    val chapterHighlights = if (showTranslatedChapter) emptyList() else highlights
                                                    ChapterSelectableTextBlock(
                                                        chapterIndex = currentChapter.chapterIndex,
                                                        text = displayedText,
                                                        highlights = chapterHighlights,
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
                                                            onTtsTextLayoutUpdate = if (audioState.activeChapterId == currentChapter.id) {
                                                                { layout, coords ->
                                                                    activeTtsTextLayout = layout
                                                                    activeTtsLayoutCoords = coords
                                                                    activeTtsLayoutChapterId = currentChapter.id
                                                                }
                                                            } else null
                                                        )

                                                    Spacer(modifier = Modifier.height(28.dp))

                                                    Row(
                                                        modifier = Modifier.fillMaxWidth(),
                                                        horizontalArrangement = Arrangement.SpaceBetween
                                                    ) {
                                                        OutlinedButton(
                                                            onClick = { onSelectChapter(book.currentChapterIndex - 1) },
                                                            enabled = book.currentChapterIndex > 0,
                                                            shape = RoundedCornerShape(14.dp)
                                                        ) {
                                                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                                                            Spacer(modifier = Modifier.width(6.dp))
                                                            Text("Anterior")
                                                        }
                                                        Button(
                                                            onClick = { onSelectChapter(book.currentChapterIndex + 1) },
                                                            enabled = book.currentChapterIndex < chapters.lastIndex,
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
                                    onSelectSearchMatch(match)
                                    activeInnerTab = ReaderInnerTab.READ
                                    if (isContinuousMode) {
                                        scope.launch {
                                            lazyListState.animateScrollToItem(match.chapterIndex.coerceIn(0, chapters.lastIndex))
                                        }
                                    }
                                },
                                onLookupTermWithGemini = { term ->
                                    onLookupDictionary(term, "")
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
                                onHorizontalPaddingChange = onHorizontalPaddingChange,
                                onBoldTextChange = onBoldTextChange,
                                onAudioNarrationModeChange = onAudioNarrationModeChange,
                                onTranslationLangChange = onTranslationLangChange,
                                onSwitchTtsEngine = onSwitchTtsEngine,
                                onSpeechRateChange = onSpeechRateChange,
                                onPitchChange = onPitchChange,
                                onTtsNotificationChange = onTtsNotificationChange,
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
                }

                // Bottom Dock (Selection Panel + Player Progress Dock)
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
                            onSearchInBook = {
                                onBookSearchQueryChange(sel.selectedText)
                                activeSelection = null
                                activeInnerTab = ReaderInnerTab.SEARCH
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

                    AudiobookAndProgressDock(
                        chapter = displayChapter,
                        chapterIndex = displayChapter.chapterIndex,
                        totalChapters = chapters.size,
                        chapterScrollFraction = chapterScrollFraction,
                        bookProgressFraction = bookProgressFraction,
                        remainingMin = remainingMin,
                        isContinuousMode = isContinuousMode,
                        layoutStyle = layoutStyle,
                        audioState = audioState,
                        sleepTimerState = sleepTimerState,
                        batchDownloadState = batchDownloadState,
                        narrationMode = preferences.audioNarrationMode,
                        speechRate = preferences.ttsSpeechRate,
                        isAutoScrolling = isAutoScrolling,
                        onToggleAutoScroll = { isAutoScrolling = !isAutoScrolling },
                        onCycleNarrationMode = {
                            val next = when (preferences.audioNarrationMode) {
                                AudioNarrationMode.ORIGINAL -> AudioNarrationMode.TRANSLATION
                                AudioNarrationMode.TRANSLATION -> AudioNarrationMode.BOTH
                                AudioNarrationMode.BOTH -> AudioNarrationMode.ORIGINAL
                            }
                            onAudioNarrationModeChange(next)
                        },
                        onSeekFraction = { frac ->
                            val isThisChapterAudio = audioState.activeChapterId == displayChapter.id &&
                                (audioState.isPlaying || audioState.totalSegments > 0)
                            if (isThisChapterAudio) {
                                onSeekAudioFraction(frac)
                            } else if (isContinuousMode) {
                                val targetIdx = (frac * (chapters.size - 1).coerceAtLeast(0)).roundToInt()
                                scope.launch {
                                    lazyListState.animateScrollToItem(targetIdx)
                                }
                            } else if (scrollState.maxValue > 0) {
                                scope.launch {
                                    scrollState.animateScrollTo((scrollState.maxValue * frac).roundToInt())
                                }
                            }
                        },
                        onTogglePlayPause = { onTogglePlayPause(0, displayChapter.chapterIndex) },
                        onSkipPrev = { onSkipSegment(-1) },
                        onSkipNext = { onSkipSegment(1) },
                        onOpenSleepTimer = { showSleepTimerSheet = true },
                        onOpenDownloadSheet = { showBatchDownloadSheet = true },
                        onCycleRate = onCycleSpeechRate
                    )
                    }
                }
            }

            // Subtle floating pill to reveal tabs when hidden
            AnimatedVisibility(
                visible = isReaderChromeHidden && activeInnerTab == ReaderInnerTab.READ,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 10.dp, end = 12.dp)
            ) {
                Surface(
                    onClick = { isReaderChromeHidden = false },
                    color = theme.glassSurfaceStrong.copy(alpha = 0.85f),
                    shape = CircleShape,
                    border = BorderStroke(1.dp, theme.glassBorder),
                    shadowElevation = 6.dp,
                    modifier = Modifier.testTag("show_hidden_tabs_pill")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(
                            Icons.Rounded.FullscreenExit,
                            contentDescription = "Mostrar abas",
                            tint = theme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "Abas",
                            style = MaterialTheme.typography.labelMedium,
                            color = theme.onSurface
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
            onJumpToLocation = { targetIdx, targetCharOffset ->
                activeInnerTab = ReaderInnerTab.READ
                onJumpToLocation(targetIdx, targetCharOffset)
                if (isContinuousMode) {
                    scope.launch {
                        lazyListState.animateScrollToItem(targetIdx.coerceIn(0, chapters.lastIndex))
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
            onExportEpub = onExportEpub,
            onExportPdf = onExportPdf,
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
                        icon = { Icon(tabIcon(tab), contentDescription = tab.label, modifier = Modifier.size(18.dp)) },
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
                                modifier = Modifier.size(16.dp)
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
                                modifier = Modifier.size(17.dp)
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
                            modifier = Modifier.size(19.dp)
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
                                modifier = Modifier.size(16.dp)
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
        ReaderLayoutStyle.EDITORIAL, ReaderLayoutStyle.ZEN_TOP_TABS -> {
            Surface(
                color = theme.background.copy(alpha = 0.95f),
                shape = RoundedCornerShape(layoutProfile.frameCornerDp),
                border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.42f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                content()
            }
        }
        ReaderLayoutStyle.TOP_COMMAND -> {
            Surface(
                color = theme.glassSurfaceStrong.copy(alpha = 0.78f),
                shape = RoundedCornerShape(topStart = 6.dp, topEnd = 22.dp, bottomStart = 22.dp, bottomEnd = 6.dp),
                border = BorderStroke(1.3.dp, theme.primary.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                content()
            }
        }
        ReaderLayoutStyle.RETRO_BOOKSHOP -> {
            Surface(
                color = theme.surface.copy(alpha = 0.92f),
                shape = RoundedCornerShape(topStart = 22.dp, topEnd = 6.dp, bottomStart = 6.dp, bottomEnd = 22.dp),
                border = BorderStroke(1.4.dp, theme.secondary.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                content()
            }
        }
        ReaderLayoutStyle.COMPACT_FOCUS -> {
            Box(modifier = Modifier.fillMaxWidth()) {
                content()
            }
        }
    }
}

@Composable
private fun ChapterSelectableTextBlock(
    chapterIndex: Int,
    text: String,
    highlights: List<HighlightEntity>,
    activeSelectionRange: IntRange?,
    activeSegmentRange: IntRange?,
    activeWordRange: IntRange?,
    preferences: ReaderPreferences,
    hasOpenSelection: Boolean,
    onShowCustomMenu: (Rect, Int, Int) -> Unit,
    onClearSelection: () -> Unit,
    onWordTapped: (Int) -> Unit,
    onTtsTextLayoutUpdate: ((TextLayoutResult?, LayoutCoordinates?) -> Unit)? = null
) {
    val haptic = LocalHapticFeedback.current
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    var layoutCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var dragAnchorStart by remember(chapterIndex, text) { mutableIntStateOf(0) }
    var dragAnchorEnd by remember(chapterIndex, text) { mutableIntStateOf(0) }
    var liveDragRange by remember(chapterIndex, text) { mutableStateOf<IntRange?>(null) }
    val currentTtsUpdate by rememberUpdatedState(onTtsTextLayoutUpdate)

    LaunchedEffect(onTtsTextLayoutUpdate != null, textLayoutResult, layoutCoords) {
        val cb = currentTtsUpdate
        if (cb != null && textLayoutResult != null && layoutCoords != null) {
            cb(textLayoutResult, layoutCoords)
        }
    }

    fun computeSelectionRect(start: Int, end: Int): Rect {
        val layout = textLayoutResult
        val coords = layoutCoords
        if (layout == null || coords == null || !coords.isAttached || text.isEmpty() || start >= end) {
            return Rect(0f, 0f, 100f, 100f)
        }
        val safeStart = start.coerceIn(0, text.lastIndex)
        val safeEnd = (end - 1).coerceIn(safeStart, text.lastIndex)
        val startBox = layout.getBoundingBox(safeStart)
        val endBox = layout.getBoundingBox(safeEnd)
        val localTopLeft = Offset(
            x = minOf(startBox.left, endBox.left),
            y = minOf(startBox.top, endBox.top)
        )
        val localBottomRight = Offset(
            x = maxOf(startBox.right, endBox.right),
            y = maxOf(startBox.bottom, endBox.bottom)
        )
        return Rect(coords.localToRoot(localTopLeft), coords.localToRoot(localBottomRight))
    }

    HighlightedChapterText(
        text = text,
        highlights = highlights,
        activeSelectionRange = liveDragRange ?: activeSelectionRange,
        activeSegmentRange = activeSegmentRange,
        activeWordRange = activeWordRange,
        preferences = preferences,
        hasOpenSelection = hasOpenSelection,
        onLayoutReady = {
            textLayoutResult = it
            onTtsTextLayoutUpdate?.invoke(it, layoutCoords)
        },
        onCoordinatesReady = {
            layoutCoords = it
            onTtsTextLayoutUpdate?.invoke(textLayoutResult, it)
        },
        onLongPressDragStart = { pos ->
            val layout = textLayoutResult ?: return@HighlightedChapterText
            if (text.isEmpty()) return@HighlightedChapterText
            onClearSelection()
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
            val charOff = layout.getOffsetForPosition(pos).coerceIn(0, text.lastIndex)
            val (wStart, wEnd) = wordBoundsAt(text, charOff)
            dragAnchorStart = wStart
            dragAnchorEnd = wEnd
            liveDragRange = wStart until wEnd
        },
        onLongPressDragUpdate = { pos ->
            val layout = textLayoutResult ?: return@HighlightedChapterText
            if (text.isEmpty()) return@HighlightedChapterText
            val charOff = layout.getOffsetForPosition(pos).coerceIn(0, text.lastIndex)
            val (cStart, cEnd) = wordBoundsAt(text, charOff)
            val combinedStart = minOf(dragAnchorStart, cStart)
            val combinedEnd = maxOf(dragAnchorEnd, cEnd)
            if (combinedEnd > combinedStart) {
                liveDragRange = combinedStart until combinedEnd
            }
        },
        onLongPressDragEnd = {
            val range = liveDragRange
            liveDragRange = null
            if (range != null && range.last >= range.first) {
                val start = range.first.coerceIn(0, text.length)
                val end = (range.last + 1).coerceIn(start, text.length)
                if (end > start) {
                    onShowCustomMenu(computeSelectionRect(start, end), start, end)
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
                    label = "Pesquisar",
                    onClick = onSearch,
                    tag = "floating_search_btn"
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

@Composable
private fun HighlightedChapterText(
    text: String,
    highlights: List<HighlightEntity>,
    activeSelectionRange: IntRange?,
    activeSegmentRange: IntRange?,
    activeWordRange: IntRange?,
    preferences: ReaderPreferences,
    hasOpenSelection: Boolean,
    onLayoutReady: (TextLayoutResult) -> Unit,
    onCoordinatesReady: (LayoutCoordinates) -> Unit,
    onLongPressDragStart: (Offset) -> Unit,
    onLongPressDragUpdate: (Offset) -> Unit,
    onLongPressDragEnd: () -> Unit,
    onClearSelection: () -> Unit,
    onOffsetTapped: (Int) -> Unit
) {
    val theme = LocalReaderTheme.current
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    val annotatedText = remember(
        text,
        activeSelectionRange,
        activeSegmentRange,
        activeWordRange,
        theme
    ) {
        buildAnnotatedString {
            append(text)
            val len = text.length

            // 1. Active user text selection highlight preview
            if (activeSelectionRange != null) {
                val sStart = activeSelectionRange.first.coerceIn(0, len)
                val sEnd = (activeSelectionRange.last + 1).coerceIn(sStart, len)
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

            // 2. Active TTS segment highlight
            if (activeSegmentRange != null) {
                val segStart = activeSegmentRange.first.coerceIn(0, len)
                val segEnd = (activeSegmentRange.last + 1).coerceIn(segStart, len)
                if (segEnd > segStart) {
                    addStyle(
                        style = SpanStyle(background = theme.segmentHighlight),
                        start = segStart,
                        end = segEnd
                    )
                }
            }

            // 3. Active TTS word highlight
            if (activeWordRange != null) {
                val wordStart = activeWordRange.first.coerceIn(0, len)
                val wordEnd = (activeWordRange.last + 1).coerceIn(wordStart, len)
                if (wordEnd > wordStart) {
                    addStyle(
                        style = SpanStyle(
                            background = theme.wordHighlightBg,
                            color = theme.wordHighlightText,
                            fontWeight = FontWeight.Bold,
                            textDecoration = TextDecoration.Underline
                        ),
                        start = wordStart,
                        end = wordEnd
                    )
                }
            }
        }
    }

    Text(
        text = annotatedText,
        style = MaterialTheme.typography.bodyLarge.copy(
            fontFamily = preferences.fontOption.fontFamily,
            fontSize = preferences.fontSizeSp.sp,
            lineHeight = (preferences.fontSizeSp * preferences.lineHeightMultiplier).sp,
            letterSpacing = preferences.letterSpacingSp.sp,
            fontWeight = if (preferences.isBoldText) FontWeight.Medium else FontWeight.Normal,
            textAlign = preferences.textAlign.composeAlign,
            color = theme.onBackground
        ),
        onTextLayout = {
            textLayoutResult = it
            onLayoutReady(it)
        },
        modifier = Modifier
            .fillMaxWidth()
            .drawWithContent {
                val tl = textLayoutResult
                val renderedList = if (tl != null && highlights.isNotEmpty() && text.isNotEmpty()) {
                    highlights.mapNotNull { hl ->
                        val bounds = computeSpanLineBounds(tl, text.length, hl.startOffset, hl.endOffset)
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

                drawContent()

                renderedList.forEach { (bounds, markStyle, ink) ->
                    drawHighlightForegroundOverlay(
                        boundsList = bounds,
                        style = markStyle,
                        swatchColor = ink.swatch
                    )
                }
            }
            .onGloballyPositioned { coords -> onCoordinatesReady(coords) }
            .pointerInput(text, hasOpenSelection) {
                detectTapGestures { pos ->
                    if (hasOpenSelection) {
                        onClearSelection()
                        return@detectTapGestures
                    }
                    val layout = textLayoutResult ?: return@detectTapGestures
                    val offset = layout.getOffsetForPosition(pos).coerceIn(0, (text.length - 1).coerceAtLeast(0))
                    onOffsetTapped(offset)
                }
            }
            .pointerInput(text) {
                detectDragGesturesAfterLongPress(
                    onDragStart = { startOffset ->
                        onLongPressDragStart(startOffset)
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        onLongPressDragUpdate(change.position)
                    },
                    onDragEnd = {
                        onLongPressDragEnd()
                    },
                    onDragCancel = {
                        onLongPressDragEnd()
                    }
                )
            }
            .testTag("reader_chapter_text")
    )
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
    remainingMin: Int,
    isContinuousMode: Boolean,
    layoutStyle: ReaderLayoutStyle,
    audioState: AudioPlaybackUiState,
    sleepTimerState: SleepTimerUiState = SleepTimerUiState(),
    batchDownloadState: BatchDownloadState,
    narrationMode: AudioNarrationMode,
    speechRate: Float,
    isAutoScrolling: Boolean,
    onToggleAutoScroll: () -> Unit,
    onCycleNarrationMode: () -> Unit,
    onSeekFraction: (Float) -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipPrev: () -> Unit,
    onSkipNext: () -> Unit,
    onOpenSleepTimer: () -> Unit = {},
    onOpenDownloadSheet: () -> Unit,
    onCycleRate: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val layoutProfile = LocalLayoutProfile.current
    val playerIcons = layoutProfile.playerIcons
    val playerStyle = layoutProfile.playerStyle
    val hasOfflineAudio = !chapter.audioFilePath.isNullOrBlank() && File(chapter.audioFilePath).exists()
    val isThisChapterAudio = audioState.activeChapterId == chapter.id
    val isPlayingThisChapter = audioState.isPlaying && isThisChapterAudio

    val displayProgress = if (isThisChapterAudio && (audioState.isPlaying || audioState.totalSegments > 0)) {
        audioState.currentProgressFraction
    } else {
        chapterScrollFraction
    }

    var sliderOverride by remember { mutableStateOf<Float?>(null) }
    val shownProgress = sliderOverride ?: displayProgress

    val isCompact = layoutStyle == ReaderLayoutStyle.COMPACT_FOCUS || playerStyle == PlayerVisualStyle.MINIMAL_LINE
    val isFloatingCapsule = playerStyle == PlayerVisualStyle.FLOATING_CAPSULE
    val isCyber = playerStyle == PlayerVisualStyle.CYBER_RIBBON
    val isClassicCard = playerStyle == PlayerVisualStyle.CLASSIC_AUDIO_CARD
    val isEditorial = playerStyle == PlayerVisualStyle.EDITORIAL_FLAT

    val dockShape = when (playerStyle) {
        PlayerVisualStyle.FLOATING_CAPSULE -> RoundedCornerShape(28.dp)
        PlayerVisualStyle.CYBER_RIBBON -> RoundedCornerShape(topStart = 8.dp, topEnd = 22.dp)
        PlayerVisualStyle.CLASSIC_AUDIO_CARD -> RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)
        PlayerVisualStyle.EDITORIAL_FLAT -> RoundedCornerShape(0.dp)
        PlayerVisualStyle.MINIMAL_LINE -> RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
        PlayerVisualStyle.GLASS_DOCK -> RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp)
    }

    val outerModifier = if (isFloatingCapsule) {
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .shadow(14.dp, dockShape, spotColor = theme.glowPrimary)
    } else {
        Modifier.fillMaxWidth()
    }

    Surface(
        color = when (playerStyle) {
            PlayerVisualStyle.EDITORIAL_FLAT -> theme.surface
            PlayerVisualStyle.MINIMAL_LINE -> theme.background.copy(alpha = 0.92f)
            else -> theme.glassSurfaceStrong
        },
        tonalElevation = if (isEditorial) 1.dp else 4.dp,
        shadowElevation = if (isFloatingCapsule) 14.dp else if (isEditorial) 2.dp else 10.dp,
        border = BorderStroke(
            width = if (isFloatingCapsule || isCyber) 1.3.dp else 0.9.dp,
            color = when {
                isFloatingCapsule || isCyber -> theme.glowPrimary.copy(alpha = 0.6f)
                isClassicCard -> theme.secondary.copy(alpha = 0.45f)
                else -> theme.outline.copy(alpha = 0.25f)
            }
        ),
        shape = dockShape,
        modifier = outerModifier.testTag("audiobook_control_dock")
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = if (isCompact) 5.dp else 8.dp)) {
            val translatedSnippet = audioState.activeTranslatedSnippet
            if (isPlayingThisChapter && audioState.activeBilingualPhase != null && !translatedSnippet.isNullOrBlank()) {
                Surface(
                    color = theme.primaryContainer.copy(alpha = 0.82f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                ) {
                    Text(
                        text = if (audioState.activeBilingualPhase == "TRANSLATION") "Tradução: $translatedSnippet"
                        else "Original • Tradução: $translatedSnippet",
                        style = MaterialTheme.typography.labelMedium,
                        color = theme.onPrimaryContainer,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            // Player-style Progress Header: where we are & how much is left
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (isClassicCard || isCyber) {
                        Box(
                            modifier = Modifier
                                .size(22.dp)
                                .clip(if (isClassicCard) CircleShape else RoundedCornerShape(6.dp))
                                .background(theme.primary.copy(alpha = 0.18f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = playerIcons.audioBadge,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                    val chapterPct = (chapterScrollFraction * 100).roundToInt()
                    val bookPct = (bookProgressFraction * 100).roundToInt()
                    val whereText = when {
                        isThisChapterAudio && audioState.totalSegments > 0 ->
                            "Seg. ${audioState.currentSegmentIndex + 1}/${audioState.totalSegments} • Cap. ${chapterIndex + 1}/$totalChapters ($bookPct% livro)"
                        isContinuousMode ->
                            "Fluxo contínuo • Cap. ${chapterIndex + 1}/$totalChapters ($bookPct% do livro)"
                        else ->
                            "Cap. ${chapterIndex + 1}/$totalChapters • $chapterPct% lido ($bookPct% livro)"
                    }
                    Text(
                        text = whereText,
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                val leftText = if (isThisChapterAudio && audioState.remainingDurationSec > 0) {
                    "Falta ${formatMmSs(audioState.remainingDurationSec)}"
                } else {
                    "Falta ~$remainingMin min"
                }
                Text(
                    text = leftText,
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onSurfaceVariant
                )
            }

            // Seekable Player Slider
            Slider(
                value = shownProgress.coerceIn(0f, 1f),
                onValueChange = { sliderOverride = it },
                onValueChangeFinished = {
                    val target = sliderOverride ?: displayProgress
                    sliderOverride = null
                    onSeekFraction(target)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(22.dp)
                    .testTag("reader_player_progress_slider")
            )

            // Controls Row with layout-aware icons & Play button shape
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    AssistChip(
                        onClick = onCycleNarrationMode,
                        label = { Text(narrationMode.shortLabel, maxLines = 1) },
                        modifier = Modifier.testTag("cycle_narration_mode_chip")
                    )

                    FilterChip(
                        selected = isAutoScrolling,
                        onClick = onToggleAutoScroll,
                        leadingIcon = {
                            Icon(
                                playerIcons.autoScroll,
                                contentDescription = "Autoscroll",
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text("Auto", maxLines = 1) },
                        modifier = Modifier.testTag("autoscroll_chip")
                    )
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    AssistChip(
                        onClick = onCycleRate,
                        label = { Text("${String.format("%.2g", speechRate)}x") }
                    )

                    IconButton(onClick = onSkipPrev, modifier = Modifier.size(34.dp)) {
                        Icon(playerIcons.prev, contentDescription = "Segmento anterior")
                    }

                    val playShape = if (layoutProfile.useCirclePlayButton) CircleShape else RoundedCornerShape(12.dp)
                    Surface(
                        onClick = onTogglePlayPause,
                        color = theme.primary,
                        contentColor = theme.onPrimary,
                        shape = playShape,
                        modifier = Modifier
                            .size(40.dp)
                            .testTag("tts_play_pause_button")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlayingThisChapter) playerIcons.pause else playerIcons.play,
                                contentDescription = if (isPlayingThisChapter) "Pausar narração" else "Reproduzir narração",
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }

                    IconButton(onClick = onSkipNext, modifier = Modifier.size(34.dp)) {
                        Icon(playerIcons.next, contentDescription = "Próximo segmento")
                    }

                    IconButton(
                        onClick = onOpenSleepTimer,
                        modifier = Modifier
                            .size(34.dp)
                            .testTag("dock_sleep_timer_btn")
                    ) {
                        Icon(
                            imageVector = if (sleepTimerState.isActive) Icons.Rounded.Timer else Icons.Rounded.Bedtime,
                            contentDescription = "Temporizador de sono",
                            tint = if (sleepTimerState.isActive) theme.primary else theme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                    }

                    IconButton(
                        onClick = onOpenDownloadSheet,
                        modifier = Modifier
                            .size(36.dp)
                            .testTag("download_offline_audio_button")
                    ) {
                        if (batchDownloadState.isDownloading || audioState.isDownloadingAudio) {
                            CircularProgressIndicator(
                                progress = { audioState.downloadProgress.coerceIn(0.05f, 1f) },
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.5.dp
                            )
                        } else {
                            Icon(
                                imageVector = if (hasOfflineAudio) playerIcons.downloadReady else playerIcons.downloadIdle,
                                contentDescription = "Baixar capítulos ou livro offline",
                                tint = if (hasOfflineAudio) theme.primary else theme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun formatMmSs(totalSeconds: Int): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val mins = safe / 60
    val secs = safe % 60
    return String.format("%d:%02d", mins, secs)
}

@Composable
private fun PdfNormalViewer(
    pdfPath: String,
    isExtracting: Boolean,
    onExtractPageWithGemini: (Bitmap, Int) -> Unit,
    modifier: Modifier = Modifier
) {
    var currentPageIndex by remember(pdfPath) { mutableIntStateOf(0) }
    var pageCount by remember(pdfPath) { mutableIntStateOf(0) }
    var renderedBitmap by remember(pdfPath) { mutableStateOf<Bitmap?>(null) }

    val rendererHolder = remember(pdfPath) {
        runCatching {
            val file = File(pdfPath)
            val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
            val renderer = PdfRenderer(pfd)
            pageCount = renderer.pageCount
            pfd to renderer
        }.getOrNull()
    }

    DisposableEffect(rendererHolder) {
        onDispose {
            runCatching {
                rendererHolder?.second?.close()
                rendererHolder?.first?.close()
            }
        }
    }

    LaunchedEffect(rendererHolder, currentPageIndex) {
        val renderer = rendererHolder?.second ?: return@LaunchedEffect
        if (currentPageIndex in 0 until renderer.pageCount) {
            val bmp = withContext(Dispatchers.IO) {
                renderer.openPage(currentPageIndex).use { page ->
                    val scale = 2
                    val bitmap = Bitmap.createBitmap(
                        page.width * scale,
                        page.height * scale,
                        Bitmap.Config.ARGB_8888
                    )
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    bitmap
                }
            }
            renderedBitmap = bmp
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Página ${currentPageIndex + 1} de ${pageCount.coerceAtLeast(1)}",
                style = MaterialTheme.typography.titleMedium
            )
            renderedBitmap?.let { bmp ->
                OutlinedButton(
                    onClick = { onExtractPageWithGemini(bmp, currentPageIndex) },
                    enabled = !isExtracting
                ) {
                    if (isExtracting) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    } else {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Reflow IA (Gemini)")
                }
            }
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center
        ) {
            val bmp = renderedBitmap
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Página PDF ${currentPageIndex + 1}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = "Não foi possível renderizar o PDF.",
                    color = Color.DarkGray
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            OutlinedButton(
                onClick = { if (currentPageIndex > 0) currentPageIndex-- },
                enabled = currentPageIndex > 0
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null)
                Spacer(modifier = Modifier.width(6.dp))
                Text("Página Anterior")
            }
            Button(
                onClick = { if (currentPageIndex < pageCount - 1) currentPageIndex++ },
                enabled = currentPageIndex < pageCount - 1
            ) {
                Text("Próxima Página")
                Spacer(modifier = Modifier.width(6.dp))
                Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
            }
        }
    }
}
