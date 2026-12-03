package com.example.ui.screens

import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.BookEntity
import com.example.data.local.LibraryLayoutMode
import com.example.data.local.ReaderPreferences
import com.example.ui.theme.AmbientGlowBackdrop
import com.example.ui.theme.LocalLayoutProfile
import com.example.ui.theme.LocalOuterChromeInsets
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.scaledIconSize
import java.io.File
import kotlin.math.roundToInt

private val COVER_COLOR_PRESETS = listOf(
    "#0F766E",
    "#9F1239",
    "#4338CA",
    "#1D4ED8",
    "#047857",
    "#B45309",
    "#6D28D9",
    "#BE185D",
    "#0E7490",
    "#1E293B"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    books: List<BookEntity>,
    preferences: ReaderPreferences,
    isImporting: Boolean,
    isCheckingUpdates: Boolean = false,
    isSignedIn: Boolean,
    cloudSyncError: String?,
    onRequestSignIn: () -> Unit,
    onOpenBook: (String) -> Unit,
    onImportFileClick: () -> Unit,
    onImportWebUrl: (String, Boolean?) -> Unit,
    onCheckUpdatesForBook: (String) -> Unit = {},
    onCheckAllFicsUpdates: () -> Unit = {},
    onToggleAutoUpdate: (String, Boolean) -> Unit = { _, _ -> },
    onUpdateCollectionTag: (String, String) -> Unit,
    onUpdateBookDetails: (bookId: String, title: String, author: String, collectionTag: String, coverColorHex: String) -> Unit,
    onLibraryLayoutChange: (LibraryLayoutMode) -> Unit,
    onToggleShowHeroOnHome: (Boolean) -> Unit,
    onToggleShowProgressOnCovers: (Boolean) -> Unit,
    onDeleteBook: (String) -> Unit,
    onOpenExportSheet: (BookEntity) -> Unit
) {
    val theme = LocalReaderTheme.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedCollection by remember { mutableStateOf("Todos") }
    var isEditMode by remember { mutableStateOf(false) }
    var showImportSheet by remember { mutableStateOf(false) }
    var showWebUrlDialog by remember { mutableStateOf(false) }
    var tagDialogBook by remember { mutableStateOf<BookEntity?>(null) }
    var editDialogBook by remember { mutableStateOf<BookEntity?>(null) }
    val hasWebOrFicBooks = remember(books) { books.any { !it.sourceUrl.isNullOrBlank() } }

    val collectionTags = remember(books) {
        val dynamic = books.map { it.collectionTag }.filter { it.isNotBlank() && it != "Todos" }
        (listOf("Todos", "Fanfics", "Clássicos", "eBooks", "PDFs", "Artigos Web", "Estudos", "Favoritos") + dynamic)
            .distinct()
    }

    val filteredBooks = remember(books, searchQuery, selectedCollection) {
        books.filter { book ->
            val matchesCollection = selectedCollection == "Todos" ||
                book.collectionTag.equals(selectedCollection, ignoreCase = true)
            val matchesQuery = searchQuery.isBlank() ||
                book.title.contains(searchQuery, ignoreCase = true) ||
                book.author.contains(searchQuery, ignoreCase = true) ||
                book.format.contains(searchQuery, ignoreCase = true)
            matchesCollection && matchesQuery
        }
    }

    val recentBook = books.firstOrNull()
    val layoutProfile = LocalLayoutProfile.current
    val outerInsets = LocalOuterChromeInsets.current

    AmbientGlowBackdrop(intensity = layoutProfile.glowIntensity) {
        Scaffold(
            containerColor = Color.Transparent,
            floatingActionButton = {
                ExtendedFloatingActionButton(
                    onClick = { showImportSheet = true },
                    icon = {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(scaledIconSize(22.dp))
                        )
                    },
                    text = { Text("Importar", fontWeight = FontWeight.Bold) },
                    containerColor = theme.primary,
                    contentColor = theme.onPrimary,
                    shape = RoundedCornerShape(layoutProfile.cardCornerDp.coerceAtMost(22.dp)),
                    modifier = Modifier
                        .then(if (!outerInsets.hasOuterBottomBar) Modifier.navigationBarsPadding() else Modifier)
                        .shadow(12.dp, RoundedCornerShape(20.dp), spotColor = theme.glowPrimary)
                        .testTag("import_book_fab")
                )
            }
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .then(if (!outerInsets.hasOuterTopBar) Modifier.statusBarsPadding() else Modifier)
            ) {
                val isWide = maxWidth >= 640.dp
                val columns = when (preferences.libraryLayoutMode) {
                    LibraryLayoutMode.GRID -> if (isWide) 3 else 2
                    LibraryLayoutMode.LIST -> if (isWide) 2 else 1
                    LibraryLayoutMode.COMPACT -> if (isWide) 2 else 1
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 104.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(span = { GridItemSpan(columns) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            // Modern Glowing Header + Edit + Layout Mode Switcher
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(scaledIconSize(44.dp).coerceIn(38.dp, 58.dp))
                                            .shadow(12.dp, RoundedCornerShape(14.dp), spotColor = theme.glowPrimary)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(theme.glowPrimary, theme.glowSecondary)
                                                )
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.AutoStories,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier
                                                .size(scaledIconSize(22.dp))
                                                .offset(y = 4.dp)
                                        )
                                        Icon(
                                            imageVector = Icons.Rounded.Headphones,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier
                                                .size(scaledIconSize(17.dp))
                                                .offset(y = (-6).dp)
                                        )
                                    }
                                    Column {
                                        Text(
                                            text = "GlowReader",
                                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                                            color = theme.onBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${books.size} ${if (books.size == 1) "título" else "títulos"} • ${preferences.libraryLayoutMode.labelPt}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = theme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }

                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    // Cycle Layout Mode (Grelha -> Lista -> Compacto)
                                    Surface(
                                        onClick = {
                                            val next = when (preferences.libraryLayoutMode) {
                                                LibraryLayoutMode.GRID -> LibraryLayoutMode.LIST
                                                LibraryLayoutMode.LIST -> LibraryLayoutMode.COMPACT
                                                LibraryLayoutMode.COMPACT -> LibraryLayoutMode.GRID
                                            }
                                            onLibraryLayoutChange(next)
                                        },
                                        color = theme.glassSurface,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, theme.glassBorder),
                                        modifier = Modifier.testTag("home_layout_cycle_button")
                                    ) {
                                        Icon(
                                            imageVector = when (preferences.libraryLayoutMode) {
                                                LibraryLayoutMode.GRID -> Icons.Rounded.GridView
                                                LibraryLayoutMode.LIST -> Icons.Rounded.ViewAgenda
                                                LibraryLayoutMode.COMPACT -> Icons.Rounded.ViewList
                                            },
                                            contentDescription = "Alternar visualização da biblioteca",
                                            tint = theme.primary,
                                            modifier = Modifier
                                                .padding(9.dp)
                                                .size(scaledIconSize(20.dp))
                                        )
                                    }

                                    // Edit Home Mode Toggle
                                    Surface(
                                        onClick = { isEditMode = !isEditMode },
                                        color = if (isEditMode) theme.primary else theme.glassSurface,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, if (isEditMode) theme.primary else theme.glassBorder),
                                        modifier = Modifier.testTag("home_edit_mode_button")
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            Icon(
                                                imageVector = if (isEditMode) Icons.Rounded.Done else Icons.Rounded.Edit,
                                                contentDescription = "Editar página inicial",
                                                tint = if (isEditMode) theme.onPrimary else theme.onSurface,
                                                modifier = Modifier.size(scaledIconSize(16.dp))
                                            )
                                            Text(
                                                text = if (isEditMode) "OK" else "Editar",
                                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                                color = if (isEditMode) theme.onPrimary else theme.onSurface
                                            )
                                        }
                                    }

                                    if (hasWebOrFicBooks) {
                                        Surface(
                                            onClick = { if (!isCheckingUpdates) onCheckAllFicsUpdates() },
                                            color = theme.glassSurface,
                                            shape = RoundedCornerShape(14.dp),
                                            border = BorderStroke(1.dp, theme.glassBorder),
                                            modifier = Modifier.testTag("check_all_fics_updates_btn")
                                        ) {
                                            if (isCheckingUpdates) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier
                                                        .padding(9.dp)
                                                        .size(scaledIconSize(18.dp)),
                                                    strokeWidth = 2.dp
                                                )
                                            } else {
                                                Icon(
                                                    imageVector = Icons.Rounded.Refresh,
                                                    contentDescription = "Verificar novos capítulos das fanfics",
                                                    tint = theme.primary,
                                                    modifier = Modifier
                                                        .padding(9.dp)
                                                        .size(scaledIconSize(20.dp))
                                                )
                                            }
                                        }
                                    }

                                    // Optional Cloud / Google Pill
                                    Surface(
                                        onClick = { if (!isSignedIn) onRequestSignIn() },
                                        color = if (isSignedIn) theme.primaryContainer.copy(alpha = 0.85f) else theme.glassSurface,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, theme.glassBorder),
                                        modifier = Modifier.testTag("connect_google_pill")
                                    ) {
                                        Icon(
                                            imageVector = if (isSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.CloudQueue,
                                            contentDescription = if (isSignedIn) "Nuvem conectada" else "Conectar Google",
                                            tint = if (isSignedIn) theme.onPrimaryContainer else theme.primary,
                                            modifier = Modifier
                                                .padding(9.dp)
                                                .size(scaledIconSize(20.dp))
                                        )
                                    }
                                }
                            }

                            // Edit / Customize Home Bar
                            AnimatedVisibility(visible = isEditMode) {
                                Surface(
                                    color = theme.glassSurfaceStrong,
                                    shape = RoundedCornerShape(22.dp),
                                    border = BorderStroke(1.dp, theme.glowPrimary.copy(alpha = 0.48f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("home_edit_panel")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(14.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Text(
                                            text = "Personalizar Página Inicial",
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = theme.primary
                                        )
                                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                            LibraryLayoutMode.entries.forEachIndexed { idx, mode ->
                                                val modeIcon = when (mode) {
                                                    LibraryLayoutMode.GRID -> Icons.Rounded.GridView
                                                    LibraryLayoutMode.LIST -> Icons.Rounded.ViewAgenda
                                                    LibraryLayoutMode.COMPACT -> Icons.Rounded.ViewList
                                                }
                                                SegmentedButton(
                                                    selected = preferences.libraryLayoutMode == mode,
                                                    onClick = { onLibraryLayoutChange(mode) },
                                                    shape = SegmentedButtonDefaults.itemShape(idx, LibraryLayoutMode.entries.size),
                                                    icon = { Icon(modeIcon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                                    modifier = Modifier.testTag("library_mode_${mode.name}")
                                                ) {
                                                    Text(mode.labelPt, maxLines = 1)
                                                }
                                            }
                                        }
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .horizontalScroll(rememberScrollState()),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            FilterChip(
                                                selected = preferences.showHeroOnHome,
                                                onClick = { onToggleShowHeroOnHome(!preferences.showHeroOnHome) },
                                                label = { Text("Card Continuar Lendo") }
                                            )
                                            FilterChip(
                                                selected = preferences.showProgressOnCovers,
                                                onClick = { onToggleShowProgressOnCovers(!preferences.showProgressOnCovers) },
                                                label = { Text("Progresso nas Capas") }
                                            )
                                        }
                                        Text(
                                            text = "Toque em qualquer livro abaixo para editar capa, cor, título ou coleção.",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = theme.onSurfaceVariant
                                        )
                                    }
                                }
                            }

                            if (isImporting) {
                                Surface(
                                    color = theme.primaryContainer.copy(alpha = 0.9f),
                                    shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.dp, theme.glowPrimary.copy(alpha = 0.4f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        Text(
                                            text = "Abrindo e preparando para leitura offline...",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = theme.onPrimaryContainer
                                        )
                                        Spacer(modifier = Modifier.height(8.dp))
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                    }
                                }
                            }

                            if (preferences.showHeroOnHome && recentBook != null) {
                                ContinueReadingHeroCard(
                                    book = recentBook,
                                    onResume = {
                                        if (isEditMode) editDialogBook = recentBook
                                        else onOpenBook(recentBook.id)
                                    }
                                )
                            }

                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = {
                                    Text(
                                        text = "Buscar livros, autores ou formatos...",
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        Icons.Rounded.Search,
                                        contentDescription = null,
                                        tint = theme.primary,
                                        modifier = Modifier.size(scaledIconSize(20.dp))
                                    )
                                },
                                singleLine = true,
                                shape = RoundedCornerShape(18.dp),
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedContainerColor = theme.glassSurfaceStrong,
                                    unfocusedContainerColor = theme.glassSurface,
                                    focusedBorderColor = theme.primary,
                                    unfocusedBorderColor = theme.glassBorder
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("library_search_input")
                            )

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                collectionTags.forEach { tag ->
                                    val sel = selectedCollection == tag
                                    FilterChip(
                                        selected = sel,
                                        onClick = { selectedCollection = tag },
                                        shape = RoundedCornerShape(14.dp),
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = theme.glassSurface,
                                            selectedContainerColor = theme.primary.copy(alpha = 0.24f),
                                            selectedLabelColor = theme.primary
                                        ),
                                        border = FilterChipDefaults.filterChipBorder(
                                            enabled = true,
                                            selected = sel,
                                            borderColor = theme.glassBorder,
                                            selectedBorderColor = theme.primary
                                        ),
                                        label = { Text(tag) }
                                    )
                                }
                            }
                        }
                    }

                    if (filteredBooks.isEmpty()) {
                        item(span = { GridItemSpan(columns) }) {
                            EmptyLibraryCard(
                                onImportFile = { showImportSheet = true }
                            )
                        }
                    } else {
                        items(filteredBooks, key = { it.id }) { book ->
                            when (preferences.libraryLayoutMode) {
                                LibraryLayoutMode.GRID -> BookGridCoverCard(
                                    book = book,
                                    isEditMode = isEditMode,
                                    showProgress = preferences.showProgressOnCovers,
                                    onClick = {
                                        if (isEditMode) editDialogBook = book
                                        else onOpenBook(book.id)
                                    },
                                    onEdit = { editDialogBook = book },
                                    onChangeTag = { tagDialogBook = book },
                                    onCheckUpdates = { onCheckUpdatesForBook(book.id) },
                                    onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book.id, enabled) },
                                    onExport = { onOpenExportSheet(book) },
                                    onDelete = { onDeleteBook(book.id) }
                                )
                                LibraryLayoutMode.LIST -> BookListGlassCard(
                                    book = book,
                                    isEditMode = isEditMode,
                                    showProgress = preferences.showProgressOnCovers,
                                    onClick = {
                                        if (isEditMode) editDialogBook = book
                                        else onOpenBook(book.id)
                                    },
                                    onEdit = { editDialogBook = book },
                                    onChangeTag = { tagDialogBook = book },
                                    onCheckUpdates = { onCheckUpdatesForBook(book.id) },
                                    onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book.id, enabled) },
                                    onExport = { onOpenExportSheet(book) },
                                    onDelete = { onDeleteBook(book.id) }
                                )
                                LibraryLayoutMode.COMPACT -> BookCompactShelfCard(
                                    book = book,
                                    isEditMode = isEditMode,
                                    showProgress = preferences.showProgressOnCovers,
                                    onClick = {
                                        if (isEditMode) editDialogBook = book
                                        else onOpenBook(book.id)
                                    },
                                    onEdit = { editDialogBook = book },
                                    onDelete = { onDeleteBook(book.id) }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showImportSheet) {
        ModalBottomSheet(onDismissRequest = { showImportSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    text = "Adicionar ao GlowReader",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "Importe EPUB, PDF, MOBI e TXT diretamente (sem converter), ou salve links da web para leitura offline e audiolivro TTS.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Card(
                    onClick = {
                        showImportSheet = false
                        onImportFileClick()
                    },
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_file_option")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.FileOpen,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .padding(10.dp)
                                    .size(24.dp)
                            )
                        }
                        Column {
                            Text("Importar Arquivo Local", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Suporta ePub, PDF, Mobi e TXT",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Card(
                    onClick = {
                        showImportSheet = false
                        showWebUrlDialog = true
                    },
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_web_link_option")
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Language,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .padding(10.dp)
                                    .size(24.dp)
                            )
                        }
                        Column {
                            Text("Importar Link da Internet", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Extrai o artigo e converte para eBook EPUB offline",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showWebUrlDialog) {
        var urlInput by remember { mutableStateOf("") }
        var autoUpdateToggle by remember { mutableStateOf(true) }
        AlertDialog(
            onDismissRequest = { showWebUrlDialog = false },
            title = { Text("Importar Link / Fanfic") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Cole o link de um artigo, livro online ou fanfic (AO3, Spirit, FanFiction, Wattpad, RoyalRoad). O app extrai a capa, todos os capítulos e gera o índice.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("URL do artigo ou fanfic") },
                        placeholder = { Text("https://archiveofourown.org/works/...") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("web_url_input")
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                            Text("Atualizar capítulos novos automaticamente", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = "Sempre que novos capítulos saírem, eles aparecem no app",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = autoUpdateToggle,
                            onCheckedChange = { autoUpdateToggle = it },
                            modifier = Modifier.testTag("web_auto_update_switch")
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (urlInput.isNotBlank()) {
                            onImportWebUrl(urlInput, if (autoUpdateToggle) true else null)
                            showWebUrlDialog = false
                        }
                    },
                    modifier = Modifier.testTag("confirm_web_import_button")
                ) {
                    Text("Extrair e Salvar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showWebUrlDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    tagDialogBook?.let { book ->
        var customTag by remember(book.id) { mutableStateOf(book.collectionTag) }
        val presets = listOf("Fanfics", "Clássicos", "eBooks", "PDFs", "Artigos Web", "Estudos", "Favoritos")
        AlertDialog(
            onDismissRequest = { tagDialogBook = null },
            title = { Text("Organizar Coleção") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Escolha ou digite uma coleção para \"${book.title}\":")
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        presets.forEach { preset ->
                            FilterChip(
                                selected = customTag == preset,
                                onClick = { customTag = preset },
                                label = { Text(preset) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = customTag,
                        onValueChange = { customTag = it },
                        label = { Text("Nome da coleção") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateCollectionTag(book.id, customTag.trim().ifBlank { "Todos" })
                        tagDialogBook = null
                    }
                ) {
                    Text("Salvar")
                }
            },
            dismissButton = {
                TextButton(onClick = { tagDialogBook = null }) { Text("Cancelar") }
            }
        )
    }

    editDialogBook?.let { book ->
        var titleInput by remember(book.id) { mutableStateOf(book.title) }
        var authorInput by remember(book.id) { mutableStateOf(book.author) }
        var tagInput by remember(book.id) { mutableStateOf(book.collectionTag) }
        var colorHexInput by remember(book.id) { mutableStateOf(book.coverColorHex) }

        AlertDialog(
            onDismissRequest = { editDialogBook = null },
            title = { Text("Editar Livro & Capa") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = titleInput,
                        onValueChange = { titleInput = it },
                        label = { Text("Título") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = authorInput,
                        onValueChange = { authorInput = it },
                        label = { Text("Autor") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = tagInput,
                        onValueChange = { tagInput = it },
                        label = { Text("Coleção") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text("Cor da capa", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        COVER_COLOR_PRESETS.forEach { hex ->
                            val swatch = remember(hex) {
                                runCatching { Color(android.graphics.Color.parseColor(hex)) }
                                    .getOrDefault(Color(0xFF1B2238))
                            }
                            val selected = colorHexInput.equals(hex, ignoreCase = true)
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(
                                        width = if (selected) 2.5.dp else 1.dp,
                                        color = if (selected) Color.White else Color.White.copy(alpha = 0.35f),
                                        shape = CircleShape
                                    )
                                    .clickable { colorHexInput = hex },
                                contentAlignment = Alignment.Center
                            ) {
                                if (selected) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = "Selecionada",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onUpdateBookDetails(book.id, titleInput, authorInput, tagInput, colorHexInput)
                        editDialogBook = null
                    }
                ) {
                    Text("Salvar")
                }
            },
            dismissButton = {
                TextButton(onClick = { editDialogBook = null }) {
                    Text("Cancelar")
                }
            }
        )
    }
}

@Composable
private fun SleekBookProgressBar(
    progress: Float,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .clip(CircleShape)
            .background(trackColor)
    ) {
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(clamped.coerceAtLeast(0.03f))
                    .clip(CircleShape)
                    .background(color)
            )
        }
    }
}

@Composable
private fun ContinueReadingHeroCard(
    book: BookEntity,
    onResume: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)
    Card(
        shape = RoundedCornerShape(26.dp),
        border = BorderStroke(1.2.dp, theme.glowPrimary.copy(alpha = 0.55f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 6.dp),
        modifier = Modifier
            .fillMaxWidth()
            .shadow(14.dp, RoundedCornerShape(26.dp), spotColor = theme.glowPrimary)
            .clickable(onClick = onResume)
            .testTag("hero_continue_reading_card")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(172.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_library_hero),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            // High-contrast directional scrim keeping illustration visible on the right
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.horizontalGradient(
                            0.0f to theme.background.copy(alpha = 0.96f),
                            0.55f to theme.surface.copy(alpha = 0.86f),
                            1.0f to theme.surface.copy(alpha = 0.32f)
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(18.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        color = theme.primary,
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Text(
                            text = "CONTINUAR LENDO • ${book.format}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = theme.onPrimary,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                        )
                    }
                    Surface(
                        color = theme.background.copy(alpha = 0.72f),
                        shape = CircleShape,
                        border = BorderStroke(1.dp, theme.glowPrimary.copy(alpha = 0.55f))
                    ) {
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = theme.onBackground,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                        color = theme.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${book.author} • Cap. ${book.currentChapterIndex + 1} de ${book.totalChapters}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = theme.onSurface.copy(alpha = 0.86f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    SleekBookProgressBar(
                        progress = book.progressPercent.toFloat(),
                        color = theme.primary,
                        trackColor = theme.onBackground.copy(alpha = 0.22f),
                        modifier = Modifier
                            .weight(1f)
                            .height(7.dp)
                    )
                    Surface(
                        color = theme.primary,
                        shape = RoundedCornerShape(14.dp),
                        shadowElevation = 4.dp
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Retomar leitura",
                                tint = theme.onPrimary,
                                modifier = Modifier.size(scaledIconSize(18.dp))
                            )
                            Text(
                                text = "Ler",
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = theme.onPrimary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookCoverArt(
    book: BookEntity,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    showTitleOverlay: Boolean = true,
    showBorder: Boolean = true,
    cornerRadiusDp: Int = if (compact) 12 else 16
) {
    val theme = LocalReaderTheme.current
    val baseColor = remember(book.coverColorHex) {
        runCatching { Color(android.graphics.Color.parseColor(book.coverColorHex)) }
            .getOrDefault(Color(0xFF1B2238))
    }
    val coverBitmap = remember(book.coverImagePath) {
        val path = book.coverImagePath
        if (!path.isNullOrBlank()) {
            com.example.engine.SafeBitmapDecoder.decodeSampledBitmapFromFile(path, 512, 720)?.asImageBitmap()
        } else null
    }
    val formatTint = when (book.format.uppercase()) {
        "PDF" -> Color(0xFFF43F5E)
        "EPUB" -> Color(0xFF06B6D4)
        "MOBI" -> Color(0xFFF59E0B)
        "WEB" -> Color(0xFF10B981)
        else -> Color(0xFFA855F7)
    }
    val initials = remember(book.title) {
        book.title.trim()
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .take(2)
            .mapNotNull { it.firstOrNull()?.uppercaseChar() }
            .joinToString("")
            .ifBlank { "G" }
    }
    val shape = RoundedCornerShape(cornerRadiusDp.dp)

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        baseColor,
                        baseColor.copy(alpha = 0.88f),
                        Color(0xFF0B0F1A)
                    ),
                    start = Offset.Zero,
                    end = Offset(600f, 900f)
                )
            )
            .then(
                if (showBorder) {
                    Modifier.border(
                        width = 1.dp,
                        color = theme.glowPrimary.copy(alpha = 0.30f),
                        shape = shape
                    )
                } else Modifier
            )
    ) {
        if (coverBitmap != null) {
            Image(
                bitmap = coverBitmap,
                contentDescription = "Capa de ${book.title}",
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color.Black.copy(alpha = 0.28f),
                                Color.Transparent,
                                Color.Black.copy(alpha = if (showTitleOverlay) 0.72f else 0.18f)
                            )
                        )
                    )
            )
        } else {
            // Refined book cover ambient sheen + layered spine + delicate emblem instead of flat grey circle
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(formatTint.copy(alpha = 0.34f), Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.16f),
                        radius = size.width * 0.75f
                    ),
                    radius = size.width * 0.75f,
                    center = Offset(size.width * 0.88f, size.height * 0.16f)
                )
                drawLine(
                    color = Color.White.copy(alpha = 0.14f),
                    start = Offset(size.width * 0.11f, size.height * 0.08f),
                    end = Offset(size.width * 0.11f, size.height * 0.92f),
                    strokeWidth = 1.5f
                )
            }
            // Soft layered book spine crease on the left
            Box(
                modifier = Modifier
                    .width(if (compact) 4.dp else 7.dp)
                    .fillMaxHeight()
                    .background(
                        Brush.horizontalGradient(
                            listOf(
                                Color.White.copy(alpha = 0.24f),
                                Color.Black.copy(alpha = 0.22f)
                            )
                        )
                    )
            )
            // Centered typographic bookplate monogram when title overlay is disabled (avoids duplicating title)
            if (!compact && !showTitleOverlay) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.09f))
                        .border(1.dp, Color.White.copy(alpha = 0.22f), CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Serif
                        ),
                        color = Color.White.copy(alpha = 0.92f)
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    start = if (compact) 8.dp else 12.dp,
                    end = if (compact) 6.dp else 10.dp,
                    top = if (compact) 6.dp else 10.dp,
                    bottom = if (compact) 6.dp else 10.dp
                ),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = formatTint,
                    shape = RoundedCornerShape(7.dp)
                ) {
                    Text(
                        text = book.format.uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = Color.White,
                        modifier = Modifier.padding(horizontal = if (compact) 4.dp else 7.dp, vertical = 2.dp)
                    )
                }
                if (!compact) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (book.newChaptersCount > 0) {
                            Surface(
                                color = Color(0xFF10B981),
                                shape = RoundedCornerShape(8.dp)
                            ) {
                                Text(
                                    text = "+${book.newChaptersCount}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                    color = Color.White,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        } else if (book.autoUpdateChapters) {
                            Icon(
                                imageVector = Icons.Rounded.Sync,
                                contentDescription = "Atualização automática ativa",
                                tint = Color.White.copy(alpha = 0.9f),
                                modifier = Modifier.size(scaledIconSize(15.dp))
                            )
                        }
                        Surface(
                            color = Color.Black.copy(alpha = 0.28f),
                            shape = CircleShape
                        ) {
                            Icon(
                                imageVector = if (book.isOfflineAvailable) Icons.Rounded.OfflinePin else Icons.Rounded.CloudDownload,
                                contentDescription = if (book.isOfflineAvailable) "Disponível offline" else "Disponível na nuvem",
                                tint = Color.White.copy(alpha = 0.94f),
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(scaledIconSize(14.dp))
                            )
                        }
                    }
                }
            }

            if (showTitleOverlay) {
                if (!compact) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = book.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = book.author,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.80f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                } else if (coverBitmap == null) {
                    Text(
                        text = initials,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = Color.White.copy(alpha = 0.90f),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun BookGridCoverCard(
    book: BookEntity,
    isEditMode: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var menuExpanded by remember { mutableStateOf(false) }
    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = theme.glassSurfaceStrong),
        border = BorderStroke(
            width = if (isEditMode) 1.6.dp else 1.dp,
            color = if (isEditMode) theme.primary else theme.glassBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("book_card_${book.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(152.dp)
            ) {
                BookCoverArt(
                    book = book,
                    showTitleOverlay = false,
                    showBorder = false,
                    cornerRadiusDp = 0,
                    modifier = Modifier.fillMaxSize()
                )
                if (isEditMode) {
                    Surface(
                        onClick = onEdit,
                        color = theme.primary,
                        shape = CircleShape,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp)
                            .size(34.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = "Editar capa e título",
                                tint = theme.onPrimary,
                                modifier = Modifier.size(scaledIconSize(16.dp))
                            )
                        }
                    }
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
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
                            text = book.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = theme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${book.author} • Cap. ${book.currentChapterIndex + 1}/${book.totalChapters}",
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                Icons.Rounded.MoreVert,
                                contentDescription = "Mais opções",
                                tint = theme.onSurfaceVariant,
                                modifier = Modifier.size(scaledIconSize(18.dp))
                            )
                        }
                        BookActionsDropdown(
                            book = book,
                            expanded = menuExpanded,
                            onDismiss = { menuExpanded = false },
                            onEdit = onEdit,
                            onChangeTag = onChangeTag,
                            onCheckUpdates = onCheckUpdates,
                            onToggleAutoUpdate = onToggleAutoUpdate,
                            onExport = onExport,
                            onDelete = onDelete
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Surface(
                        color = theme.primary.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp),
                        modifier = Modifier.clickable(onClick = onChangeTag)
                    ) {
                        Text(
                            text = book.collectionTag,
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                    if (showProgress) {
                        SleekBookProgressBar(
                            progress = book.progressPercent.toFloat(),
                            color = theme.primary,
                            trackColor = theme.outline.copy(alpha = 0.22f),
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                        )
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = theme.primary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun BookListGlassCard(
    book: BookEntity,
    isEditMode: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var menuExpanded by remember { mutableStateOf(false) }
    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
        border = BorderStroke(
            width = if (isEditMode) 1.5.dp else 1.dp,
            color = if (isEditMode) theme.primary else theme.glassBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("book_card_${book.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            BookCoverArt(
                book = book,
                compact = true,
                modifier = Modifier
                    .width(64.dp)
                    .height(92.dp)
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = theme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${book.author} • Cap. ${book.currentChapterIndex + 1}/${book.totalChapters}",
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        color = theme.surfaceVariant.copy(alpha = 0.85f),
                        shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.clickable(onClick = onChangeTag)
                    ) {
                        Text(
                            text = book.collectionTag,
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    Icon(
                        imageVector = if (book.isOfflineAvailable) Icons.Rounded.OfflinePin else Icons.Rounded.CloudDownload,
                        contentDescription = null,
                        tint = theme.primary,
                        modifier = Modifier.size(scaledIconSize(15.dp))
                    )
                    Text(
                        text = if (book.isOfflineAvailable) "Offline" else "Nuvem",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.primary
                    )
                }

                if (showProgress) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(top = 2.dp)
                    ) {
                        SleekBookProgressBar(
                            progress = book.progressPercent.toFloat(),
                            color = theme.primary,
                            trackColor = theme.outline.copy(alpha = 0.22f),
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                        )
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = theme.primary
                        )
                    }
                }
            }

            if (isEditMode) {
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = "Editar livro",
                        tint = theme.primary,
                        modifier = Modifier.size(scaledIconSize(20.dp))
                    )
                }
            } else {
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = "Mais opções",
                            modifier = Modifier.size(scaledIconSize(20.dp))
                        )
                    }
                    BookActionsDropdown(
                        book = book,
                        expanded = menuExpanded,
                        onDismiss = { menuExpanded = false },
                        onEdit = onEdit,
                        onChangeTag = onChangeTag,
                        onCheckUpdates = onCheckUpdates,
                        onToggleAutoUpdate = onToggleAutoUpdate,
                        onExport = onExport,
                        onDelete = onDelete
                    )
                }
            }
        }
    }
}

@Composable
private fun BookCompactShelfCard(
    book: BookEntity,
    isEditMode: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)

    Surface(
        onClick = onClick,
        color = theme.glassSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, if (isEditMode) theme.primary else theme.glassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("book_card_${book.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            BookCoverArt(
                book = book,
                compact = true,
                modifier = Modifier
                    .width(40.dp)
                    .height(54.dp)
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = theme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${book.author} • ${book.format} • Cap. ${book.currentChapterIndex + 1}/${book.totalChapters}",
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showProgress) {
                    Spacer(modifier = Modifier.height(5.dp))
                    SleekBookProgressBar(
                        progress = book.progressPercent.toFloat(),
                        color = theme.primary,
                        trackColor = theme.outline.copy(alpha = 0.22f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                    )
                }
            }
            if (isEditMode) {
                IconButton(onClick = onEdit) {
                    Icon(
                        Icons.Rounded.Edit,
                        contentDescription = "Editar",
                        tint = theme.primary,
                        modifier = Modifier.size(scaledIconSize(20.dp))
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Remover",
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(scaledIconSize(20.dp))
                    )
                }
            } else {
                Text(
                    text = "$pct%",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = theme.primary
                )
            }
        }
    }
}

@Composable
private fun BookActionsDropdown(
    book: BookEntity,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        if (!book.sourceUrl.isNullOrBlank()) {
            DropdownMenuItem(
                text = { Text("Verificar novos capítulos") },
                leadingIcon = { Icon(Icons.Rounded.Refresh, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onCheckUpdates()
                }
            )
            DropdownMenuItem(
                text = {
                    Text(
                        if (book.autoUpdateChapters) "Auto-atualizar: Ligado"
                        else "Auto-atualizar: Desligado"
                    )
                },
                leadingIcon = { Icon(Icons.Rounded.Sync, contentDescription = null) },
                onClick = {
                    onDismiss()
                    onToggleAutoUpdate(!book.autoUpdateChapters)
                }
            )
        }
        DropdownMenuItem(
            text = { Text("Editar capa e detalhes") },
            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
            onClick = {
                onDismiss()
                onEdit()
            }
        )
        DropdownMenuItem(
            text = { Text("Organizar coleção") },
            leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
            onClick = {
                onDismiss()
                onChangeTag()
            }
        )
        DropdownMenuItem(
            text = { Text("Exportar / Abrir externo") },
            leadingIcon = { Icon(Icons.Rounded.PictureAsPdf, contentDescription = null) },
            onClick = {
                onDismiss()
                onExport()
            }
        )
        DropdownMenuItem(
            text = { Text("Remover livro") },
            leadingIcon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null) },
            onClick = {
                onDismiss()
                onDelete()
            }
        )
    }
}

@Composable
private fun EmptyLibraryCard(onImportFile: () -> Unit) {
    val theme = LocalReaderTheme.current
    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
        border = BorderStroke(1.dp, theme.glassBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_bookshelf),
                contentDescription = "Estante vazia",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(170.dp)
                    .clip(RoundedCornerShape(18.dp))
            )
            Text(
                text = "Nenhum livro encontrado nesta coleção",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = "Importe arquivos EPUB, PDF, MOBI, TXT ou converta links da web para ler offline.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Button(onClick = onImportFile, shape = RoundedCornerShape(14.dp)) {
                Text("Importar agora")
            }
        }
    }
}
