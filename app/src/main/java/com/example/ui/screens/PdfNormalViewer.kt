package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.AssistChip
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ChapterEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.PdfWordBox
import com.example.data.local.ReaderPreferences
import com.example.data.local.parsePdfWordBoxesJson
import com.example.engine.AudioPlaybackUiState
import com.example.engine.OcrPdfEngine
import com.example.ui.components.TextLineBounds
import com.example.ui.components.drawHighlightBackgroundOrUnderline
import com.example.ui.components.drawHighlightForegroundOverlay
import com.example.ui.components.icon
import com.example.ui.theme.HighlightInkColor
import com.example.ui.theme.HighlightMarkStyle
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.resolveHighlightInk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

private data class PdfSelectionState(
    val chapterIndex: Int,
    val pageIndex: Int,
    val startBoxIdx: Int,
    val endBoxIdx: Int,
    val startChar: Int,
    val endChar: Int,
    val selectedText: String,
    val contextSentence: String
)

private class PdfRenderSession(val filePath: String) {
    private val mutex = Mutex()
    private var pfd: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    var pageCount: Int = 0
        private set
    @Volatile
    var lastOpenError: String? = null
        private set

    suspend fun open(): Int = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (renderer != null) return@withLock pageCount
            val f = File(filePath)
            if (!f.exists() || !f.canRead() || f.length() <= 0L) {
                lastOpenError = "Ficheiro PDF indisponível no dispositivo."
                return@withLock 0
            }
            try {
                val fd = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)
                val r = PdfRenderer(fd)
                pfd = fd
                renderer = r
                pageCount = r.pageCount.coerceAtLeast(0)
                lastOpenError = if (pageCount == 0) "Este PDF não possui páginas renderizáveis." else null
                pageCount
            } catch (sec: SecurityException) {
                lastOpenError = "PDF protegido por palavra-passe ou restrição de leitura."
                0
            } catch (t: Throwable) {
                lastOpenError = t.localizedMessage ?: "Não foi possível abrir o PDF."
                0
            }
        }
    }

    suspend fun renderPage(pageIdx: Int, maxDimPx: Int? = null): Bitmap? = withContext(Dispatchers.IO) {
        mutex.withLock {
            val r = renderer ?: return@withLock null
            if (pageIdx !in 0 until pageCount) return@withLock null
            val rt = Runtime.getRuntime()
            val freeHeap = (rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())).coerceAtLeast(0L)
            val resolvedMaxDim = maxDimPx ?: if (freeHeap < 48L * 1024L * 1024L) 860 else 1180

            fun renderWithScaleLimit(targetMaxDim: Int): Bitmap? {
                return try {
                    r.openPage(pageIdx).use { page ->
                        val pw = page.width.coerceAtLeast(1)
                        val ph = page.height.coerceAtLeast(1)
                        val scale = minOf(
                            targetMaxDim.toFloat() / maxOf(pw, ph).toFloat(),
                            2.0f
                        ).coerceAtLeast(0.45f)
                        val w = (pw * scale).toInt().coerceIn(200, targetMaxDim)
                        val h = (ph * scale).toInt().coerceIn(200, targetMaxDim)
                        // Android PdfRenderer.Page.render requires Bitmap.Config.ARGB_8888
                        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { bmp ->
                            bmp.eraseColor(AndroidColor.WHITE)
                            page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        }
                    }
                } catch (_: OutOfMemoryError) {
                    null
                } catch (_: Throwable) {
                    null
                }
            }

            renderWithScaleLimit(resolvedMaxDim) ?: run {
                System.gc()
                renderWithScaleLimit((resolvedMaxDim * 0.68f).toInt().coerceAtLeast(600))
            }
        }
    }

    fun close() {
        runCatching { renderer?.close() }
        runCatching { pfd?.close() }
        renderer = null
        pfd = null
    }
}

@Composable
fun PdfNormalViewer(
    pdfPath: String,
    targetChapterIndex: Int,
    jumpToPageTick: Int = 0,
    chapters: List<ChapterEntity>,
    allBookHighlights: List<HighlightEntity>,
    preferences: ReaderPreferences,
    audioState: AudioPlaybackUiState,
    isExtracting: Boolean,
    isConvertingPdfToEpub: Boolean,
    isReaderChromeHidden: Boolean = false,
    onToggleReaderChrome: () -> Unit = {},
    onPageChanged: (Int) -> Unit,
    onPdfNaturalScrollVerticalChange: (Boolean) -> Unit,
    onOcrLanguageChange: (String) -> Unit,
    onExtractPageOcr: (Bitmap, Int, String, Boolean) -> Unit,
    onCalibratePdfPageBoxes: (Bitmap, Int, String) -> Unit = { _, _, _ -> },
    onConvertPdfToEpub: () -> Unit,
    onApplyPdfHighlight: (chapterIndex: Int, startOffset: Int, endOffset: Int, selectedText: String, noteText: String, colorKey: String, markStyle: HighlightMarkStyle) -> Unit,
    onUpdatePdfHighlight: ((highlightId: String, noteText: String, colorKey: String, markStyle: HighlightMarkStyle, startOffset: Int, endOffset: Int, selectedText: String) -> Unit)? = null,
    onRemovePdfHighlights: (chapterIndex: Int, startOffset: Int, endOffset: Int) -> Unit,
    onGoogleSearch: (String) -> Unit,
    onSearchInBook: (String) -> Unit,
    onOpenSelectionNote: (chapterIndex: Int, startOffset: Int, endOffset: Int, selectedText: String) -> Unit,
    onTranslateSelection: (chapterIndex: Int, startOffset: Int, endOffset: Int, selectedText: String) -> Unit,
    onLookupDictionary: (chapterIndex: Int, startOffset: Int, endOffset: Int, term: String, sentence: String) -> Unit,
    onEditPronunciation: (String) -> Unit,
    onListenFromPdfChar: (chapterIndex: Int, charOffset: Int) -> Unit,
    onEditPdfText: (chapterIndex: Int, startOffset: Int, endOffset: Int, selectedText: String) -> Unit = { _, _, _, _ -> },
    onSkipWordForTts: (String) -> Unit = {},
    onRemovePdfTextRange: (chapterIndex: Int, startOffset: Int, endOffset: Int, selectedText: String) -> Unit = { _, _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current
    val haptic = LocalHapticFeedback.current
    val clipboardManager = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val session = remember(pdfPath) { PdfRenderSession(pdfPath) }
    var totalPages by remember(pdfPath) { mutableIntStateOf(chapters.size.coerceAtLeast(1)) }
    var openError by remember(pdfPath) { mutableStateOf<String?>(null) }
    val bitmapCache = remember(pdfPath) { mutableStateMapOf<Int, Bitmap>() }

    LaunchedEffect(pdfPath) {
        val openedCount = session.open()
        if (openedCount > 0) {
            totalPages = openedCount
            openError = null
        } else {
            openError = session.lastOpenError ?: "Não foi possível abrir as páginas deste PDF."
            totalPages = 0
        }
    }

    DisposableEffect(pdfPath) {
        onDispose {
            bitmapCache.values.forEach { bmp ->
                if (!bmp.isRecycled) runCatching { bmp.recycle() }
            }
            bitmapCache.clear()
            session.close()
        }
    }

    val targetPageFromChapter = remember(targetChapterIndex, chapters, totalPages) {
        val match = chapters.firstOrNull { it.chapterIndex == targetChapterIndex }
            ?: chapters.getOrNull(targetChapterIndex)
        val p = match?.pdfPageIndex?.takeIf { it >= 0 } ?: targetChapterIndex
        p.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
    }

    var currentPageIdx by remember(pdfPath) { mutableIntStateOf(targetPageFromChapter) }
    var zoomScale by remember(pdfPath) { mutableFloatStateOf(1f) }
    var panOffset by remember(pdfPath) { mutableStateOf(Offset.Zero) }
    var showOcrLangMenu by remember { mutableStateOf(false) }
    var pdfSelection by remember { mutableStateOf<PdfSelectionState?>(null) }

    val listState = rememberLazyListState(initialFirstVisibleItemIndex = targetPageFromChapter)

    // Sync targetChapterIndex jumps into the PDF list / current page
    LaunchedEffect(targetPageFromChapter, preferences.pdfNaturalScrollVertical, totalPages) {
        val bounded = targetPageFromChapter.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
        if (bounded != currentPageIdx) {
            currentPageIdx = bounded
            if (preferences.pdfNaturalScrollVertical) {
                runCatching { listState.scrollToItem(bounded) }
            }
        }
    }

    // Track visible page in vertical natural scroll mode
    LaunchedEffect(preferences.pdfNaturalScrollVertical, totalPages) {
        if (!preferences.pdfNaturalScrollVertical) return@LaunchedEffect
        snapshotFlow { listState.firstVisibleItemIndex }
            .distinctUntilChanged()
            .collect { firstIdx ->
                val bounded = firstIdx.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
                if (bounded != currentPageIdx) {
                    currentPageIdx = bounded
                    onPageChanged(bounded)
                }
            }
    }

    // Follow active TTS audio page automatically unless the user is browsing away manually
    val activeAudioPageIdx = remember(audioState.activeChapterId, chapters, audioState.isPlaying) {
        if (!audioState.isPlaying || audioState.activeChapterId == null) null
        else {
            val ch = chapters.firstOrNull { it.id == audioState.activeChapterId }
            ch?.pdfPageIndex?.takeIf { it >= 0 } ?: ch?.chapterIndex
        }
    }
    var userBrowsingAwayFromAudio by remember(pdfPath) { mutableStateOf(false) }
    LaunchedEffect(audioState.isPlaying) {
        if (!audioState.isPlaying) {
            userBrowsingAwayFromAudio = false
        }
    }
    LaunchedEffect(listState, activeAudioPageIdx, audioState.isPlaying) {
        if (!audioState.isPlaying || activeAudioPageIdx == null) return@LaunchedEffect
        snapshotFlow { listState.isScrollInProgress to listState.firstVisibleItemIndex }
            .collect { (scrolling, firstIdx) ->
                if (scrolling && firstIdx != activeAudioPageIdx) {
                    userBrowsingAwayFromAudio = true
                }
            }
    }
    LaunchedEffect(jumpToPageTick) {
        if (jumpToPageTick <= 0 || totalPages <= 0) return@LaunchedEffect
        userBrowsingAwayFromAudio = false
        val bounded = (activeAudioPageIdx ?: targetPageFromChapter).coerceIn(0, (totalPages - 1).coerceAtLeast(0))
        currentPageIdx = bounded
        if (preferences.pdfNaturalScrollVertical) {
            runCatching { listState.animateScrollToItem(bounded) }
        }
    }
    LaunchedEffect(activeAudioPageIdx, preferences.pdfNaturalScrollVertical) {
        val target = activeAudioPageIdx ?: return@LaunchedEffect
        if (userBrowsingAwayFromAudio || listState.isScrollInProgress) return@LaunchedEffect
        val bounded = target.coerceIn(0, (totalPages - 1).coerceAtLeast(0))
        if (bounded != currentPageIdx) {
            currentPageIdx = bounded
            if (preferences.pdfNaturalScrollVertical) {
                runCatching { listState.animateScrollToItem(bounded) }
            }
        }
    }

    val chapterByPage = remember(chapters) {
        buildMap<Int, ChapterEntity> {
            chapters.forEachIndexed { idx, ch ->
                val p = ch.pdfPageIndex.takeIf { it >= 0 } ?: ch.chapterIndex.takeIf { it >= 0 } ?: idx
                putIfAbsent(p, ch)
            }
        }
    }
    val currentPageChapter = chapterByPage[currentPageIdx] ?: chapters.getOrNull(currentPageIdx)

    Column(
        modifier = modifier
            .fillMaxSize()
            .testTag("pdf_normal_viewer")
    ) {
        // Compact PDF tools bar: page indicator, scroll mode toggle, zoom reset, OCR, Reflow
        Surface(
            color = theme.surface.copy(alpha = 0.92f),
            border = BorderStroke(0.6.dp, theme.outline.copy(alpha = 0.22f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = theme.primaryContainer.copy(alpha = 0.7f)
                ) {
                    Text(
                        text = "Pág. ${currentPageIdx + 1}/$totalPages",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = theme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }

                AssistChip(
                    onClick = { onPdfNaturalScrollVerticalChange(!preferences.pdfNaturalScrollVertical) },
                    leadingIcon = {
                        Icon(
                            if (preferences.pdfNaturalScrollVertical) Icons.Rounded.SwapVert else Icons.Rounded.SwapHoriz,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = {
                        Text(if (preferences.pdfNaturalScrollVertical) "Vertical" else "Página")
                    },
                    modifier = Modifier.testTag("pdf_scroll_mode_toggle")
                )

                if (zoomScale > 1.05f) {
                    AssistChip(
                        onClick = {
                            zoomScale = 1f
                            panOffset = Offset.Zero
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.ZoomOutMap, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text("${String.format("%.1f", zoomScale)}x") }
                    )
                }

                Box {
                    AssistChip(
                        onClick = {
                            scope.launch {
                                val bmp = bitmapCache[currentPageIdx] ?: session.renderPage(currentPageIdx, 1650)
                                if (bmp != null) {
                                    onExtractPageOcr(bmp, currentPageIdx, preferences.ocrLanguage, false)
                                }
                            }
                        },
                        enabled = !isExtracting && !isConvertingPdfToEpub,
                        leadingIcon = {
                            if (isExtracting) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.DocumentScanner, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        },
                        label = {
                            Text(
                                text = com.example.engine.ReadingHabitEngine.compactOcrLanguageBadge(preferences.ocrLanguage),
                                maxLines = 1
                            )
                        },
                        modifier = Modifier.testTag("pdf_ocr_extract_btn")
                    )
                }

                Box {
                    AssistChip(
                        onClick = { showOcrLangMenu = true },
                        label = { Text("Idioma", maxLines = 1) }
                    )
                    DropdownMenu(
                        expanded = showOcrLangMenu,
                        onDismissRequest = { showOcrLangMenu = false }
                    ) {
                        OcrPdfEngine.supportedLanguages.forEach { lang ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = if (lang == preferences.ocrLanguage) "✓ $lang" else lang,
                                        fontWeight = if (lang == preferences.ocrLanguage) FontWeight.Bold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    onOcrLanguageChange(lang)
                                    showOcrLangMenu = false
                                }
                            )
                        }
                    }
                }

                AssistChip(
                    onClick = onConvertPdfToEpub,
                    enabled = !isConvertingPdfToEpub && !isExtracting,
                    leadingIcon = {
                        if (isConvertingPdfToEpub) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.ViewAgenda, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                    },
                    label = { Text(if (isConvertingPdfToEpub) "Convertendo..." else "Texto Reflow") },
                    modifier = Modifier.testTag("pdf_convert_reflow_btn")
                )
            }
        }

        // Main PDF Viewport
        val latestPdfSelection by rememberUpdatedState(pdfSelection)
        val latestAutoHideTabsOnRead by rememberUpdatedState(preferences.autoHideTabsOnRead)
        val latestIsReaderChromeHidden by rememberUpdatedState(isReaderChromeHidden)
        val latestOnToggleReaderChrome by rememberUpdatedState(onToggleReaderChrome)
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(theme.background)
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val newScale = (zoomScale * zoom).coerceIn(1f, 3.2f)
                        zoomScale = newScale
                        panOffset = if (newScale <= 1.02f) {
                            Offset.Zero
                        } else {
                            val maxPanX = size.width * (newScale - 1f) * 0.5f
                            val maxPanY = size.height * (newScale - 1f) * 0.5f
                            Offset(
                                x = (panOffset.x + pan.x).coerceIn(-maxPanX, maxPanX),
                                y = (panOffset.y + pan.y).coerceIn(-maxPanY, maxPanY)
                            )
                        }
                    }
                }
                .pointerInput(pdfPath) {
                    detectTapGestures {
                        if (latestPdfSelection != null) {
                            pdfSelection = null
                        } else if (latestAutoHideTabsOnRead || latestIsReaderChromeHidden) {
                            latestOnToggleReaderChrome()
                        }
                    }
                }
        ) {
            if (totalPages <= 0) {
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
                        Text(
                            text = openError ?: "Não foi possível abrir as páginas deste PDF.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = theme.onSurfaceVariant
                        )
                        if (chapters.any { it.contentText.isNotBlank() }) {
                            AssistChip(
                                onClick = onConvertPdfToEpub,
                                label = { Text("Ler em Texto Reflow") }
                            )
                        }
                    }
                }
            } else if (preferences.pdfNaturalScrollVertical) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = zoomScale
                            scaleY = zoomScale
                            translationX = panOffset.x
                            translationY = panOffset.y
                        }
                ) {
                    items(count = totalPages, key = { idx -> "pdf_page_$idx" }) { pageIdx ->
                        val pageCh = chapterByPage[pageIdx] ?: chapters.getOrNull(pageIdx)
                        val pageHighlights = remember(allBookHighlights, pageCh?.chapterIndex) {
                            if (pageCh == null) emptyList()
                            else allBookHighlights.filter { it.chapterIndex == pageCh.chapterIndex }
                        }
                        PdfRenderedPageItem(
                            pageIndex = pageIdx,
                            session = session,
                            bitmapCache = bitmapCache,
                            pageChapter = pageCh,
                            pageHighlights = pageHighlights,
                            preferences = preferences,
                            audioState = audioState,
                            activeSelection = pdfSelection?.takeIf { it.pageIndex == pageIdx },
                            isReaderChromeHidden = isReaderChromeHidden,
                            onToggleReaderChrome = onToggleReaderChrome,
                            onCalibratePageBoxes = onCalibratePdfPageBoxes,
                            onSelectWordRange = { sel ->
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                pdfSelection = sel
                            },
                            onClearSelection = { pdfSelection = null }
                        )
                    }
                }
            } else {
                // Single-page horizontal navigation mode
                val pageCh = currentPageChapter
                val pageHighlights = remember(allBookHighlights, pageCh?.chapterIndex) {
                    if (pageCh == null) emptyList()
                    else allBookHighlights.filter { it.chapterIndex == pageCh.chapterIndex }
                }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer {
                                scaleX = zoomScale
                                scaleY = zoomScale
                                translationX = panOffset.x
                                translationY = panOffset.y
                            }
                    ) {
                        PdfRenderedPageItem(
                            pageIndex = currentPageIdx,
                            session = session,
                            bitmapCache = bitmapCache,
                            pageChapter = pageCh,
                            pageHighlights = pageHighlights,
                            preferences = preferences,
                            audioState = audioState,
                            activeSelection = pdfSelection?.takeIf { it.pageIndex == currentPageIdx },
                            isReaderChromeHidden = isReaderChromeHidden,
                            onToggleReaderChrome = onToggleReaderChrome,
                            onCalibratePageBoxes = onCalibratePdfPageBoxes,
                            onSelectWordRange = { sel ->
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                pdfSelection = sel
                            },
                            onClearSelection = { pdfSelection = null }
                        )
                    }

                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = theme.glassSurfaceStrong.copy(alpha = 0.92f),
                            shape = CircleShape,
                            border = BorderStroke(1.dp, theme.glassBorder),
                            shadowElevation = 4.dp
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                            ) {
                                IconButton(
                                    onClick = {
                                        if (currentPageIdx > 0) {
                                            val next = currentPageIdx - 1
                                            currentPageIdx = next
                                            pdfSelection = null
                                            onPageChanged(next)
                                        }
                                    },
                                    enabled = currentPageIdx > 0,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Página anterior")
                                }
                                Text(
                                    text = "${currentPageIdx + 1} / $totalPages",
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                )
                                IconButton(
                                    onClick = {
                                        if (currentPageIdx < totalPages - 1) {
                                            val next = currentPageIdx + 1
                                            currentPageIdx = next
                                            pdfSelection = null
                                            onPageChanged(next)
                                        }
                                    },
                                    enabled = currentPageIdx < totalPages - 1,
                                    modifier = Modifier.size(48.dp)
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Próxima página")
                                }
                            }
                        }
                    }
                }
            }

            // Selection action bar when user taps/drags across words in PDF
            androidx.compose.animation.AnimatedVisibility(
                visible = pdfSelection != null,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                pdfSelection?.let { sel ->
                    val overlapping = remember(sel, allBookHighlights) {
                        allBookHighlights.filter { hl ->
                            hl.chapterIndex == sel.chapterIndex &&
                                hl.startOffset < sel.endChar &&
                                hl.endOffset > sel.startChar
                        }
                    }
                    val selChapter = remember(sel.chapterIndex, chapters) {
                        chapters.firstOrNull { it.chapterIndex == sel.chapterIndex }
                    }
                    val selWordBoxes = remember(selChapter?.id, selChapter?.pdfWordBoxesJson) {
                        parsePdfWordBoxesJson(selChapter?.pdfWordBoxesJson)
                    }
                    PdfSelectionFloatingBar(
                        selection = sel,
                        overlappingHighlights = overlapping,
                        canShrinkWord = sel.endBoxIdx > sel.startBoxIdx,
                        canExpandWord = selChapter != null && sel.endBoxIdx < selWordBoxes.lastIndex,
                        preferences = preferences,
                        onResizeWords = { delta ->
                            val ch = selChapter
                            if (ch != null && selWordBoxes.isNotEmpty()) {
                                val nextEnd = (sel.endBoxIdx + delta)
                                    .coerceIn(sel.startBoxIdx, selWordBoxes.lastIndex)
                                pdfSelection = buildPdfSelection(
                                    chapter = ch,
                                    pageIndex = sel.pageIndex,
                                    boxes = selWordBoxes,
                                    startIdx = sel.startBoxIdx,
                                    endIdx = nextEnd,
                                    fallbackText = sel.selectedText
                                )
                            }
                        },
                        onApplyHighlight = { style, colorKey ->
                            val singleExisting = overlapping.singleOrNull()
                            if (singleExisting != null && onUpdatePdfHighlight != null) {
                                onUpdatePdfHighlight(
                                    singleExisting.id,
                                    singleExisting.noteText,
                                    colorKey,
                                    style,
                                    sel.startChar,
                                    sel.endChar,
                                    sel.selectedText
                                )
                            } else {
                                onApplyPdfHighlight(
                                    sel.chapterIndex,
                                    sel.startChar,
                                    sel.endChar,
                                    sel.selectedText,
                                    "",
                                    colorKey,
                                    style
                                )
                            }
                            pdfSelection = null
                        },
                        onRemoveHighlights = {
                            onRemovePdfHighlights(sel.chapterIndex, sel.startChar, sel.endChar)
                            pdfSelection = null
                        },
                        onDictionary = {
                            onLookupDictionary(
                                sel.chapterIndex,
                                sel.startChar,
                                sel.endChar,
                                sel.selectedText,
                                sel.contextSentence
                            )
                            pdfSelection = null
                        },
                        onTranslate = {
                            onTranslateSelection(
                                sel.chapterIndex,
                                sel.startChar,
                                sel.endChar,
                                sel.selectedText
                            )
                            pdfSelection = null
                        },
                        onNote = {
                            onOpenSelectionNote(
                                sel.chapterIndex,
                                sel.startChar,
                                sel.endChar,
                                sel.selectedText
                            )
                            pdfSelection = null
                        },
                        onSearchInBook = {
                            onSearchInBook(sel.selectedText)
                            pdfSelection = null
                        },
                        onGoogleSearch = {
                            onGoogleSearch(sel.selectedText)
                            pdfSelection = null
                        },
                        onListenFromHere = {
                            onListenFromPdfChar(sel.chapterIndex, sel.startChar)
                            pdfSelection = null
                        },
                        onCopy = {
                            clipboardManager.setText(AnnotatedString(sel.selectedText))
                            pdfSelection = null
                        },
                        onSelectAll = {
                            val ch = selChapter
                            if (ch != null && selWordBoxes.isNotEmpty()) {
                                pdfSelection = buildPdfSelection(
                                    chapter = ch,
                                    pageIndex = sel.pageIndex,
                                    boxes = selWordBoxes,
                                    startIdx = 0,
                                    endIdx = selWordBoxes.lastIndex,
                                    fallbackText = ch.contentText
                                )
                            }
                        },
                        onEditText = {
                            onEditPdfText(sel.chapterIndex, sel.startChar, sel.endChar, sel.selectedText)
                            pdfSelection = null
                        },
                        onSkipWord = {
                            onSkipWordForTts(sel.selectedText)
                            pdfSelection = null
                        },
                        onRemoveText = {
                            onRemovePdfTextRange(sel.chapterIndex, sel.startChar, sel.endChar, sel.selectedText)
                            pdfSelection = null
                        },
                        onPronunciation = {
                            onEditPronunciation(sel.selectedText)
                            pdfSelection = null
                        },
                        onDismiss = { pdfSelection = null }
                    )
                }
            }
        }
    }
}

@Composable
private fun PdfRenderedPageItem(
    pageIndex: Int,
    session: PdfRenderSession,
    bitmapCache: MutableMap<Int, Bitmap>,
    pageChapter: ChapterEntity?,
    pageHighlights: List<HighlightEntity>,
    preferences: ReaderPreferences,
    audioState: AudioPlaybackUiState,
    activeSelection: PdfSelectionState?,
    isReaderChromeHidden: Boolean = false,
    onToggleReaderChrome: () -> Unit = {},
    onCalibratePageBoxes: (Bitmap, Int, String) -> Unit,
    onSelectWordRange: (PdfSelectionState) -> Unit,
    onClearSelection: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val initialCached = bitmapCache[pageIndex]?.takeIf { !it.isRecycled }
    val renderState by produceState(
        initialValue = (initialCached to false),
        key1 = pageIndex,
        key2 = session.filePath
    ) {
        val cached = bitmapCache[pageIndex]
        if (cached != null && !cached.isRecycled) {
            value = cached to false
            return@produceState
        }
        val opened = session.open()
        val rendered = if (opened > 0) session.renderPage(pageIndex) else null
        if (rendered != null) {
            val rt = Runtime.getRuntime()
            val freeHeap = (rt.maxMemory() - (rt.totalMemory() - rt.freeMemory())).coerceAtLeast(0L)
            val maxCacheEntries = if (freeHeap < 48L * 1024L * 1024L) 4 else 5
            // Evict from cache map without manual recycle so Compose RenderThread never draws a recycled bitmap
            if (bitmapCache.size >= maxCacheEntries) {
                val furthestKey = bitmapCache.keys.maxByOrNull { abs(it - pageIndex) }
                if (furthestKey != null && furthestKey != pageIndex && abs(furthestKey - pageIndex) > 1) {
                    bitmapCache.remove(furthestKey)
                }
            }
            bitmapCache[pageIndex] = rendered
            value = rendered to false
        } else {
            value = null to true
        }
    }
    val bitmap = renderState.first
    val renderFailed = renderState.second

    val wordBoxes = remember(pageChapter?.id, pageChapter?.pdfWordBoxesJson) {
        parsePdfWordBoxesJson(pageChapter?.pdfWordBoxesJson)
    }

    LaunchedEffect(bitmap, pageChapter?.id, pageChapter?.pdfWordBoxesJson, preferences.ocrLanguage, audioState.isPlaying, audioState.activeChapterId) {
        val bmp = bitmap
        val ch = pageChapter
        val isAudioPage = ch != null && ch.id == audioState.activeChapterId
        if (audioState.isPlaying && !isAudioPage) return@LaunchedEffect
        if (bmp != null && !bmp.isRecycled && ch != null &&
            OcrPdfEngine.needsPdfBoxCalibration(wordBoxes, ch.contentText)
        ) {
            onCalibratePageBoxes(bmp, pageIndex, preferences.ocrLanguage)
        }
    }

    val ratio = remember(bitmap) {
        val b = bitmap
        if (b != null && b.width > 0 && b.height > 0) {
            (b.width.toFloat() / b.height.toFloat()).coerceIn(0.45f, 2.2f)
        } else {
            0.707f // Standard A4 aspect
        }
    }

    val isThisPageAudio = pageChapter != null && audioState.activeChapterId == pageChapter.id
    val activeAudioWord = if (isThisPageAudio) audioState.activeWordRange else null
    val activeAudioSegment = if (isThisPageAudio) audioState.activeSegmentRange else null

    Surface(
        shape = RoundedCornerShape(8.dp),
        shadowElevation = 3.dp,
        border = BorderStroke(0.6.dp, theme.outline.copy(alpha = 0.2f)),
        color = Color.White,
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(ratio)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val bmp = bitmap
            if (bmp != null && !bmp.isRecycled) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = "Página ${pageIndex + 1} do PDF",
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier.fillMaxSize()
                )
            } else if (renderFailed) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFF5F6FA))
                        .padding(16.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = session.lastOpenError ?: "Falha ao renderizar a página ${pageIndex + 1}.",
                        style = MaterialTheme.typography.labelLarge,
                        color = Color(0xFF334155)
                    )
                    val fallbackText = pageChapter?.contentText?.trim().orEmpty()
                    if (fallbackText.isNotEmpty() && !OcrPdfEngine.isScannedPlaceholderText(fallbackText)) {
                        Text(
                            text = fallbackText.take(650),
                            style = MaterialTheme.typography.bodySmall,
                            color = Color(0xFF475569),
                            maxLines = 12,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFFF5F6FA)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.4.dp)
                }
            }

            val currentWordBoxes by rememberUpdatedState(wordBoxes)
            val currentPageChapter by rememberUpdatedState(pageChapter)
            val currentPageHighlights by rememberUpdatedState(pageHighlights)
            val currentActiveSelection by rememberUpdatedState(activeSelection)
            val currentTapWordQuickMenuEnabled by rememberUpdatedState(preferences.tapWordQuickMenuEnabled)
            val currentAutoHideTabsOnRead by rememberUpdatedState(preferences.autoHideTabsOnRead)
            val currentIsReaderChromeHidden by rememberUpdatedState(isReaderChromeHidden)
            val currentOnToggleReaderChrome by rememberUpdatedState(onToggleReaderChrome)
            val currentOnSelectWordRange by rememberUpdatedState(onSelectWordRange)
            val currentOnClearSelection by rememberUpdatedState(onClearSelection)

            // Highlight, TTS Word/Segment, and Selection overlay synced to normalized word boxes
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(pageIndex, pageChapter?.id) {
                        fun handleTapAtNormalized(
                            nx: Float,
                            ny: Float,
                            allowRawWordWhenQuickMenuOff: Boolean
                        ) {
                            val boxes = currentWordBoxes
                            val ch = currentPageChapter
                            val hitIdx = if (ch != null && boxes.isNotEmpty()) findNearestWordBoxIndex(boxes, nx, ny) else -1
                            val wb = if (hitIdx >= 0) boxes[hitIdx] else null
                            val hitHl = if (wb != null) {
                                currentPageHighlights.firstOrNull { hl ->
                                    wb.chapterCharStart < hl.endOffset && wb.chapterCharEnd > hl.startOffset
                                }
                            } else null
                            val outcome = if (allowRawWordWhenQuickMenuOff) {
                                if (ch != null && wb != null) ReaderTextTapOutcome.OPEN_HIGHLIGHT_OR_WORD_MENU else ReaderTextTapOutcome.NO_OP
                            } else {
                                resolveReaderTextTapOutcome(
                                    hasOpenSelection = currentActiveSelection != null,
                                    autoHideTabsOnRead = currentAutoHideTabsOnRead,
                                    isReaderChromeHidden = currentIsReaderChromeHidden,
                                    tapWordQuickMenuEnabled = currentTapWordQuickMenuEnabled,
                                    hasHitHighlight = hitHl != null,
                                    hasHitWordOrGlyph = wb != null,
                                    allowHighlightWhenQuickMenuOff = true
                                )
                            }
                            when (outcome) {
                                ReaderTextTapOutcome.DISMISS_SELECTION -> currentOnClearSelection()
                                ReaderTextTapOutcome.REVEAL_CHROME,
                                ReaderTextTapOutcome.HIDE_CHROME -> currentOnToggleReaderChrome()
                                ReaderTextTapOutcome.OPEN_HIGHLIGHT_OR_WORD_MENU -> {
                                    if (ch != null && wb != null) {
                                        val (startBox, endBox) = if (hitHl != null) {
                                            val matching = boxes.indices.filter { idx ->
                                                val b = boxes[idx]
                                                b.chapterCharStart < hitHl.endOffset && b.chapterCharEnd > hitHl.startOffset
                                            }
                                            if (matching.isNotEmpty()) matching.first() to matching.last() else hitIdx to hitIdx
                                        } else {
                                            hitIdx to hitIdx
                                        }
                                        currentOnSelectWordRange(
                                            buildPdfSelection(
                                                chapter = ch,
                                                pageIndex = pageIndex,
                                                boxes = boxes,
                                                startIdx = startBox,
                                                endIdx = endBox,
                                                fallbackText = wb.text
                                            )
                                        )
                                    } else if (currentAutoHideTabsOnRead) {
                                        currentOnToggleReaderChrome()
                                    }
                                }
                                ReaderTextTapOutcome.NO_OP -> Unit
                            }
                        }

                        detectTapGestures(
                            onTap = { tapOffset ->
                                if (currentActiveSelection != null) {
                                    currentOnClearSelection()
                                    return@detectTapGestures
                                }
                                if (currentAutoHideTabsOnRead && currentIsReaderChromeHidden) {
                                    currentOnToggleReaderChrome()
                                    return@detectTapGestures
                                }
                                if (size.width > 0 && size.height > 0) {
                                    val nx = (tapOffset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    val ny = (tapOffset.y / size.height.toFloat()).coerceIn(0f, 1f)
                                    handleTapAtNormalized(nx, ny, allowRawWordWhenQuickMenuOff = false)
                                } else if (currentAutoHideTabsOnRead) {
                                    currentOnToggleReaderChrome()
                                }
                            },
                            onDoubleTap = { doubleTapOffset ->
                                if (currentAutoHideTabsOnRead && currentIsReaderChromeHidden && currentActiveSelection == null) {
                                    currentOnToggleReaderChrome()
                                    return@detectTapGestures
                                }
                                if (size.width > 0 && size.height > 0) {
                                    val nx = (doubleTapOffset.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    val ny = (doubleTapOffset.y / size.height.toFloat()).coerceIn(0f, 1f)
                                    handleTapAtNormalized(nx, ny, allowRawWordWhenQuickMenuOff = true)
                                }
                            }
                        )
                    }
                    .pointerInput(pageIndex, pageChapter?.id) {
                        var anchorIdx = -1
                        var lastCurIdx = -1
                        detectDragGesturesAfterLongPress(
                            onDragStart = { startOffset ->
                                val boxes = currentWordBoxes
                                val ch = currentPageChapter ?: return@detectDragGesturesAfterLongPress
                                if (boxes.isEmpty()) return@detectDragGesturesAfterLongPress
                                val nx = (startOffset.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                val ny = (startOffset.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                anchorIdx = findNearestWordBoxIndex(boxes, nx, ny)
                                lastCurIdx = anchorIdx
                                if (anchorIdx >= 0) {
                                    currentOnSelectWordRange(
                                        buildPdfSelection(
                                            chapter = ch,
                                            pageIndex = pageIndex,
                                            boxes = boxes,
                                            startIdx = anchorIdx,
                                            endIdx = anchorIdx,
                                            fallbackText = boxes[anchorIdx].text
                                        )
                                    )
                                }
                            },
                            onDrag = { change, _ ->
                                val boxes = currentWordBoxes
                                val ch = currentPageChapter ?: return@detectDragGesturesAfterLongPress
                                if (anchorIdx in boxes.indices) {
                                    change.consume()
                                    val nx = (change.position.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    val ny = (change.position.y / size.height.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                    val curIdx = findNearestWordBoxIndex(boxes, nx, ny)
                                    if (curIdx >= 0 && curIdx != lastCurIdx) {
                                        lastCurIdx = curIdx
                                        val sIdx = minOf(anchorIdx, curIdx)
                                        val eIdx = maxOf(anchorIdx, curIdx)
                                        currentOnSelectWordRange(
                                            buildPdfSelection(
                                                chapter = ch,
                                                pageIndex = pageIndex,
                                                boxes = boxes,
                                                startIdx = sIdx,
                                                endIdx = eIdx,
                                                fallbackText = boxes[sIdx].text
                                            )
                                        )
                                    }
                                }
                            },
                            onDragEnd = {
                                anchorIdx = -1
                                lastCurIdx = -1
                            },
                            onDragCancel = {
                                anchorIdx = -1
                                lastCurIdx = -1
                            }
                        )
                    }
            ) {
                val canvasW = size.width
                val canvasH = size.height
                if (canvasW <= 0f || canvasH <= 0f || wordBoxes.isEmpty()) return@Canvas

                // 1. Saved Highlights
                pageHighlights.forEach { hl ->
                    val matchingBounds = mergePdfHighlightLineBounds(
                        boxes = wordBoxes,
                        startOffset = hl.startOffset,
                        endOffset = hl.endOffset,
                        canvasW = canvasW,
                        canvasH = canvasH
                    )
                    if (matchingBounds.isNotEmpty()) {
                        val style = preferences.markStyleFor(hl.id)
                        val resolved = resolveHighlightInk(
                            colorKey = hl.colorKey,
                            customColors = preferences.customHighlightColors
                        )
                        drawHighlightBackgroundOrUnderline(
                            boundsList = matchingBounds,
                            style = style,
                            swatchColor = resolved.swatch,
                            fillBgColor = resolved.colorFor(isDark = false),
                            isDark = false,
                            opacityScale = (preferences.highlightOpacity * 0.68f).coerceIn(0.22f, 0.72f)
                        )
                        drawHighlightForegroundOverlay(
                            boundsList = matchingBounds,
                            style = style,
                            swatchColor = resolved.swatch
                        )
                    }
                }

                // 2. Active TTS Segment wash
                val pageText = pageChapter?.contentText
                if (activeAudioSegment != null) {
                    val segLineBounds = mergePdfHighlightLineBounds(
                        boxes = wordBoxes,
                        startOffset = activeAudioSegment.first,
                        endOffset = activeAudioSegment.last + 1,
                        canvasW = canvasW,
                        canvasH = canvasH,
                        expectedText = pageText
                    )
                    segLineBounds.forEach { b ->
                        drawRoundRect(
                            color = theme.primary.copy(alpha = 0.14f),
                            topLeft = Offset(b.left - 2f, b.top - 1f),
                            size = Size(
                                (b.right - b.left + 4f).coerceAtLeast(4f),
                                (b.bottom - b.top + 2f).coerceAtLeast(6f)
                            ),
                            cornerRadius = CornerRadius(4f, 4f)
                        )
                    }
                }

                // 3. Active TTS Word Pill (strict single-word match so neighbors never light up together)
                if (activeAudioWord != null) {
                    val wordStart = activeAudioWord.first
                    val wordEndExcl = activeAudioWord.last + 1
                    val spokenWordSlice = if (pageText != null && wordStart in 0 until pageText.length && wordEndExcl <= pageText.length) {
                        pageText.substring(wordStart, wordEndExcl)
                    } else {
                        null
                    }
                    val matchingBoxes = wordBoxes.filter { wb ->
                        wb.chapterCharStart < wordEndExcl && wb.chapterCharEnd > wordStart &&
                            wb.text.any { it.isLetterOrDigit() } &&
                            (pageText == null || OcrPdfEngine.boxMatchesExpectedSlice(wb.text, pageText, wb.chapterCharStart, wb.chapterCharEnd))
                    }.let { candidates ->
                        if (candidates.isEmpty() || spokenWordSlice.isNullOrBlank()) candidates
                        else {
                            val spokenNorm = OcrPdfEngine.normalizeForBoxAlignment(spokenWordSlice)
                            val strictTextMatches = candidates.filter { wb ->
                                val bn = OcrPdfEngine.normalizeForBoxAlignment(wb.text)
                                bn.isEmpty() || spokenNorm.isEmpty() || bn == spokenNorm || spokenNorm.contains(bn) || bn.contains(spokenNorm)
                            }
                            strictTextMatches.ifEmpty { candidates }
                        }
                    }
                    val targetBoxes = if (matchingBoxes.size <= 1) {
                        matchingBoxes
                    } else {
                        // Pick the box with maximum overlap; merge same-line fragments sharing the exact same word span
                        // (e.g. hyphenated "sentir-se" split by OCR), or keep 2 lines if wrapped with a hyphen.
                        val sorted = matchingBoxes.sortedByDescending { wb ->
                            minOf(wb.chapterCharEnd, wordEndExcl) - maxOf(wb.chapterCharStart, wordStart)
                        }
                        val best = sorted.first()
                        val sameLineSameWord = matchingBoxes.filter { wb ->
                            wb.chapterCharStart == best.chapterCharStart &&
                                wb.chapterCharEnd == best.chapterCharEnd &&
                                kotlin.math.abs(wb.topNorm - best.topNorm) <= 0.012f
                        }
                        if (sameLineSameWord.size > 1) {
                            listOf(
                                best.copy(
                                    leftNorm = sameLineSameWord.minOf { it.leftNorm },
                                    topNorm = sameLineSameWord.minOf { it.topNorm },
                                    rightNorm = sameLineSameWord.maxOf { it.rightNorm },
                                    bottomNorm = sameLineSameWord.maxOf { it.bottomNorm }
                                )
                            )
                        } else {
                            val second = sorted.getOrNull(1)
                            val isLineWrap = second != null &&
                                kotlin.math.abs(best.topNorm - second.topNorm) > 0.01f &&
                                (best.text.endsWith("-") || second.text.endsWith("-"))
                            if (isLineWrap && second != null) listOf(best, second) else listOf(best)
                        }
                    }
                    targetBoxes.forEach { wb ->
                        val l = wb.leftNorm * canvasW - 3f
                        val t = wb.topNorm * canvasH - 2f
                        val w = ((wb.rightNorm - wb.leftNorm) * canvasW + 6f).coerceAtLeast(6f)
                        val h = ((wb.bottomNorm - wb.topNorm) * canvasH + 4f).coerceAtLeast(8f)
                        drawRoundRect(
                            color = theme.glowPrimary.copy(alpha = 0.34f),
                            topLeft = Offset(l, t),
                            size = Size(w, h),
                            cornerRadius = CornerRadius(6f, 6f)
                        )
                        drawRoundRect(
                            color = theme.primary,
                            topLeft = Offset(l, t),
                            size = Size(w, h),
                            cornerRadius = CornerRadius(6f, 6f),
                            style = Stroke(width = 2.2f)
                        )
                    }
                }

                // 4. Current user selection
                if (activeSelection != null) {
                    val s = activeSelection.startBoxIdx.coerceIn(0, wordBoxes.lastIndex)
                    val e = activeSelection.endBoxIdx.coerceIn(s, wordBoxes.lastIndex)
                    for (i in s..e) {
                        val wb = wordBoxes[i]
                        drawRoundRect(
                            color = theme.primary.copy(alpha = 0.28f),
                            topLeft = Offset(wb.leftNorm * canvasW, wb.topNorm * canvasH),
                            size = Size(
                                ((wb.rightNorm - wb.leftNorm) * canvasW).coerceAtLeast(4f),
                                ((wb.bottomNorm - wb.topNorm) * canvasH).coerceAtLeast(6f)
                            ),
                            cornerRadius = CornerRadius(4f, 4f)
                        )
                    }
                }
            }
        }
    }
}

private fun findNearestWordBoxIndex(boxes: List<PdfWordBox>, nx: Float, ny: Float): Int {
    // 1. Exact hit inside box bounds first (no horizontal bleed onto adjacent words).
    val exact = boxes.indexOfFirst { wb ->
        nx in wb.leftNorm..wb.rightNorm && ny in wb.topNorm..wb.bottomNorm
    }
    if (exact >= 0) return exact

    // 2. Tiny forgiving vertical tolerance for line tapping without overlapping neighbor boxes horizontally.
    val direct = boxes.indexOfFirst { wb ->
        nx in (wb.leftNorm - 0.0025f)..(wb.rightNorm + 0.0025f) &&
            ny in (wb.topNorm - 0.005f)..(wb.bottomNorm + 0.005f)
    }
    if (direct >= 0) return direct

    var bestIdx = -1
    var bestDist = Float.MAX_VALUE
    boxes.forEachIndexed { idx, wb ->
        val dx = when {
            nx < wb.leftNorm -> wb.leftNorm - nx
            nx > wb.rightNorm -> nx - wb.rightNorm
            else -> 0f
        }
        val dy = when {
            ny < wb.topNorm -> wb.topNorm - ny
            ny > wb.bottomNorm -> ny - wb.bottomNorm
            else -> 0f
        }
        if (dx <= 0.020f && dy <= 0.014f) {
            val d = dx + dy * 2.0f
            if (d < bestDist) {
                bestDist = d
                bestIdx = idx
            }
        }
    }
    return bestIdx
}

private fun buildPdfSelection(
    chapter: ChapterEntity,
    pageIndex: Int,
    boxes: List<PdfWordBox>,
    startIdx: Int,
    endIdx: Int,
    fallbackText: String
): PdfSelectionState {
    val sIdx = startIdx.coerceIn(0, boxes.lastIndex)
    val eIdx = endIdx.coerceIn(sIdx, boxes.lastIndex)
    val slice = boxes.subList(sIdx, eIdx + 1)
    val startChar = slice.minOf { it.chapterCharStart }.coerceIn(0, chapter.contentText.length)
    val endChar = slice.maxOf { it.chapterCharEnd }.coerceIn(startChar, chapter.contentText.length)
    val boxesJoined = slice.joinToString(" ") { it.text }.replace(Regex("\\s+"), " ").trim()
    val substringText = if (endChar > startChar && chapter.contentText.isNotEmpty()) {
        chapter.contentText.substring(startChar, endChar).replace(Regex("\\s+"), " ").trim()
    } else ""
    // Prefer exact box text when OCR offsets drift or disagree with the number of visually selected words.
    val selected = when {
        substringText.isNotBlank() && boxesJoined.isNotBlank() &&
            kotlin.math.abs(substringText.length - boxesJoined.length) <= 4 &&
            substringText.count { it == ' ' } == boxesJoined.count { it == ' ' } -> substringText
        boxesJoined.isNotBlank() -> boxesJoined
        substringText.isNotBlank() -> substringText
        else -> fallbackText
    }
    val ctxSentence = extractSentenceAround(chapter.contentText, startChar)
        .ifBlank { selected }
    return PdfSelectionState(
        chapterIndex = chapter.chapterIndex,
        pageIndex = pageIndex,
        startBoxIdx = sIdx,
        endBoxIdx = eIdx,
        startChar = startChar,
        endChar = endChar,
        selectedText = selected,
        contextSentence = ctxSentence
    )
}

internal fun mergePdfHighlightLineBounds(
    boxes: List<PdfWordBox>,
    startOffset: Int,
    endOffset: Int,
    canvasW: Float,
    canvasH: Float,
    expectedText: String? = null
): List<TextLineBounds> {
    if (canvasW <= 0f || canvasH <= 0f || boxes.isEmpty()) return emptyList()
    val matching = boxes.filter { wb ->
        wb.chapterCharStart < endOffset && wb.chapterCharEnd > startOffset &&
            (expectedText == null || OcrPdfEngine.boxMatchesExpectedSlice(wb.text, expectedText, wb.chapterCharStart, wb.chapterCharEnd))
    }
    if (matching.isEmpty()) return emptyList()

    val result = mutableListOf<TextLineBounds>()
    var curLeft = matching.first().leftNorm * canvasW
    var curTop = matching.first().topNorm * canvasH
    var curRight = matching.first().rightNorm * canvasW
    var curBottom = matching.first().bottomNorm * canvasH

    for (i in 1 until matching.size) {
        val wb = matching[i]
        val wLeft = wb.leftNorm * canvasW
        val wTop = wb.topNorm * canvasH
        val wRight = wb.rightNorm * canvasW
        val wBottom = wb.bottomNorm * canvasH

        val curMidY = (curTop + curBottom) * 0.5f
        val wMidY = (wTop + wBottom) * 0.5f
        val lineHeight = maxOf(curBottom - curTop, wBottom - wTop).coerceAtLeast(1f)
        val sameLine = abs(wMidY - curMidY) <= lineHeight * 0.65f
        val horizontalGap = wLeft - curRight
        val reasonableGap = horizontalGap >= -lineHeight * 0.4f && horizontalGap <= lineHeight * 2.5f

        if (sameLine && reasonableGap) {
            curLeft = minOf(curLeft, wLeft)
            curTop = minOf(curTop, wTop)
            curRight = maxOf(curRight, wRight)
            curBottom = maxOf(curBottom, wBottom)
        } else {
            result.add(TextLineBounds(curLeft, curTop, curRight, curBottom))
            curLeft = wLeft
            curTop = wTop
            curRight = wRight
            curBottom = wBottom
        }
    }
    result.add(TextLineBounds(curLeft, curTop, curRight, curBottom))
    return result
}

@Composable
private fun PdfSelectionFloatingBar(
    selection: PdfSelectionState,
    overlappingHighlights: List<HighlightEntity>,
    canShrinkWord: Boolean,
    canExpandWord: Boolean,
    preferences: ReaderPreferences,
    onResizeWords: (Int) -> Unit,
    onApplyHighlight: (HighlightMarkStyle, String) -> Unit,
    onRemoveHighlights: () -> Unit,
    onDictionary: () -> Unit,
    onTranslate: () -> Unit,
    onNote: () -> Unit,
    onSearchInBook: () -> Unit,
    onGoogleSearch: () -> Unit,
    onListenFromHere: () -> Unit,
    onCopy: () -> Unit = {},
    onSelectAll: () -> Unit = {},
    onEditText: () -> Unit = {},
    onSkipWord: () -> Unit = {},
    onRemoveText: () -> Unit = {},
    onPronunciation: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val initialColor = overlappingHighlights.lastOrNull()?.colorKey ?: HighlightInkColor.AMBER.key
    val initialStyle = overlappingHighlights.lastOrNull()?.let { preferences.markStyleFor(it.id) }
        ?: preferences.defaultHighlightStyle
    var selectedColorKey by remember(selection.startChar, selection.endChar) { mutableStateOf(initialColor) }
    var selectedStyle by remember(selection.startChar, selection.endChar) { mutableStateOf(initialStyle) }

    val colorChoices = remember(preferences.customHighlightColors) {
        HighlightInkColor.entries.map { it.key to it.swatch } +
            preferences.customHighlightColors.map { it.colorKey to it.swatch }
    }

    Surface(
        color = theme.glassSurfaceStrong,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, theme.glassBorder),
        shadowElevation = 10.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("pdf_selection_floating_bar")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "\"${selection.selectedText}\"",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = theme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Fechar seleção PDF", modifier = Modifier.size(18.dp))
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                colorChoices.forEach { (key, swatch) ->
                    val isSel = selectedColorKey.equals(key, ignoreCase = true)
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(swatch)
                            .border(
                                width = if (isSel) 2.5.dp else 1.dp,
                                color = if (isSel) theme.onSurface else Color.White.copy(alpha = 0.65f),
                                shape = CircleShape
                            )
                            .clickable {
                                selectedColorKey = key
                                onApplyHighlight(selectedStyle, key)
                            }
                    ) {
                        if (isSel) {
                            Box(
                                modifier = Modifier
                                    .size(7.dp)
                                    .clip(CircleShape)
                                    .background(if (swatch.luminance() > 0.5f) Color.Black else Color.White)
                            )
                        }
                    }
                }
                if (overlappingHighlights.isNotEmpty()) {
                    AssistChip(
                        onClick = onRemoveHighlights,
                        leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = { Text("Limpar") },
                        modifier = Modifier.testTag("pdf_clear_highlight_chip")
                    )
                }
                if (canShrinkWord) {
                    AssistChip(
                        onClick = { onResizeWords(-1) },
                        label = { Text("-1 pal.") },
                        modifier = Modifier.testTag("pdf_selection_shrink_word")
                    )
                }
                if (canExpandWord) {
                    AssistChip(
                        onClick = { onResizeWords(1) },
                        label = { Text("+1 pal.") },
                        modifier = Modifier.testTag("pdf_selection_expand_word")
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
                HighlightMarkStyle.entries.forEach { style ->
                    FilterChip(
                        selected = selectedStyle == style,
                        onClick = {
                            selectedStyle = style
                            onApplyHighlight(style, selectedColorKey)
                        },
                        leadingIcon = { Icon(style.icon(), contentDescription = null, modifier = Modifier.size(15.dp)) },
                        label = { Text(style.shortLabelPt, maxLines = 1) },
                        modifier = Modifier.testTag("pdf_style_${style.name.lowercase()}")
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
                    onClick = onCopy,
                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("Copiar") },
                    modifier = Modifier.testTag("pdf_copy_selection_chip")
                )
                AssistChip(
                    onClick = onSelectAll,
                    leadingIcon = { Icon(Icons.Rounded.SelectAll, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("Selecionar tudo") },
                    modifier = Modifier.testTag("pdf_select_all_chip")
                )
                AssistChip(
                    onClick = onListenFromHere,
                    leadingIcon = { Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("Ouvir daqui") },
                    modifier = Modifier.testTag("pdf_listen_from_here_chip")
                )
                AssistChip(
                    onClick = onDictionary,
                    leadingIcon = { Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("Dicionário") }
                )
                AssistChip(
                    onClick = onTranslate,
                    leadingIcon = { Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("Traduzir") }
                )
                AssistChip(
                    onClick = onEditText,
                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("Editar") },
                    modifier = Modifier.testTag("pdf_edit_text_chip")
                )
                AssistChip(
                    onClick = onSkipWord,
                    leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("Pular ao ler") },
                    modifier = Modifier.testTag("pdf_skip_word_chip")
                )
                AssistChip(
                    onClick = onRemoveText,
                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("Remover") },
                    modifier = Modifier.testTag("pdf_remove_text_chip")
                )
                AssistChip(
                    onClick = onNote,
                    leadingIcon = { Icon(Icons.Rounded.EditNote, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("Nota") }
                )
                AssistChip(
                    onClick = onSearchInBook,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("No livro") }
                )
                AssistChip(
                    onClick = onGoogleSearch,
                    leadingIcon = { Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("Google") }
                )
                AssistChip(
                    onClick = onPronunciation,
                    leadingIcon = { Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(15.dp)) },
                    label = { Text("Pronúncia") }
                )
            }
        }
    }
}
