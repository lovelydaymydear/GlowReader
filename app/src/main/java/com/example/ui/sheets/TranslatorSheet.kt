package com.example.ui.sheets

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.layout.heightIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.AudioNarrationMode
import com.example.data.local.ChapterEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.TranslationDisplayMode
import com.example.ui.AiTaskState
import com.example.ui.BookTranslationTask
import com.example.ui.theme.LocalReaderTheme

/**
 * Standalone Translator sheet accessible directly from the Reader (separate from AI tools).
 * Supports translating the active chapter, translating the entire book with progress,
 * toggling Original/Translated/Bilingual modes, and choosing the translator engine.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TranslatorSheet(
    chapter: ChapterEntity,
    totalChapters: Int,
    preferences: ReaderPreferences,
    audioState: com.example.engine.AudioPlaybackUiState = com.example.engine.AudioPlaybackUiState(),
    translationVoiceActions: TranslationVoiceActions = TranslationVoiceActions(),
    translationState: AiTaskState<String>,
    bookTranslationProgress: Pair<Int, Int>?,
    showTranslated: Boolean,
    onSelectTargetLang: (String) -> Unit,
    onSelectTextEngine: (String) -> Unit,
    onSelectWordEngine: (String) -> Unit,
    onBilingualAutoVoiceChange: (Boolean) -> Unit,
    onTranslateChapter: (String) -> Unit,
    onCancelChapterTranslation: () -> Unit = {},
    onTranslateEntireBook: (String) -> Unit,
    onRetranslateEntireBook: (String) -> Unit = { onTranslateEntireBook(it) },
    onCancelBookTranslation: () -> Unit,
    backgroundBookTranslations: List<BookTranslationTask> = emptyList(),
    onCancelBackgroundBookTranslation: (String) -> Unit = {},
    onToggleTranslatedView: (Boolean) -> Unit,
    onSelectTranslationDisplayMode: (TranslationDisplayMode) -> Unit = { mode ->
        onToggleTranslatedView(mode == TranslationDisplayMode.TRANSLATED)
    },
    onListenBilingual: () -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedLang by remember(preferences.translationTargetLang) {
        mutableStateOf(preferences.translationTargetLang.ifBlank { "Português" })
    }
    val languages = listOf("Português", "Inglês", "Espanhol", "Francês", "Alemão", "Italiano", "Japonês", "Chinês")
    val engines = listOf(
        "AUTO" to "Auto",
        "GOOGLE_WEB" to "Google",
        "MYMEMORY" to "MyMemory",
        "LIBRETRANSLATE" to "LibreTranslate",
        "AI" to "IA"
    )
    val hasTranslation = !chapter.translatedText.isNullOrBlank()
    val isChapterBusy = translationState is AiTaskState.Loading || translationState is AiTaskState.Streaming
    val isBookBusy = bookTranslationProgress != null

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = theme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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
                    Icon(Icons.Rounded.Translate, contentDescription = null, tint = theme.primary)
                    Column {
                        Text(
                            text = "Tradutor",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = theme.onSurface
                        )
                        Text(
                            text = "Cap. ${chapter.chapterIndex + 1} de $totalChapters • ${chapter.title}",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.testTag("translator_sheet_close")) {
                    Icon(Icons.Rounded.Close, contentDescription = "Fechar tradutor")
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Idioma de destino", style = MaterialTheme.typography.labelLarge, color = theme.onSurface)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    languages.forEach { lang ->
                        FilterChip(
                            selected = selectedLang.equals(lang, ignoreCase = true),
                            onClick = {
                                selectedLang = lang
                                onSelectTargetLang(lang)
                            },
                            label = { Text(lang) },
                            modifier = Modifier.testTag("translator_lang_${lang.lowercase()}")
                        )
                    }
                }
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = theme.background),
                border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.25f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Tradutor para capítulos / texto", style = MaterialTheme.typography.labelLarge, color = theme.onSurface)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        engines.forEach { (key, label) ->
                            FilterChip(
                                selected = preferences.preferredTranslatorEngine == key,
                                onClick = { onSelectTextEngine(key) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("translator_text_engine_${key.lowercase()}")
                            )
                        }
                    }

                    Text("Tradutor para palavras selecionadas", style = MaterialTheme.typography.labelLarge, color = theme.onSurface)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        engines.forEach { (key, label) ->
                            FilterChip(
                                selected = preferences.preferredWordTranslatorEngine == key,
                                onClick = { onSelectWordEngine(key) },
                                label = { Text(label) },
                                modifier = Modifier.testTag("translator_word_engine_${key.lowercase()}")
                            )
                        }
                    }

                    Text(
                        text = if (preferences.preferredTranslatorEngine == "AUTO") {
                            "Modo Auto: tenta Google, depois MyMemory e LibreTranslate se um falhar."
                        } else {
                            "Cada motor funciona de forma independente (não mistura com Google nem outros tradutores)."
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = { onTranslateChapter(selectedLang) },
                    enabled = !isChapterBusy,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("translate_chapter_action")
                ) {
                    Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text(if (isChapterBusy) "Traduzindo..." else "Este capítulo")
                }
                OutlinedButton(
                    onClick = { onTranslateEntireBook(selectedLang) },
                    enabled = !isBookBusy && totalChapters > 0,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("translate_book_action")
                ) {
                    Icon(Icons.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Livro todo")
                }
            }

            if (hasTranslation && !isBookBusy && totalChapters > 0) {
                OutlinedButton(
                    onClick = { onRetranslateEntireBook(selectedLang) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("retranslate_book_action")
                ) {
                    Text("Retraduzir livro completo ($selectedLang)")
                }
            }

            if (isChapterBusy) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = theme.primary.copy(alpha = 0.08f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (translationState is AiTaskState.Streaming) "Recebendo tradução..." else "Traduzindo capítulo...",
                                style = MaterialTheme.typography.labelLarge,
                                color = theme.primary
                            )
                            OutlinedButton(
                                onClick = onCancelChapterTranslation,
                                modifier = Modifier.testTag("cancel_chapter_translation_button")
                            ) {
                                Text("Parar")
                            }
                        }
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            if (bookTranslationProgress != null) {
                val (done, total) = bookTranslationProgress
                val frac = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
                Card(
                    colors = CardDefaults.cardColors(containerColor = theme.primary.copy(alpha = 0.1f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "Traduzindo este livro: $done / $total capítulos",
                                style = MaterialTheme.typography.labelLarge,
                                color = theme.primary
                            )
                            OutlinedButton(
                                onClick = onCancelBookTranslation,
                                modifier = Modifier.testTag("cancel_book_translation_button")
                            ) {
                                Text("Parar")
                            }
                        }
                        LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                    }
                }
            }

            if (backgroundBookTranslations.isNotEmpty()) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = theme.background),
                    border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.25f)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "Outros livros a traduzir em segundo plano (não bloqueiam este livro):",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onSurfaceVariant
                        )
                        backgroundBookTranslations.forEach { bgTask ->
                            val bgFrac = if (bgTask.total > 0) (bgTask.done.toFloat() / bgTask.total.toFloat()).coerceIn(0f, 1f) else 0f
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = bgTask.bookTitle,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = theme.onSurface,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = "${bgTask.done}/${bgTask.total} • ${bgTask.targetLang}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = theme.onSurfaceVariant
                                        )
                                    }
                                    OutlinedButton(onClick = { onCancelBackgroundBookTranslation(bgTask.bookId) }) {
                                        Text("Parar")
                                    }
                                }
                                LinearProgressIndicator(progress = { bgFrac }, modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }

            if (translationState is AiTaskState.Error) {
                Text(
                    text = translationState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = theme.background),
                border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.25f)),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            "Exibição no leitor",
                            style = MaterialTheme.typography.labelLarge,
                            color = theme.onSurface
                        )
                        Text(
                            text = if (hasTranslation) {
                                "Escolha Original, Bilíngue (Original + Tradução juntos) ou Apenas Tradução (${chapter.translatedLanguage ?: selectedLang})."
                            } else {
                                "Traduza o capítulo primeiro para ver o Original + Tradução juntos."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onSurfaceVariant
                        )
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            TranslationDisplayMode.entries.forEachIndexed { idx, mode ->
                                SegmentedButton(
                                    selected = preferences.translationDisplayMode == mode,
                                    onClick = { onSelectTranslationDisplayMode(mode) },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        idx,
                                        TranslationDisplayMode.entries.size
                                    ),
                                    modifier = Modifier.testTag("translator_display_mode_${mode.name.lowercase()}")
                                ) {
                                    Text(mode.shortLabel, maxLines = 1)
                                }
                            }
                        }
                        if (preferences.translationDisplayMode != TranslationDisplayMode.ORIGINAL ||
                            preferences.audioNarrationMode != AudioNarrationMode.ORIGINAL ||
                            showTranslated
                        ) {
                            OutlinedButton(
                                onClick = { onSelectTranslationDisplayMode(TranslationDisplayMode.ORIGINAL) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("disable_translation_button")
                            ) {
                                Icon(Icons.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("Desativar tradução e voltar ao Original", maxLines = 1)
                            }
                        }
                    }

                    val resolvedTranslationActions = remember(translationVoiceActions, onBilingualAutoVoiceChange) {
                        if (translationVoiceActions == TranslationVoiceActions()) {
                            translationVoiceActions.copy(onAutoVoiceChange = onBilingualAutoVoiceChange)
                        } else {
                            translationVoiceActions
                        }
                    }
                    TranslationVoiceSelectorSection(
                        preferences = preferences,
                        audioState = audioState,
                        actions = resolvedTranslationActions,
                        tagPrefix = "translator_translation_voice"
                    )

                    OutlinedButton(
                        onClick = {
                            onListenBilingual()
                            onDismiss()
                        },
                        enabled = hasTranslation,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("listen_bilingual_button")
                    ) {
                        Icon(Icons.Rounded.Headphones, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Ouvir Original + Tradução (Bilíngue)")
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}
