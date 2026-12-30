package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.IosShare
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.heightIn
import com.example.data.local.BookEntity
import com.example.data.local.BookmarkEntity
import com.example.data.local.HighlightEntity
import com.example.data.local.ReaderPreferences
import com.example.engine.NotesExportFormat
import com.example.ui.components.computeSpanLineBounds
import com.example.ui.components.drawHighlightBackgroundOrUnderline
import com.example.ui.components.drawHighlightForegroundOverlay
import com.example.ui.components.icon
import com.example.ui.theme.AmbientGlowBackdrop
import com.example.ui.theme.HighlightInkColor
import com.example.ui.theme.HighlightMarkStyle
import com.example.ui.theme.LocalLayoutProfile
import com.example.ui.theme.LocalOuterChromeInsets
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.resolveHighlightInk
import com.example.ui.theme.scaledIconSize

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NotesAndBookmarksScreen(
    books: List<BookEntity>,
    highlights: List<HighlightEntity>,
    bookmarks: List<BookmarkEntity>,
    preferences: ReaderPreferences = ReaderPreferences(),
    voiceSummaryLabel: String = "",
    onOpenVoiceSynthesis: () -> Unit = {},
    onJumpToBookChapter: (bookId: String, chapterIndex: Int) -> Unit,
    onListenNote: (title: String, text: String) -> Unit = { _, _ -> },
    onUpdateHighlight: (id: String, noteText: String, colorKey: String, markStyle: HighlightMarkStyle) -> Unit,
    onDeleteHighlight: (id: String) -> Unit,
    onDeleteBookmark: (id: String) -> Unit,
    onExportNotes: (List<HighlightEntity>, List<BookmarkEntity>, NotesExportFormat) -> Unit = { _, _, _ -> },
    onOpenAppMenu: () -> Unit = {}
) {
    var selectedSegment by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedColorFilter by remember { mutableStateOf<String?>(null) }
    var editingHighlight by remember { mutableStateOf<HighlightEntity?>(null) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedHighlightIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var selectedBookmarkIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingExportPair by remember { mutableStateOf<Pair<List<HighlightEntity>, List<BookmarkEntity>>?>(null) }

    val theme = LocalReaderTheme.current
    val layoutProfile = LocalLayoutProfile.current
    val outerInsets = LocalOuterChromeInsets.current
    val bookTitles = remember(books) { books.associate { it.id to it.title } }

    val filteredHighlights = remember(highlights, searchQuery, selectedColorFilter) {
        highlights.filter { hl ->
            val matchesColor = selectedColorFilter == null || hl.colorKey == selectedColorFilter
            val matchesQuery = searchQuery.isBlank() ||
                hl.selectedText.contains(searchQuery, ignoreCase = true) ||
                hl.noteText.contains(searchQuery, ignoreCase = true) ||
                hl.bookTitle.contains(searchQuery, ignoreCase = true)
            matchesColor && matchesQuery
        }
    }

    val filteredBookmarks = remember(bookmarks, searchQuery) {
        bookmarks.filter { bm ->
            searchQuery.isBlank() ||
                bm.title.contains(searchQuery, ignoreCase = true) ||
                bm.snippet.contains(searchQuery, ignoreCase = true)
        }
    }

    val totalSelectedCount = selectedHighlightIds.size + selectedBookmarkIds.size

    val navBottomPad = if (!outerInsets.hasOuterBottomBar) {
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    } else {
        0.dp
    }

    AmbientGlowBackdrop(
        modifier = Modifier.fillMaxSize(),
        intensity = layoutProfile.glowIntensity
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .then(if (!outerInsets.hasOuterTopBar) Modifier.statusBarsPadding() else Modifier)
                .padding(start = 18.dp, end = 18.dp, top = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "Notas & Marcações",
                    style = MaterialTheme.typography.headlineMedium,
                    color = theme.onBackground
                )
                Text(
                    text = "Seus trechos sublinhados, anotações e exportação",
                    style = MaterialTheme.typography.bodyMedium,
                    color = theme.onSurfaceVariant
                )
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                IconButton(
                    onClick = onOpenAppMenu,
                    modifier = Modifier.testTag("open_app_menu_btn")
                ) {
                    Icon(
                        Icons.Rounded.Menu,
                        contentDescription = "Abrir menu de navegação",
                        tint = theme.onSurface,
                        modifier = Modifier.size(scaledIconSize(22.dp))
                    )
                }
                IconButton(
                    onClick = onOpenVoiceSynthesis,
                    modifier = Modifier.testTag("notes_voice_synthesis_btn")
                ) {
                    Icon(
                        Icons.Rounded.RecordVoiceOver,
                        contentDescription = if (voiceSummaryLabel.isNotBlank()) {
                            "Alterar voz das notas ($voiceSummaryLabel)"
                        } else {
                            "Alterar voz das notas e marcações"
                        },
                        tint = theme.primary,
                        modifier = Modifier.size(scaledIconSize(22.dp))
                    )
                }
                if (highlights.isNotEmpty() || bookmarks.isNotEmpty()) {
                    FilterChip(
                        selected = isSelectionMode,
                        onClick = {
                            isSelectionMode = !isSelectionMode
                            if (!isSelectionMode) {
                                selectedHighlightIds = emptySet()
                                selectedBookmarkIds = emptySet()
                            }
                        },
                        leadingIcon = {
                            Icon(Icons.Rounded.Checklist, contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(if (isSelectionMode) "Concluir" else "Selecionar", maxLines = 1) },
                        modifier = Modifier.testTag("notes_toggle_selection_btn")
                    )
                    IconButton(
                        onClick = {
                            val exportHls = if (isSelectionMode && totalSelectedCount > 0) {
                                filteredHighlights.filter { it.id in selectedHighlightIds }
                            } else {
                                filteredHighlights
                            }
                            val exportBms = if (isSelectionMode && totalSelectedCount > 0) {
                                filteredBookmarks.filter { it.id in selectedBookmarkIds }
                            } else {
                                filteredBookmarks
                            }
                            pendingExportPair = exportHls to exportBms
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("notes_export_btn")
                    ) {
                        Icon(
                            Icons.Rounded.IosShare,
                            contentDescription = "Exportar notas e marcações",
                            tint = theme.primary,
                            modifier = Modifier.size(scaledIconSize(22.dp))
                        )
                    }
                }
            }
        }

        if (voiceSummaryLabel.isNotBlank()) {
            AssistChip(
                onClick = onOpenVoiceSynthesis,
                leadingIcon = {
                    Icon(
                        Icons.Rounded.RecordVoiceOver,
                        contentDescription = null,
                        tint = theme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                },
                label = {
                    Text(
                        text = "Voz: $voiceSummaryLabel • Alterar",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                modifier = Modifier.testTag("notes_voice_summary_chip")
            )
        }

        if (isSelectionMode) {
            Surface(
                color = theme.primaryContainer.copy(alpha = 0.72f),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "$totalSelectedCount selecionado(s)",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                        color = theme.onPrimaryContainer
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TextButton(
                            onClick = {
                                if (selectedSegment == 0) {
                                    selectedHighlightIds = filteredHighlights.map { it.id }.toSet()
                                } else {
                                    selectedBookmarkIds = filteredBookmarks.map { it.id }.toSet()
                                }
                            }
                        ) {
                            Text("Selecionar tudo")
                        }
                        if (totalSelectedCount > 0) {
                            Button(
                                onClick = {
                                    val exportHls = highlights.filter { it.id in selectedHighlightIds }
                                    val exportBms = bookmarks.filter { it.id in selectedBookmarkIds }
                                    pendingExportPair = exportHls to exportBms
                                },
                                modifier = Modifier.testTag("notes_export_selected_btn")
                            ) {
                                Text("Exportar ($totalSelectedCount)")
                            }
                        }
                    }
                }
            }
        }

        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            SegmentedButton(
                selected = selectedSegment == 0,
                onClick = { selectedSegment = 0 },
                shape = SegmentedButtonDefaults.itemShape(0, 2)
            ) {
                Text("Notas (${highlights.size})")
            }
            SegmentedButton(
                selected = selectedSegment == 1,
                onClick = { selectedSegment = 1 },
                shape = SegmentedButtonDefaults.itemShape(1, 2)
            ) {
                Text("Marcações (${bookmarks.size})")
            }
        }

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Filtrar por texto, nota ou livro...") },
            leadingIcon = {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = theme.primary,
                    modifier = Modifier.size(scaledIconSize(20.dp))
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = theme.glassSurfaceStrong,
                unfocusedContainerColor = theme.glassSurface,
                unfocusedBorderColor = theme.glassBorder,
                focusedBorderColor = theme.primary
            ),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("notes_search_input")
        )

        if (selectedSegment == 0) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedColorFilter == null,
                    onClick = { selectedColorFilter = null },
                    label = { Text("Todas as cores") }
                )
                HighlightInkColor.entries.forEach { ink ->
                    FilterChip(
                        selected = selectedColorFilter == ink.key,
                        onClick = {
                            selectedColorFilter = if (selectedColorFilter == ink.key) null else ink.key
                        },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(ink.swatch)
                            )
                        },
                        label = { Text(ink.labelPt) }
                    )
                }
                preferences.customHighlightColors.forEach { custom ->
                    FilterChip(
                        selected = selectedColorFilter == custom.colorKey,
                        onClick = {
                            selectedColorFilter = if (selectedColorFilter == custom.colorKey) null else custom.colorKey
                        },
                        leadingIcon = {
                            Box(
                                modifier = Modifier
                                    .size(12.dp)
                                    .clip(CircleShape)
                                    .background(custom.swatch)
                            )
                        },
                        label = { Text(custom.name) }
                    )
                }
            }

            if (filteredHighlights.isEmpty()) {
                EmptyNotesBanner(
                    title = "Nenhum destaque ou nota ainda",
                    subtitle = "Segure qualquer trecho durante a leitura para pintar, sublinhar ou rasurar com várias cores e anotações."
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp + navBottomPad),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(filteredHighlights, key = { it.id }) { hl ->
                        val ink = resolveHighlightInk(hl.colorKey, preferences.customHighlightColors)
                        val markStyle = preferences.markStyleFor(hl.id)
                        val isChecked = hl.id in selectedHighlightIds
                        Card(
                            shape = RoundedCornerShape(layoutProfile.cardCornerDp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelectionMode && isChecked) {
                                    theme.primaryContainer.copy(alpha = 0.45f)
                                } else {
                                    theme.glassSurface
                                }
                            ),
                            border = BorderStroke(
                                width = if (isSelectionMode && isChecked) 1.5.dp else 1.dp,
                                color = if (isSelectionMode && isChecked) theme.primary else theme.glassBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (isSelectionMode) {
                                        selectedHighlightIds = if (isChecked) {
                                            selectedHighlightIds - hl.id
                                        } else {
                                            selectedHighlightIds + hl.id
                                        }
                                    } else {
                                        onJumpToBookChapter(hl.bookId, hl.chapterIndex)
                                    }
                                }
                                .testTag("highlight_card_${hl.id}")
                        ) {
                            Row(modifier = Modifier.fillMaxWidth()) {
                                Box(
                                    modifier = Modifier
                                        .width(6.dp)
                                        .height(126.dp)
                                        .background(ink.swatch)
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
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
                                            if (isSelectionMode) {
                                                Checkbox(
                                                    checked = isChecked,
                                                    onCheckedChange = { checked ->
                                                        selectedHighlightIds = if (checked) {
                                                            selectedHighlightIds + hl.id
                                                        } else {
                                                            selectedHighlightIds - hl.id
                                                        }
                                                    },
                                                    modifier = Modifier.size(28.dp)
                                                )
                                            }
                                            Text(
                                                text = "${hl.bookTitle} • ${hl.chapterTitle}",
                                                style = MaterialTheme.typography.labelMedium,
                                                color = theme.primary,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                            Surface(
                                                color = ink.swatch.copy(alpha = 0.2f),
                                                shape = RoundedCornerShape(8.dp)
                                            ) {
                                                Text(
                                                    text = markStyle.shortLabelPt,
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = theme.onSurface,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                )
                                            }
                                        }
                                        Row {
                                            IconButton(
                                                onClick = {
                                                    pendingExportPair = listOf(hl) to emptyList()
                                                },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.IosShare,
                                                    contentDescription = "Exportar esta nota",
                                                    tint = theme.primary,
                                                    modifier = Modifier.size(scaledIconSize(19.dp))
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    val spoken = hl.noteText.trim().ifBlank { hl.selectedText.trim() }
                                                    onListenNote("${hl.bookTitle} • Nota", spoken)
                                                },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.VolumeUp,
                                                    contentDescription = "Ouvir nota em voz alta",
                                                    tint = theme.primary,
                                                    modifier = Modifier.size(scaledIconSize(20.dp))
                                                )
                                            }
                                            IconButton(
                                                onClick = { editingHighlight = hl },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.EditNote,
                                                    contentDescription = "Editar nota",
                                                    modifier = Modifier.size(scaledIconSize(20.dp))
                                                )
                                            }
                                            IconButton(
                                                onClick = { onDeleteHighlight(hl.id) },
                                                modifier = Modifier.size(36.dp)
                                            ) {
                                                Icon(
                                                    Icons.Rounded.DeleteOutline,
                                                    contentDescription = "Excluir destaque",
                                                    modifier = Modifier.size(scaledIconSize(20.dp))
                                                )
                                            }
                                        }
                                    }

                                    var quoteLayout by remember(hl.id, hl.selectedText) { mutableStateOf<TextLayoutResult?>(null) }
                                    val quoteText = "\"${hl.selectedText}\""
                                    Surface(
                                        color = theme.background.copy(alpha = 0.55f),
                                        shape = RoundedCornerShape(10.dp)
                                    ) {
                                        Text(
                                            text = quoteText,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                                            color = theme.onSurface,
                                            onTextLayout = { quoteLayout = it },
                                            modifier = Modifier
                                                .padding(10.dp)
                                                .drawWithContent {
                                                    val tl = quoteLayout
                                                    val bounds = if (tl != null) computeSpanLineBounds(tl, quoteText.length, 0, quoteText.length) else emptyList()
                                                    drawHighlightBackgroundOrUnderline(bounds, markStyle, ink.swatch, ink.colorFor(theme.isDark), theme.isDark, opacityScale = preferences.highlightOpacity)
                                                    drawContent()
                                                    drawHighlightForegroundOverlay(bounds, markStyle, ink.swatch)
                                                }
                                        )
                                    }

                                    if (hl.noteText.isNotBlank()) {
                                        Text(
                                            text = hl.noteText,
                                            style = MaterialTheme.typography.bodyMedium,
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
            if (filteredBookmarks.isEmpty()) {
                EmptyNotesBanner(
                    title = "Nenhuma marcação de página",
                    subtitle = "Crie marcações manuais na barra do leitor ou gere Marcações Inteligentes com IA."
                )
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(bottom = 24.dp + navBottomPad),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filteredBookmarks, key = { it.id }) { bm ->
                        val isChecked = bm.id in selectedBookmarkIds
                        Card(
                            shape = RoundedCornerShape(layoutProfile.cardCornerDp),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelectionMode && isChecked) {
                                    theme.primaryContainer.copy(alpha = 0.45f)
                                } else {
                                    theme.glassSurface
                                }
                            ),
                            border = BorderStroke(
                                width = if (isSelectionMode && isChecked) 1.5.dp else 1.dp,
                                color = if (isSelectionMode && isChecked) theme.primary else theme.glassBorder
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (isSelectionMode) {
                                        selectedBookmarkIds = if (isChecked) {
                                            selectedBookmarkIds - bm.id
                                        } else {
                                            selectedBookmarkIds + bm.id
                                        }
                                    } else {
                                        onJumpToBookChapter(bm.bookId, bm.chapterIndex)
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                if (isSelectionMode) {
                                    Checkbox(
                                        checked = isChecked,
                                        onCheckedChange = { checked ->
                                            selectedBookmarkIds = if (checked) {
                                                selectedBookmarkIds + bm.id
                                            } else {
                                                selectedBookmarkIds - bm.id
                                            }
                                        }
                                    )
                                }
                                Surface(
                                    color = if (bm.smart) theme.primaryContainer else theme.surfaceVariant,
                                    shape = RoundedCornerShape(12.dp)
                                ) {
                                    Icon(
                                        imageVector = if (bm.smart) Icons.Rounded.AutoAwesome else Icons.Rounded.Bookmark,
                                        contentDescription = null,
                                        tint = if (bm.smart) theme.onPrimaryContainer else theme.onSurfaceVariant,
                                        modifier = Modifier
                                            .padding(10.dp)
                                            .size(scaledIconSize(22.dp))
                                    )
                                }
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(3.dp)
                                ) {
                                    Text(
                                        text = bm.title,
                                        style = MaterialTheme.typography.titleMedium
                                    )
                                    Text(
                                        text = "${bookTitles[bm.bookId] ?: "Livro"} • Cap. ${bm.chapterIndex + 1}" +
                                            if (bm.smart) " • Inteligente (IA)" else "",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = theme.primary
                                    )
                                    if (bm.snippet.isNotBlank()) {
                                        Text(
                                            text = bm.snippet,
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = theme.onSurfaceVariant,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Row {
                                    IconButton(
                                        onClick = {
                                            pendingExportPair = emptyList<HighlightEntity>() to listOf(bm)
                                        }
                                    ) {
                                        Icon(
                                            Icons.Rounded.IosShare,
                                            contentDescription = "Exportar marcação",
                                            tint = theme.primary,
                                            modifier = Modifier.size(scaledIconSize(19.dp))
                                        )
                                    }
                                    if (bm.snippet.isNotBlank() || bm.title.isNotBlank()) {
                                        IconButton(
                                            onClick = {
                                                val body = bm.snippet.ifBlank { bm.title }
                                                onListenNote(bm.title, body)
                                            }
                                        ) {
                                            Icon(
                                                Icons.Rounded.VolumeUp,
                                                contentDescription = "Ouvir marcação",
                                                tint = theme.primary,
                                                modifier = Modifier.size(scaledIconSize(20.dp))
                                            )
                                        }
                                    }
                                    IconButton(onClick = { onDeleteBookmark(bm.id) }) {
                                        Icon(
                                            Icons.Rounded.DeleteOutline,
                                            contentDescription = "Remover marcação",
                                            modifier = Modifier.size(scaledIconSize(20.dp))
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        }
    }

    editingHighlight?.let { hl ->
        var noteDraft by remember(hl.id) { mutableStateOf(hl.noteText) }
        var colorDraft by remember(hl.id) { mutableStateOf(hl.colorKey) }
        var styleDraft by remember(hl.id) { mutableStateOf(preferences.markStyleFor(hl.id)) }
        AlertDialog(
            onDismissRequest = { editingHighlight = null },
            title = { Text("Editar Marcação & Nota") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        HighlightMarkStyle.entries.forEach { style ->
                            FilterChip(
                                selected = styleDraft == style,
                                onClick = { styleDraft = style },
                                leadingIcon = {
                                    Icon(style.icon(), contentDescription = null, modifier = Modifier.size(16.dp))
                                },
                                label = { Text(style.shortLabelPt) }
                            )
                        }
                    }
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HighlightInkColor.entries.forEach { ink ->
                            val selected = colorDraft.equals(ink.key, ignoreCase = true)
                            val tint = if (ink.swatch.luminance() > 0.5f) Color(0xFF10131A) else Color.White
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(ink.swatch)
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) theme.onBackground else Color.White.copy(alpha = 0.5f),
                                        shape = CircleShape
                                    )
                                    .clickable { colorDraft = ink.key },
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(Icons.Rounded.Check, contentDescription = ink.labelPt, tint = tint, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                        preferences.customHighlightColors.forEach { custom ->
                            val selected = colorDraft.equals(custom.colorKey, ignoreCase = true)
                            val tint = if (custom.swatch.luminance() > 0.5f) Color(0xFF10131A) else Color.White
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(custom.swatch)
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) theme.onBackground else Color.White.copy(alpha = 0.5f),
                                        shape = CircleShape
                                    )
                                    .clickable { colorDraft = custom.colorKey },
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(Icons.Rounded.Check, contentDescription = custom.name, tint = tint, modifier = Modifier.size(16.dp))
                                }
                            }
                        }
                    }
                    OutlinedTextField(
                        value = noteDraft,
                        onValueChange = { noteDraft = it },
                        label = { Text("Sua nota") },
                        minLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateHighlight(hl.id, noteDraft, colorDraft, styleDraft)
                        editingHighlight = null
                    }
                ) {
                    Text("Salvar")
                }
            },
            dismissButton = {
                TextButton(onClick = { editingHighlight = null }) { Text("Cancelar") }
            }
        )
    }

    pendingExportPair?.let { (exportHls, exportBms) ->
        AlertDialog(
            onDismissRequest = { pendingExportPair = null },
            title = { Text("Exportar Notas & Marcações") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    val summary = buildList {
                        if (exportHls.isNotEmpty()) add("${exportHls.size} destaque(s)/nota(s)")
                        if (exportBms.isNotEmpty()) add("${exportBms.size} marcação(ões)")
                    }.joinToString(" e ").ifBlank { "Nenhum item selecionado" }
                    Text(
                        text = "Itens incluídos: $summary. Escolha o formato de exportação:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = theme.onSurfaceVariant
                    )
                    NotesExportFormat.entries.forEach { fmt ->
                        val fmtIcon = when (fmt) {
                            NotesExportFormat.PDF -> Icons.Rounded.PictureAsPdf
                            NotesExportFormat.EPUB -> Icons.Rounded.MenuBook
                            NotesExportFormat.MARKDOWN -> Icons.Rounded.Description
                            NotesExportFormat.TXT -> Icons.Rounded.TextSnippet
                        }
                        OutlinedButton(
                            onClick = {
                                pendingExportPair = null
                                onExportNotes(exportHls, exportBms, fmt)
                            },
                            enabled = exportHls.isNotEmpty() || exportBms.isNotEmpty(),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = 48.dp)
                                .testTag("notes_export_format_${fmt.name}")
                        ) {
                            Icon(fmtIcon, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(fmt.labelPt, modifier = Modifier.weight(1f))
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { pendingExportPair = null }) { Text("Fechar") }
            }
        )
    }
}

@Composable
private fun EmptyNotesBanner(title: String, subtitle: String) {
    val theme = LocalReaderTheme.current
    val layoutProfile = LocalLayoutProfile.current
    Card(
        shape = RoundedCornerShape(layoutProfile.cardCornerDp),
        colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
        border = BorderStroke(1.dp, theme.glassBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.EditNote,
                contentDescription = null,
                tint = theme.primary,
                modifier = Modifier.size(scaledIconSize(40.dp))
            )
            Text(text = title, style = MaterialTheme.typography.titleMedium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = theme.onSurfaceVariant
            )
        }
    }
}
