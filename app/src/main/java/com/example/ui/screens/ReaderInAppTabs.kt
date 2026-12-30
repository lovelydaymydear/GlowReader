package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Tune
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
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import com.example.data.local.AiProviderOption
import com.example.data.local.ChapterEntity
import com.example.data.local.ReaderLayoutStyle
import com.example.data.local.ReaderPreferences
import com.example.data.local.ReaderReadingMode
import com.example.data.local.TranslationDisplayMode
import com.example.data.local.UserAiSettings
import com.example.data.remote.DictionaryLookupResult
import com.example.data.remote.SmartBookmarkSuggestion
import com.example.data.remote.SmartChapterInsight
import com.example.ui.AiTaskState
import com.example.ui.ChapterSearchMatch
import com.example.ui.GeminiChatMessage
import com.example.ui.components.LayoutThemePickerSection
import com.example.ui.theme.AccentColorOption
import com.example.ui.theme.AppBrandIconStyle
import com.example.ui.theme.AppIconPack
import com.example.ui.theme.AppTabPosition
import com.example.ui.theme.LocalOuterChromeInsets
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.PlayerVisualStyle
import com.example.ui.theme.ReaderFontOption
import com.example.ui.theme.ReaderThemeMode
import com.example.ui.theme.deriveBookCoverAccents
import com.example.ui.theme.deriveBookCoverPalette
import kotlin.math.roundToInt

@Composable
fun ReaderSearchTab(
    bookTitle: String,
    searchQuery: String,
    searchResults: List<ChapterSearchMatch>,
    dictionaryState: AiTaskState<DictionaryLookupResult>,
    onSearchQueryChange: (String) -> Unit,
    onSelectMatch: (ChapterSearchMatch) -> Unit,
    onLookupTermWithGemini: (String) -> Unit,
    onTranslateTermDirect: (String) -> Unit = onLookupTermWithGemini
) {
    val theme = LocalReaderTheme.current
    val context = LocalContext.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchQueryChange,
            placeholder = { Text("Pesquisar no texto de \"$bookTitle\"...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = theme.primary) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = theme.glassSurfaceStrong,
                unfocusedContainerColor = theme.glassSurface,
                unfocusedBorderColor = theme.glassBorder
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("in_reader_search_input")
        )

        if (searchQuery.trim().isNotEmpty()) {
            val trimmed = searchQuery.trim()
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AssistChip(
                    onClick = { onTranslateTermDirect(trimmed) },
                    leadingIcon = {
                        Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("Traduzir \"$trimmed\"") }
                )
                AssistChip(
                    onClick = { onLookupTermWithGemini(trimmed) },
                    leadingIcon = {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("Definir \"$trimmed\"") }
                )
                AssistChip(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://www.dicio.com.br/pesquisa.php?q=${Uri.encode(trimmed)}")
                                )
                            )
                        }
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("Dicio") }
                )
                AssistChip(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(
                                    Intent.ACTION_VIEW,
                                    Uri.parse("https://translate.google.com/?sl=auto&tl=pt&text=${Uri.encode(trimmed)}")
                                )
                            )
                        }
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.Translate, contentDescription = null, modifier = Modifier.size(16.dp))
                    },
                    label = { Text("Tradutor") }
                )
            }
        }

        // Inline Gemini dictionary card if user asked for a definition inside search tab
        when (dictionaryState) {
            is AiTaskState.Loading -> {
                Surface(
                    color = theme.surface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text("Consultando definição com IA...", style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
            is AiTaskState.Success -> {
                val d = dictionaryState.data
                Card(
                    colors = CardDefaults.cardColors(containerColor = theme.primaryContainer.copy(alpha = 0.65f)),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "${d.term} (${d.partOfSpeech})",
                            style = MaterialTheme.typography.titleMedium,
                            color = theme.onPrimaryContainer
                        )
                        if (d.translation.isNotBlank()) {
                            Text(
                                text = "Tradução: ${d.translation}",
                                style = MaterialTheme.typography.labelLarge,
                                color = theme.primary
                            )
                        }
                        Text(
                            text = d.definitionPt,
                            style = MaterialTheme.typography.bodyMedium,
                            color = theme.onPrimaryContainer
                        )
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

        if (searchQuery.trim().length < 2) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = theme.primary,
                        modifier = Modifier.size(40.dp)
                    )
                    Text(
                        text = "Pesquise em todo o livro",
                        style = MaterialTheme.typography.titleMedium,
                        color = theme.onBackground
                    )
                    Text(
                        text = "Digite ao menos 2 caracteres para localizar trechos em qualquer capítulo ou consultar definições instantaneamente.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = theme.onSurfaceVariant
                    )
                }
            }
        } else {
            Text(
                text = if (searchResults.isEmpty()) "Nenhuma ocorrência encontrada para \"${searchQuery.trim()}\""
                else "${searchResults.size} ${if (searchResults.size == 1) "ocorrência encontrada" else "ocorrências encontradas"}",
                style = MaterialTheme.typography.labelLarge,
                color = theme.onSurfaceVariant
            )

            val navBottomPad = if (!LocalOuterChromeInsets.current.hasOuterBottomBar) {
                WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            } else 0.dp
            LazyColumn(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                contentPadding = PaddingValues(bottom = 16.dp + navBottomPad)
            ) {
                items(searchResults, key = { it.id }) { match ->
                    val highlightedSnippet = remember(match) {
                        buildAnnotatedString {
                            append(match.snippet)
                            val start = match.matchStartInSnippet
                            val end = (start + match.matchLength).coerceAtMost(match.snippet.length)
                            if (end > start) {
                                addStyle(
                                    style = SpanStyle(
                                        background = theme.wordHighlightBg,
                                        color = theme.wordHighlightText,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    start = start,
                                    end = end
                                )
                            }
                        }
                    }

                    Card(
                        onClick = { onSelectMatch(match) },
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = theme.surface),
                        border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("search_result_${match.chapterIndex}_${match.matchOffset}")
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Surface(
                                color = theme.primaryContainer,
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "Cap. ${match.chapterIndex + 1} • ${match.chapterTitle}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = theme.onPrimaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                            Text(
                                text = highlightedSnippet,
                                style = MaterialTheme.typography.bodyMedium,
                                color = theme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ReaderGeminiTab(
    bookTitle: String,
    chapter: ChapterEntity,
    chatMessages: List<GeminiChatMessage>,
    smartInsightState: AiTaskState<SmartChapterInsight>,
    translationState: AiTaskState<String>,
    selectedTargetLang: String,
    showTranslated: Boolean,
    aiSettings: UserAiSettings = UserAiSettings(),
    preferredTranslatorEngine: String = "AUTO",
    onSelectAiProvider: (AiProviderOption) -> Unit = {},
    onSelectAiModel: (AiProviderOption, String) -> Unit = { _, _ -> },
    onSaveAiApiKey: (AiProviderOption, String) -> Unit = { _, _ -> },
    onSelectActiveGeminiApiKey: (String) -> Unit = {},
    onPreferredTranslatorEngineChange: (String) -> Unit = {},
    onOpenAiSettings: () -> Unit = {},
    onSendMessage: (String) -> Unit,
    onRegenerateMessage: (String) -> Unit = {},
    onClearChat: () -> Unit,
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
    isAiAudioPlaying: Boolean = false,
    activeAiAudioText: String = "",
    onListenAiResponse: (title: String, text: String) -> Unit = { _, _ -> },
    onStopAiAudio: () -> Unit = {},
    onSaveResponseAsNote: (questionPrompt: String, answerText: String) -> Unit = { _, _ -> }
) {
    val theme = LocalReaderTheme.current
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    var copiedMessageId by remember { mutableStateOf<String?>(null) }
    var savedNoteMessageIds by remember { mutableStateOf(setOf<String>()) }
    LaunchedEffect(copiedMessageId) {
        if (copiedMessageId != null) {
            delay(2000L)
            copiedMessageId = null
        }
    }
    var promptDraft by remember { mutableStateOf("") }
    var showSmartTools by remember { mutableStateOf(false) }
    var showModelConfig by remember(aiSettings.provider) {
        mutableStateOf(aiSettings.provider == AiProviderOption.NONE)
    }
    var chosenLang by remember(selectedTargetLang) { mutableStateOf(selectedTargetLang) }
    val languages = listOf("Português", "Inglês", "Espanhol", "Francês", "Alemão", "Italiano")
    val listState = rememberLazyListState()
    val activeProvider = aiSettings.provider
    val activeAiLabel = if (activeProvider == AiProviderOption.NONE) "Assistente IA" else activeProvider.shortLabel
    val effectiveConfigProvider = if (activeProvider == AiProviderOption.NONE) AiProviderOption.GEMINI_API else activeProvider
    var modelInput by remember(effectiveConfigProvider, aiSettings.modelFor(effectiveConfigProvider)) {
        mutableStateOf(aiSettings.modelFor(effectiveConfigProvider))
    }
    var apiKeyInput by remember(effectiveConfigProvider, aiSettings.apiKeyFor(effectiveConfigProvider)) {
        mutableStateOf(aiSettings.apiKeyFor(effectiveConfigProvider))
    }
    var keySavedFeedback by remember { mutableStateOf(false) }

    LaunchedEffect(chatMessages.size, chatMessages.lastOrNull()?.text?.length) {
        if (chatMessages.isNotEmpty()) {
            listState.animateScrollToItem(chatMessages.lastIndex)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
    ) {
        // Quick Action Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(theme.glassSurface)
                .padding(horizontal = 14.dp, vertical = 10.dp),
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
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = theme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "$activeAiLabel no Leitor • ${chapter.title}",
                        style = MaterialTheme.typography.titleSmall,
                        color = theme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { showModelConfig = !showModelConfig }) {
                        Icon(
                            Icons.Rounded.Tune,
                            contentDescription = "Modelo Gemini e Chave API",
                            tint = if (showModelConfig) theme.primary else theme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { showSmartTools = !showSmartTools }) {
                        Text(if (showSmartTools) "Ocultar" else "Resumo & Tradução")
                    }
                    if (chatMessages.isNotEmpty()) {
                        IconButton(onClick = onClearChat) {
                            Icon(
                                Icons.Rounded.DeleteSweep,
                                contentDescription = "Limpar conversa",
                                tint = theme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (showSmartTools) {
                Surface(
                    color = theme.background,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.25f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier
                            .padding(12.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = onAnalyzeChapter,
                                enabled = smartInsightState !is AiTaskState.Loading,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    if (smartInsightState is AiTaskState.Loading) "Analisando..."
                                    else "Capítulo Inteligente",
                                    maxLines = 1
                                )
                            }
                            Button(
                                onClick = { onTranslateChapter(chosenLang) },
                                enabled = translationState !is AiTaskState.Loading,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Traduzir ($chosenLang)", maxLines = 1)
                            }
                        }

                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            languages.forEach { lang ->
                                FilterChip(
                                    selected = chosenLang == lang,
                                    onClick = { chosenLang = lang },
                                    label = { Text(lang) }
                                )
                            }
                        }

                        Text("Motor do Tradutor:", style = MaterialTheme.typography.labelMedium, color = theme.onSurfaceVariant)
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            listOf(
                                "AUTO" to "Auto",
                                "GOOGLE_WEB" to "Google",
                                "MYMEMORY" to "MyMemory",
                                "LIBRETRANSLATE" to "LibreTranslate",
                                "AI" to "Somente IA Ativa"
                            ).forEach { (key, label) ->
                                FilterChip(
                                    selected = preferredTranslatorEngine == key,
                                    onClick = { onPreferredTranslatorEngineChange(key) },
                                    label = { Text(label) }
                                )
                            }
                        }

                        if (!chapter.translatedText.isNullOrBlank() || translationState is AiTaskState.Success) {
                            Text(
                                "Exibir na aba Leitura:",
                                style = MaterialTheme.typography.labelMedium,
                                color = theme.onSurfaceVariant
                            )
                            Row(
                                modifier = Modifier.horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                TranslationDisplayMode.entries.forEach { mode ->
                                    FilterChip(
                                        selected = translationDisplayMode == mode,
                                        onClick = { onSelectTranslationDisplayMode(mode) },
                                        label = { Text(mode.shortLabel) }
                                    )
                                }
                            }
                        }

                        if (smartInsightState is AiTaskState.Success) {
                            val insight = smartInsightState.data
                            Text(insight.summary, style = MaterialTheme.typography.bodyMedium)
                            if (insight.themes.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    insight.themes.forEach { tag ->
                                        AssistChip(onClick = {}, label = { Text(tag) })
                                    }
                                }
                            }
                            insight.smartBookmarks.forEach { sug ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "★ ${sug.title}",
                                        style = MaterialTheme.typography.labelLarge,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(onClick = { onSaveSmartBookmark(sug) }) {
                                        Icon(Icons.Rounded.BookmarkAdd, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Marcar")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (showModelConfig || activeProvider == AiProviderOption.NONE) {
                Surface(
                    color = theme.surfaceVariant.copy(alpha = 0.72f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.28f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("in_reader_ai_config_panel")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (activeProvider == AiProviderOption.NONE) {
                                    "Escolha o provedor e modelo IA (uso 100% manual):"
                                } else {
                                    "Provedor, Modelo & Chave API (${activeProvider.shortLabel})"
                                },
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = theme.onSurface
                            )
                            if (activeProvider != AiProviderOption.NONE) {
                                TextButton(onClick = { showModelConfig = false }) {
                                    Text("Fechar")
                                }
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            AiProviderOption.entries
                                .filter { it != AiProviderOption.NONE }
                                .forEach { provider ->
                                    FilterChip(
                                        selected = activeProvider == provider,
                                        onClick = {
                                            onSelectAiProvider(provider)
                                            keySavedFeedback = false
                                        },
                                        label = { Text(provider.shortLabel, maxLines = 1) }
                                    )
                                }
                        }

                        val isGeminiSelected = effectiveConfigProvider == AiProviderOption.FIREBASE_GEMINI ||
                            effectiveConfigProvider == AiProviderOption.GEMINI_API
                        if (isGeminiSelected) {
                            Text("Modelo Gemini:", style = MaterialTheme.typography.labelSmall, color = theme.onSurfaceVariant)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                listOf(
                                    "gemini-3.5-flash-lite",
                                    "gemini-helium",
                                    "gemini-3.8-flash-lite",
                                    "gemini-3.8-flash",
                                    "gemini-3.6-flash"
                                ).forEach { preset ->
                                    FilterChip(
                                        selected = modelInput.trim().equals(preset, ignoreCase = true),
                                        onClick = {
                                            modelInput = preset
                                            onSelectAiModel(effectiveConfigProvider, preset)
                                        },
                                        label = { Text(preset, maxLines = 1) }
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedTextField(
                                value = modelInput,
                                onValueChange = { modelInput = it },
                                label = { Text("Modelo") },
                                singleLine = true,
                                modifier = Modifier.weight(1f)
                            )
                            Button(
                                onClick = {
                                    onSelectAiModel(effectiveConfigProvider, modelInput.trim())
                                }
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = "Aplicar modelo", modifier = Modifier.size(16.dp))
                            }
                        }

                        if (effectiveConfigProvider.requiresApiKey || effectiveConfigProvider == AiProviderOption.GEMINI_API) {
                            val savedGeminiKeys = if (effectiveConfigProvider == AiProviderOption.GEMINI_API) {
                                aiSettings.resolvedGeminiKeys()
                            } else {
                                emptyList()
                            }
                            if (savedGeminiKeys.isNotEmpty()) {
                                Text(
                                    text = "Chave Gemini ativa (troca automática no Erro 429):",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = theme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    savedGeminiKeys.forEach { entry ->
                                        val isActive = entry.id == aiSettings.activeGeminiEntry()?.id
                                        FilterChip(
                                            selected = isActive,
                                            onClick = { onSelectActiveGeminiApiKey(entry.id) },
                                            label = { Text("${entry.label} (${entry.maskedKey()})", maxLines = 1) }
                                        )
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                OutlinedTextField(
                                    value = apiKeyInput,
                                    onValueChange = {
                                        apiKeyInput = it
                                        keySavedFeedback = false
                                    },
                                    label = { Text("Chave API (${effectiveConfigProvider.shortLabel})") },
                                    placeholder = { Text(effectiveConfigProvider.keyHint) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    onClick = {
                                        if (activeProvider == AiProviderOption.NONE) {
                                            onSelectAiProvider(AiProviderOption.GEMINI_API)
                                        }
                                        onSaveAiApiKey(effectiveConfigProvider, apiKeyInput.trim())
                                        keySavedFeedback = true
                                    }
                                ) {
                                    Icon(Icons.Rounded.Key, contentDescription = "Salvar chave", modifier = Modifier.size(16.dp))
                                }
                            }
                            if (keySavedFeedback) {
                                Text(
                                    text = "Chave API salva no leitor!",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = theme.primary
                                )
                            }
                        }

                        OutlinedButton(
                            onClick = onOpenAiSettings,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Abrir Definições Completas de IA")
                        }
                    }
                }
            }

            // Quick Prompt Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val quickPrompts = listOf(
                    "Resuma este capítulo em 4 tópicos",
                    "Explique as ideias ou termos mais difíceis",
                    "Crie 3 perguntas de revisão sobre o texto",
                    "Quais são os temas centrais aqui?"
                )
                quickPrompts.forEach { suggestion ->
                    AssistChip(
                        onClick = { onSendMessage(suggestion) },
                        label = { Text(suggestion) }
                    )
                }
            }
        }

        HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

        // Chat Feed
        if (chatMessages.isEmpty()) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(28.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        tint = theme.primary,
                        modifier = Modifier.size(38.dp)
                    )
                    Text(
                        text = "Converse com a IA sobre \"$bookTitle\"",
                        style = MaterialTheme.typography.titleMedium,
                        color = theme.onBackground
                    )
                    Text(
                        text = "Tire dúvidas, peça análises literárias, explicações de termos ou conexões históricas sem sair da sua leitura.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = theme.onSurfaceVariant
                    )
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(chatMessages, key = { it.id }) { msg ->
                    val isUser = msg.role == "user"
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                    ) {
                        Surface(
                            color = if (isUser) theme.primary else theme.surface,
                            contentColor = if (isUser) theme.onPrimary else theme.onSurface,
                            shape = RoundedCornerShape(
                                topStart = 18.dp,
                                topEnd = 18.dp,
                                bottomStart = if (isUser) 18.dp else 4.dp,
                                bottomEnd = if (isUser) 4.dp else 18.dp
                            ),
                            border = if (isUser) null else BorderStroke(1.dp, theme.outline.copy(alpha = 0.25f)),
                            modifier = Modifier.widthIn(max = 320.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                if (!isUser) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.AutoAwesome,
                                            contentDescription = null,
                                            tint = theme.primary,
                                            modifier = Modifier.size(14.dp)
                                        )
                                        Text(
                                            text = if (activeProvider == AiProviderOption.NONE) "Assistente IA" else activeProvider.shortLabel,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = theme.primary
                                        )
                                    }
                                }
                                SelectionContainer {
                                    Text(
                                        text = msg.text.ifBlank { if (msg.isStreaming) "Pensando..." else "" },
                                        style = MaterialTheme.typography.bodyMedium
                                    )
                                }
                                if (!isUser && !msg.isStreaming && msg.text.isNotBlank()) {
                                    val cleanText = msg.text.trim()
                                    val msgIndex = chatMessages.indexOfFirst { it.id == msg.id }
                                    val precedingQuestion = if (msgIndex > 0) {
                                        (msgIndex - 1 downTo 0)
                                            .firstOrNull { chatMessages[it].role == "user" }
                                            ?.let { chatMessages[it].text.trim() }
                                            .orEmpty()
                                    } else ""
                                    val isCopied = copiedMessageId == msg.id
                                    val isSavedAsNote = msg.id in savedNoteMessageIds
                                    val isThisPlaying = isAiAudioPlaying && activeAiAudioText.trim() == cleanText
                                    val anyStreaming = chatMessages.any { it.isStreaming }
                                    HorizontalDivider(
                                        color = theme.outline.copy(alpha = 0.16f),
                                        modifier = Modifier.padding(top = 4.dp)
                                    )
                                    FlowRow(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                                        verticalArrangement = Arrangement.spacedBy(0.dp)
                                    ) {
                                        AiMessageActionChip(
                                            icon = if (isCopied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                                            label = if (isCopied) "Copiado" else "Copiar",
                                            contentDescription = if (isCopied) "Resposta copiada" else "Copiar resposta da IA",
                                            active = isCopied,
                                            theme = theme,
                                            testTag = "ai_copy_response_${msg.id}",
                                            onClick = {
                                                clipboardManager.setText(AnnotatedString(cleanText))
                                                copiedMessageId = msg.id
                                            }
                                        )
                                        AiMessageActionChip(
                                            icon = if (isThisPlaying) Icons.Rounded.Stop else Icons.Rounded.VolumeUp,
                                            label = if (isThisPlaying) "Parar" else "Ouvir",
                                            contentDescription = if (isThisPlaying) "Parar leitura da resposta" else "Ouvir resposta da IA",
                                            active = isThisPlaying,
                                            theme = theme,
                                            testTag = "ai_listen_response_${msg.id}",
                                            onClick = {
                                                if (isThisPlaying) {
                                                    onStopAiAudio()
                                                } else {
                                                    onListenAiResponse("$bookTitle • $activeAiLabel", cleanText)
                                                }
                                            }
                                        )
                                        AiMessageActionChip(
                                            icon = if (isSavedAsNote) Icons.Rounded.Check else Icons.Rounded.BookmarkAdd,
                                            label = if (isSavedAsNote) "Salva" else "Nota",
                                            contentDescription = if (isSavedAsNote) "Resposta salva nas notas" else "Guardar resposta como nota",
                                            active = isSavedAsNote,
                                            theme = theme,
                                            testTag = "ai_save_note_${msg.id}",
                                            onClick = {
                                                if (!isSavedAsNote) {
                                                    onSaveResponseAsNote(precedingQuestion, cleanText)
                                                    savedNoteMessageIds = savedNoteMessageIds + msg.id
                                                }
                                            }
                                        )
                                        if (precedingQuestion.isNotBlank()) {
                                            AiMessageActionChip(
                                                icon = Icons.Rounded.Refresh,
                                                label = "Gerar",
                                                contentDescription = "Gerar novamente a resposta da IA",
                                                active = false,
                                                enabled = !anyStreaming,
                                                theme = theme,
                                                testTag = "ai_regenerate_response_${msg.id}",
                                                onClick = {
                                                    savedNoteMessageIds = savedNoteMessageIds - msg.id
                                                    onRegenerateMessage(msg.id)
                                                }
                                            )
                                        }
                                        AiMessageActionChip(
                                            icon = Icons.Rounded.Share,
                                            label = "Partilhar",
                                            contentDescription = "Partilhar resposta da IA",
                                            active = false,
                                            theme = theme,
                                            testTag = "ai_share_response_${msg.id}",
                                            onClick = {
                                                val shareText = buildString {
                                                    if (precedingQuestion.isNotBlank()) {
                                                        append("Pergunta: ").append(precedingQuestion).append("\n\n")
                                                    }
                                                    append(cleanText)
                                                }
                                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                                    type = "text/plain"
                                                    putExtra(Intent.EXTRA_SUBJECT, "$bookTitle • $activeAiLabel")
                                                    putExtra(Intent.EXTRA_TEXT, shareText)
                                                }
                                                runCatching {
                                                    context.startActivity(Intent.createChooser(sendIntent, "Partilhar resposta"))
                                                }
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Message Composer
        val hasOuterBottomBar = LocalOuterChromeInsets.current.hasOuterBottomBar
        Surface(
            color = theme.surface,
            tonalElevation = 3.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (!hasOuterBottomBar) Modifier.navigationBarsPadding() else Modifier)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = promptDraft,
                    onValueChange = { promptDraft = it },
                    placeholder = { Text("Perguntar à IA sobre este capítulo...") },
                    singleLine = true,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("in_reader_gemini_input")
                )
                FilledIconButton(
                    onClick = {
                        if (promptDraft.isNotBlank()) {
                            val q = promptDraft
                            promptDraft = ""
                            onSendMessage(q)
                        }
                    },
                    enabled = promptDraft.isNotBlank(),
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("in_reader_gemini_send")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Enviar pergunta")
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickAppearanceSheet(
    preferences: ReaderPreferences,
    activeBookCoverHex: String? = null,
    onReadingModeChange: (ReaderReadingMode) -> Unit,
    onReaderLayoutStyleChange: (ReaderLayoutStyle) -> Unit,
    onAppTabPositionChange: (AppTabPosition) -> Unit = {},
    onAppIconPackChange: (AppIconPack) -> Unit = {},
    onAppBrandIconStyleChange: (AppBrandIconStyle) -> Unit = {},
    onPlayerVisualStyleChange: (PlayerVisualStyle) -> Unit = {},
    onAutoHideTabsOnReadChange: (Boolean) -> Unit,
    onTapWordQuickMenuChange: (Boolean) -> Unit,
    onShowPageFrameChange: (Boolean) -> Unit,
    onKeepScreenOnWhileReadingChange: (Boolean) -> Unit = {},
    onSelectTheme: (ReaderThemeMode) -> Unit,
    onSelectAccentColor: (AccentColorOption) -> Unit,
    onSelectFont: (ReaderFontOption) -> Unit,
    onFontSizeChange: (Float) -> Unit,
    onLineHeightChange: (Float) -> Unit,
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Aparência, Layout & Fluxo", style = MaterialTheme.typography.headlineSmall)

            Text("Fluxo de Leitura", style = MaterialTheme.typography.titleMedium)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                ReaderReadingMode.entries.forEachIndexed { idx, mode ->
                    SegmentedButton(
                        selected = preferences.readingMode == mode,
                        onClick = { onReadingModeChange(mode) },
                        shape = SegmentedButtonDefaults.itemShape(idx, ReaderReadingMode.entries.size)
                    ) {
                        Text(mode.labelPt, maxLines = 1)
                    }
                }
            }

            LayoutThemePickerSection(
                selectedLayoutStyle = preferences.readerLayoutStyle,
                selectedTabPosition = preferences.appTabPosition,
                selectedIconPack = preferences.appIconPack,
                selectedBrandIconStyle = preferences.appBrandIconStyle,
                selectedPlayerStyle = preferences.playerVisualStyle,
                onSelectLayoutStyle = onReaderLayoutStyleChange,
                onSelectTabPosition = onAppTabPositionChange,
                onSelectIconPack = onAppIconPackChange,
                onSelectBrandIconStyle = onAppBrandIconStyleChange,
                onSelectPlayerStyle = onPlayerVisualStyleChange
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Modo imersivo ao ler", style = MaterialTheme.typography.labelLarge)
                    Text("Toque no texto para exibir ou esconder as barras", style = MaterialTheme.typography.bodySmall, color = theme.onSurfaceVariant)
                }
                Switch(
                    checked = preferences.autoHideTabsOnRead,
                    onCheckedChange = onAutoHideTabsOnReadChange
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Menu ao tocar na palavra", style = MaterialTheme.typography.labelLarge)
                    Text("Desligado evita cliques acidentais na leitura", style = MaterialTheme.typography.bodySmall, color = theme.onSurfaceVariant)
                }
                Switch(
                    checked = preferences.tapWordQuickMenuEnabled,
                    onCheckedChange = onTapWordQuickMenuChange
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Moldura ao redor da página", style = MaterialTheme.typography.labelLarge)
                    Text("Mostra ou remove o quadrado ao redor do texto", style = MaterialTheme.typography.bodySmall, color = theme.onSurfaceVariant)
                }
                Switch(
                    checked = preferences.showPageFrame,
                    onCheckedChange = onShowPageFrameChange
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Manter tela ligada durante a leitura", style = MaterialTheme.typography.labelLarge)
                    Text("Impede a tela de apagar enquanto um livro estiver aberto", style = MaterialTheme.typography.bodySmall, color = theme.onSurfaceVariant)
                }
                Switch(
                    checked = preferences.keepScreenOnWhileReading,
                    onCheckedChange = onKeepScreenOnWhileReadingChange,
                    modifier = Modifier.testTag("quick_switch_keep_screen_on")
                )
            }

            Text("Temas de Leitura (Natureza, Gótica, Neon...)", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ReaderThemeMode.entries.forEach { mode ->
                    val isSelected = preferences.themeMode == mode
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
                        modifier = Modifier
                            .width(126.dp)
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = if (isSelected) cardGlow else cardOutline,
                                shape = RoundedCornerShape(14.dp)
                            )
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectTheme(mode) }
                    ) {
                        Column(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(14.dp)
                                        .clip(CircleShape)
                                        .background(cardGlow)
                                )
                                if (isSelected) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = "Selecionado",
                                        tint = cardGlow,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                            Text(
                                text = mode.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                color = cardOnBg,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Text("Cor de Brilho (Glow)", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AccentColorOption.entries.forEach { accent ->
                    val sel = preferences.accentColor == accent
                    val swatch = when (accent) {
                        AccentColorOption.BOOK_COVER -> deriveBookCoverAccents(activeBookCoverHex, theme.isDark).first
                        AccentColorOption.THEME_DEFAULT -> if (preferences.themeMode.isBookCoverDynamic) {
                            deriveBookCoverAccents(activeBookCoverHex, preferences.themeMode.isDark).first
                        } else {
                            preferences.themeMode.primary
                        }
                        else -> accent.primaryOverride ?: preferences.themeMode.primary
                    }
                    FilterChip(
                        selected = sel,
                        onClick = { onSelectAccentColor(accent) },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                            )
                        },
                        label = { Text(accent.displayName) }
                    )
                }
            }

            Text("Fonte da Letra (${ReaderFontOption.entries.size} estilos)", style = MaterialTheme.typography.titleMedium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ReaderFontOption.entries.forEach { fontOpt ->
                    val isSelected = preferences.fontOption == fontOpt
                    Surface(
                        color = if (isSelected) theme.primaryContainer
                        else theme.surfaceVariant,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)
                        ),
                        modifier = Modifier
                            .width(140.dp)
                            .clickable { onSelectFont(fontOpt) }
                            .testTag("quick_font_${fontOpt.name}")
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = "Aa Bb",
                                style = MaterialTheme.typography.titleLarge.copy(fontFamily = fontOpt.fontFamily),
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer
                                else MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = fontOpt.displayName,
                                style = MaterialTheme.typography.labelLarge,
                                maxLines = 1
                            )
                            Text(
                                text = fontOpt.styleTag,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }

            Text(
                text = "Tamanho da letra: ${preferences.fontSizeSp.roundToInt()} sp",
                style = MaterialTheme.typography.labelLarge
            )
            Slider(
                value = preferences.fontSizeSp,
                onValueChange = onFontSizeChange,
                valueRange = 14f..28f
            )

            Text(
                text = "Espaçamento entre linhas: ${String.format("%.2fx", preferences.lineHeightMultiplier)}",
                style = MaterialTheme.typography.labelLarge
            )
            Slider(
                value = preferences.lineHeightMultiplier,
                onValueChange = onLineHeightChange,
                valueRange = 1.25f..2.1f
            )

            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
private fun AiMessageActionChip(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    contentDescription: String,
    active: Boolean,
    theme: com.example.ui.theme.ResolvedReaderTheme,
    testTag: String,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    val tintColor = when {
        !enabled -> theme.onSurfaceVariant.copy(alpha = 0.4f)
        active -> theme.primary
        else -> theme.onSurfaceVariant
    }
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) theme.primary.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 5.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tintColor,
            modifier = Modifier.size(15.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = tintColor,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}

