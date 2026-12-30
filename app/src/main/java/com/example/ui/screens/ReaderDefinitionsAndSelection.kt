package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.FormatAlignLeft
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatAlignCenter
import androidx.compose.material.icons.rounded.FormatAlignJustify
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.KeyboardDoubleArrowDown
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.ViewDay
import androidx.compose.material.icons.rounded.ViewStream
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.data.local.AudioNarrationMode
import com.example.data.local.ChapterEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.ReaderLayoutStyle
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderReadingMode
import com.example.data.local.ReaderTextAlign
import com.example.data.remote.DictionaryLookupResult
import com.example.engine.AudioExportEngine
import com.example.engine.AudioPlaybackUiState
import com.example.engine.OfflineAudioMeta
import com.example.engine.OfflineAudioMetadataStore
import com.example.engine.SleepTimerMode
import com.example.engine.SleepTimerUiState
import com.example.ui.AiTaskState
import com.example.ui.BatchDownloadState
import com.example.ui.components.HighlightColorAndMixerCard
import com.example.ui.components.LayoutThemePickerSection
import com.example.ui.components.icon
import com.example.ui.sheets.PronunciationRulesEditorDialog
import com.example.ui.sheets.SleepTimerSheet
import com.example.ui.theme.AccentColorOption
import com.example.ui.theme.AppBrandIconStyle
import com.example.ui.theme.AppIconPack
import com.example.ui.theme.AppTabPosition
import com.example.ui.theme.CustomHighlightColor
import com.example.ui.theme.HighlightInkColor
import com.example.ui.theme.HighlightMarkStyle
import com.example.ui.theme.LocalOuterChromeInsets
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.ReaderFontOption
import com.example.ui.theme.ReaderThemeMode
import com.example.ui.theme.deriveBookCoverAccents
import com.example.ui.theme.deriveBookCoverPalette
import com.example.ui.theme.safeProgressFraction
import com.example.ui.theme.safeProgressPercent
import com.example.ui.theme.safeRoundToInt
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

enum class SelectionScopeMode(val label: String) {
    WORD("Palavra"),
    SENTENCE("Frase"),
    PARAGRAPH("Parágrafo")
}

@Composable
fun InReaderSelectionPanel(
    selectedText: String,
    contextSentence: String,
    scopeMode: SelectionScopeMode,
    initialShowDictionary: Boolean = false,
    overlappingHighlights: List<HighlightEntity> = emptyList(),
    defaultMarkStyle: HighlightMarkStyle = HighlightMarkStyle.FILL,
    customColors: List<CustomHighlightColor> = emptyList(),
    markStyleForId: (String) -> HighlightMarkStyle = { HighlightMarkStyle.FILL },
    dictionaryState: AiTaskState<DictionaryLookupResult>,
    preferredDictionarySource: String = "AUTO",
    onChangeScope: (SelectionScopeMode) -> Unit,
    onExpandWordDelta: (Int) -> Unit,
    onLookupDictionary: () -> Unit,
    onLookupDictionaryWithSource: (String) -> Unit = { onLookupDictionary() },
    onTranslateSelection: () -> Unit = {},
    onSearchInBook: () -> Unit,
    onGoogleSearch: () -> Unit = {},
    onListenFromHere: () -> Unit,
    onRepeatParagraphHere: () -> Unit = {},
    onSaveToVocab: (() -> Unit)? = null,
    onExplainGrammar: (() -> Unit)? = null,
    onEditPronunciation: () -> Unit = {},
    onEditSelectedText: () -> Unit = {},
    onSkipWordForTts: () -> Unit = {},
    onRemoveSelectedText: () -> Unit = {},
    onCopySelectedText: () -> Unit = {},
    onListenNoteText: (title: String, text: String) -> Unit = { _, _ -> },
    onAddBookmarkHere: () -> Unit,
    onSaveHighlight: (note: String, colorKey: String, markStyle: HighlightMarkStyle) -> Unit,
    onUpdateHighlight: ((highlightId: String, note: String, colorKey: String, markStyle: HighlightMarkStyle) -> Unit)? = null,
    onRemoveHighlights: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val context = LocalContext.current
    val existingFirst = overlappingHighlights.firstOrNull()
    var selectedMarkStyle by remember(selectedText, existingFirst?.id, defaultMarkStyle) {
        mutableStateOf(existingFirst?.let { markStyleForId(it.id) } ?: defaultMarkStyle)
    }
    var selectedColorKey by remember(selectedText, existingFirst?.id) {
        mutableStateOf(existingFirst?.colorKey ?: HighlightInkColor.AMBER.key)
    }
    var showNoteBox by remember(existingFirst?.id) { mutableStateOf(existingFirst?.noteText?.isNotBlank() == true) }
    var noteText by remember(existingFirst?.id) { mutableStateOf(existingFirst?.noteText.orEmpty()) }
    var showDictionaryInline by remember(selectedText, initialShowDictionary) {
        mutableStateOf(initialShowDictionary)
    }
    val activeColorKeys = remember(overlappingHighlights) {
        overlappingHighlights.map { it.colorKey.uppercase() }.toSet()
    }

    Surface(
        color = theme.glassSurfaceStrong,
        tonalElevation = 8.dp,
        shadowElevation = 14.dp,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        border = BorderStroke(1.2.dp, theme.glowPrimary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("in_reader_selection_panel")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 500.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header: Selected text & close button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Seleção no Leitor",
                        style = MaterialTheme.typography.labelMedium,
                        color = theme.primary
                    )
                    Text(
                        text = "\"$selectedText\"",
                        style = MaterialTheme.typography.titleMedium,
                        color = theme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = "Fechar seleção")
                }
            }

            // Expand selection scope chips (Palavra | Frase | Parágrafo | +1 palavra)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectionScopeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = scopeMode == mode,
                        onClick = { onChangeScope(mode) },
                        label = { Text(mode.label) }
                    )
                }
                AssistChip(
                    onClick = { onExpandWordDelta(-1) },
                    label = { Text("-1 palavra") }
                )
                AssistChip(
                    onClick = { onExpandWordDelta(1) },
                    label = { Text("+1 palavra") }
                )
            }

            // Markup Styles (Pintar, Sublinhar, Duplo, Ondulado, Rasurar, Contorno)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HighlightMarkStyle.entries.forEach { style ->
                    FilterChip(
                        selected = selectedMarkStyle == style,
                        onClick = { selectedMarkStyle = style },
                        leadingIcon = {
                            Icon(style.icon(), contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(style.shortLabelPt) },
                        modifier = Modifier.testTag("inline_style_${style.name}")
                    )
                }
            }

            // Vivid Preset Colors + Custom Mixed Colors (with X to remove active highlight!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                HighlightInkColor.entries.forEach { ink ->
                    val isSel = selectedColorKey.equals(ink.key, ignoreCase = true)
                    val isUsedHere = ink.key.uppercase() in activeColorKeys
                    val iconTint = if (ink.swatch.luminance() > 0.5f) Color(0xFF10131A) else Color.White
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(ink.swatch)
                            .border(
                                width = if (isSel || isUsedHere) 2.5.dp else 1.dp,
                                color = if (isUsedHere) MaterialTheme.colorScheme.error else if (isSel) theme.onBackground else Color.White.copy(alpha = 0.55f),
                                shape = CircleShape
                            )
                            .clickable {
                                if (isUsedHere) {
                                    onRemoveHighlights()
                                    onDismiss()
                                } else {
                                    selectedColorKey = ink.key
                                }
                            }
                            .testTag("inline_color_${ink.key}"),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            isUsedHere -> Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Remover ${ink.labelPt}",
                                tint = iconTint,
                                modifier = Modifier.size(18.dp)
                            )
                            isSel -> Icon(
                                Icons.Rounded.Check,
                                contentDescription = ink.labelPt,
                                tint = iconTint,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                customColors.forEach { custom ->
                    val isSel = selectedColorKey.equals(custom.colorKey, ignoreCase = true)
                    val isUsedHere = custom.colorKey.uppercase() in activeColorKeys
                    val iconTint = if (custom.swatch.luminance() > 0.5f) Color(0xFF10131A) else Color.White
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(custom.swatch)
                            .border(
                                width = if (isSel || isUsedHere) 2.5.dp else 1.dp,
                                color = if (isUsedHere) MaterialTheme.colorScheme.error else if (isSel) theme.onBackground else Color.White.copy(alpha = 0.55f),
                                shape = CircleShape
                            )
                            .clickable {
                                if (isUsedHere) {
                                    onRemoveHighlights()
                                    onDismiss()
                                } else {
                                    selectedColorKey = custom.colorKey
                                }
                            }
                            .testTag("inline_custom_color_${custom.id}"),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            isUsedHere -> Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Remover ${custom.name}",
                                tint = iconTint,
                                modifier = Modifier.size(18.dp)
                            )
                            isSel -> Icon(
                                Icons.Rounded.Check,
                                contentDescription = custom.name,
                                tint = iconTint,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                val canUpdateSingle = existingFirst != null && overlappingHighlights.size == 1 && onUpdateHighlight != null
                Button(
                    onClick = {
                        if (canUpdateSingle) {
                            onUpdateHighlight!!.invoke(existingFirst!!.id, noteText, selectedColorKey, selectedMarkStyle)
                        } else {
                            onSaveHighlight(noteText, selectedColorKey, selectedMarkStyle)
                        }
                        onDismiss()
                    },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("inline_apply_highlight")
                ) {
                    Text(
                        text = if (canUpdateSingle) {
                            "Atualizar ${selectedMarkStyle.shortLabelPt}"
                        } else {
                            "Aplicar ${selectedMarkStyle.shortLabelPt}"
                        },
                        maxLines = 1
                    )
                }
                if (overlappingHighlights.isNotEmpty()) {
                    OutlinedButton(
                        onClick = {
                            onRemoveHighlights()
                            onDismiss()
                        },
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.7f)),
                        modifier = Modifier.testTag("inline_remove_highlight")
                    ) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Remover", color = MaterialTheme.colorScheme.error)
                    }
                }
                OutlinedButton(
                    onClick = { showNoteBox = !showNoteBox },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(if (showNoteBox) "Sem nota" else "+ Nota")
                }
            }

            AnimatedVisibility(visible = showNoteBox) {
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text("Anotação sobre este trecho") },
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Action strip 1: Tradução, Dicionário, Ouvir e Pesquisa
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = {
                        showDictionaryInline = true
                        onTranslateSelection()
                    },
                    leadingIcon = { Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Traduzir") },
                    modifier = Modifier.testTag("inline_translate_button")
                )
                AssistChip(
                    onClick = {
                        showDictionaryInline = true
                        onLookupDictionary()
                    },
                    leadingIcon = { Icon(Icons.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Dicionário") },
                    modifier = Modifier.testTag("inline_dictionary_button")
                )
                AssistChip(
                    onClick = {
                        onListenFromHere()
                        onDismiss()
                    },
                    leadingIcon = { Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Ouvir daqui") },
                    modifier = Modifier.testTag("inline_listen_from_here_button")
                )
                AssistChip(
                    onClick = {
                        onRepeatParagraphHere()
                        onDismiss()
                    },
                    leadingIcon = { Icon(Icons.Rounded.Repeat, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Repetir §") },
                    modifier = Modifier.testTag("inline_repeat_paragraph_button")
                )
                if (onSaveToVocab != null) {
                    AssistChip(
                        onClick = {
                            onSaveToVocab()
                            onDismiss()
                        },
                        leadingIcon = { Icon(Icons.Rounded.School, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Vocabulário") },
                        modifier = Modifier.testTag("inline_save_vocab_button")
                    )
                }
                if (onExplainGrammar != null) {
                    AssistChip(
                        onClick = {
                            onExplainGrammar()
                            onDismiss()
                        },
                        leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Explicar") },
                        modifier = Modifier.testTag("inline_explain_grammar_button")
                    )
                }
                AssistChip(
                    onClick = onSearchInBook,
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("No livro") },
                    modifier = Modifier.testTag("inline_search_button")
                )
                AssistChip(
                    onClick = onGoogleSearch,
                    leadingIcon = { Icon(Icons.Rounded.Public, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Google") },
                    modifier = Modifier.testTag("inline_google_search_button")
                )
                val savedNoteHl = overlappingHighlights.firstOrNull { it.noteText.isNotBlank() }
                if (savedNoteHl != null) {
                    AssistChip(
                        onClick = {
                            onListenNoteText("Nota do trecho", savedNoteHl.noteText)
                            onDismiss()
                        },
                        leadingIcon = { Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        label = { Text("Ouvir nota") },
                        modifier = Modifier.testTag("inline_listen_note_button")
                    )
                }
            }

            // Action strip 2: Editar, Remover, Pular palavra, Pronúncia, Copiar, Marcar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = onEditSelectedText,
                    leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Editar") },
                    modifier = Modifier.testTag("inline_edit_text_button")
                )
                AssistChip(
                    onClick = onRemoveSelectedText,
                    leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Remover") },
                    modifier = Modifier.testTag("inline_remove_text_button")
                )
                AssistChip(
                    onClick = {
                        onSkipWordForTts()
                        onDismiss()
                    },
                    leadingIcon = { Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Pular ao ler") },
                    modifier = Modifier.testTag("inline_skip_word_button")
                )
                AssistChip(
                    onClick = onEditPronunciation,
                    leadingIcon = { Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Pronúncia") },
                    modifier = Modifier.testTag("inline_pronunciation_button")
                )
                AssistChip(
                    onClick = onCopySelectedText,
                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Copiar") },
                    modifier = Modifier.testTag("inline_copy_button")
                )
                AssistChip(
                    onClick = {
                        onAddBookmarkHere()
                        onDismiss()
                    },
                    leadingIcon = { Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    label = { Text("Marcar página") }
                )
            }

            // Inline Dictionary Result inside the reader itself
            AnimatedVisibility(visible = showDictionaryInline) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = theme.background),
                    border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.35f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("inline_dictionary_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = theme.primary, modifier = Modifier.size(16.dp))
                                Text("Dicionário no Leitor", style = MaterialTheme.typography.labelLarge, color = theme.primary)
                            }
                            TextButton(onClick = { showDictionaryInline = false }) {
                                Text("Fechar")
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "AUTO" to "Padrão",
                                "DICIO" to "Dicio",
                                "PRIBERAM" to "Priberam",
                                "WIKTIONARY" to "Wikcionário",
                                "AI" to "IA"
                            ).forEach { (srcKey, srcLabel) ->
                                FilterChip(
                                    selected = preferredDictionarySource == srcKey,
                                    onClick = { onLookupDictionaryWithSource(srcKey) },
                                    label = { Text(srcLabel, style = MaterialTheme.typography.labelSmall) }
                                )
                            }
                        }

                        when (dictionaryState) {
                            is AiTaskState.Loading -> {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Text("Buscando definição e tradução contextual...", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                            is AiTaskState.Success -> {
                                val d = dictionaryState.data
                                Text(
                                    text = "${d.term} (${d.partOfSpeech})",
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                )
                                if (d.translation.isNotBlank()) {
                                    Text(
                                        text = "Tradução: ${d.translation}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = theme.primary
                                    )
                                }
                                Text(d.definitionPt, style = MaterialTheme.typography.bodyMedium)
                                if (d.contextMeaning.isNotBlank()) {
                                    Text(
                                        text = "No contexto: ${d.contextMeaning}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = theme.onSurfaceVariant
                                    )
                                }
                                if (d.exampleSentence.isNotBlank()) {
                                    Text("Ex.: ${d.exampleSentence}", style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            is AiTaskState.Error -> {
                                Text(
                                    text = dictionaryState.message,
                                    color = MaterialTheme.colorScheme.error,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            }
                            else -> {}
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://www.dicio.com.br/pesquisa.php?q=${Uri.encode(selectedText)}"))
                                        )
                                    }
                                },
                                leadingIcon = { Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                label = { Text("Dicio") }
                            )
                            AssistChip(
                                onClick = {
                                    runCatching {
                                        context.startActivity(
                                            Intent(Intent.ACTION_VIEW, Uri.parse("https://translate.google.com/?sl=auto&tl=pt&text=${Uri.encode(selectedText)}"))
                                        )
                                    }
                                },
                                leadingIcon = { Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                label = { Text("Tradutor") }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ReaderDefinitionsTab(
    preferences: ReaderPreferences,
    audioState: AudioPlaybackUiState,
    activeBookCoverHex: String? = null,
    sleepTimerState: SleepTimerUiState = SleepTimerUiState(),
    isAutoScrolling: Boolean,
    onToggleAutoScroll: (Boolean) -> Unit,
    onAutoScrollSpeedChange: (Float) -> Unit,
    onReadingModeChange: (ReaderReadingMode) -> Unit,
    onReaderLayoutStyleChange: (ReaderLayoutStyle) -> Unit,
    onAppTabPositionChange: (AppTabPosition) -> Unit = {},
    onAppIconPackChange: (AppIconPack) -> Unit = {},
    onAppBrandIconStyleChange: (AppBrandIconStyle) -> Unit = {},
    onAutoHideTabsOnReadChange: (Boolean) -> Unit,
    onTapWordQuickMenuChange: (Boolean) -> Unit,
    onShowPageFrameChange: (Boolean) -> Unit,
    onKeepScreenOnWhileReadingChange: (Boolean) -> Unit = {},
    onTextAlignChange: (ReaderTextAlign) -> Unit,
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
    onBoldTextChange: (Boolean) -> Unit,
    onHyphenationChange: (Boolean) -> Unit = {},
    onAudioNarrationModeChange: (AudioNarrationMode) -> Unit,
    onTranslationLangChange: (String) -> Unit,
    translationVoiceActions: com.example.ui.sheets.TranslationVoiceActions = com.example.ui.sheets.TranslationVoiceActions(),
    onSwitchTtsEngine: (String) -> Unit,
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
    onOpenBatchDownloadSheet: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val context = LocalContext.current
    val languages = listOf("Português", "Inglês", "Espanhol", "Francês", "Alemão", "Italiano")
    var showPronunciationDialog by remember { mutableStateOf(false) }
    var showSleepTimerSheet by remember { mutableStateOf(false) }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        onTtsNotificationChange(granted)
    }

    val navBottomPad = if (!LocalOuterChromeInsets.current.hasOuterBottomBar) {
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    } else 0.dp

    LazyColumn(
        modifier = Modifier
            .fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, top = 16.dp, end = 16.dp, bottom = 16.dp + navBottomPad),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 0. Modo de Leitura (Por Capítulo vs Vertical Contínuo) & Estilo de Layout do Leitor
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = theme.glassSurface, contentColor = theme.onSurface),
                border = BorderStroke(1.dp, theme.glassBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.ViewStream, contentDescription = null, tint = theme.primary)
                        Text("Fluxo de Leitura & Layout", style = MaterialTheme.typography.titleMedium)
                    }

                    Text("Modo de leitura do livro", style = MaterialTheme.typography.labelLarge)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ReaderReadingMode.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                selected = preferences.readingMode == mode,
                                onClick = { onReadingModeChange(mode) },
                                shape = SegmentedButtonDefaults.itemShape(idx, ReaderReadingMode.entries.size),
                                icon = {
                                    Icon(
                                        if (mode == ReaderReadingMode.BY_CHAPTER) Icons.Rounded.ViewDay
                                        else Icons.Rounded.ViewStream,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                },
                                modifier = Modifier.testTag("reading_mode_${mode.name}")
                            ) {
                                Text(mode.labelPt, maxLines = 1)
                            }
                        }
                    }
                    Text(
                        text = preferences.readingMode.descriptionPt,
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant
                    )

                    HorizontalDivider(color = theme.outline.copy(alpha = 0.2f))

                    LayoutThemePickerSection(
                        selectedLayoutStyle = preferences.readerLayoutStyle,
                        selectedTabPosition = preferences.appTabPosition,
                        selectedIconPack = preferences.appIconPack,
                        selectedBrandIconStyle = preferences.appBrandIconStyle,
                        onSelectLayoutStyle = onReaderLayoutStyleChange,
                        onSelectTabPosition = onAppTabPositionChange,
                        onSelectIconPack = onAppIconPackChange,
                        onSelectBrandIconStyle = onAppBrandIconStyleChange
                    )

                    HorizontalDivider(color = theme.outline.copy(alpha = 0.2f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Modo imersivo ao ler o livro", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "Esconde cabeçalho e controles ao ler; toque no texto para mostrar",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.autoHideTabsOnRead,
                            onCheckedChange = onAutoHideTabsOnReadChange,
                            modifier = Modifier.testTag("switch_auto_hide_tabs")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Menu rápido ao tocar na palavra", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "Se desligado, evita abrir cores por erro; segurar continua selecionando",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.tapWordQuickMenuEnabled,
                            onCheckedChange = onTapWordQuickMenuChange,
                            modifier = Modifier.testTag("switch_tap_word_menu")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Moldura ao redor da página", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "Exibe ou remove o quadrado/cartão ao redor de cada capítulo",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.showPageFrame,
                            onCheckedChange = onShowPageFrameChange,
                            modifier = Modifier.testTag("switch_show_page_frame")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Manter tela ligada enquanto lê", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "Evita que o ecrã apague automaticamente durante a leitura do livro",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.keepScreenOnWhileReading,
                            onCheckedChange = onKeepScreenOnWhileReadingChange,
                            modifier = Modifier.testTag("def_switch_keep_screen_on")
                        )
                    }
                }
            }
        }

        // 1. Edição e Formatação de Texto (Justificar, Tamanho, Espaçamentos, Margens)
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = theme.glassSurface, contentColor = theme.onSurface),
                border = BorderStroke(1.dp, theme.glassBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.TextFields, contentDescription = null, tint = theme.primary)
                        Text("Edição & Formatação do Texto", style = MaterialTheme.typography.titleMedium)
                    }

                    Text("Alinhamento", style = MaterialTheme.typography.labelLarge)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        ReaderTextAlign.entries.forEachIndexed { idx, alignOpt ->
                            val icon = when (alignOpt) {
                                ReaderTextAlign.START -> Icons.AutoMirrored.Rounded.FormatAlignLeft
                                ReaderTextAlign.JUSTIFY -> Icons.Rounded.FormatAlignJustify
                                ReaderTextAlign.CENTER -> Icons.Rounded.FormatAlignCenter
                            }
                            SegmentedButton(
                                selected = preferences.textAlign == alignOpt,
                                onClick = { onTextAlignChange(alignOpt) },
                                shape = SegmentedButtonDefaults.itemShape(idx, ReaderTextAlign.entries.size),
                                icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                modifier = Modifier.testTag("align_${alignOpt.name}")
                            ) {
                                Text(alignOpt.labelPt, maxLines = 1)
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Tamanho do texto: ${preferences.fontSizeSp.safeRoundToInt(18)} sp",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            OutlinedButton(
                                onClick = { onFontSizeChange((preferences.fontSizeSp - 1f).coerceAtLeast(13f)) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Rounded.Remove, contentDescription = "Diminuir fonte", tint = theme.primary, modifier = Modifier.size(16.dp))
                            }
                            OutlinedButton(
                                onClick = { onFontSizeChange((preferences.fontSizeSp + 1f).coerceAtMost(30f)) },
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Aumentar fonte", tint = theme.primary, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                    Slider(
                        value = preferences.fontSizeSp,
                        onValueChange = onFontSizeChange,
                        valueRange = 13f..30f
                    )

                    Text(
                        text = "Espaçamento entre linhas: ${String.format("%.2fx", preferences.lineHeightMultiplier)}",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Slider(
                        value = preferences.lineHeightMultiplier,
                        onValueChange = onLineHeightChange,
                        valueRange = 1.2f..2.2f
                    )

                    Text(
                        text = "Espaçamento entre letras: ${String.format("%.1f sp", preferences.letterSpacingSp)}",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Slider(
                        value = preferences.letterSpacingSp,
                        onValueChange = onLetterSpacingChange,
                        valueRange = -0.5f..2.5f
                    )

                    Text(
                        text = "Espaçamento entre parágrafos: ${preferences.paragraphSpacingDp.safeRoundToInt(14)} dp",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Slider(
                        value = preferences.paragraphSpacingDp,
                        onValueChange = onParagraphSpacingChange,
                        valueRange = 2f..48f,
                        modifier = Modifier.testTag("def_slider_paragraph_spacing")
                    )

                    Surface(
                        color = theme.background.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(0.6.dp, theme.outline.copy(alpha = 0.25f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            verticalArrangement = Arrangement.spacedBy(preferences.paragraphSpacingDp.coerceIn(2f, 48f).dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Text(
                                text = "Prévia rápida: o espaçamento entre parágrafos ajusta em tempo real.",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = preferences.fontOption.fontFamily,
                                    textAlign = preferences.textAlign.composeAlign
                                ),
                                color = theme.onBackground
                            )
                            Text(
                                text = "Segundo parágrafo de demonstração no leitor.",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = preferences.fontOption.fontFamily,
                                    textAlign = preferences.textAlign.composeAlign
                                ),
                                color = theme.onBackground.copy(alpha = 0.82f)
                            )
                        }
                    }

                    Text(
                        text = "Margens laterais: ${preferences.horizontalPaddingDp.safeRoundToInt(22)} dp",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Slider(
                        value = preferences.horizontalPaddingDp,
                        onValueChange = onHorizontalPaddingChange,
                        valueRange = 12f..44f
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Peso mais firme (Seminegrito)", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "Melhora o contraste para leitura prolongada",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.isBoldText,
                            onCheckedChange = onBoldTextChange
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Hifenização automática", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "Quebra palavras longas com hífen no fim da linha",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.hyphenationEnabled,
                            onCheckedChange = onHyphenationChange,
                            modifier = Modifier.testTag("toggle_hyphenation_switch")
                        )
                    }
                }
            }
        }

        // 2. Autoscroll
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = theme.glassSurface, contentColor = theme.onSurface),
                border = BorderStroke(1.dp, theme.glassBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Rounded.KeyboardDoubleArrowDown, contentDescription = null, tint = theme.primary)
                            Column {
                                Text("Rolagem Automática (Autoscroll)", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    "Desliza o texto continuamente no ritmo escolhido",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = theme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = isAutoScrolling,
                            onCheckedChange = onToggleAutoScroll,
                            modifier = Modifier.testTag("autoscroll_switch")
                        )
                    }

                    Text(
                        text = "Velocidade do Autoscroll: ${String.format("%.1fx", preferences.autoScrollSpeed)}",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Slider(
                        value = preferences.autoScrollSpeed,
                        onValueChange = onAutoScrollSpeedChange,
                        valueRange = 0.4f..3.0f
                    )
                }
            }
        }

        // 3. Fontes, Temas (Natureza, Gótica, Aurora...) & Cores Glow
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = theme.glassSurface, contentColor = theme.onSurface),
                border = BorderStroke(1.dp, theme.glassBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.Palette, contentDescription = null, tint = theme.primary)
                        Text("Fontes (${ReaderFontOption.entries.size}), Temas & Cores Glow", style = MaterialTheme.typography.titleMedium)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReaderFontOption.entries.forEach { fontOpt ->
                            val selected = preferences.fontOption == fontOpt
                            Surface(
                                color = if (selected) theme.primaryContainer else theme.background.copy(alpha = 0.7f),
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) theme.primary else theme.glassBorder
                                ),
                                modifier = Modifier
                                    .width(136.dp)
                                    .clickable { onSelectFont(fontOpt) }
                            ) {
                                Column(modifier = Modifier.padding(10.dp)) {
                                    Text(
                                        text = "Aa Bb",
                                        style = MaterialTheme.typography.titleMedium.copy(fontFamily = fontOpt.fontFamily)
                                    )
                                    Text(text = fontOpt.displayName, style = MaterialTheme.typography.labelLarge, maxLines = 1)
                                    Text(text = fontOpt.styleTag, style = MaterialTheme.typography.labelSmall, color = theme.onSurfaceVariant, maxLines = 1)
                                }
                            }
                        }
                    }

                    Text("Temas (Natureza, Gótica, Neon & Clássicos)", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ReaderThemeMode.entries.forEach { mode ->
                            val selected = preferences.themeMode == mode
                            val dyn = if (mode.isBookCoverDynamic) {
                                deriveBookCoverPalette(mode, activeBookCoverHex)
                            } else null
                            val cardBg = dyn?.background ?: mode.background
                            val cardGlow = dyn?.glowPrimary ?: mode.glowPrimary
                            val cardOutline = dyn?.outline ?: mode.outline
                            val cardOnBg = dyn?.onBackground ?: mode.onBackground
                            Surface(
                                color = cardBg,
                                shape = RoundedCornerShape(14.dp),
                                border = BorderStroke(
                                    width = if (selected) 2.5.dp else 1.dp,
                                    color = if (selected) cardGlow else cardOutline
                                ),
                                modifier = Modifier
                                    .clickable { onSelectTheme(mode) }
                                    .testTag("def_theme_${mode.name}")
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(13.dp)
                                            .clip(CircleShape)
                                            .background(cardGlow)
                                    )
                                    Text(mode.displayName, style = MaterialTheme.typography.labelMedium, color = cardOnBg)
                                }
                            }
                        }
                    }

                    Text("Cor de destaque e brilho (Glow)", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AccentColorOption.entries.forEach { accent ->
                            val selected = preferences.accentColor == accent
                            val swatchColor = when (accent) {
                                AccentColorOption.BOOK_COVER -> deriveBookCoverAccents(activeBookCoverHex, theme.isDark).first
                                AccentColorOption.THEME_DEFAULT -> if (preferences.themeMode.isBookCoverDynamic) {
                                    deriveBookCoverAccents(activeBookCoverHex, preferences.themeMode.isDark).first
                                } else {
                                    preferences.themeMode.primary
                                }
                                else -> accent.primaryOverride ?: preferences.themeMode.primary
                            }
                            Surface(
                                onClick = { onSelectAccentColor(accent) },
                                color = if (selected) theme.primaryContainer else theme.surfaceVariant.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) swatchColor else theme.glassBorder
                                )
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(14.dp)
                                            .clip(CircleShape)
                                            .background(swatchColor)
                                    )
                                    Text(accent.displayName, style = MaterialTheme.typography.labelMedium)
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3.5. Cores Vivas, Estilos & Misturador
        item {
            HighlightColorAndMixerCard(
                defaultStyle = preferences.defaultHighlightStyle,
                highlightOpacity = preferences.highlightOpacity,
                customColors = preferences.customHighlightColors,
                onDefaultStyleChange = onDefaultHighlightStyleChange,
                onHighlightOpacityChange = onHighlightOpacityChange,
                onAddCustomColor = onAddCustomHighlightColor,
                onRemoveCustomColor = onRemoveCustomHighlightColor
            )
        }

        // 4. Narração TTS (Original / Tradução / Ambos) + Downloads Offline
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = theme.glassSurface, contentColor = theme.onSurface),
                border = BorderStroke(1.dp, theme.glassBorder)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = theme.primary)
                        Text("Narração, Tradução & Áudio Offline", style = MaterialTheme.typography.titleMedium)
                    }

                    Text("O que o leitor deve narrar em voz alta:", style = MaterialTheme.typography.labelLarge)
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        AudioNarrationMode.entries.forEachIndexed { idx, mode ->
                            SegmentedButton(
                                selected = preferences.audioNarrationMode == mode,
                                onClick = { onAudioNarrationModeChange(mode) },
                                shape = SegmentedButtonDefaults.itemShape(idx, AudioNarrationMode.entries.size),
                                modifier = Modifier.testTag("narration_mode_${mode.name}")
                            ) {
                                Text(mode.shortLabel, maxLines = 1)
                            }
                        }
                    }
                    Text(
                        text = when (preferences.audioNarrationMode) {
                            AudioNarrationMode.ORIGINAL -> "Lê apenas o texto original do capítulo."
                            AudioNarrationMode.TRANSLATION -> "Traduz automaticamente (se necessário) e narra o texto traduzido."
                            AudioNarrationMode.BOTH -> "Alterna frase por frase: lê o trecho original seguido da tradução."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant
                    )

                    Text("Idioma da tradução (${preferences.translationTargetLang}):", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        languages.forEach { lang ->
                            FilterChip(
                                selected = preferences.translationTargetLang == lang,
                                onClick = { onTranslationLangChange(lang) },
                                label = { Text(lang) }
                            )
                        }
                    }

                    com.example.ui.sheets.TranslationVoiceSelectorSection(
                        preferences = preferences,
                        audioState = audioState,
                        actions = translationVoiceActions,
                        tagPrefix = "def_translation_voice"
                    )

                    Button(
                        onClick = onOpenBatchDownloadSheet,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("manage_audio_downloads_button")
                    ) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Baixar Capítulos ou Livro Todo (Offline)")
                    }

                    HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

                    Text(
                        text = "Velocidade da fala: ${String.format("%.2fx", preferences.ttsSpeechRate)}",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Slider(
                        value = preferences.ttsSpeechRate,
                        onValueChange = onSpeechRateChange,
                        valueRange = 0.6f..2.2f
                    )

                    Text(
                        text = "Tom da voz: ${String.format("%.2fx", preferences.ttsPitch)}",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Slider(
                        value = preferences.ttsPitch,
                        onValueChange = onPitchChange,
                        valueRange = 0.7f..1.5f
                    )

                    if (audioState.availableEngines.isNotEmpty()) {
                        Text("Motor TTS ativo", style = MaterialTheme.typography.labelLarge)
                        audioState.availableEngines.forEach { engine ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onSwitchTtsEngine(engine.packageName) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = engine.packageName == audioState.activeEnginePackage,
                                    onClick = { onSwitchTtsEngine(engine.packageName) }
                                )
                                Text(engine.label, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }

                    HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Narrar imagens, tabelas e figuras no TTS", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "Lê descrições de figuras e conteúdos de tabelas durante a narração",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.ttsReadFiguresAndTables,
                            onCheckedChange = onTtsReadFiguresAndTablesChange,
                            modifier = Modifier.testTag("def_switch_tts_figures_tables")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Notificação no telefone (TTS)", style = MaterialTheme.typography.labelLarge)
                            Text(
                                "Controla a narração pela barra de notificações",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = preferences.ttsNotificationEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                                    ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.POST_NOTIFICATIONS
                                    ) != PackageManager.PERMISSION_GRANTED
                                ) {
                                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    onTtsNotificationChange(enabled)
                                }
                            },
                            modifier = Modifier.testTag("def_switch_tts_notification")
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showPronunciationDialog = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(5.dp))
                            Text("Pronúncia (${preferences.pronunciationRules.size})", maxLines = 1)
                        }
                        val timerLabel = when {
                            !sleepTimerState.isActive -> "Temporizador"
                            sleepTimerState.mode == SleepTimerMode.MINUTES ->
                                "${sleepTimerState.remainingSeconds / 60}m"
                            else -> "${sleepTimerState.remainingChapters} cap."
                        }
                        OutlinedButton(
                            onClick = { showSleepTimerSheet = true },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                if (sleepTimerState.isActive) Icons.Rounded.Timer else Icons.Rounded.Bedtime,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(5.dp))
                            Text(timerLabel, maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    if (showPronunciationDialog) {
        PronunciationRulesEditorDialog(
            rules = preferences.pronunciationRules,
            onUpsertRule = onUpsertPronunciationRule,
            onRemoveRule = onRemovePronunciationRule,
            onPreview = onPreviewPronunciation,
            onDismiss = { showPronunciationDialog = false }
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BatchAudioDownloadSheet(
    bookTitle: String,
    chapters: List<ChapterEntity>,
    currentChapterIndex: Int,
    batchDownloadState: BatchDownloadState,
    audioState: AudioPlaybackUiState,
    currentVoiceKey: String = "",
    currentVoiceLabel: String = "",
    offlineAudioMetaByChapterId: Map<String, OfflineAudioMeta> = emptyMap(),
    offlineAudioRetentionDays: Int = 0,
    preferLiveVoiceOnMismatch: Boolean = true,
    speechRate: Float = 1.0f,
    sentencePauseMs: Int = 160,
    onRetentionDaysChange: (Int) -> Unit = {},
    onPreferLiveVoiceOnMismatchChange: (Boolean) -> Unit = {},
    onDownloadCurrentChapter: () -> Unit,
    onDownloadSelectedChapters: (List<Int>) -> Unit,
    onRedownloadSelectedWithCurrentVoice: (List<Int>) -> Unit = onDownloadSelectedChapters,
    onDownloadEntireBook: () -> Unit,
    hasHighlightedSnippetInCurrentChapter: Boolean = false,
    defaultDownloadMode: com.example.data.local.OfflineAudioDownloadMode = com.example.data.local.OfflineAudioDownloadMode.ORIGINAL,
    onDownloadChaptersWithMode: ((List<Int>, com.example.data.local.OfflineAudioDownloadMode, Boolean) -> Unit)? = null,
    onExportM4aWithMode: ((List<Int>, com.example.data.local.OfflineAudioDownloadMode) -> Unit)? = null,
    onExportMp3WithMode: ((List<Int>, com.example.data.local.OfflineAudioDownloadMode) -> Unit)? = null,
    onExportM4aPerChapterFolderWithMode: ((List<Int>, com.example.data.local.OfflineAudioDownloadMode) -> Unit)? = null,
    onExportMp3PerChapterFolderWithMode: ((List<Int>, com.example.data.local.OfflineAudioDownloadMode) -> Unit)? = null,
    onDeleteSelectedChaptersAudio: (List<Int>) -> Unit = {},
    onDeleteBookOfflineAudio: () -> Unit = {},
    onExportM4a: (List<Int>) -> Unit = {},
    onExportMp3: (List<Int>) -> Unit = {},
    onExportM4aPerChapterFolder: (List<Int>) -> Unit = {},
    onExportMp3PerChapterFolder: (List<Int>) -> Unit = {},
    onCancelDownload: () -> Unit,
    onCancelAndDiscardDownload: () -> Unit = onCancelDownload,
    onResumePausedDownload: () -> Unit = {},
    onDiscardPausedDownload: () -> Unit = {},
    onDismissCancelledMessage: () -> Unit = {},
    onDismiss: () -> Unit
) {
    var selectedIndices by remember(bookTitle, chapters.size) {
        mutableStateOf(setOf(currentChapterIndex))
    }
    var selectedDownloadMode by remember(bookTitle, defaultDownloadMode) {
        mutableStateOf(defaultDownloadMode)
    }
    val hasAnyTranslation = remember(chapters) {
        chapters.any { !it.translatedText.isNullOrBlank() }
    }
    val isOriginalMode = selectedDownloadMode == com.example.data.local.OfflineAudioDownloadMode.ORIGINAL
    var showRetentionCard by remember { mutableStateOf(false) }
    var confirmDeleteAllBook by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val initialListIndex = remember(bookTitle, chapters.size) {
        chapters.indexOfFirst { it.chapterIndex == currentChapterIndex }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialListIndex)
    val isPerPage = remember(chapters) {
        chapters.isNotEmpty() &&
            chapters.count { it.pdfPageIndex >= 0 || it.title.startsWith("Página ", ignoreCase = true) } >= chapters.size / 2
    }
    val downloadedMetaById = remember(chapters, offlineAudioMetaByChapterId) {
        buildMap<String, OfflineAudioMeta?> {
            chapters.forEach { ch ->
                val path = ch.audioFilePath
                if (!path.isNullOrBlank() && AudioExportEngine.isValidAudioFile(File(path))) {
                    put(ch.id, offlineAudioMetaByChapterId[ch.id] ?: OfflineAudioMetadataStore.readMeta(ch.id, path))
                }
            }
        }
    }
    val downloadedCount = downloadedMetaById.size
    val bookOfflineBytes = remember(downloadedMetaById) {
        downloadedMetaById.values.sumOf { it?.sizeBytes ?: 0L }
    }
    val chapterEstimates = remember(chapters, speechRate, sentencePauseMs, downloadedMetaById) {
        val baseById = HashMap<String, Pair<Int, Long>>(chapters.size)
        var calRealSum = 0L
        var calBaseSum = 0L
        chapters.forEach { ch ->
            val estSec = OfflineAudioMetadataStore.estimateChapterAudioSeconds(
                text = ch.contentText,
                speechRate = speechRate,
                sentencePauseMs = sentencePauseMs
            )
            val baseBytes = OfflineAudioMetadataStore.estimateAudioBytes(estSec)
            baseById[ch.id] = estSec to baseBytes
            val meta = downloadedMetaById[ch.id]
            if (meta != null && meta.sizeBytes > 0L && baseBytes >= 32_000L &&
                meta.audioFilePath.endsWith(".m4a", ignoreCase = true)
            ) {
                calRealSum += meta.sizeBytes
                calBaseSum += baseBytes
            }
        }
        val calibrationFactor = if (calBaseSum > 0L) {
            (calRealSum.toDouble() / calBaseSum.toDouble()).coerceIn(0.65, 1.45)
        } else {
            1.0
        }
        if (calibrationFactor == 1.0) {
            baseById
        } else {
            baseById.mapValues { (_, pair) ->
                pair.first to (pair.second * calibrationFactor).toLong()
            }
        }
    }
    val bookPendingEstBytes = remember(chapters, downloadedMetaById, chapterEstimates) {
        chapters.sumOf { ch ->
            if (downloadedMetaById.containsKey(ch.id)) 0L else (chapterEstimates[ch.id]?.second ?: 0L)
        }
    }
    val bookPendingCount = (chapters.size - downloadedCount).coerceAtLeast(0)
    val bookTotalEstBytes = remember(chapters, downloadedMetaById, chapterEstimates) {
        chapters.sumOf { ch ->
            downloadedMetaById[ch.id]?.sizeBytes?.takeIf { it > 0L }
                ?: (chapterEstimates[ch.id]?.second ?: 0L)
        }
    }
    val selectedDownloadedIndices = remember(selectedIndices, chapters, downloadedMetaById) {
        selectedIndices.filter { idx ->
            val ch = chapters.firstOrNull { it.chapterIndex == idx }
            ch != null && downloadedMetaById.containsKey(ch.id)
        }
    }
    val selectedHasVoiceMismatch = remember(selectedDownloadedIndices, chapters, downloadedMetaById, currentVoiceKey) {
        currentVoiceKey.isNotBlank() && selectedDownloadedIndices.any { idx ->
            val ch = chapters.firstOrNull { it.chapterIndex == idx }
            val meta = ch?.let { downloadedMetaById[it.id] }
            meta != null && !OfflineAudioMetadataStore.doesVoiceMatch(meta, currentVoiceKey)
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.90f)
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Baixar Audiolivro Offline",
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (downloadedCount > 0 || bookTotalEstBytes > 0L) {
                    Surface(
                        color = if (downloadedCount > 0) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.secondaryContainer
                        },
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.testTag("batch_downloaded_count_pill")
                    ) {
                        Text(
                            text = buildString {
                                append("$downloadedCount/${chapters.size}")
                                if (downloadedCount > 0 && bookOfflineBytes > 0L) {
                                    append(" • ")
                                    append(OfflineAudioMetadataStore.formatBytesLabel(bookOfflineBytes))
                                } else if (bookTotalEstBytes > 0L) {
                                    append(" • ")
                                    append(OfflineAudioMetadataStore.formatApproxBytesLabel(bookTotalEstBytes))
                                }
                            },
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (downloadedCount > 0) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            },
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = buildString {
                        if (currentVoiceLabel.isNotBlank()) {
                            append("Voz atual: $currentVoiceLabel • ")
                        }
                        append("Manter: ${OfflineAudioMetadataStore.formatRetentionLabel(offlineAudioRetentionDays)}")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = { showRetentionCard = !showRetentionCard },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("batch_toggle_retention_options_btn")
                ) {
                    Text(if (showRetentionCard) "Fechar" else "Opções", maxLines = 1)
                }
            }

            AnimatedVisibility(visible = showRetentionCard) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("batch_retention_settings_card")
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Manter áudios offline com destaque por:",
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold)
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            OfflineAudioMetadataStore.retentionDayOptions.forEach { (days, label) ->
                                FilterChip(
                                    selected = offlineAudioRetentionDays == days,
                                    onClick = { onRetentionDaysChange(days) },
                                    label = { Text(label, maxLines = 1) },
                                    modifier = Modifier.testTag("batch_retention_chip_$days")
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Usar voz atual se diferente",
                                    style = MaterialTheme.typography.labelMedium
                                )
                                Text(
                                    text = "Ativo: narra ao vivo na voz escolhida. Inativo: reproduz o áudio baixado.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2
                                )
                            }
                            Switch(
                                checked = preferLiveVoiceOnMismatch,
                                onCheckedChange = onPreferLiveVoiceOnMismatchChange,
                                modifier = Modifier.testTag("batch_prefer_live_voice_switch")
                            )
                        }
                        if (downloadedCount > 0) {
                            TextButton(
                                onClick = { confirmDeleteAllBook = true },
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                modifier = Modifier
                                    .align(Alignment.End)
                                    .heightIn(min = 48.dp)
                                    .testTag("batch_delete_book_audio_btn")
                            ) {
                                Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Limpar áudios do livro ($downloadedCount)", maxLines = 1)
                            }
                        }
                    }
                }
            }

            val isCancelPending = !batchDownloadState.isDownloading &&
                audioState.isDownloadingAudio &&
                !batchDownloadState.lastCancelledMessage.isNullOrBlank()
            if (batchDownloadState.isDownloading || (audioState.isDownloadingAudio && !isCancelPending)) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        val activeBookLabel = batchDownloadState.downloadingBookTitle
                            .takeIf { it.isNotBlank() && it != bookTitle }
                            ?.let { " ($it)" }
                            .orEmpty()
                        val queuedSuffix = if (batchDownloadState.queuedCount > 0) {
                            " • +${batchDownloadState.queuedCount} na fila"
                        } else ""
                        val displayedProgress = if (batchDownloadState.isDownloading && batchDownloadState.totalCount > 1) {
                            safeProgressFraction(
                                (batchDownloadState.completedCount + safeProgressFraction(audioState.downloadProgress)) /
                                    batchDownloadState.totalCount.toFloat()
                            )
                        } else {
                            safeProgressFraction(audioState.downloadProgress)
                        }
                        val pct = safeProgressPercent(displayedProgress)
                        val unitLabel = if (isPerPage) "pág." else "cap."
                        val headerText = if (batchDownloadState.isDownloading && batchDownloadState.totalCount >= 1) {
                            val currentNum = (batchDownloadState.completedCount + 1).coerceAtMost(batchDownloadState.totalCount)
                            "Baixando$activeBookLabel $unitLabel $currentNum/${batchDownloadState.totalCount} ($pct%)$queuedSuffix: ${batchDownloadState.currentChapterTitle}"
                        } else {
                            "Sintetizando áudio ($pct%)..."
                        }
                        Text(
                            text = headerText,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.fillMaxWidth()
                        )
                        LinearProgressIndicator(
                            progress = { displayedProgress },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = onCancelDownload,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("batch_cancel_download_btn")
                            ) {
                                Text("Pausar", maxLines = 1)
                            }
                            TextButton(
                                onClick = onCancelAndDiscardDownload,
                                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("batch_cancel_discard_download_btn")
                            ) {
                                Text("Cancelar", maxLines = 1)
                            }
                        }
                    }
                }
            } else {
                val cancelledMsg = batchDownloadState.lastCancelledMessage
                if (!cancelledMsg.isNullOrBlank()) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("batch_cancelled_download_card")
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cancel,
                                contentDescription = "Download cancelado",
                                tint = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.size(22.dp)
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Text(
                                    text = if (isCancelPending) "Cancelando download..." else "Download cancelado",
                                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = cancelledMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = 0.9f),
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (!isCancelPending) {
                                IconButton(
                                    onClick = onDismissCancelledMessage,
                                    modifier = Modifier.testTag("batch_cancelled_dismiss_btn")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Fechar aviso de cancelamento",
                                        tint = MaterialTheme.colorScheme.onErrorContainer,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                val paused = batchDownloadState.pausedTask
                if (paused != null && paused.remainingChapterIndices.isNotEmpty()) {
                    val pausedPct = safeProgressPercent(paused.progressFraction)
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("batch_paused_download_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            val titleSuffix = paused.bookTitle
                                .takeIf { it.isNotBlank() && it != bookTitle }
                                ?.let { " • $it" }
                                .orEmpty()
                            Text(
                                text = "Download pausado$titleSuffix",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${paused.completedChapters}/${paused.totalChapters} concluídos ($pausedPct%) • faltam ${paused.remainingChapterIndices.size}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            LinearProgressIndicator(
                                progress = { paused.progressFraction.coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Button(
                                    onClick = onResumePausedDownload,
                                    modifier = Modifier
                                        .weight(1f)
                                        .heightIn(min = 48.dp)
                                        .testTag("batch_resume_download_btn")
                                ) {
                                    Text("Continuar", maxLines = 1)
                                }
                                TextButton(
                                    onClick = onDiscardPausedDownload,
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("batch_discard_download_btn")
                                ) {
                                    Text("Descartar", maxLines = 1)
                                }
                            }
                        }
                    }
                }
            }

            val compactBtnPadding = PaddingValues(horizontal = 8.dp, vertical = 8.dp)
            val compactBtnStyle = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp)
            val isBusy = batchDownloadState.isDownloading

            val currentCh = remember(chapters, currentChapterIndex) {
                chapters.firstOrNull { it.chapterIndex == currentChapterIndex }
            }
            val currentChMeta = currentCh?.let { downloadedMetaById[it.id] }
            val currentChEst = currentCh?.let { chapterEstimates[it.id] }
            val currentChSubLabel = when {
                currentChMeta != null && currentChMeta.sizeBytes > 0L ->
                    OfflineAudioMetadataStore.formatBytesLabel(currentChMeta.sizeBytes)
                currentChEst != null && currentChEst.second > 0L ->
                    "${OfflineAudioMetadataStore.formatApproxBytesLabel(currentChEst.second)} • ${OfflineAudioMetadataStore.formatCompactDurationLabel(currentChEst.first)}"
                else -> ""
            }
            val entireBookSubLabel = when {
                bookPendingCount == 0 && bookOfflineBytes > 0L ->
                    OfflineAudioMetadataStore.formatBytesLabel(bookOfflineBytes)
                downloadedCount > 0 && bookPendingEstBytes > 0L ->
                    "Faltam ${OfflineAudioMetadataStore.formatApproxBytesLabel(bookPendingEstBytes)}"
                bookPendingEstBytes > 0L ->
                    OfflineAudioMetadataStore.formatApproxBytesLabel(bookPendingEstBytes)
                else -> ""
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    com.example.data.local.OfflineAudioDownloadMode.entries.forEach { mode ->
                        FilterChip(
                            selected = selectedDownloadMode == mode,
                            onClick = { selectedDownloadMode = mode },
                            label = { Text(mode.shortLabel, maxLines = 1) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("batch_download_mode_${mode.name.lowercase()}")
                        )
                    }
                }
                val modeHint = when (selectedDownloadMode) {
                    com.example.data.local.OfflineAudioDownloadMode.ORIGINAL -> null
                    com.example.data.local.OfflineAudioDownloadMode.TRANSLATION ->
                        if (hasAnyTranslation) "Usa suas vozes normais em arquivo separado (não substitui o original)."
                        else "Traduza os capítulos primeiro para baixar a narração traduzida."
                    com.example.data.local.OfflineAudioDownloadMode.BILINGUAL ->
                        if (hasAnyTranslation) "Intercala Original (voz normal) + Tradução (voz do Bilíngue) em arquivo separado."
                        else "Traduza os capítulos primeiro para baixar o áudio bilíngue."
                    com.example.data.local.OfflineAudioDownloadMode.HIGHLIGHTED_SNIPPET ->
                        if (hasHighlightedSnippetInCurrentChapter) "Baixa apenas os parágrafos em repetição, o trecho narrado ou os destaques salvos."
                        else "Destaque um texto, selecione parágrafos para repetir ou inicie a narração para usar este modo."
                }
                if (modeHint != null) {
                    Text(
                        text = modeHint,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (onDownloadChaptersWithMode != null && !isOriginalMode) {
                            onDownloadChaptersWithMode(listOf(currentChapterIndex), selectedDownloadMode, false)
                        } else {
                            onDownloadCurrentChapter()
                        }
                    },
                    contentPadding = compactBtnPadding,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("download_current_chapter_button")
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = if (isPerPage) "Página Atual" else "Capítulo Atual",
                            style = compactBtnStyle,
                            softWrap = false,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (currentChSubLabel.isNotBlank() && isOriginalMode) {
                            Text(
                                text = currentChSubLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                Button(
                    onClick = {
                        if (onDownloadChaptersWithMode != null && !isOriginalMode) {
                            onDownloadChaptersWithMode(chapters.map { it.chapterIndex }, selectedDownloadMode, false)
                        } else {
                            onDownloadEntireBook()
                        }
                    },
                    enabled = selectedDownloadMode != com.example.data.local.OfflineAudioDownloadMode.HIGHLIGHTED_SNIPPET || hasHighlightedSnippetInCurrentChapter,
                    contentPadding = compactBtnPadding,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("download_entire_book_button")
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "Livro Inteiro (${chapters.size})",
                            style = compactBtnStyle,
                            softWrap = false,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (entireBookSubLabel.isNotBlank()) {
                            Text(
                                text = entireBookSubLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            val allChapterIndices = remember(chapters) { chapters.map { it.chapterIndex }.toSet() }
            val allSelected = allChapterIndices.isNotEmpty() && selectedIndices.size >= allChapterIndices.size
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (isPerPage) "Páginas:" else "Capítulos:",
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = {
                        selectedIndices = if (allSelected) emptySet() else allChapterIndices
                    },
                    enabled = allChapterIndices.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("batch_select_all_chapters_btn")
                ) {
                    Text(
                        text = if (allSelected) "Desmarcar todos" else "Selecionar todos",
                        maxLines = 1
                    )
                }
                TextButton(
                    onClick = {
                        selectedIndices = setOf(currentChapterIndex)
                        val idx = chapters.indexOfFirst { it.chapterIndex == currentChapterIndex }.coerceAtLeast(0)
                        scope.launch { runCatching { listState.animateScrollToItem(idx) } }
                    },
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("batch_jump_current_btn")
                ) {
                    Text("Atual", maxLines = 1)
                }
            }

            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .heightIn(min = 160.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(chapters, key = { it.chapterIndex }) { ch ->
                    val isDownloadingThis = batchDownloadState.isDownloading &&
                        batchDownloadState.downloadingChapterId == ch.id
                    val chMeta = downloadedMetaById[ch.id]
                    val alreadyDownloaded = downloadedMetaById.containsKey(ch.id)
                    val isVoiceMismatch = alreadyDownloaded &&
                        currentVoiceKey.isNotBlank() &&
                        chMeta != null &&
                        !OfflineAudioMetadataStore.doesVoiceMatch(chMeta, currentVoiceKey)
                    val isChecked = ch.chapterIndex in selectedIndices
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 52.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                selectedIndices = if (isChecked) {
                                    selectedIndices - ch.chapterIndex
                                } else {
                                    selectedIndices + ch.chapterIndex
                                }
                            }
                            .padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = isChecked,
                            onCheckedChange = { checked ->
                                selectedIndices = if (checked) {
                                    selectedIndices + ch.chapterIndex
                                } else {
                                    selectedIndices - ch.chapterIndex
                                }
                            }
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = ch.title,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = if (ch.chapterIndex == currentChapterIndex) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val chEst = chapterEstimates[ch.id]
                            val metaSubtitle = remember(chMeta, chEst, isVoiceMismatch, alreadyDownloaded, isDownloadingThis) {
                                when {
                                    isDownloadingThis -> "Baixando agora..."
                                    alreadyDownloaded -> buildString {
                                        val voiceName = chMeta?.voiceDisplayName?.ifBlank { "Voz salva" } ?: "Voz salva"
                                        append("Offline")
                                        val realBytes = chMeta?.sizeBytes ?: 0L
                                        if (realBytes > 0L) {
                                            append(" • ")
                                            append(OfflineAudioMetadataStore.formatBytesLabel(realBytes))
                                        }
                                        append(" • $voiceName")
                                        val age = OfflineAudioMetadataStore.formatAgeLabel(chMeta?.downloadedAtMs ?: 0L)
                                        if (age.isNotBlank()) append(" • $age")
                                        if (isVoiceMismatch) append(" • Voz diferente")
                                    }
                                    else -> buildString {
                                        append("Não baixado")
                                        if (chEst != null && chEst.second > 0L) {
                                            append(" • ")
                                            append(OfflineAudioMetadataStore.formatApproxBytesLabel(chEst.second))
                                            append(" • ")
                                            append(OfflineAudioMetadataStore.formatCompactDurationLabel(chEst.first))
                                        }
                                    }
                                }
                            }
                            Text(
                                text = metaSubtitle,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = when {
                                    isDownloadingThis -> MaterialTheme.colorScheme.primary
                                    isVoiceMismatch -> MaterialTheme.colorScheme.tertiary
                                    alreadyDownloaded -> MaterialTheme.colorScheme.primary
                                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                        }
                        if (isDownloadingThis) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(end = 6.dp)
                                    .size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else if (alreadyDownloaded) {
                            Icon(
                                Icons.Rounded.CheckCircle,
                                contentDescription = if (isVoiceMismatch) "Offline com voz diferente" else "Offline disponível",
                                tint = if (isVoiceMismatch) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(end = 2.dp)
                                    .size(18.dp)
                            )
                            IconButton(
                                onClick = { onDeleteSelectedChaptersAudio(listOf(ch.chapterIndex)) },
                                modifier = Modifier.testTag("delete_chapter_audio_${ch.chapterIndex}")
                            ) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Eliminar áudio offline de ${ch.title}",
                                    tint = MaterialTheme.colorScheme.error.copy(alpha = 0.85f),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            val selectedRedownloadAll = selectedHasVoiceMismatch && selectedDownloadedIndices.size == selectedIndices.size
            val selectedTargetBytes = remember(selectedIndices, chapters, downloadedMetaById, chapterEstimates, selectedRedownloadAll) {
                chapters.sumOf { ch ->
                    if (ch.chapterIndex !in selectedIndices) {
                        0L
                    } else if (selectedRedownloadAll) {
                        chapterEstimates[ch.id]?.second ?: 0L
                    } else if (downloadedMetaById.containsKey(ch.id)) {
                        0L
                    } else {
                        chapterEstimates[ch.id]?.second ?: 0L
                    }
                }
            }
            val selectedRealBytes = remember(selectedIndices, chapters, downloadedMetaById) {
                chapters.sumOf { ch ->
                    if (ch.chapterIndex in selectedIndices) (downloadedMetaById[ch.id]?.sizeBytes ?: 0L) else 0L
                }
            }
            val selectedBtnSubLabel = when {
                selectedIndices.isEmpty() -> ""
                selectedTargetBytes > 0L -> OfflineAudioMetadataStore.formatApproxBytesLabel(selectedTargetBytes)
                selectedRealBytes > 0L -> OfflineAudioMetadataStore.formatBytesLabel(selectedRealBytes)
                else -> ""
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = {
                        val targets = selectedIndices.toList()
                        if (onDownloadChaptersWithMode != null && !isOriginalMode) {
                            onDownloadChaptersWithMode(targets, selectedDownloadMode, false)
                        } else if (selectedRedownloadAll) {
                            onRedownloadSelectedWithCurrentVoice(targets)
                        } else {
                            onDownloadSelectedChapters(targets)
                        }
                    },
                    enabled = selectedIndices.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 52.dp)
                        .testTag("download_selected_chapters_button")
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = when {
                                isBusy -> "Enfileirar Offline (${selectedIndices.size})"
                                !isOriginalMode -> "Baixar ${selectedDownloadMode.shortLabel} (${selectedIndices.size})"
                                selectedRedownloadAll -> "Rebaixar c/ voz atual (${selectedIndices.size})"
                                else -> "Baixar Offline c/ Destaque (${selectedIndices.size})"
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (selectedBtnSubLabel.isNotBlank() && isOriginalMode) {
                            Text(
                                text = selectedBtnSubLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.88f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (selectedDownloadedIndices.isNotEmpty()) {
                    OutlinedButton(
                        onClick = { onDeleteSelectedChaptersAudio(selectedDownloadedIndices) },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("delete_selected_chapters_audio_btn")
                    ) {
                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Eliminar selecionados", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("${selectedDownloadedIndices.size}", maxLines = 1)
                    }
                }
            }

            val exportTargets = selectedIndices.ifEmpty { setOf(currentChapterIndex) }.toList()
            if (exportTargets.size > 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onDismiss()
                            if (onExportMp3PerChapterFolderWithMode != null) {
                                onExportMp3PerChapterFolderWithMode(exportTargets, selectedDownloadMode)
                            } else {
                                onExportMp3PerChapterFolder(exportTargets)
                            }
                        },
                        contentPadding = compactBtnPadding,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("batch_export_mp3_folder_btn")
                    ) {
                        Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "MP3/Cap. (${exportTargets.size})",
                            style = compactBtnStyle,
                            softWrap = false,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = {
                            onDismiss()
                            if (onExportM4aPerChapterFolderWithMode != null) {
                                onExportM4aPerChapterFolderWithMode(exportTargets, selectedDownloadMode)
                            } else {
                                onExportM4aPerChapterFolder(exportTargets)
                            }
                        },
                        contentPadding = compactBtnPadding,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("batch_export_m4a_folder_btn")
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "M4A/Cap. (${exportTargets.size})",
                            style = compactBtnStyle,
                            softWrap = false,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        if (onExportM4aWithMode != null) {
                            onExportM4aWithMode(exportTargets, selectedDownloadMode)
                        } else {
                            onExportM4a(exportTargets)
                        }
                    },
                    contentPadding = compactBtnPadding,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("batch_export_m4a_btn")
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (exportTargets.size == 1) "Baixar M4A" else "M4A Único (${exportTargets.size})",
                        style = compactBtnStyle,
                        softWrap = false,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        if (onExportMp3WithMode != null) {
                            onExportMp3WithMode(exportTargets, selectedDownloadMode)
                        } else {
                            onExportMp3(exportTargets)
                        }
                    },
                    contentPadding = compactBtnPadding,
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("batch_export_mp3_btn")
                ) {
                    Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = if (exportTargets.size == 1) "Baixar MP3" else "MP3 Único (${exportTargets.size})",
                        style = compactBtnStyle,
                        softWrap = false,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
    if (confirmDeleteAllBook) {
        AlertDialog(
            onDismissRequest = { confirmDeleteAllBook = false },
            title = { Text("Limpar áudios offline deste livro?") },
            text = {
                Text(
                    "Isso vai eliminar $downloadedCount capítulo(s)/página(s) baixados (${OfflineAudioMetadataStore.formatBytesLabel(bookOfflineBytes)}) do dispositivo. O texto e os destaques continuam intactos."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        confirmDeleteAllBook = false
                        onDeleteBookOfflineAudio()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDeleteAllBook = false }) {
                    Text("Cancelar")
                }
            }
        )
    }
}
