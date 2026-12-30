package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ChapterEntity
import com.example.data.local.ReaderPreferences
import com.example.data.local.VocabCardEntity
import com.example.engine.BilingualCyclePattern
import com.example.engine.LanguageLearningEngine
import com.example.engine.SrsRating
import com.example.engine.VocabStatus
import com.example.ui.AiTaskState
import com.example.ui.theme.AmbientGlowBackdrop
import com.example.ui.theme.LocalLayoutProfile
import com.example.ui.theme.LocalOuterChromeInsets
import com.example.ui.theme.LocalReaderTheme
import kotlin.math.roundToInt

private enum class LanguageStudioSection(val label: String, val tag: String) {
    REVIEW("Revisar", "lang_tab_review"),
    VOCAB("Vocabulário", "lang_tab_vocab"),
    AUDIO("Áudio & Sombra", "lang_tab_audio"),
    GRAMMAR("Gramática", "lang_tab_grammar")
}

@Composable
fun LanguageStudioScreen(
    vocabCards: List<VocabCardEntity>,
    preferences: ReaderPreferences,
    activeChapter: ChapterEntity?,
    grammarState: AiTaskState<String>,
    bottomPadding: PaddingValues = PaddingValues(0.dp),
    onReviewCard: (VocabCardEntity, SrsRating) -> Unit,
    onSaveCard: (term: String, translation: String, context: String, note: String) -> Unit,
    onCycleCardStatus: (VocabCardEntity) -> Unit,
    onDeleteCard: (String) -> Unit,
    onSpeakText: (String) -> Unit,
    onPlayReviewAudio: (List<VocabCardEntity>) -> Unit,
    onExplainGrammar: (expression: String, context: String) -> Unit,
    onClearGrammar: () -> Unit,
    onExportAnki: () -> Unit,
    onExportCsv: () -> Unit,
    onOpenCardSource: (VocabCardEntity) -> Unit,
    onHideTranslationUntilTapChange: (Boolean) -> Unit,
    onHighlightSavedWordsChange: (Boolean) -> Unit,
    onShadowingPauseMsChange: (Int) -> Unit,
    onOriginalRateMulChange: (Float) -> Unit,
    onTranslationRateMulChange: (Float) -> Unit,
    onCyclePatternChange: (String) -> Unit,
    onSentenceRepeatCountChange: (Int) -> Unit,
    onOpenReader: () -> Unit,
    onBack: () -> Unit = {}
) {
    val theme = LocalReaderTheme.current
    val layoutProfile = LocalLayoutProfile.current
    val outerInsets = LocalOuterChromeInsets.current
    val navBottomPad = if (!outerInsets.hasOuterBottomBar) {
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    } else {
        0.dp
    }
    var activeSection by remember { mutableStateOf(LanguageStudioSection.REVIEW) }
    var showAddDialog by remember { mutableStateOf(false) }

    val now = System.currentTimeMillis()
    val dueCards = remember(vocabCards, now / 60_000L) {
        vocabCards.filter { it.dueAtMillis <= now }.sortedBy { it.dueAtMillis }
    }
    val learningCount = remember(vocabCards) {
        vocabCards.count { VocabStatus.fromId(it.status) == VocabStatus.LEARNING }
    }
    val masteredCount = remember(vocabCards) {
        vocabCards.count { VocabStatus.fromId(it.status) == VocabStatus.MASTERED }
    }

    AmbientGlowBackdrop(
        modifier = Modifier.fillMaxSize(),
        intensity = layoutProfile.glowIntensity
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (!outerInsets.hasOuterTopBar) Modifier.statusBarsPadding() else Modifier),
            contentAlignment = Alignment.TopCenter
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .testTag("language_studio_screen"),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = 12.dp,
                    bottom = bottomPadding.calculateBottomPadding() + navBottomPad + 48.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = onBack,
                            modifier = Modifier.testTag("languages_back_btn")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Voltar à Biblioteca",
                                tint = theme.onSurface
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Estúdio de Idiomas",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = theme.onBackground
                            )
                            Text(
                                text = "Flashcards, vocabulário, escuta ativa e gramática",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant
                            )
                        }
                    }
                }

                item {
                    LanguageStudioHeroCard(
                        dueCount = dueCards.size,
                        learningCount = learningCount,
                        masteredCount = masteredCount,
                        totalCount = vocabCards.size,
                        onAddClick = { showAddDialog = true },
                        onPlayReview = { onPlayReviewAudio(dueCards.ifEmpty { vocabCards.take(15) }) },
                        onExportAnki = onExportAnki,
                        onExportCsv = onExportCsv
                    )
                }

            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LanguageStudioSection.entries.forEach { section ->
                        val selected = activeSection == section
                        val label = if (section == LanguageStudioSection.REVIEW && dueCards.isNotEmpty()) {
                            "${section.label} (${dueCards.size})"
                        } else {
                            section.label
                        }
                        FilterChip(
                            selected = selected,
                            onClick = { activeSection = section },
                            label = { Text(label, maxLines = 1) },
                            leadingIcon = {
                                Icon(
                                    imageVector = when (section) {
                                        LanguageStudioSection.REVIEW -> Icons.Rounded.Style
                                        LanguageStudioSection.VOCAB -> Icons.Rounded.Translate
                                        LanguageStudioSection.AUDIO -> Icons.Rounded.GraphicEq
                                        LanguageStudioSection.GRAMMAR -> Icons.Rounded.AutoAwesome
                                    },
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag(section.tag)
                        )
                    }
                }
            }

            when (activeSection) {
                LanguageStudioSection.REVIEW -> item {
                    ReviewFlashcardsSection(
                        dueCards = dueCards,
                        allCardsCount = vocabCards.size,
                        onReviewCard = onReviewCard,
                        onSpeakText = onSpeakText,
                        onExplainInGrammar = { card ->
                            activeSection = LanguageStudioSection.GRAMMAR
                            onExplainGrammar(card.term, card.contextSentence)
                        },
                        onAddClick = { showAddDialog = true },
                        onOpenVocab = { activeSection = LanguageStudioSection.VOCAB }
                    )
                }

                LanguageStudioSection.VOCAB -> item {
                    VocabBankSection(
                        cards = vocabCards,
                        activeChapter = activeChapter,
                        onAddClick = { showAddDialog = true },
                        onSpeakText = onSpeakText,
                        onCycleStatus = onCycleCardStatus,
                        onDelete = onDeleteCard,
                        onExplain = { card ->
                            activeSection = LanguageStudioSection.GRAMMAR
                            onExplainGrammar(card.term, card.contextSentence)
                        },
                        onOpenSource = onOpenCardSource
                    )
                }

                LanguageStudioSection.AUDIO -> item {
                    LanguageAudioControlsSection(
                        preferences = preferences,
                        onHideTranslationUntilTapChange = onHideTranslationUntilTapChange,
                        onHighlightSavedWordsChange = onHighlightSavedWordsChange,
                        onShadowingPauseMsChange = onShadowingPauseMsChange,
                        onOriginalRateMulChange = onOriginalRateMulChange,
                        onTranslationRateMulChange = onTranslationRateMulChange,
                        onCyclePatternChange = onCyclePatternChange,
                        onSentenceRepeatCountChange = onSentenceRepeatCountChange,
                        onOpenReader = onOpenReader
                    )
                }

                LanguageStudioSection.GRAMMAR -> item {
                    GrammarExplainerSection(
                        grammarState = grammarState,
                        recentCards = vocabCards.take(6),
                        onExplain = onExplainGrammar,
                        onClear = onClearGrammar,
                        onSpeak = onSpeakText,
                        onSaveNoteToVocab = { expr, ctx, explanation ->
                            onSaveCard(expr, "", ctx, explanation)
                        }
                    )
                }
            }
        }
    }
    }

    if (showAddDialog) {
        AddVocabCardDialog(
            onSave = { term, trans, ctx, note ->
                onSaveCard(term, trans, ctx, note)
                showAddDialog = false
            },
            onDismiss = { showAddDialog = false }
        )
    }
}

@Composable
private fun LanguageStudioHeroCard(
    dueCount: Int,
    learningCount: Int,
    masteredCount: Int,
    totalCount: Int,
    onAddClick: () -> Unit,
    onPlayReview: () -> Unit,
    onExportAnki: () -> Unit,
    onExportCsv: () -> Unit
) {
    val theme = LocalReaderTheme.current
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = theme.glassSurfaceStrong),
        border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.36f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = theme.primaryContainer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.size(44.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.School,
                                contentDescription = null,
                                tint = theme.primary,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = "Estúdio de Idiomas",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = theme.onSurface
                        )
                        Text(
                            text = if (totalCount == 0) "Aprenda lendo seus livros e fanfics"
                            else "$dueCount para revisar hoje • $totalCount no total",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onAddClick,
                    modifier = Modifier.testTag("lang_add_word_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Adicionar palavra ou frase",
                        tint = theme.primary
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LanguageStatPill("Para hoje", dueCount.toString(), theme.primary, Modifier.weight(1f))
                LanguageStatPill("Aprendendo", learningCount.toString(), MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                LanguageStatPill("Dominadas", masteredCount.toString(), theme.secondary, Modifier.weight(1f))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onPlayReview,
                    enabled = totalCount > 0,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("lang_play_review_audio_button")
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Ouvir revisão")
                }
                OutlinedButton(
                    onClick = onExportAnki,
                    enabled = totalCount > 0,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("lang_export_anki_button")
                ) {
                    Icon(Icons.Rounded.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Anki (.tsv)")
                }
                OutlinedButton(
                    onClick = onExportCsv,
                    enabled = totalCount > 0,
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("lang_export_csv_button")
                ) {
                    Text("CSV")
                }
            }
        }
    }
}

@Composable
private fun LanguageStatPill(
    label: String,
    value: String,
    tint: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current
    Surface(
        color = tint.copy(alpha = 0.14f),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(0.8.dp, tint.copy(alpha = 0.35f)),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = theme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = theme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ReviewFlashcardsSection(
    dueCards: List<VocabCardEntity>,
    allCardsCount: Int,
    onReviewCard: (VocabCardEntity, SrsRating) -> Unit,
    onSpeakText: (String) -> Unit,
    onExplainInGrammar: (VocabCardEntity) -> Unit,
    onAddClick: () -> Unit,
    onOpenVocab: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val currentCard = dueCards.firstOrNull()
    var answerRevealed by remember(currentCard?.id) { mutableStateOf(false) }

    if (currentCard == null) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
            border = BorderStroke(1.dp, theme.glassBorder)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Style,
                    contentDescription = null,
                    tint = theme.primary,
                    modifier = Modifier.size(42.dp)
                )
                Text(
                    text = if (allCardsCount == 0) "Seu caderno ainda está vazio"
                    else "Revisões de hoje concluídas!",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = theme.onSurface
                )
                Text(
                    text = if (allCardsCount == 0) {
                        "Selecione uma palavra ou frase enquanto lê e toque em \"Vocabulário\" para criar flashcards com o contexto real do livro."
                    } else {
                        "Todas as palavras salvas estão em dia. Volte quando houver novos cartões vencidos ou continue lendo."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = theme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(
                        onClick = onAddClick,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Nova palavra")
                    }
                    if (allCardsCount > 0) {
                        OutlinedButton(
                            onClick = onOpenVocab,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Ver lista")
                        }
                    }
                }
            }
        }
        return
    }

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = theme.glassSurfaceStrong),
        border = BorderStroke(1.2.dp, theme.primary.copy(alpha = 0.42f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable { answerRevealed = !answerRevealed }
            .testTag("lang_flashcard_surface")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = theme.primaryContainer.copy(alpha = 0.7f),
                    shape = CircleShape
                ) {
                    Text(
                        text = "${VocabStatus.fromId(currentCard.status).labelPt} • ${dueCards.size} restante(s)",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = theme.primary,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
                IconButton(onClick = {
                    val toSpeak = if (currentCard.contextSentence.isNotBlank() && answerRevealed) {
                        "${currentCard.term}. ${currentCard.contextSentence}"
                    } else {
                        currentCard.term
                    }
                    onSpeakText(toSpeak)
                }) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.VolumeUp,
                        contentDescription = "Ouvir cartão",
                        tint = theme.primary
                    )
                }
            }

            Text(
                text = currentCard.term,
                style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                color = theme.onSurface
            )

            if (currentCard.contextSentence.isNotBlank()) {
                Text(
                    text = "\"${currentCard.contextSentence}\"",
                    style = MaterialTheme.typography.bodyMedium,
                    color = theme.onSurfaceVariant
                )
            }

            AnimatedVisibility(visible = answerRevealed) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    HorizontalDivider(color = theme.glassBorder)
                    Text(
                        text = currentCard.translation.ifBlank { "Sem tradução registrada" },
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = theme.primary
                    )
                    if (currentCard.grammarNote.isNotBlank()) {
                        Surface(
                            color = theme.primaryContainer.copy(alpha = 0.3f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text(
                                text = currentCard.grammarNote,
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurface,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                    if (!currentCard.sourceBookTitle.isNullOrBlank()) {
                        Text(
                            text = "Origem: ${currentCard.sourceBookTitle}",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onSurfaceVariant
                        )
                    }
                }
            }

            if (!answerRevealed) {
                Button(
                    onClick = { answerRevealed = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("lang_reveal_flashcard_button")
                ) {
                    Icon(Icons.Rounded.Visibility, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Mostrar resposta")
                }
            } else {
                Text(
                    text = "Como você se saiu?",
                    style = MaterialTheme.typography.labelLarge,
                    color = theme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SrsRating.entries.forEach { rating ->
                        val preview = LanguageLearningEngine.computeNextReview(currentCard, rating)
                        val intervalText = LanguageLearningEngine.formatIntervalLabel(
                            preview.nextIntervalDays,
                            isAgainRetry = rating == SrsRating.AGAIN
                        )
                        val btnColor = when (rating) {
                            SrsRating.AGAIN -> MaterialTheme.colorScheme.errorContainer
                            SrsRating.HARD -> MaterialTheme.colorScheme.tertiary.copy(alpha = 0.22f)
                            SrsRating.GOOD -> theme.primaryContainer
                            SrsRating.EASY -> theme.secondary.copy(alpha = 0.22f)
                        }
                        Surface(
                            onClick = { onReviewCard(currentCard, rating) },
                            color = btnColor,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 52.dp)
                                .testTag("lang_rate_${rating.name.lowercase()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 8.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = rating.labelPt,
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = theme.onSurface,
                                    maxLines = 1
                                )
                                Text(
                                    text = intervalText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = theme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
                TextButton(
                    onClick = { onExplainInGrammar(currentCard) },
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.size(6.dp))
                    Text("Explicar gramática em contexto")
                }
            }
        }
    }
}

@Composable
private fun VocabBankSection(
    cards: List<VocabCardEntity>,
    activeChapter: ChapterEntity?,
    onAddClick: () -> Unit,
    onSpeakText: (String) -> Unit,
    onCycleStatus: (VocabCardEntity) -> Unit,
    onDelete: (String) -> Unit,
    onExplain: (VocabCardEntity) -> Unit,
    onOpenSource: (VocabCardEntity) -> Unit
) {
    val theme = LocalReaderTheme.current
    var query by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf<VocabStatus?>(null) }

    val filtered = remember(cards, query, statusFilter) {
        val q = query.trim().lowercase()
        cards.filter { card ->
            (statusFilter == null || VocabStatus.fromId(card.status) == statusFilter) &&
                (q.isEmpty() ||
                    card.term.lowercase().contains(q) ||
                    card.translation.lowercase().contains(q) ||
                    card.contextSentence.lowercase().contains(q))
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        OutlinedTextField(
            value = query,
            onValueChange = { query = it },
            placeholder = { Text("Buscar palavra ou frase...") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("lang_vocab_search_input")
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = statusFilter == null,
                onClick = { statusFilter = null },
                label = { Text("Todas (${cards.size})") },
                modifier = Modifier.heightIn(min = 48.dp)
            )
            VocabStatus.entries.forEach { status ->
                val count = cards.count { VocabStatus.fromId(it.status) == status }
                FilterChip(
                    selected = statusFilter == status,
                    onClick = { statusFilter = status },
                    label = { Text("${status.labelPt} ($count)") },
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }

        if (filtered.isEmpty()) {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
                border = BorderStroke(1.dp, theme.glassBorder)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (cards.isEmpty()) "Nenhuma palavra salva ainda."
                        else "Nenhum resultado para o filtro atual.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = theme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onAddClick,
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.size(6.dp))
                        Text("Adicionar palavra")
                    }
                }
            }
        } else {
            filtered.forEach { card ->
                val status = VocabStatus.fromId(card.status)
                val chapterOccurrences = remember(card.term, activeChapter?.id) {
                    activeChapter?.let {
                        LanguageLearningEngine.countOccurrencesInText(it.contentText, card.term)
                    } ?: 0
                }
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
                    border = BorderStroke(0.8.dp, theme.glassBorder)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = card.term,
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = theme.onSurface
                                )
                                if (card.translation.isNotBlank()) {
                                    Text(
                                        text = card.translation,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = theme.primary
                                    )
                                }
                            }
                            Surface(
                                onClick = { onCycleStatus(card) },
                                color = theme.primaryContainer.copy(alpha = 0.65f),
                                shape = CircleShape,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 12.dp)
                                ) {
                                    Text(
                                        text = status.labelPt,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = theme.primary
                                    )
                                }
                            }
                        }

                        if (card.contextSentence.isNotBlank()) {
                            Text(
                                text = "\"${card.contextSentence}\"",
                                style = MaterialTheme.typography.bodySmall,
                                color = theme.onSurfaceVariant,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        if (chapterOccurrences > 0 && activeChapter != null) {
                            Text(
                                text = "Aparece ${chapterOccurrences}x no capítulo atual",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                                IconButton(onClick = { onSpeakText(card.term) }) {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.VolumeUp,
                                        contentDescription = "Ouvir termo",
                                        tint = theme.primary
                                    )
                                }
                                IconButton(onClick = { onExplain(card) }) {
                                    Icon(
                                        Icons.Rounded.AutoAwesome,
                                        contentDescription = "Explicar gramática",
                                        tint = theme.secondary
                                    )
                                }
                                if (!card.sourceBookId.isNullOrBlank()) {
                                    IconButton(onClick = { onOpenSource(card) }) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.MenuBook,
                                            contentDescription = "Abrir livro de origem",
                                            tint = theme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                            IconButton(onClick = { onDelete(card.id) }) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remover palavra",
                                    tint = MaterialTheme.colorScheme.error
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
private fun LanguageAudioControlsSection(
    preferences: ReaderPreferences,
    onHideTranslationUntilTapChange: (Boolean) -> Unit,
    onHighlightSavedWordsChange: (Boolean) -> Unit,
    onShadowingPauseMsChange: (Int) -> Unit,
    onOriginalRateMulChange: (Float) -> Unit,
    onTranslationRateMulChange: (Float) -> Unit,
    onCyclePatternChange: (String) -> Unit,
    onSentenceRepeatCountChange: (Int) -> Unit,
    onOpenReader: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val activePattern = BilingualCyclePattern.fromId(preferences.languageBilingualCyclePattern)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
            border = BorderStroke(1.dp, theme.glassBorder)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Leitura ativa (Active Recall)",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = theme.onSurface
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Ocultar tradução até tocar", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "No modo Bilíngue, esconde cada bloco traduzido para testar sua compreensão antes de revelar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.languageHideTranslationUntilTap,
                        onCheckedChange = onHideTranslationUntilTapChange,
                        modifier = Modifier.testTag("lang_switch_hide_translation")
                    )
                }
                HorizontalDivider(color = theme.glassBorder)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Destacar palavras salvas no texto", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Sublinha sutilmente palavras que estão no seu vocabulário ao ler.",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.languageHighlightSavedWords,
                        onCheckedChange = onHighlightSavedWordsChange,
                        modifier = Modifier.testTag("lang_switch_highlight_saved")
                    )
                }
            }
        }

        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
            border = BorderStroke(1.dp, theme.glassBorder)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Rounded.Repeat, contentDescription = null, tint = theme.primary)
                    Text(
                        text = "Ciclo bilíngue & Repetição por frase",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = theme.onSurface
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    BilingualCyclePattern.entries.forEach { pattern ->
                        FilterChip(
                            selected = activePattern == pattern,
                            onClick = { onCyclePatternChange(pattern.id) },
                            label = { Text(pattern.shortLabel, maxLines = 1) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .testTag("lang_pattern_${pattern.id.lowercase()}")
                        )
                    }
                }
                Text(
                    text = activePattern.descriptionPt,
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.onSurfaceVariant
                )

                Text(
                    text = "Repetições por frase: ${preferences.languageSentenceRepeatCount}x",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(1, 2, 3, 5).forEach { count ->
                        FilterChip(
                            selected = preferences.languageSentenceRepeatCount == count,
                            onClick = { onSentenceRepeatCountChange(count) },
                            label = { Text("${count}x") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }
            }
        }

        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
            border = BorderStroke(1.dp, theme.glassBorder)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Shadowing & Velocidade por idioma",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = theme.onSurface
                )
                Text(
                    text = if (preferences.languageShadowingPauseMs == 0) {
                        "Pausa após cada frase original: Desligada"
                    } else {
                        "Pausa para repetir em voz alta: ${(preferences.languageShadowingPauseMs / 1000f)} s"
                    },
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(0 to "Off", 1500 to "1,5s", 2500 to "2,5s", 3500 to "3,5s", 5000 to "5s").forEach { (ms, label) ->
                        FilterChip(
                            selected = preferences.languageShadowingPauseMs == ms,
                            onClick = { onShadowingPauseMsChange(ms) },
                            label = { Text(label) },
                            modifier = Modifier.heightIn(min = 48.dp)
                        )
                    }
                }

                Text(
                    text = "Velocidade do Original: ${(preferences.languageOriginalSpeechRateMul * 100).roundToInt() / 100f}x",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = preferences.languageOriginalSpeechRateMul,
                    onValueChange = { onOriginalRateMulChange(it) },
                    valueRange = 0.65f..1.25f
                )

                Text(
                    text = "Velocidade da Tradução: ${(preferences.languageTranslationSpeechRateMul * 100).roundToInt() / 100f}x",
                    style = MaterialTheme.typography.labelLarge
                )
                Slider(
                    value = preferences.languageTranslationSpeechRateMul,
                    onValueChange = { onTranslationRateMulChange(it) },
                    valueRange = 0.75f..1.5f
                )

                OutlinedButton(
                    onClick = onOpenReader,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.MenuBook, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.size(8.dp))
                    Text("Testar no Leitor")
                }
            }
        }
    }
}

@Composable
private fun GrammarExplainerSection(
    grammarState: AiTaskState<String>,
    recentCards: List<VocabCardEntity>,
    onExplain: (expression: String, context: String) -> Unit,
    onClear: () -> Unit,
    onSpeak: (String) -> Unit,
    onSaveNoteToVocab: (expr: String, ctx: String, explanation: String) -> Unit
) {
    val theme = LocalReaderTheme.current
    var expression by remember { mutableStateOf("") }
    var context by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
            border = BorderStroke(1.dp, theme.glassBorder)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Explicar gramática e expressões",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = theme.onSurface
                )
                OutlinedTextField(
                    value = expression,
                    onValueChange = { expression = it },
                    label = { Text("Palavra, gíria ou frase") },
                    placeholder = { Text("Ex.: turn down, used to, しょうがない") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("lang_grammar_expression_input")
                )
                OutlinedTextField(
                    value = context,
                    onValueChange = { context = it },
                    label = { Text("Frase de contexto (opcional)") },
                    minLines = 2,
                    maxLines = 4,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onExplain(expression, context) },
                        enabled = expression.isNotBlank() && grammarState !is AiTaskState.Loading,
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("lang_grammar_explain_button")
                    ) {
                        if (grammarState is AiTaskState.Loading) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.size(8.dp))
                        Text("Explicar")
                    }
                    IconButton(
                        onClick = { onSpeak(expression) },
                        enabled = expression.isNotBlank()
                    ) {
                        Icon(
                            Icons.AutoMirrored.Rounded.VolumeUp,
                            contentDescription = "Ouvir expressão",
                            tint = theme.primary
                        )
                    }
                }

                if (recentCards.isNotEmpty()) {
                    Text(
                        text = "Atalhos do seu vocabulário:",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        recentCards.forEach { card ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    expression = card.term
                                    context = card.contextSentence
                                    onExplain(card.term, card.contextSentence)
                                },
                                label = { Text(card.term, maxLines = 1) },
                                modifier = Modifier.heightIn(min = 48.dp)
                            )
                        }
                    }
                }
            }
        }

        when (grammarState) {
            is AiTaskState.Success -> {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = theme.primaryContainer.copy(alpha = 0.35f)),
                    border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.45f))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Explicação contextual",
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = theme.primary
                        )
                        Text(
                            text = grammarState.data,
                            style = MaterialTheme.typography.bodyMedium,
                            color = theme.onSurface
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    if (expression.isNotBlank()) {
                                        onSaveNoteToVocab(expression, context, grammarState.data)
                                    }
                                },
                                enabled = expression.isNotBlank(),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Salvar no Vocabulário")
                            }
                            TextButton(
                                onClick = onClear,
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text("Limpar")
                            }
                        }
                    }
                }
            }

            is AiTaskState.Error -> {
                Card(
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
                ) {
                    Text(
                        text = grammarState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            }

            else -> Unit
        }
    }
}

@Composable
private fun AddVocabCardDialog(
    onSave: (term: String, translation: String, context: String, note: String) -> Unit,
    onDismiss: () -> Unit
) {
    var term by remember { mutableStateOf("") }
    var translation by remember { mutableStateOf("") }
    var context by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nova palavra ou frase") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = term,
                    onValueChange = { term = it },
                    label = { Text("Termo no idioma original") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = translation,
                    onValueChange = { translation = it },
                    label = { Text("Tradução") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = context,
                    onValueChange = { context = it },
                    label = { Text("Frase de exemplo (opcional)") },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text("Nota gramatical (opcional)") },
                    minLines = 2,
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(term, translation, context, note) },
                enabled = term.isNotBlank()
            ) {
                Text("Salvar")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancelar")
            }
        }
    )
}
