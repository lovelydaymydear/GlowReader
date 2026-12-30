package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.local.ChapterEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.TranslationDisplayMode
import com.example.ui.theme.LocalReaderTheme

@Composable
internal fun BilingualTranslationModeBanner(
    displayMode: TranslationDisplayMode,
    hasTranslatedText: Boolean,
    isStreaming: Boolean,
    targetLang: String,
    onSelectDisplayMode: (TranslationDisplayMode) -> Unit,
    onOpenTranslatorSheet: () -> Unit,
    onClose: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current
    Surface(
        color = theme.primaryContainer.copy(alpha = 0.85f),
        modifier = modifier
            .fillMaxWidth()
            .testTag("translation_mode_banner")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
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
                        Icons.Rounded.Translate,
                        contentDescription = null,
                        tint = theme.onPrimaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    val statusLabel = when {
                        isStreaming && displayMode == TranslationDisplayMode.BILINGUAL ->
                            "Bilíngue ($targetLang • traduzindo...)"
                        isStreaming ->
                            "Traduzindo ($targetLang)..."
                        !hasTranslatedText ->
                            "Sem tradução salva neste capítulo"
                        displayMode == TranslationDisplayMode.BILINGUAL ->
                            "Bilíngue: Original + $targetLang"
                        displayMode == TranslationDisplayMode.TRANSLATED ->
                            "Tradução ($targetLang)"
                        else ->
                            "Original (tradução $targetLang pronta)"
                    }
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = theme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!hasTranslatedText && !isStreaming) {
                    AssistChip(
                        onClick = onOpenTranslatorSheet,
                        label = { Text("Traduzir", maxLines = 1) },
                        modifier = Modifier.testTag("banner_open_translator_chip")
                    )
                }
                if (onClose != null) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("translation_mode_banner_close")
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "Ocultar barra de modos de tradução",
                            tint = theme.onPrimaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
            if (hasTranslatedText || isStreaming) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    TranslationDisplayMode.entries.forEach { mode ->
                        val selected = displayMode == mode
                        FilterChip(
                            selected = selected,
                            onClick = { onSelectDisplayMode(mode) },
                            label = { Text(mode.shortLabel, maxLines = 1) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = theme.primary,
                                selectedLabelColor = theme.onPrimary
                            ),
                            modifier = Modifier.testTag("reader_view_mode_${mode.name.lowercase()}")
                        )
                    }
                }
            }
        }
    }
}

internal fun resolveTranslatedBlockWordRange(
    blockText: String,
    activeSnippet: String?,
    activeSnippetWordRange: IntRange?
): IntRange? {
    if (blockText.isBlank() || activeSnippetWordRange == null) return null
    val snippet = activeSnippet?.takeIf { it.isNotBlank() } ?: return null
    val anchor = blockText.indexOf(snippet)
    if (anchor >= 0) {
        val s = (anchor + activeSnippetWordRange.first).coerceIn(0, blockText.length)
        val e = (anchor + activeSnippetWordRange.last + 1).coerceIn(s, blockText.length)
        return if (e > s) s until e else null
    }
    if (activeSnippetWordRange.first in blockText.indices) {
        val s = activeSnippetWordRange.first.coerceIn(0, blockText.length)
        val e = (activeSnippetWordRange.last + 1).coerceIn(s, blockText.length)
        return if (e > s) s until e else null
    }
    return null
}

@Composable
internal fun BilingualTranslatedBlockCard(
    translatedText: String,
    targetLang: String,
    isSpeakingTranslation: Boolean,
    showLanguageLabel: Boolean,
    preferences: ReaderPreferences,
    activeTranslatedSnippet: String? = null,
    activeTranslatedWordRange: IntRange? = null,
    modifier: Modifier = Modifier
) {
    if (translatedText.isBlank()) return
    val theme = LocalReaderTheme.current
    val scaledSize = (preferences.fontSizeSp * 0.92f).coerceAtLeast(12f)
    val lineHeightSp = scaledSize * preferences.lineHeightMultiplier.coerceIn(1.25f, 1.9f)
    var revealedByTap by remember(translatedText, preferences.languageHideTranslationUntilTap) {
        mutableStateOf(false)
    }
    val isHidden = preferences.languageHideTranslationUntilTap && !revealedByTap && !isSpeakingTranslation

    Surface(
        color = theme.primaryContainer.copy(alpha = if (isSpeakingTranslation) 0.42f else 0.18f),
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(
            width = if (isSpeakingTranslation) 1.2.dp else 0.6.dp,
            color = if (isSpeakingTranslation) {
                theme.primary.copy(alpha = 0.72f)
            } else {
                theme.primary.copy(alpha = 0.24f)
            }
        ),
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (preferences.languageHideTranslationUntilTap) {
                    Modifier.clickable { revealedByTap = !revealedByTap }
                } else {
                    Modifier
                }
            )
            .testTag("bilingual_translated_block")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(IntrinsicSize.Min)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .fillMaxHeight()
                    .background(
                        if (isSpeakingTranslation) theme.primary else theme.primary.copy(alpha = 0.48f)
                    )
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                if (isSpeakingTranslation || showLanguageLabel || preferences.languageHideTranslationUntilTap) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (isSpeakingTranslation) {
                                "Ouvindo tradução • $targetLang"
                            } else {
                                targetLang
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = theme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (preferences.languageHideTranslationUntilTap) {
                            Icon(
                                imageVector = if (isHidden) Icons.Rounded.Visibility else Icons.Rounded.VisibilityOff,
                                contentDescription = if (isHidden) "Mostrar tradução" else "Ocultar tradução",
                                tint = theme.primary.copy(alpha = 0.8f),
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                }
                if (isHidden) {
                    Text(
                        text = "Toque para revelar a tradução",
                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                        color = theme.primary.copy(alpha = 0.78f),
                        modifier = Modifier
                            .padding(vertical = 4.dp)
                            .testTag("bilingual_hidden_translation_hint")
                    )
                } else SelectionContainer {
                    val resolvedRange = remember(
                        isSpeakingTranslation,
                        translatedText,
                        activeTranslatedSnippet,
                        activeTranslatedWordRange
                    ) {
                        if (isSpeakingTranslation) {
                            resolveTranslatedBlockWordRange(
                                blockText = translatedText,
                                activeSnippet = activeTranslatedSnippet,
                                activeSnippetWordRange = activeTranslatedWordRange
                            )
                        } else null
                    }
                    val renderedText = remember(translatedText, resolvedRange, theme.primary, theme.onPrimary) {
                        if (resolvedRange == null) {
                            AnnotatedString(translatedText)
                        } else {
                            buildAnnotatedString {
                                append(translatedText)
                                addStyle(
                                    style = SpanStyle(
                                        background = theme.primary.copy(alpha = 0.28f),
                                        color = theme.onSurface,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    start = resolvedRange.first,
                                    end = (resolvedRange.last + 1).coerceAtMost(translatedText.length)
                                )
                            }
                        }
                    }
                    Text(
                        text = renderedText,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = preferences.fontOption.fontFamily,
                            fontSize = scaledSize.sp,
                            lineHeight = lineHeightSp.sp,
                            letterSpacing = preferences.letterSpacingSp.sp,
                            fontWeight = if (isSpeakingTranslation) FontWeight.Medium else FontWeight.Normal,
                            textAlign = preferences.textAlign.composeAlign
                        ),
                        color = theme.onSurface.copy(alpha = if (isSpeakingTranslation) 1f else 0.88f)
                    )
                }
            }
        }
    }
}

@Composable
internal fun PdfTranslationCompanionPane(
    chapter: ChapterEntity,
    displayMode: TranslationDisplayMode,
    translatedText: String,
    activeSegmentRange: IntRange?,
    activeBilingualPhase: String?,
    preferences: ReaderPreferences,
    modifier: Modifier = Modifier
) {
    if (displayMode == TranslationDisplayMode.ORIGINAL || translatedText.isBlank()) return
    val theme = LocalReaderTheme.current
    var expanded by remember(chapter.id) { mutableStateOf(true) }
    val targetLang = chapter.translatedLanguage?.takeIf { it.isNotBlank() } ?: preferences.translationTargetLang

    Surface(
        color = theme.surface.copy(alpha = 0.96f),
        border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .testTag("pdf_translation_companion_pane")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 4.dp),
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
                        tint = theme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = if (displayMode == TranslationDisplayMode.BILINGUAL) {
                            "Bilíngue da página • Original + $targetLang"
                        } else {
                            "Tradução da página ($targetLang)"
                        },
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = theme.onSurface
                    )
                }
                IconButton(
                    onClick = { expanded = !expanded },
                    modifier = Modifier.testTag("pdf_translation_pane_toggle")
                ) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
                        contentDescription = if (expanded) "Recolher painel de tradução" else "Expandir painel de tradução"
                    )
                }
            }
            if (expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 120.dp, max = 230.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (displayMode == TranslationDisplayMode.BILINGUAL) {
                        val pairs = remember(chapter.id, chapter.contentText, translatedText) {
                            alignBilingualParagraphs(chapter.contentText, translatedText)
                        }
                        if (pairs.isEmpty()) {
                            Text(
                                text = translatedText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = theme.onSurface
                            )
                        } else {
                            pairs.forEachIndexed { idx, pair ->
                                val isActivePair = activeSegmentRange != null &&
                                    activeSegmentRange.first < pair.originalEndOffset &&
                                    activeSegmentRange.last >= pair.originalStartOffset
                                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    SelectionContainer {
                                        Text(
                                            text = pair.originalText,
                                            style = MaterialTheme.typography.bodyMedium.copy(
                                                fontWeight = if (isActivePair && activeBilingualPhase != "TRANSLATION") {
                                                    FontWeight.SemiBold
                                                } else {
                                                    FontWeight.Normal
                                                }
                                            ),
                                            color = theme.onSurface,
                                            modifier = if (isActivePair && activeBilingualPhase != "TRANSLATION") {
                                                Modifier
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(theme.primary.copy(alpha = 0.14f))
                                                    .padding(horizontal = 6.dp, vertical = 3.dp)
                                            } else {
                                                Modifier
                                            }
                                        )
                                    }
                                    BilingualTranslatedBlockCard(
                                        translatedText = pair.translatedText,
                                        targetLang = targetLang,
                                        isSpeakingTranslation = isActivePair && activeBilingualPhase == "TRANSLATION",
                                        showLanguageLabel = idx == 0,
                                        preferences = preferences
                                    )
                                }
                            }
                        }
                    } else {
                        SelectionContainer {
                            Text(
                                text = translatedText,
                                style = MaterialTheme.typography.bodyMedium,
                                color = theme.onSurface
                            )
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                }
            }
        }
    }
}
