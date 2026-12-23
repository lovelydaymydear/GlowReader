package com.example.ui.sheets

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SubdirectoryArrowRight
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.BookEntity
import com.example.data.local.ChapterEntity
import com.example.data.local.PronunciationRule
import com.example.data.local.TranslationDisplayMode
import com.example.data.local.parseChapterHeadingsJson
import com.example.data.remote.DictionaryLookupResult
import com.example.data.remote.SmartBookmarkSuggestion
import com.example.data.remote.SmartChapterInsight
import com.example.data.remote.SmartIndexEntry
import com.example.engine.AudioExportEngine
import com.example.engine.OfflineAudioMeta
import com.example.engine.OfflineAudioMetadataStore
import com.example.engine.SleepTimerMode
import com.example.engine.SleepTimerUiState
import com.example.ui.AiTaskState
import com.example.ui.theme.HighlightInkColor
import com.example.ui.theme.LocalReaderTheme
import java.io.File
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SmartChaptersSheet(
    chapter: ChapterEntity,
    smartInsightState: AiTaskState<SmartChapterInsight>,
    translationState: AiTaskState<String>,
    selectedTargetLang: String,
    showTranslated: Boolean,
    onAnalyzeChapter: () -> Unit,
    onSaveSmartBookmark: (SmartBookmarkSuggestion) -> Unit,
    onTranslateChapter: (String) -> Unit,
    onToggleTranslatedView: (Boolean) -> Unit,
    translationDisplayMode: TranslationDisplayMode = if (showTranslated) {
        TranslationDisplayMode.TRANSLATED
    } else {
        TranslationDisplayMode.ORIGINAL
    },
    onSelectTranslationDisplayMode: (TranslationDisplayMode) -> Unit = { mode ->
        onToggleTranslatedView(mode == TranslationDisplayMode.TRANSLATED)
    },
    onDismiss: () -> Unit
) {
    val languages = listOf("Português", "Inglês", "Espanhol", "Francês", "Alemão", "Italiano", "Japonês")
    var chosenLang by remember(selectedTargetLang) { mutableStateOf(selectedTargetLang) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_smart_chapters),
                contentDescription = "Capítulos Inteligentes com IA",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(120.dp)
                    .clip(RoundedCornerShape(18.dp))
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("Capítulos Inteligentes (IA)", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = chapter.title,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Section A: Smart Summary + Key Points + Smart Bookmarks
            Button(
                onClick = onAnalyzeChapter,
                enabled = smartInsightState !is AiTaskState.Loading,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("analyze_smart_chapter_button")
            ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (smartInsightState is AiTaskState.Loading) "Analisando capítulo..."
                    else "Gerar Resumo & Marcações Inteligentes"
                )
            }

            when (smartInsightState) {
                is AiTaskState.Loading -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(10.dp))
                        Text("Processando insights literários com IA...")
                    }
                }
                is AiTaskState.Error -> {
                    Surface(
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = smartInsightState.message,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                is AiTaskState.Success -> {
                    val insight = smartInsightState.data
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(16.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = "Resumo (${insight.estimatedMinutes} min de leitura)",
                                style = MaterialTheme.typography.titleMedium
                            )
                            Text(text = insight.summary, style = MaterialTheme.typography.bodyMedium)

                            if (insight.themes.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    insight.themes.forEach { themeTag ->
                                        AssistChip(onClick = {}, label = { Text(themeTag) })
                                    }
                                }
                            }

                            if (insight.keyPoints.isNotEmpty()) {
                                Text("Pontos-chave", style = MaterialTheme.typography.titleMedium)
                                insight.keyPoints.forEach { pt ->
                                    Text("• $pt", style = MaterialTheme.typography.bodyMedium)
                                }
                            }
                        }
                    }

                    if (insight.smartBookmarks.isNotEmpty()) {
                        Text("Marcações de Página Inteligentes Sugeridas", style = MaterialTheme.typography.titleMedium)
                        insight.smartBookmarks.forEach { suggestion ->
                            Card(
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
                                ),
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(suggestion.title, style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = "\"${suggestion.quoteSnippet}\"",
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                    Text(
                                        text = suggestion.reason,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    OutlinedButton(
                                        onClick = { onSaveSmartBookmark(suggestion) },
                                        modifier = Modifier.align(Alignment.End)
                                    ) {
                                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Salvar Marcação")
                                    }
                                }
                            }
                        }
                    }
                }
                else -> {
                    if (!chapter.aiSummary.isNullOrBlank()) {
                        Card(
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Text("Resumo salvo offline", style = MaterialTheme.typography.titleMedium)
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(chapter.aiSummary, style = MaterialTheme.typography.bodyMedium)
                            }
                        }
                    }
                }
            }

            HorizontalDivider()

            // Section B: Instant Full-Chapter Translation
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Translate, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Tradução Instantânea do Capítulo", style = MaterialTheme.typography.titleLarge)
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                languages.forEach { lang ->
                    FilterChip(
                        selected = chosenLang == lang,
                        onClick = { chosenLang = lang },
                        label = { Text(lang) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = { onTranslateChapter(chosenLang) },
                    enabled = translationState !is AiTaskState.Loading,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("translate_chapter_button")
                ) {
                    Text("Traduzir Capítulo")
                }
            }
            if (!chapter.translatedText.isNullOrBlank() || translationState is AiTaskState.Success) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    TranslationDisplayMode.entries.forEachIndexed { idx, mode ->
                        SegmentedButton(
                            selected = translationDisplayMode == mode,
                            onClick = {
                                onSelectTranslationDisplayMode(mode)
                                onDismiss()
                            },
                            shape = SegmentedButtonDefaults.itemShape(idx, TranslationDisplayMode.entries.size)
                        ) {
                            Text(mode.shortLabel, maxLines = 1)
                        }
                    }
                }
            }

            if (translationState is AiTaskState.Streaming) {
                Text(
                    text = "Traduzindo em tempo real (${translationState.partialText.length} caracteres)...",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            } else if (translationState is AiTaskState.Error) {
                Text(
                    text = translationState.message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Spacer(modifier = Modifier.height(20.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordActionAndDictionarySheet(
    selectedWord: String,
    contextSentence: String,
    startOffset: Int,
    endOffset: Int,
    dictionaryState: AiTaskState<DictionaryLookupResult>,
    preferredDictionarySource: String = "AUTO",
    onLookupGemini: () -> Unit,
    onLookupWithSource: (String) -> Unit = { onLookupGemini() },
    onTranslateDirect: () -> Unit = { onLookupGemini() },
    onSaveHighlight: (noteText: String, colorKey: String) -> Unit,
    onAddBookmarkHere: () -> Unit,
    onListenFromHere: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedColorKey by remember { mutableStateOf(HighlightInkColor.AMBER.key) }
    var noteText by remember { mutableStateOf("") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(
                text = "\"$selectedWord\"",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.primary
            )
            if (contextSentence.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = contextSentence,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            // Quick Actions: Listen from here & Bookmark
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onListenFromHere()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Ouvir daqui")
                }
                OutlinedButton(
                    onClick = {
                        onAddBookmarkHere()
                        onDismiss()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Marcar página")
                }
            }

            HorizontalDivider()

            // Highlight in 5 colors + Note
            Text("Sublinhar / Marcar Trecho & Nota", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HighlightInkColor.entries.forEach { ink ->
                    val isSelected = selectedColorKey == ink.key
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(ink.swatch)
                            .border(
                                width = if (isSelected) 3.dp else 0.dp,
                                color = if (isSelected) MaterialTheme.colorScheme.onBackground else ink.swatch,
                                shape = CircleShape
                            )
                            .clickable { selectedColorKey = ink.key }
                            .testTag("highlight_color_${ink.key}"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isSelected) {
                            Icon(
                                Icons.Rounded.Check,
                                contentDescription = ink.labelPt,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                label = { Text("Adicionar nota pessoal (opcional)") },
                minLines = 2,
                modifier = Modifier.fillMaxWidth()
            )

            Button(
                onClick = {
                    onSaveHighlight(noteText, selectedColorKey)
                    onDismiss()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("save_highlight_button")
            ) {
                Text("Salvar Destaque e Nota")
            }

            HorizontalDivider()

            // Instant Dictionary, Direct Translation & External Dictionary Integration
            Text("Dicionário & Tradução Instantânea", style = MaterialTheme.typography.titleMedium)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                listOf(
                    "AUTO" to "Auto",
                    "DICIO" to "Dicio",
                    "PRIBERAM" to "Priberam",
                    "WIKTIONARY" to "Wikcionário",
                    "AI" to "IA"
                ).forEach { (key, label) ->
                    FilterChip(
                        selected = preferredDictionarySource == key,
                        onClick = { onLookupWithSource(key) },
                        label = { Text(label) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onTranslateDirect,
                    enabled = dictionaryState !is AiTaskState.Loading,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Traduzir Aqui")
                }
                OutlinedButton(
                    onClick = { launchExternalDictionary(context, selectedWord) }
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("App Externo")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { launchWebLookup(context, "https://translate.google.com/?sl=auto&tl=pt&text=${Uri.encode(selectedWord)}") },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Google Tradutor")
                }
                OutlinedButton(
                    onClick = { launchWebLookup(context, "https://www.dicio.com.br/pesquisa.php?q=${Uri.encode(selectedWord)}") },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Dicio")
                }
            }

            when (dictionaryState) {
                is AiTaskState.Loading -> {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Consultando definição contextual...")
                    }
                }
                is AiTaskState.Success -> {
                    val d = dictionaryState.data
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = "${d.term} (${d.partOfSpeech})",
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            if (d.translation.isNotBlank()) {
                                Text(
                                    text = "Tradução: ${d.translation}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Text(d.definitionPt, style = MaterialTheme.typography.bodyMedium)
                            if (d.contextMeaning.isNotBlank()) {
                                Text(
                                    text = "No contexto: ${d.contextMeaning}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (d.exampleSentence.isNotBlank()) {
                                Text(
                                    text = "Ex.: ${d.exampleSentence}",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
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

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExportBookSheet(
    book: BookEntity,
    isConvertingPdfToEpub: Boolean = false,
    isAudioExporting: Boolean = false,
    onExportEpub: () -> Unit,
    onExportPdf: () -> Unit,
    onExportMarkdown: () -> Unit = {},
    onExportTxt: () -> Unit = {},
    onExportAllEpisodesTxtFolder: () -> Unit = {},
    onExportAllEpisodesMdFolder: () -> Unit = {},
    onExportAllEpisodesHtmlFolder: () -> Unit = {},
    onExportM4a: () -> Unit = {},
    onExportMp3: () -> Unit = {},
    onConvertPdfToEpub: () -> Unit = {},
    onOpenExternalEpub: () -> Unit,
    onOpenExternalPdf: () -> Unit,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Exportar, Áudio & Conversão", style = MaterialTheme.typography.headlineSmall)
            Text(
                text = "Livro: ${book.title}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (book.format == "PDF") {
                Button(
                    onClick = {
                        onDismiss()
                        onConvertPdfToEpub()
                    },
                    enabled = !isConvertingPdfToEpub,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("convert_pdf_to_epub_button")
                ) {
                    Icon(Icons.Rounded.AutoFixHigh, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(if (isConvertingPdfToEpub) "Convertendo PDF..." else "Converter PDF para EPUB Reflow")
                }
            }

            Button(
                onClick = {
                    onDismiss()
                    onExportEpub()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("export_epub_button")
            ) {
                Icon(Icons.Rounded.Book, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Exportar como EPUB")
            }

            Button(
                onClick = {
                    onDismiss()
                    onExportPdf()
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("export_pdf_button")
            ) {
                Icon(Icons.Rounded.PictureAsPdf, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Exportar como PDF (com notas)")
            }

            HorizontalDivider()

            Text(
                text = "Exportar Todos os Episódios (${book.totalChapters.coerceAtLeast(1)})",
                style = MaterialTheme.typography.labelLarge
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onExportMarkdown()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("export_book_markdown_button")
                ) {
                    Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Arquivo .MD", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onExportTxt()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("export_book_txt_button")
                ) {
                    Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Arquivo .TXT", maxLines = 1)
                }
            }

            Text(
                text = "Salvar cada episódio em arquivo próprio na pasta:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onExportAllEpisodesTxtFolder()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("export_episodes_folder_txt_button")
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Pasta TXT", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onExportAllEpisodesMdFolder()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("export_episodes_folder_md_button")
                ) {
                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Pasta MD", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onExportAllEpisodesHtmlFolder()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("export_episodes_folder_html_button")
                ) {
                    Icon(Icons.Rounded.Language, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("HTML", maxLines = 1)
                }
            }

            HorizontalDivider()

            Text("Exportar Audiolivro (Livro / Capítulos)", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onExportM4a()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("export_m4a_button")
                ) {
                    Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isAudioExporting) "M4A (fila)" else "Áudio M4A", maxLines = 1)
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onExportMp3()
                    },
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("export_mp3_button")
                ) {
                    Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(if (isAudioExporting) "MP3 (fila)" else "Áudio MP3", maxLines = 1)
                }
            }

            HorizontalDivider()

            Text("Integrar com leitores externos (Kindle, Moon+, ReadEra)", style = MaterialTheme.typography.labelLarge)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenExternalEpub()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Abrir EPUB")
                }
                OutlinedButton(
                    onClick = {
                        onDismiss()
                        onOpenExternalPdf()
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Abrir PDF")
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

private fun launchExternalDictionary(context: Context, word: String) {
    val processIntent = Intent(Intent.ACTION_PROCESS_TEXT).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_PROCESS_TEXT, word)
        putExtra(Intent.EXTRA_PROCESS_TEXT_READONLY, true)
    }
    val resolved = context.packageManager.queryIntentActivities(processIntent, 0)
    if (resolved.isNotEmpty()) {
        context.startActivity(Intent.createChooser(processIntent, "Consultar em dicionário externo"))
    } else {
        launchWebLookup(context, "https://www.dicio.com.br/pesquisa.php?q=${Uri.encode(word)}")
    }
}

private fun launchWebLookup(context: Context, url: String) {
    runCatching {
        context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SleepTimerSheet(
    sleepTimerState: SleepTimerUiState,
    onStartMinutes: (Int) -> Unit,
    onStartChapters: (Int) -> Unit,
    onCancelTimer: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var modeTab by remember(sleepTimerState.mode) {
        mutableIntStateOf(if (sleepTimerState.mode == SleepTimerMode.CHAPTERS) 1 else 0)
    }
    var customMinutes by remember { mutableFloatStateOf(20f) }
    var chapterTarget by remember { mutableIntStateOf(1) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    color = theme.primaryContainer,
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bedtime,
                        contentDescription = null,
                        tint = theme.onPrimaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
                Column {
                    Text("Temporizador de Sono", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = "Pausa a narração TTS e a rolagem automática automaticamente",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant
                    )
                }
            }

            if (sleepTimerState.isActive) {
                val activeLabel = when (sleepTimerState.mode) {
                    SleepTimerMode.MINUTES -> {
                        val mins = sleepTimerState.remainingSeconds / 60
                        val secs = sleepTimerState.remainingSeconds % 60
                        "Ativo: termina em ${String.format("%02d:%02d", mins, secs)}"
                    }
                    SleepTimerMode.CHAPTERS -> {
                        val count = sleepTimerState.remainingChapters
                        if (count <= 1) "Ativo: para ao fim deste capítulo"
                        else "Ativo: para após $count capítulos"
                    }
                    SleepTimerMode.OFF -> ""
                }
                Surface(
                    color = theme.primaryContainer,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Timer, contentDescription = null, tint = theme.onPrimaryContainer)
                            Text(
                                text = activeLabel,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = theme.onPrimaryContainer
                            )
                        }
                        TextButton(
                            onClick = {
                                onCancelTimer()
                                onDismiss()
                            },
                            modifier = Modifier.testTag("cancel_sleep_timer_btn")
                        ) {
                            Text("Desativar")
                        }
                    }
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = modeTab == 0,
                    onClick = { modeTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 2)
                ) {
                    Text("Por Minutos")
                }
                SegmentedButton(
                    selected = modeTab == 1,
                    onClick = { modeTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2)
                ) {
                    Text("Após Capítulos")
                }
            }

            if (modeTab == 0) {
                Text("Atalhos rápidos", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(5, 10, 15, 30, 45, 60).forEach { mins ->
                        FilterChip(
                            selected = customMinutes.roundToInt() == mins,
                            onClick = {
                                customMinutes = mins.toFloat()
                                onStartMinutes(mins)
                                onDismiss()
                            },
                            label = { Text("$mins min") },
                            modifier = Modifier.testTag("sleep_preset_${mins}m")
                        )
                    }
                }
                Text(
                    text = "Duração personalizada: ${customMinutes.roundToInt()} min",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = customMinutes,
                    onValueChange = { customMinutes = it },
                    valueRange = 5f..120f
                )
                Button(
                    onClick = {
                        onStartMinutes(customMinutes.roundToInt().coerceAtLeast(1))
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("start_sleep_minutes_btn")
                ) {
                    Text("Iniciar por ${customMinutes.roundToInt()} minutos")
                }
            } else {
                Text("Parar ao terminar quantos capítulos?", style = MaterialTheme.typography.labelLarge)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(1, 2, 3, 5).forEach { count ->
                        FilterChip(
                            selected = chapterTarget == count,
                            onClick = {
                                chapterTarget = count
                                onStartChapters(count)
                                onDismiss()
                            },
                            label = {
                                Text(if (count == 1) "Fim do capítulo atual" else "$count capítulos")
                            },
                            modifier = Modifier.testTag("sleep_preset_${count}ch")
                        )
                    }
                }
                Text(
                    text = "Quantidade escolhida: $chapterTarget ${if (chapterTarget == 1) "capítulo" else "capítulos"}",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = chapterTarget.toFloat(),
                    onValueChange = { chapterTarget = it.roundToInt().coerceIn(1, 10) },
                    valueRange = 1f..10f,
                    steps = 8
                )
                Button(
                    onClick = {
                        onStartChapters(chapterTarget)
                        onDismiss()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("start_sleep_chapters_btn")
                ) {
                    Text(
                        if (chapterTarget == 1) "Parar ao fim deste capítulo"
                        else "Parar após $chapterTarget capítulos"
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
fun PronunciationRuleEditDialog(
    initialOriginal: String = "",
    initialReplacement: String = "",
    initialMatchCase: Boolean = false,
    isEdit: Boolean = false,
    onPreview: (String) -> Unit,
    onSave: (original: String, replacement: String, matchCase: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var original by remember(initialOriginal) { mutableStateOf(initialOriginal) }
    var replacement by remember(initialReplacement) { mutableStateOf(initialReplacement) }
    var matchCase by remember(initialMatchCase) { mutableStateOf(initialMatchCase) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (isEdit) "Editar Pronúncia (TTS)" else "Nova Pronúncia (TTS)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Defina como a síntese de voz deve falar nomes próprios, siglas ou termos estrangeiros sem alterar o texto exibido.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = original,
                    onValueChange = { original = it },
                    label = { Text("Palavra ou termo no texto") },
                    placeholder = { Text("Ex.: Hermione, AO3, Mr.") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pronunciation_original_input")
                )
                OutlinedTextField(
                    value = replacement,
                    onValueChange = { replacement = it },
                    label = { Text("Como pronunciar na leitura") },
                    placeholder = { Text("Ex.: Ermaioni, A Ô Três, Mister") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pronunciation_replacement_input")
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Diferenciar maiúsculas/minúsculas", style = MaterialTheme.typography.labelMedium)
                    Switch(checked = matchCase, onCheckedChange = { matchCase = it })
                }
                OutlinedButton(
                    onClick = {
                        val sample = replacement.trim().ifBlank { original.trim() }
                        if (sample.isNotEmpty()) onPreview(sample)
                    },
                    enabled = original.isNotBlank() || replacement.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Rounded.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Testar Voz Agora")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(original.trim(), replacement.trim(), matchCase)
                    onDismiss()
                },
                enabled = original.isNotBlank() && replacement.isNotBlank(),
                modifier = Modifier.testTag("save_pronunciation_rule_btn")
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        }
    )
}

@Composable
fun PronunciationRulesEditorDialog(
    rules: List<PronunciationRule>,
    onUpsertRule: (original: String, replacement: String, matchCase: Boolean, editId: String?) -> Unit,
    onRemoveRule: (String) -> Unit,
    onPreview: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var editingRule by remember { mutableStateOf<PronunciationRule?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.RecordVoiceOver, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Text("Dicionário de Pronúncia (${rules.size})")
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 360.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "Ajuste a pronúncia de palavras durante a narração TTS.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (rules.isEmpty()) {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Nenhuma regra salva ainda. Você também pode editar a pronúncia selecionando qualquer palavra direto no leitor.",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                } else {
                    rules.forEach { rule ->
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "${rule.original}  →  ${rule.replacement}",
                                        style = MaterialTheme.typography.labelLarge,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (rule.matchCase) {
                                        Text(
                                            text = "Sensível a maiúsculas",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { onPreview(rule.replacement) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.VolumeUp, contentDescription = "Ouvir pronúncia", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { editingRule = rule },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(Icons.Rounded.Edit, contentDescription = "Editar regra", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { onRemoveRule(rule.id) },
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.DeleteOutline,
                                        contentDescription = "Remover regra",
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { showCreateDialog = true },
                modifier = Modifier.testTag("add_pronunciation_rule_btn")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Adicionar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Fechar") }
        }
    )

    if (showCreateDialog) {
        PronunciationRuleEditDialog(
            onPreview = onPreview,
            onSave = { orig, repl, mc -> onUpsertRule(orig, repl, mc, null) },
            onDismiss = { showCreateDialog = false }
        )
    }

    editingRule?.let { rule ->
        PronunciationRuleEditDialog(
            initialOriginal = rule.original,
            initialReplacement = rule.replacement,
            initialMatchCase = rule.matchCase,
            isEdit = true,
            onPreview = onPreview,
            onSave = { orig, repl, mc -> onUpsertRule(orig, repl, mc, rule.id) },
            onDismiss = { editingRule = null }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmartIndexAndChaptersSheet(
    book: BookEntity,
    chapters: List<ChapterEntity>,
    currentChapterIndex: Int,
    smartIndexState: AiTaskState<List<SmartIndexEntry>>,
    isCheckingUpdates: Boolean,
    speechRate: Float = 1.0f,
    downloadingChapterId: String? = null,
    currentVoiceKey: String = "",
    offlineAudioMetaByChapterId: Map<String, OfflineAudioMeta> = emptyMap(),
    onJumpToLocation: (chapterIndex: Int, charOffset: Int) -> Unit,
    onGenerateSmartIndex: () -> Unit,
    onCheckUpdates: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var activeTab by remember { mutableIntStateOf(0) }
    val downloadedCount = remember(chapters) {
        chapters.count { !it.audioFilePath.isNullOrBlank() && AudioExportEngine.isValidAudioFile(File(it.audioFilePath)) }
    }
    val chapterDurationsSec = remember(chapters, speechRate) {
        chapters.associate { ch ->
            ch.chapterIndex to estimateChapterRealDurationSec(
                text = ch.contentText,
                audioFilePath = ch.audioFilePath,
                speechRate = speechRate
            )
        }
    }
    val totalBookTtsSec = remember(chapterDurationsSec) {
        chapterDurationsSec.values.sum()
    }
    val chapterHeadingsMap = remember(chapters) {
        chapters.associate { ch -> ch.id to parseChapterHeadingsJson(ch.headingsJson) }
    }
    val headingDurationsMap = remember(chapters, chapterHeadingsMap, speechRate) {
        chapters.associate { ch ->
            val hs = chapterHeadingsMap[ch.id].orEmpty()
            val textLen = ch.contentText.length
            val durs = if (hs.isEmpty()) {
                emptyList()
            } else {
                hs.mapIndexed { hIdx, heading ->
                    val startOff = heading.charOffset.coerceIn(0, textLen)
                    val endOff = (hs.getOrNull(hIdx + 1)?.charOffset ?: textLen).coerceIn(startOff, textLen)
                    val estLen = endOff - startOff
                    if (estLen <= 0) 15
                    else estimateChapterTtsSeconds(ch.contentText.substring(startOff, endOff), speechRate)
                }
            }
            ch.id to durs
        }
    }

    val secondaryPageFilter = remember(chapters) {
        val genericRegex = Regex("^Página\\s+\\d+$", RegexOption.IGNORE_CASE)
        val continuationRegex = Regex("^.+\\s+•\\s+Pág\\.\\s+\\d+$")
        val hasAnySecondary = chapters.any { ch ->
            val t = ch.title.trim()
            genericRegex.matches(t) || continuationRegex.matches(t)
        }
        val primary = chapters.filter { ch ->
            val t = ch.title.trim()
            val isSecondary = genericRegex.matches(t) || continuationRegex.matches(t)
            !isSecondary || chapterHeadingsMap[ch.id].orEmpty().isNotEmpty()
        }
        hasAnySecondary to primary
    }
    val hasGenericPages = secondaryPageFilter.first
    val realTitledChapters = secondaryPageFilter.second
    val canFilterChaptersOnly = hasGenericPages && realTitledChapters.isNotEmpty()
    var showChaptersOnly by remember(book.id, canFilterChaptersOnly) {
        mutableStateOf(canFilterChaptersOnly && realTitledChapters.size >= 2)
    }
    val displayedChapters = remember(chapters, realTitledChapters, showChaptersOnly, canFilterChaptersOnly) {
        if (canFilterChaptersOnly && showChaptersOnly) realTitledChapters else chapters
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.88f)
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Índice & Capítulos (${chapters.size})", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        text = buildString {
                            append(book.title)
                            append(" • TTS total (")
                            append(String.format("%.2gx", speechRate))
                            append("): ")
                            append(formatTtsDurationPt(totalBookTtsSec))
                            if (downloadedCount > 0) {
                                append(" • ")
                                append(downloadedCount)
                                append(" offline")
                            }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (!book.sourceUrl.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = onCheckUpdates,
                        enabled = !isCheckingUpdates,
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("sheet_check_updates_btn")
                    ) {
                        if (isCheckingUpdates) {
                            CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                        }
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            if (book.newChaptersCount > 0) "Novos (+${book.newChaptersCount})" else "Atualizar",
                            maxLines = 1
                        )
                    }
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = activeTab == 0,
                    onClick = { activeTab = 0 },
                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                    modifier = Modifier.testTag("tab_index_structure")
                ) {
                    Text("Capítulos", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                SegmentedButton(
                    selected = activeTab == 1,
                    onClick = { activeTab = 1 },
                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                    icon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.testTag("tab_index_smart_ai")
                ) {
                    Text("IA Índice", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }

            if (activeTab == 0) {
                if (canFilterChaptersOnly) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilterChip(
                            selected = showChaptersOnly,
                            onClick = { showChaptersOnly = true },
                            label = { Text("Capítulos (${realTitledChapters.size})", maxLines = 1) },
                            modifier = Modifier.testTag("filter_chapters_only_chip")
                        )
                        FilterChip(
                            selected = !showChaptersOnly,
                            onClick = { showChaptersOnly = false },
                            label = { Text("Todas as Páginas (${chapters.size})", maxLines = 1) },
                            modifier = Modifier.testTag("filter_all_pages_chip")
                        )
                    }
                }

                val initialChapterListIdx = remember(book.id, showChaptersOnly) {
                    displayedChapters.indexOfFirst { it.chapterIndex >= currentChapterIndex }
                        .takeIf { it >= 0 }
                        ?: (displayedChapters.size - 1).coerceAtLeast(0)
                }
                val chaptersListState = rememberLazyListState(initialFirstVisibleItemIndex = initialChapterListIdx)
                LazyColumn(
                    state = chaptersListState,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(bottom = 20.dp)
                ) {
                    items(
                        items = displayedChapters,
                        key = { it.id }
                    ) { ch ->
                        val isCurrent = ch.chapterIndex == currentChapterIndex
                        val headings = chapterHeadingsMap[ch.id].orEmpty()
                        val chHeadDurs = headingDurationsMap[ch.id].orEmpty()
                        val chDurSec = chapterDurationsSec[ch.chapterIndex] ?: 15

                        Card(
                            onClick = {
                                onDismiss()
                                onJumpToLocation(ch.chapterIndex, 0)
                            },
                            colors = CardDefaults.cardColors(
                                containerColor = if (isCurrent) theme.primaryContainer else theme.surfaceVariant
                            ),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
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
                                    Text(
                                        text = ch.title,
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = if (isCurrent) theme.onPrimaryContainer else theme.onSurface,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Surface(
                                            color = if (isCurrent) theme.primary.copy(alpha = 0.22f) else theme.background.copy(alpha = 0.65f),
                                            shape = RoundedCornerShape(8.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.Schedule,
                                                    contentDescription = null,
                                                    tint = if (isCurrent) theme.onPrimaryContainer else theme.primary,
                                                    modifier = Modifier.size(12.dp)
                                                )
                                                Text(
                                                    text = formatTtsDurationPt(chDurSec),
                                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                    color = if (isCurrent) theme.onPrimaryContainer else theme.primary
                                                )
                                            }
                                        }
                                        val isDownloadingThis = downloadingChapterId != null && downloadingChapterId == ch.id
                                        val isDownloaded = remember(ch.id, ch.audioFilePath) {
                                            !ch.audioFilePath.isNullOrBlank() && AudioExportEngine.isValidAudioFile(File(ch.audioFilePath))
                                        }
                                        val chMeta = remember(ch.id, ch.audioFilePath, offlineAudioMetaByChapterId) {
                                            if (!isDownloaded) null
                                            else offlineAudioMetaByChapterId[ch.id] ?: OfflineAudioMetadataStore.readMeta(ch.id, ch.audioFilePath)
                                        }
                                        val isMismatch = isDownloaded &&
                                            currentVoiceKey.isNotBlank() &&
                                            chMeta != null &&
                                            !OfflineAudioMetadataStore.doesVoiceMatch(chMeta, currentVoiceKey)
                                        if (isDownloadingThis) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(16.dp),
                                                strokeWidth = 2.dp
                                            )
                                        } else if (isDownloaded) {
                                            val badgeColor = if (isMismatch) theme.secondary else theme.primary
                                            Surface(
                                                color = if (isCurrent) badgeColor.copy(alpha = 0.24f) else badgeColor.copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Rounded.CloudDone,
                                                        contentDescription = if (isMismatch) "Offline com voz diferente" else "Áudio offline disponível",
                                                        tint = if (isCurrent) theme.onPrimaryContainer else badgeColor,
                                                        modifier = Modifier.size(13.dp)
                                                    )
                                                    Text(
                                                        text = chMeta?.voiceDisplayName
                                                            ?.takeIf { it.isNotBlank() }
                                                            ?.substringBefore(" (")
                                                            ?.take(12)
                                                            ?: "Offline",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                        color = if (isCurrent) theme.onPrimaryContainer else badgeColor,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                val visibleSubheadings = headings.filterNot { h ->
                                    h.charOffset < 120 && h.title.trim().equals(ch.title.trim(), ignoreCase = true)
                                }
                                if (visibleSubheadings.isNotEmpty()) {
                                    visibleSubheadings.take(14).forEachIndexed { hIdx, heading ->
                                        val origIdx = headings.indexOf(heading).takeIf { it >= 0 } ?: hIdx
                                        val subDurSec = chHeadDurs.getOrNull(origIdx) ?: 15
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(10.dp))
                                                .clickable {
                                                    onDismiss()
                                                    onJumpToLocation(ch.chapterIndex, heading.charOffset)
                                                }
                                                .padding(
                                                    start = ((heading.level - 1).coerceIn(0, 3) * 10).dp,
                                                    top = 4.dp,
                                                    bottom = 4.dp,
                                                    end = 4.dp
                                                ),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.SubdirectoryArrowRight,
                                                contentDescription = null,
                                                tint = theme.primary,
                                                modifier = Modifier.size(15.dp)
                                            )
                                            Text(
                                                text = heading.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = if (isCurrent) theme.onPrimaryContainer else theme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = formatTtsDurationPt(subDurSec),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = theme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                Button(
                    onClick = onGenerateSmartIndex,
                    enabled = smartIndexState !is AiTaskState.Loading,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("generate_smart_index_btn")
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        if (smartIndexState is AiTaskState.Loading) "Mapeando capítulos e subcapítulos..."
                        else "Gerar Índice Inteligente Completo"
                    )
                }

                when (smartIndexState) {
                    is AiTaskState.Loading -> {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(22.dp))
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Analisando capítulos, títulos e subcapítulos...")
                        }
                    }
                    is AiTaskState.Error -> {
                        Text(
                            text = smartIndexState.message,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    is AiTaskState.Success -> {
                        if (smartIndexState.data.isEmpty()) {
                            Text(
                                text = "Não foram encontradas subdivisões adicionais neste texto.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = theme.onSurfaceVariant,
                                modifier = Modifier.weight(1f)
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                                contentPadding = PaddingValues(bottom = 20.dp)
                            ) {
                                itemsIndexed(smartIndexState.data) { idx, entry ->
                                    val (resolvedChIdx, resolvedChapterTitle, resolvedOffset) = remember(
                                        chapters,
                                        entry.chapterIndex,
                                        entry.title,
                                        entry.chapterTitle,
                                        entry.subchapterTitle
                                    ) {
                                        com.example.data.remote.GeminiReaderService.resolveSmartIndexTarget(
                                            chapters = chapters,
                                            rawChapterIndex = entry.chapterIndex,
                                            entryTitle = entry.title,
                                            entryChapterTitle = entry.chapterTitle,
                                            subTitle = entry.subchapterTitle
                                        )
                                    }
                                    val finalOffset = if (entry.charOffset > 0) entry.charOffset else resolvedOffset
                                    val chapter = chapters.firstOrNull { it.chapterIndex == resolvedChIdx }
                                    val entrySeconds = if (chapter != null) {
                                        val nextInSameChapter = smartIndexState.data
                                            .getOrNull(idx + 1)
                                            ?.takeIf { it.chapterIndex == resolvedChIdx }
                                            ?.charOffset ?: chapter.contentText.length
                                        val startPos = finalOffset.coerceIn(0, chapter.contentText.length)
                                        val endPos = nextInSameChapter.coerceIn(startPos, chapter.contentText.length)
                                        val slice = if (endPos > startPos + 20) {
                                            chapter.contentText.substring(startPos, endPos)
                                        } else {
                                            chapter.contentText
                                        }
                                        estimateChapterTtsSeconds(slice, speechRate)
                                    } else {
                                        chapterDurationsSec[resolvedChIdx] ?: 60
                                    }
                                    val indentDp = ((entry.level - 1).coerceIn(0, 2) * 14).dp
                                    val displayCapNumber = (chapters.indexOfFirst { it.chapterIndex == resolvedChIdx }
                                        .takeIf { it >= 0 } ?: resolvedChIdx) + 1

                                    Card(
                                        onClick = {
                                            onDismiss()
                                            onJumpToLocation(resolvedChIdx, finalOffset)
                                        },
                                        colors = CardDefaults.cardColors(
                                            containerColor = if (entry.level <= 1) theme.surfaceVariant else theme.surfaceVariant.copy(alpha = 0.72f)
                                        ),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(start = indentDp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(5.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Surface(
                                                    color = theme.primaryContainer,
                                                    shape = RoundedCornerShape(8.dp),
                                                    modifier = Modifier.weight(1f, fill = false)
                                                ) {
                                                    Text(
                                                        text = "Cap. $displayCapNumber • $resolvedChapterTitle",
                                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                                        color = theme.onPrimaryContainer,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                                    )
                                                }
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Surface(
                                                    color = theme.background.copy(alpha = 0.7f),
                                                    shape = RoundedCornerShape(8.dp)
                                                ) {
                                                    Row(
                                                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                                                    ) {
                                                        Icon(
                                                            Icons.Rounded.Schedule,
                                                            contentDescription = null,
                                                            tint = theme.primary,
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                        Text(
                                                            text = formatTtsDurationPt(entrySeconds),
                                                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                                            color = theme.primary
                                                        )
                                                    }
                                                }
                                            }

                                            Text(
                                                text = entry.title,
                                                style = if (entry.level <= 1) {
                                                    MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                                } else {
                                                    MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                                                }
                                            )
                                            if (entry.subchapterTitle.isNotBlank() && !entry.subchapterTitle.equals(entry.title, ignoreCase = true)) {
                                                Text(
                                                    text = "Subseção: ${entry.subchapterTitle}",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    color = theme.primary
                                                )
                                            }
                                            if (entry.topicSummary.isNotBlank()) {
                                                Text(
                                                    text = entry.topicSummary,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = theme.onSurfaceVariant
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    else -> {
                        Text(
                            text = "Organiza automaticamente capítulos, títulos, subcapítulos e calcula o tempo falado em TTS na sua velocidade atual (${String.format("%.2gx", speechRate)}).",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurfaceVariant,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        }
    }
}

internal fun estimateChapterRealDurationSec(
    text: String,
    audioFilePath: String?,
    speechRate: Float,
    sentencePauseMs: Int = 160
): Int {
    val safeRate = speechRate.coerceIn(0.5f, 3.0f)
    if (!audioFilePath.isNullOrBlank()) {
        val audioSec = AudioExportEngine.readAudioDurationSecondsFast(audioFilePath)
        if (audioSec > 0f) {
            return (audioSec / safeRate).roundToInt().coerceAtLeast(1)
        }
    }
    return estimateChapterTtsSeconds(text, safeRate, sentencePauseMs)
}

internal fun readWavDurationSecondsFast(filePath: String): Float {
    return try {
        val f = File(filePath)
        if (!f.exists() || f.length() <= 44L) return 0f
        java.io.RandomAccessFile(f, "r").use { raf ->
            val header = ByteArray(44)
            if (raf.read(header) < 44) return 0f
            val riff = String(header, 0, 4, Charsets.US_ASCII)
            val wave = String(header, 8, 4, Charsets.US_ASCII)
            if (riff != "RIFF" || wave != "WAVE") return 0f
            val byteRate = (header[28].toInt() and 0xFF) or
                ((header[29].toInt() and 0xFF) shl 8) or
                ((header[30].toInt() and 0xFF) shl 16) or
                ((header[31].toInt() and 0xFF) shl 24)
            if (byteRate <= 0) return 0f
            val dataBytes = (f.length() - 44L).coerceAtLeast(0L)
            dataBytes.toFloat() / byteRate.toFloat()
        }
    } catch (_: Exception) {
        0f
    }
}

internal fun estimateChapterTtsSeconds(text: String, speechRate: Float, sentencePauseMs: Int = 160): Int {
    if (text.isBlank()) return 15
    var chars = 0
    var sentences = 0
    for (i in 0 until text.length) {
        val ch = text[i]
        if (!ch.isWhitespace()) {
            chars++
            if (ch == '.' || ch == '!' || ch == '?') sentences++
        }
    }
    if (chars == 0) return 15
    val safeRate = speechRate.coerceIn(0.5f, 3.0f)
    // Calibrated Portuguese TTS speed (~12.4 non-whitespace chars/sec ≈ 14.2 raw chars/sec) plus sentence pauses.
    val speechSec = chars / (12.4f * safeRate)
    val pauseSec = (sentences * sentencePauseMs.coerceIn(0, 800)) / 1000f
    return (speechSec + pauseSec).roundToInt().coerceAtLeast(5)
}

private fun formatTtsDurationPt(seconds: Int): String {
    val safe = seconds.coerceAtLeast(0)
    val hrs = safe / 3600
    val mins = (safe % 3600) / 60
    return when {
        hrs > 0 && mins > 0 -> "${hrs}h ${mins}min"
        hrs > 0 -> "${hrs}h"
        mins >= 1 -> "$mins min"
        else -> "<1 min"
    }
}
