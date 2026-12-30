package com.example.ui.components

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.AudioNarrationMode
import com.example.data.local.ChapterEntity
import com.example.data.local.TranslationDisplayMode
import com.example.engine.AudioPlaybackUiState
import com.example.engine.ParagraphRepeatEngine
import com.example.engine.TtsAudiobookManager
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.safeProgressFraction
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private data class FocusSentenceWindow(
    val previous: String,
    val current: String,
    val currentRange: IntRange,
    val next: String
)

private fun extractSentenceWindow(
    text: String,
    activeRange: IntRange?,
    fallbackCharOffset: Int
): FocusSentenceWindow {
    if (text.isBlank()) {
        return FocusSentenceWindow("", "", IntRange.EMPTY, "")
    }
    val len = text.length
    val safeStart = (activeRange?.first ?: fallbackCharOffset).coerceIn(0, (len - 1).coerceAtLeast(0))
    val safeEnd = (activeRange?.last?.plus(1) ?: (safeStart + 1)).coerceIn(safeStart + 1, len)

    fun sentenceBoundsAt(pos: Int): Pair<Int, Int> {
        var s = pos.coerceIn(0, len - 1)
        while (s > 0) {
            val prev = text[s - 1]
            if (prev == '\n') break
            if ((prev == '.' || prev == '!' || prev == '?') && s < len && text[s].isWhitespace()) break
            s--
        }
        while (s < len && text[s].isWhitespace()) s++
        var e = pos.coerceIn(s, len - 1)
        while (e < len) {
            val ch = text[e]
            if (ch == '\n') break
            if (ch == '.' || ch == '!' || ch == '?') {
                e++
                while (e < len && (text[e] == '.' || text[e] == '!' || text[e] == '?' || text[e] == '"' || text[e] == '”' || text[e] == '»')) {
                    e++
                }
                break
            }
            e++
        }
        return s to e.coerceAtLeast(s)
    }

    val curBounds = if (activeRange != null && activeRange.first in 0 until len && activeRange.last >= activeRange.first) {
        var cs = activeRange.first.coerceIn(0, len)
        var ce = (activeRange.last + 1).coerceIn(cs, len)
        while (cs < ce && text[cs].isWhitespace()) cs++
        while (ce > cs && text[ce - 1].isWhitespace()) ce--
        cs to ce
    } else {
        sentenceBoundsAt(safeStart)
    }

    val prevText = if (curBounds.first > 2) {
        var probe = curBounds.first - 1
        while (probe > 0 && text[probe].isWhitespace()) probe--
        if (probe > 0) {
            val pb = sentenceBoundsAt(probe)
            if (pb.second <= curBounds.first) text.substring(pb.first, pb.second).trim() else ""
        } else ""
    } else ""

    val nextText = if (curBounds.second < len - 2) {
        var probe = curBounds.second
        while (probe < len && text[probe].isWhitespace()) probe++
        if (probe < len) {
            val nb = sentenceBoundsAt(probe)
            if (nb.first >= curBounds.second) text.substring(nb.first, nb.second).trim() else ""
        } else ""
    } else ""

    val curText = text.substring(curBounds.first, curBounds.second).trim()
    val range = if (curBounds.second > curBounds.first) curBounds.first until curBounds.second else safeStart until safeEnd
    return FocusSentenceWindow(
        previous = prevText.takeLast(140),
        current = curText,
        currentRange = range,
        next = nextText.take(140)
    )
}

private fun buildHighlightedFocusSentence(
    sentence: String,
    sentenceRange: IntRange,
    activeWordRange: IntRange?,
    highlightBg: Color,
    highlightFg: Color,
    baseColor: Color
): AnnotatedString {
    if (sentence.isEmpty() || activeWordRange == null || sentenceRange.isEmpty()) {
        return AnnotatedString(sentence)
    }
    if (activeWordRange.last < sentenceRange.first || activeWordRange.first > sentenceRange.last) {
        return AnnotatedString(sentence)
    }
    val localStart = (activeWordRange.first - sentenceRange.first).coerceIn(0, sentence.length)
    val localEnd = ((activeWordRange.last + 1) - sentenceRange.first).coerceIn(localStart, sentence.length)
    if (localEnd <= localStart) {
        return AnnotatedString(sentence)
    }
    return buildAnnotatedString {
        append(sentence)
        addStyle(
            style = SpanStyle(color = baseColor),
            start = 0,
            end = sentence.length
        )
        addStyle(
            style = SpanStyle(
                color = highlightFg,
                background = highlightBg,
                fontWeight = FontWeight.ExtraBold
            ),
            start = localStart,
            end = localEnd
        )
    }
}

internal data class FocusLockWordRanges(
    val primaryWordRange: IntRange?,
    val translatedWordRange: IntRange?,
    val isSpeakingTranslatedSnippet: Boolean
)

internal fun resolveFocusLockWordRanges(
    audioState: AudioPlaybackUiState,
    isThisChapterAudio: Boolean
): FocusLockWordRanges {
    if (!isThisChapterAudio) {
        return FocusLockWordRanges(null, null, false)
    }
    val speakingTransSnippet = audioState.activeBilingualPhase == "TRANSLATION"
    return if (speakingTransSnippet) {
        FocusLockWordRanges(
            primaryWordRange = null,
            translatedWordRange = audioState.activeTranslatedWordRange,
            isSpeakingTranslatedSnippet = true
        )
    } else {
        FocusLockWordRanges(
            primaryWordRange = audioState.activeWordRange,
            translatedWordRange = null,
            isSpeakingTranslatedSnippet = false
        )
    }
}

data class FocusLockTextState(
    val primaryText: String,
    val secondaryTranslatedText: String?,
    val isShowingTranslationAsPrimary: Boolean,
    val resolvedFallbackCharOffset: Int,
    val modeBadge: String?
)

internal fun findCorrespondingTranslatedSegment(
    originalText: String,
    translatedText: String,
    activeCharOffset: Int
): String? {
    if (translatedText.isBlank()) return null
    val transSpans = ParagraphRepeatEngine.splitChapterParagraphSpans(translatedText)
    if (transSpans.isEmpty()) return translatedText.trim().take(280)
    val origSpans = ParagraphRepeatEngine.splitChapterParagraphSpans(originalText)
    if (origSpans.isEmpty() || originalText.isBlank()) {
        return transSpans.first().text.take(280)
    }
    val safeOffset = activeCharOffset.coerceIn(0, (originalText.length - 1).coerceAtLeast(0))
    val origIdx = ParagraphRepeatEngine.findParagraphIndicesInRange(origSpans, safeOffset, safeOffset + 1)
        .firstOrNull()
        ?: ((safeOffset.toDouble() / originalText.length.coerceAtLeast(1)) * origSpans.size).toInt()
            .coerceIn(0, origSpans.lastIndex)
    val transIdx = if (origSpans.size == transSpans.size) {
        origIdx.coerceIn(0, transSpans.lastIndex)
    } else {
        ((origIdx.toDouble() / origSpans.size.coerceAtLeast(1)) * transSpans.size).toInt()
            .coerceIn(0, transSpans.lastIndex)
    }
    return transSpans[transIdx].text.take(280)
}

internal fun resolveFocusLockTextState(
    chapter: ChapterEntity,
    audioState: AudioPlaybackUiState,
    isThisChapterAudio: Boolean,
    showTranslatedChapter: Boolean,
    translationDisplayMode: TranslationDisplayMode,
    audioNarrationMode: AudioNarrationMode,
    translationTargetLang: String,
    fallbackCharOffset: Int
): FocusLockTextState {
    val translated = chapter.translatedText?.trim().orEmpty()
    val hasTranslation = translated.isNotBlank()
    val activeOffset = if (isThisChapterAudio) {
        audioState.activeSegmentRange?.first ?: fallbackCharOffset
    } else {
        fallbackCharOffset
    }

    val isPlayingBilingual = isThisChapterAudio &&
        (audioState.activeBilingualPhase != null || audioNarrationMode == AudioNarrationMode.BOTH)

    if (isPlayingBilingual && hasTranslation) {
        val snippet = audioState.activeTranslatedSnippet?.takeIf { it.isNotBlank() }
            ?: findCorrespondingTranslatedSegment(chapter.contentText, translated, activeOffset)
        return FocusLockTextState(
            primaryText = chapter.contentText,
            secondaryTranslatedText = snippet,
            isShowingTranslationAsPrimary = false,
            resolvedFallbackCharOffset = fallbackCharOffset.coerceIn(0, (chapter.contentText.length - 1).coerceAtLeast(0)),
            modeBadge = "Bilíngue • $translationTargetLang"
        )
    }

    val preferTranslationPrimary = hasTranslation && (
        showTranslatedChapter ||
            translationDisplayMode == TranslationDisplayMode.TRANSLATED ||
            audioNarrationMode == AudioNarrationMode.TRANSLATION
        )
    if (preferTranslationPrimary) {
        val origLen = chapter.contentText.length.coerceAtLeast(1)
        val mappedFallback = if (fallbackCharOffset <= 0) {
            0
        } else {
            ((fallbackCharOffset.toDouble() / origLen.toDouble()) * translated.length).toInt()
                .coerceIn(0, (translated.length - 1).coerceAtLeast(0))
        }
        return FocusLockTextState(
            primaryText = translated,
            secondaryTranslatedText = null,
            isShowingTranslationAsPrimary = true,
            resolvedFallbackCharOffset = mappedFallback,
            modeBadge = "Tradução • $translationTargetLang"
        )
    }

    if (hasTranslation && (translationDisplayMode == TranslationDisplayMode.BILINGUAL || audioNarrationMode == AudioNarrationMode.BOTH)) {
        val snippet = audioState.activeTranslatedSnippet?.takeIf { isThisChapterAudio && it.isNotBlank() }
            ?: findCorrespondingTranslatedSegment(chapter.contentText, translated, activeOffset)
        return FocusLockTextState(
            primaryText = chapter.contentText,
            secondaryTranslatedText = snippet,
            isShowingTranslationAsPrimary = false,
            resolvedFallbackCharOffset = fallbackCharOffset.coerceIn(0, (chapter.contentText.length - 1).coerceAtLeast(0)),
            modeBadge = "Bilíngue • $translationTargetLang"
        )
    }

    return FocusLockTextState(
        primaryText = chapter.contentText,
        secondaryTranslatedText = audioState.activeTranslatedSnippet?.takeIf { isThisChapterAudio && it.isNotBlank() },
        isShowingTranslationAsPrimary = false,
        resolvedFallbackCharOffset = fallbackCharOffset.coerceIn(0, (chapter.contentText.length - 1).coerceAtLeast(0)),
        modeBadge = null
    )
}

@Composable
fun TtsFocusLockOverlay(
    bookTitle: String,
    chapter: ChapterEntity,
    chapterIndex: Int,
    totalChapters: Int,
    audioState: AudioPlaybackUiState,
    dimScreen: Boolean,
    keepScreenOnWhileReading: Boolean = false,
    showTranslatedChapter: Boolean = false,
    translationDisplayMode: TranslationDisplayMode = TranslationDisplayMode.ORIGINAL,
    audioNarrationMode: AudioNarrationMode = AudioNarrationMode.ORIGINAL,
    translationTargetLang: String = "Português",
    fallbackCharOffset: Int = 0,
    onTogglePlayPause: () -> Unit,
    onSkipPrev: () -> Unit,
    onSkipNext: () -> Unit,
    onUnlock: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val theme = LocalReaderTheme.current

    // Keep screen awake & optionally dim OLED brightness while Focus Lock is open; always restore on exit.
    DisposableEffect(context, dimScreen, keepScreenOnWhileReading) {
        val window = context.findActivity()?.window
        val prevBrightness = window?.attributes?.screenBrightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        val hadKeepScreenOn = ((window?.attributes?.flags ?: 0) and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) != 0
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (window != null && dimScreen) {
            val lp = window.attributes
            lp.screenBrightness = 0.16f
            window.attributes = lp
        }
        onDispose {
            if (window != null) {
                if (!hadKeepScreenOn && !keepScreenOnWhileReading) {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                if (dimScreen) {
                    val lp = window.attributes
                    lp.screenBrightness = prevBrightness
                    window.attributes = lp
                }
            }
        }
    }

    var nowClock by remember { mutableStateOf(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())) }
    LaunchedEffect(Unit) {
        while (true) {
            nowClock = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            delay(15_000L)
        }
    }

    var showHintPulse by remember { mutableStateOf(false) }
    LaunchedEffect(showHintPulse) {
        if (showHintPulse) {
            delay(2_200L)
            showHintPulse = false
        }
    }

    BackHandler {
        showHintPulse = true
    }

    val isThisChapterAudio = audioState.activeChapterId == chapter.id
    val isPlaying = audioState.isPlaying && isThisChapterAudio
    val focusTextState = remember(
        chapter.id,
        chapter.contentText,
        chapter.translatedText,
        audioState.activeSegmentRange,
        audioState.activeTranslatedSnippet,
        audioState.activeBilingualPhase,
        isThisChapterAudio,
        showTranslatedChapter,
        translationDisplayMode,
        audioNarrationMode,
        translationTargetLang,
        fallbackCharOffset
    ) {
        resolveFocusLockTextState(
            chapter = chapter,
            audioState = audioState,
            isThisChapterAudio = isThisChapterAudio,
            showTranslatedChapter = showTranslatedChapter,
            translationDisplayMode = translationDisplayMode,
            audioNarrationMode = audioNarrationMode,
            translationTargetLang = translationTargetLang,
            fallbackCharOffset = fallbackCharOffset
        )
    }
    val focusWordRanges = remember(
        audioState.activeBilingualPhase,
        audioState.activeWordRange,
        audioState.activeTranslatedWordRange,
        isThisChapterAudio
    ) {
        resolveFocusLockWordRanges(audioState, isThisChapterAudio)
    }
    val sentenceWindow = remember(
        chapter.id,
        focusTextState.primaryText,
        audioState.activeSegmentRange,
        isThisChapterAudio,
        focusTextState.resolvedFallbackCharOffset
    ) {
        extractSentenceWindow(
            text = focusTextState.primaryText,
            activeRange = if (isThisChapterAudio) audioState.activeSegmentRange else null,
            fallbackCharOffset = focusTextState.resolvedFallbackCharOffset
        )
    }

    val bgBrush = remember(dimScreen, theme.background, theme.primary) {
        if (dimScreen) {
            Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF030407),
                    Color(0xFF07090F),
                    Color(0xFF030407)
                )
            )
        } else {
            Brush.verticalGradient(
                colors = listOf(
                    theme.background,
                    theme.surface.copy(alpha = 0.96f),
                    theme.background
                )
            )
        }
    }
    val primaryInk = if (dimScreen) Color(0xFFE8ECF4) else theme.onBackground
    val mutedInk = if (dimScreen) Color(0xFF8C97AE) else theme.onSurfaceVariant
    val accentColor = if (dimScreen) theme.glowPrimary.copy(alpha = 0.92f) else theme.primary
    val wordHighlightBg = accentColor.copy(alpha = if (dimScreen) 0.28f else 0.24f)
    val wordHighlightFg = if (dimScreen) Color(0xFFFFFFFF) else theme.onBackground

    val progressFraction = safeProgressFraction(
        if (isThisChapterAudio) audioState.currentProgressFraction else 0f
    )
    val clockLabel = if (isThisChapterAudio && audioState.totalDurationSec > 0) {
        "${TtsAudiobookManager.formatMusicClockDuration(audioState.elapsedDurationSec)} / ${TtsAudiobookManager.formatMusicClockDuration(audioState.totalDurationSec)}"
    } else {
        "Cap. ${chapterIndex + 1}/$totalChapters"
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(bgBrush)
            .pointerInput(Unit) {
                detectTapGestures {
                    showHintPulse = true
                }
            }
            .testTag("tts_focus_lock_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar: clock, book metadata, and Focus Lock pill
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = nowClock,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum"
                        ),
                        color = primaryInk.copy(alpha = 0.78f),
                        maxLines = 1
                    )
                    Surface(
                        color = accentColor.copy(alpha = 0.14f),
                        shape = CircleShape,
                        border = BorderStroke(0.8.dp, accentColor.copy(alpha = 0.42f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Lock,
                                contentDescription = "Modo Foco ativo",
                                tint = accentColor,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "Modo Foco",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = accentColor,
                                maxLines = 1
                            )
                        }
                    }
                }
                Text(
                    text = bookTitle,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = primaryInk.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = buildString {
                        append("${chapter.title} • ${chapterIndex + 1}/$totalChapters")
                        focusTextState.modeBadge?.let { badge ->
                            append(" • $badge")
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = mutedInk.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
            }

            // Center: auto-scrolling large highlighted sentence with dimmed previous/next context
            val sentenceScrollState = rememberScrollState()
            var currentTextLayout by remember(chapter.id, sentenceWindow.current) {
                mutableStateOf<TextLayoutResult?>(null)
            }
            var previousBlockHeightPx by remember { mutableIntStateOf(0) }
            var viewportHeightPx by remember { mutableIntStateOf(0) }

            val fadeBaseColor = if (dimScreen) Color(0xFF05070B) else theme.background

            LaunchedEffect(
                sentenceWindow.current,
                sentenceWindow.currentRange,
                audioState.activeWordRange,
                isThisChapterAudio,
                currentTextLayout,
                previousBlockHeightPx,
                viewportHeightPx,
                sentenceScrollState.maxValue
            ) {
                val layout = currentTextLayout ?: return@LaunchedEffect
                if (viewportHeightPx <= 0) return@LaunchedEffect
                val maxScroll = sentenceScrollState.maxValue
                if (maxScroll <= 0) {
                    if (sentenceScrollState.value != 0) sentenceScrollState.scrollTo(0)
                    return@LaunchedEffect
                }
                val textLen = layout.layoutInput.text.length
                val activeWord = focusWordRanges.primaryWordRange
                val targetScroll = if (
                    activeWord != null &&
                    !sentenceWindow.currentRange.isEmpty() &&
                    activeWord.last >= sentenceWindow.currentRange.first &&
                    activeWord.first <= sentenceWindow.currentRange.last &&
                    textLen > 0
                ) {
                    val localStart = (activeWord.first - sentenceWindow.currentRange.first)
                        .coerceIn(0, textLen - 1)
                    val line = layout.getLineForOffset(localStart)
                    val lineCenterY = (layout.getLineTop(line) + layout.getLineBottom(line)) / 2f
                    (previousBlockHeightPx + lineCenterY - viewportHeightPx * 0.45f)
                        .roundToInt()
                        .coerceIn(0, maxScroll)
                } else {
                    (previousBlockHeightPx - (viewportHeightPx * 0.22f))
                        .roundToInt()
                        .coerceIn(0, maxScroll)
                }
                val delta = kotlin.math.abs(targetScroll - sentenceScrollState.value)
                if (delta >= 10) {
                    sentenceScrollState.animateScrollTo(
                        value = targetScroll,
                        animationSpec = tween(durationMillis = if (delta > viewportHeightPx / 2) 380 else 260)
                    )
                }
            }

            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .weight(1f)
                    .padding(vertical = 12.dp)
                    .onSizeChanged { viewportHeightPx = it.height }
            ) {
                val minViewportHeight = maxHeight
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(sentenceScrollState, enabled = false)
                        .heightIn(min = minViewportHeight)
                        .padding(vertical = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .onSizeChanged { previousBlockHeightPx = it.height },
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (sentenceWindow.previous.isNotBlank()) {
                            Text(
                                text = sentenceWindow.previous,
                                style = MaterialTheme.typography.bodyLarge.copy(
                                    fontSize = 16.sp,
                                    lineHeight = 24.sp
                                ),
                                color = mutedInk.copy(alpha = 0.34f),
                                textAlign = TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 8.dp)
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                        }
                    }

                    AnimatedContent(
                        targetState = sentenceWindow.current,
                        transitionSpec = { fadeIn(tween(220)) togetherWith fadeOut(tween(180)) },
                        label = "focusSentenceTransition"
                    ) { displaySentence ->
                        val activePrimaryInk = if (focusWordRanges.isSpeakingTranslatedSnippet) {
                            primaryInk.copy(alpha = 0.56f)
                        } else {
                            primaryInk
                        }
                        val styledText = remember(
                            displaySentence,
                            sentenceWindow.currentRange,
                            focusWordRanges.primaryWordRange,
                            wordHighlightBg,
                            wordHighlightFg,
                            activePrimaryInk
                        ) {
                            buildHighlightedFocusSentence(
                                sentence = displaySentence.ifBlank { chapter.title },
                                sentenceRange = sentenceWindow.currentRange,
                                activeWordRange = focusWordRanges.primaryWordRange,
                                highlightBg = wordHighlightBg,
                                highlightFg = wordHighlightFg,
                                baseColor = activePrimaryInk
                            )
                        }
                        Text(
                            text = styledText,
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontSize = 27.sp,
                                lineHeight = 40.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = activePrimaryInk,
                            textAlign = TextAlign.Center,
                            onTextLayout = { layoutResult ->
                                if (displaySentence == sentenceWindow.current) {
                                    currentTextLayout = layoutResult
                                }
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("tts_focus_current_sentence")
                        )
                    }

                    val translated = focusTextState.secondaryTranslatedText?.takeIf { it.isNotBlank() }
                    if (translated != null) {
                        Spacer(modifier = Modifier.height(14.dp))
                        val transBaseColor = if (focusWordRanges.isSpeakingTranslatedSnippet) {
                            accentColor
                        } else {
                            accentColor.copy(alpha = 0.72f)
                        }
                        val styledTranslated = remember(
                            translated,
                            focusWordRanges.translatedWordRange,
                            wordHighlightBg,
                            wordHighlightFg,
                            transBaseColor
                        ) {
                            buildHighlightedFocusSentence(
                                sentence = translated,
                                sentenceRange = 0 until translated.length,
                                activeWordRange = focusWordRanges.translatedWordRange,
                                highlightBg = wordHighlightBg,
                                highlightFg = wordHighlightFg,
                                baseColor = transBaseColor
                            )
                        }
                        Text(
                            text = styledTranslated,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = if (focusWordRanges.isSpeakingTranslatedSnippet) 20.sp else 16.sp,
                                lineHeight = if (focusWordRanges.isSpeakingTranslatedSnippet) 30.sp else 24.sp,
                                fontWeight = if (focusWordRanges.isSpeakingTranslatedSnippet) FontWeight.SemiBold else FontWeight.Medium
                            ),
                            color = transBaseColor,
                            textAlign = TextAlign.Center,
                            maxLines = 5,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("tts_focus_translated_snippet")
                        )
                    }

                    if (sentenceWindow.next.isNotBlank()) {
                        Spacer(modifier = Modifier.height(22.dp))
                        Text(
                            text = sentenceWindow.next,
                            style = MaterialTheme.typography.bodyLarge.copy(
                                fontSize = 16.sp,
                                lineHeight = 24.sp
                            ),
                            color = mutedInk.copy(alpha = 0.34f),
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 8.dp)
                        )
                    }
                }

                // Soft edge fade gradients when content scrolls vertically
                if (sentenceScrollState.canScrollBackward) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(34.dp)
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(fadeBaseColor, Color.Transparent)
                                )
                            )
                    )
                }
                if (sentenceScrollState.canScrollForward) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(38.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(
                                    listOf(Color.Transparent, fadeBaseColor)
                                )
                            )
                    )
                }
            }

            // Bottom: slim progress indicator, 3 spacious transport controls, and Slide-to-Unlock guard
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 460.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(18.dp)
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(mutedInk.copy(alpha = 0.22f))
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(progressFraction.coerceIn(0f, 1f))
                                .clip(CircleShape)
                                .background(accentColor)
                        )
                    }
                    Text(
                        text = clockLabel,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = mutedInk.copy(alpha = 0.78f),
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        onClick = onSkipPrev,
                        color = Color.White.copy(alpha = if (dimScreen) 0.08f else 0.14f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, mutedInk.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .size(62.dp)
                            .testTag("tts_focus_prev_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = "Frase anterior",
                                tint = primaryInk,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }

                    Surface(
                        onClick = onTogglePlayPause,
                        color = accentColor,
                        contentColor = if (dimScreen) Color(0xFF06090F) else theme.onPrimary,
                        shape = CircleShape,
                        shadowElevation = 8.dp,
                        modifier = Modifier
                            .size(78.dp)
                            .testTag("tts_focus_play_pause_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (isPlaying) "Pausar narração" else "Reproduzir narração",
                                modifier = Modifier.size(38.dp)
                            )
                        }
                    }

                    Surface(
                        onClick = onSkipNext,
                        color = Color.White.copy(alpha = if (dimScreen) 0.08f else 0.14f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, mutedInk.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .size(62.dp)
                            .testTag("tts_focus_next_btn")
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = "Próxima frase",
                                tint = primaryInk,
                                modifier = Modifier.size(30.dp)
                            )
                        }
                    }
                }

                AnimatedVisibility(visible = showHintPulse) {
                    Text(
                        text = "Deslize a barra abaixo para sair do Modo Foco",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = accentColor,
                        textAlign = TextAlign.Center
                    )
                }

                SlideToUnlockBar(
                    accentColor = accentColor,
                    primaryInk = primaryInk,
                    mutedInk = mutedInk,
                    dimScreen = dimScreen,
                    onUnlocked = onUnlock
                )
            }
        }
    }
}

@Composable
private fun SlideToUnlockBar(
    accentColor: Color,
    primaryInk: Color,
    mutedInk: Color,
    dimScreen: Boolean,
    onUnlocked: () -> Unit
) {
    val density = LocalDensity.current
    val thumbSize = 48.dp
    val trackHeight = 56.dp
    val trackPadding = 4.dp

    var rawDragPx by remember { mutableFloatStateOf(0f) }
    var isDragging by remember { mutableStateOf(false) }
    val animatedDragPx by animateFloatAsState(
        targetValue = rawDragPx,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 420f),
        label = "unlockThumbOffset"
    )
    val effectiveDragPx = if (isDragging) rawDragPx else animatedDragPx

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(trackHeight)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = if (dimScreen) 0.07f else 0.14f))
            .semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Desbloquear Modo Foco") {
                        onUnlocked()
                        true
                    }
                )
            }
            .testTag("tts_focus_slide_unlock")
    ) {
        val maxOffsetPx = with(density) { (maxWidth - thumbSize - trackPadding * 2).toPx() }.coerceAtLeast(1f)
        val fraction = (effectiveDragPx / maxOffsetPx).coerceIn(0f, 1f)

        Box(
            modifier = Modifier
                .fillMaxHeight()
                .fillMaxWidth((0.16f + 0.84f * fraction).coerceIn(0f, 1f))
                .background(accentColor.copy(alpha = 0.18f + 0.14f * fraction))
        )

        Text(
            text = "Deslize para desbloquear",
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Medium),
            color = mutedInk.copy(alpha = (1f - fraction * 1.4f).coerceIn(0f, 0.9f)),
            maxLines = 1,
            modifier = Modifier.align(Alignment.Center)
        )

        Surface(
            color = if (fraction > 0.72f) accentColor else Color.White.copy(alpha = if (dimScreen) 0.18f else 0.30f),
            shape = CircleShape,
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.55f)),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = trackPadding)
                .offset { IntOffset(effectiveDragPx.roundToInt(), 0) }
                .size(thumbSize)
                .pointerInput(maxOffsetPx) {
                    detectHorizontalDragGestures(
                        onDragStart = { isDragging = true },
                        onDragCancel = {
                            isDragging = false
                            rawDragPx = 0f
                        },
                        onDragEnd = {
                            isDragging = false
                            if (rawDragPx >= maxOffsetPx * 0.78f) {
                                rawDragPx = maxOffsetPx
                                onUnlocked()
                            } else {
                                rawDragPx = 0f
                            }
                        },
                        onHorizontalDrag = { change, dragAmount ->
                            change.consume()
                            rawDragPx = (rawDragPx + dragAmount).coerceIn(0f, maxOffsetPx)
                        }
                    )
                }
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.LockOpen,
                    contentDescription = "Arraste para desbloquear",
                    tint = if (fraction > 0.72f) Color(0xFF06090F) else primaryInk,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}
