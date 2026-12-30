package com.example.ui.screens

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SelectAll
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.BookEntity
import com.example.data.local.HomeSectionType
import com.example.data.local.LibraryLayoutMode
import com.example.data.local.ReaderPreferences
import com.example.ui.components.FullHomeEditPanel
import com.example.ui.components.LibraryFilterChipsForMode
import com.example.ui.components.LibraryHeroForMode
import com.example.ui.components.LibraryHomeHeaderBar
import com.example.ui.components.LibraryLayoutPickerSheet
import com.example.ui.components.LibrarySearchForMode
import com.example.ui.components.LibraryStatsForMode
import com.example.ui.components.SelectionCheckboxBadge
import com.example.ui.components.gridColumnCount
import com.example.ui.components.renderBooksForLayoutMode
import com.example.ui.sheets.InAppGoogleSearchSheet
import com.example.ui.theme.AmbientGlowBackdrop
import com.example.ui.theme.LocalLayoutProfile
import com.example.ui.theme.LocalOuterChromeInsets
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.safeProgressFraction
import com.example.ui.theme.safeProgressPercent
import com.example.ui.theme.scaledIconSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    isBooksLoaded: Boolean = true,
    preferences: ReaderPreferences,
    isImporting: Boolean,
    webImportProgress: Pair<Int, Int>? = null,
    webImportStageText: String? = null,
    lastAddedBookEvent: Pair<String, Long>? = null,
    isCheckingUpdates: Boolean = false,
    isSignedIn: Boolean,
    cloudSyncError: String?,
    onRequestSignIn: () -> Unit,
    onOpenAccountSheet: () -> Unit = onRequestSignIn,
    onOpenBook: (String) -> Unit,
    onImportFileClick: () -> Unit,
    onImportWebUrl: (String, Boolean?) -> Unit,
    onImportCopiedText: (String, String) -> Unit = { _, _ -> },
    onCheckUpdatesForBook: (String) -> Unit = {},
    onCheckAllFicsUpdates: () -> Unit = {},
    onToggleAutoUpdate: (String, Boolean) -> Unit = { _, _ -> },
    onUpdateCollectionTag: (String, String) -> Unit,
    onUpdateBookDetails: (bookId: String, title: String, author: String, collectionTag: String, coverColorHex: String) -> Unit,
    onLibraryLayoutChange: (LibraryLayoutMode) -> Unit,
    onLibraryGridColumnsChange: (Int) -> Unit = {},
    onHomeTitleChange: (String) -> Unit = {},
    onToggleShowHeroOnHome: (Boolean) -> Unit,
    onToggleShowHomeStatsBar: (Boolean) -> Unit = {},
    onToggleShowHomeSearchBar: (Boolean) -> Unit = {},
    onToggleShowHomeFilterChips: (Boolean) -> Unit = {},
    onMoveHomeSection: (HomeSectionType, Int) -> Unit = { _, _ -> },
    onResetHomeCustomization: () -> Unit = {},
    onToggleShowProgressOnCovers: (Boolean) -> Unit,
    onGenerateSmartCover: (String) -> Unit = {},
    onSetCustomCoverFromUri: (bookId: String, uri: Uri) -> Unit = { _, _ -> },
    onSetCustomCoverFromUrl: (bookId: String, url: String) -> Unit = { _, _ -> },
    onDeleteBook: (String) -> Unit,
    onCreateFolder: (String) -> Unit = {},
    onMoveBooksToFolder: (Set<String>, String) -> Unit = { _, _ -> },
    onDeleteBooksBatch: (Set<String>) -> Unit = {},
    onSetBooksProgressBatch: (Set<String>, Boolean) -> Unit = { _, _ -> },
    onDeleteOfflineAudioBatch: (Set<String>) -> Unit = {},
    onOpenExportSheet: (BookEntity) -> Unit,
    onOpenAppMenu: () -> Unit = {}
) {
    val context = LocalContext.current
    val theme = LocalReaderTheme.current
    var searchQuery by remember { mutableStateOf("") }
    var selectedCollection by remember { mutableStateOf("Todos") }
    var isEditMode by remember { mutableStateOf(false) }
    var isSelectionMode by remember { mutableStateOf(false) }
    var selectedBookIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showCreateFolderDialog by remember { mutableStateOf(false) }
    var showMoveFolderDialog by remember { mutableStateOf(false) }
    var showDeleteSelectedDialog by remember { mutableStateOf(false) }
    var showBatchMoreMenu by remember { mutableStateOf(false) }
    var showImportSheet by remember { mutableStateOf(false) }
    var showWebUrlDialog by remember { mutableStateOf(false) }
    var showPasteTextDialog by remember { mutableStateOf(false) }
    var showLayoutPickerSheet by remember { mutableStateOf(false) }
    var tagDialogBook by remember { mutableStateOf<BookEntity?>(null) }
    var editDialogBook by remember { mutableStateOf<BookEntity?>(null) }
    var googleCoverPickerTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    val hasWebOrFicBooks = remember(books) { books.any { !it.sourceUrl.isNullOrBlank() } }

    BackHandler(enabled = isSelectionMode) {
        isSelectionMode = false
        selectedBookIds = emptySet()
    }

    val collectionTags = remember(books, preferences.customFolders) {
        val dynamic = books.map { it.collectionTag }.filter { it.isNotBlank() && it != "Todos" }
        val custom = preferences.customFolders.filter { it.isNotBlank() && it != "Todos" }
        (listOf("Todos", "Fanfics", "Clássicos", "eBooks", "PDFs", "Artigos Web", "Estudos", "Favoritos") + custom + dynamic)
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
    val gridState = rememberLazyGridState()

    var lastHandledAddedBookNanos by remember { mutableStateOf(0L) }
    androidx.compose.runtime.LaunchedEffect(lastAddedBookEvent?.second, books) {
        val event = lastAddedBookEvent ?: return@LaunchedEffect
        if (event.second == lastHandledAddedBookNanos) return@LaunchedEffect
        val addedBook = books.firstOrNull { it.id == event.first } ?: return@LaunchedEffect
        lastHandledAddedBookNanos = event.second
        if (selectedCollection != "Todos" && !addedBook.collectionTag.equals(selectedCollection, ignoreCase = true)) {
            selectedCollection = "Todos"
        }
        if (searchQuery.isNotBlank() &&
            !addedBook.title.contains(searchQuery, ignoreCase = true) &&
            !addedBook.author.contains(searchQuery, ignoreCase = true)
        ) {
            searchQuery = ""
        }
        runCatching { gridState.animateScrollToItem(0) }
    }

    val allVisibleSelected = filteredBooks.isNotEmpty() && filteredBooks.all { it.id in selectedBookIds }

    val navBottomPad = if (!outerInsets.hasOuterBottomBar) {
        WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    } else {
        0.dp
    }

    AmbientGlowBackdrop(intensity = layoutProfile.glowIntensity) {
        Scaffold(
            containerColor = Color.Transparent,
            contentColor = theme.onBackground,
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) { innerPadding ->
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .then(if (!outerInsets.hasOuterTopBar) Modifier.statusBarsPadding() else Modifier)
            ) {
                val isWide = maxWidth >= 640.dp
                val columns = preferences.libraryLayoutMode.gridColumnCount(
                    isWide = isWide,
                    customColumns = preferences.libraryGridColumns
                )
                val orderedSections = preferences.homeSectionOrder.ifEmpty { HomeSectionType.entries }

                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Fixed(columns),
                    contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 24.dp + navBottomPad),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(span = { GridItemSpan(columns) }) {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            LibraryHomeHeaderBar(
                                preferences = preferences,
                                booksCount = books.size,
                                isBooksLoaded = isBooksLoaded,
                                activeColumns = columns,
                                isEditMode = isEditMode,
                                isSelectionMode = isSelectionMode,
                                hasWebOrFicBooks = hasWebOrFicBooks,
                                isCheckingUpdates = isCheckingUpdates,
                                isSignedIn = isSignedIn,
                                onOpenLayoutPicker = { showLayoutPickerSheet = true },
                                onToggleEditMode = {
                                    isEditMode = !isEditMode
                                    if (isEditMode) {
                                        isSelectionMode = false
                                        selectedBookIds = emptySet()
                                    }
                                },
                                onToggleSelectionMode = {
                                    if (isSelectionMode) {
                                        isSelectionMode = false
                                        selectedBookIds = emptySet()
                                    } else {
                                        isEditMode = false
                                        isSelectionMode = true
                                    }
                                },
                                onOpenAppMenu = onOpenAppMenu,
                                onImportClick = { showImportSheet = true },
                                onCheckAllFicsUpdates = onCheckAllFicsUpdates,
                                onRequestSignIn = onRequestSignIn,
                                onOpenAccountSheet = onOpenAccountSheet
                            )

                            AnimatedVisibility(visible = isSelectionMode) {
                                Surface(
                                    color = theme.primaryContainer.copy(alpha = 0.94f),
                                    shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.2.dp, theme.primary.copy(alpha = 0.5f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("library_selection_toolbar")
                                ) {
                                    Column(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = if (selectedBookIds.isEmpty()) "Toque nos livros para selecionar"
                                                else "${selectedBookIds.size} ${if (selectedBookIds.size == 1) "selecionado" else "selecionados"}",
                                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                                color = theme.onPrimaryContainer,
                                                modifier = Modifier.weight(1f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            IconButton(
                                                onClick = {
                                                    isSelectionMode = false
                                                    selectedBookIds = emptySet()
                                                }
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Rounded.Close,
                                                    contentDescription = "Cancelar seleção",
                                                    tint = theme.onPrimaryContainer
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
                                            FilterChip(
                                                selected = allVisibleSelected,
                                                onClick = {
                                                    selectedBookIds = if (allVisibleSelected) {
                                                        emptySet()
                                                    } else {
                                                        filteredBooks.map { it.id }.toSet()
                                                    }
                                                },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = if (allVisibleSelected) Icons.Rounded.Deselect else Icons.Rounded.SelectAll,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                },
                                                label = { Text(if (allVisibleSelected) "Desmarcar" else "Todos") },
                                                modifier = Modifier.testTag("batch_select_all_chip")
                                            )
                                            FilterChip(
                                                selected = false,
                                                enabled = selectedBookIds.isNotEmpty(),
                                                onClick = { showMoveFolderDialog = true },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Rounded.DriveFileMove,
                                                        contentDescription = null,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                },
                                                label = { Text("Pasta") },
                                                modifier = Modifier.testTag("batch_move_folder_chip")
                                            )
                                            FilterChip(
                                                selected = false,
                                                enabled = selectedBookIds.isNotEmpty(),
                                                onClick = { showDeleteSelectedDialog = true },
                                                leadingIcon = {
                                                    Icon(
                                                        imageVector = Icons.Rounded.DeleteOutline,
                                                        contentDescription = null,
                                                        tint = if (selectedBookIds.isNotEmpty()) MaterialTheme.colorScheme.error else theme.onSurfaceVariant,
                                                        modifier = Modifier.size(16.dp)
                                                    )
                                                },
                                                label = {
                                                    Text(
                                                        "Eliminar",
                                                        color = if (selectedBookIds.isNotEmpty()) MaterialTheme.colorScheme.error else theme.onSurfaceVariant
                                                    )
                                                },
                                                modifier = Modifier.testTag("batch_delete_chip")
                                            )
                                            Box {
                                                FilterChip(
                                                    selected = false,
                                                    enabled = selectedBookIds.isNotEmpty(),
                                                    onClick = { showBatchMoreMenu = true },
                                                    leadingIcon = {
                                                        Icon(
                                                            imageVector = Icons.Rounded.MoreVert,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(16.dp)
                                                        )
                                                    },
                                                    label = { Text("Mais") },
                                                    modifier = Modifier.testTag("batch_more_chip")
                                                )
                                                DropdownMenu(
                                                    expanded = showBatchMoreMenu,
                                                    onDismissRequest = { showBatchMoreMenu = false }
                                                ) {
                                                    DropdownMenuItem(
                                                        text = { Text("Marcar como concluído") },
                                                        leadingIcon = { Icon(Icons.Rounded.DoneAll, contentDescription = null) },
                                                        onClick = {
                                                            showBatchMoreMenu = false
                                                            onSetBooksProgressBatch(selectedBookIds, true)
                                                            isSelectionMode = false
                                                            selectedBookIds = emptySet()
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Zerar progresso") },
                                                        leadingIcon = { Icon(Icons.Rounded.RestartAlt, contentDescription = null) },
                                                        onClick = {
                                                            showBatchMoreMenu = false
                                                            onSetBooksProgressBatch(selectedBookIds, false)
                                                            isSelectionMode = false
                                                            selectedBookIds = emptySet()
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Mover para Favoritos") },
                                                        leadingIcon = { Icon(Icons.Rounded.Favorite, contentDescription = null) },
                                                        onClick = {
                                                            showBatchMoreMenu = false
                                                            onMoveBooksToFolder(selectedBookIds, "Favoritos")
                                                            isSelectionMode = false
                                                            selectedBookIds = emptySet()
                                                        }
                                                    )
                                                    DropdownMenuItem(
                                                        text = { Text("Limpar áudio offline") },
                                                        leadingIcon = { Icon(Icons.Rounded.CleaningServices, contentDescription = null) },
                                                        onClick = {
                                                            showBatchMoreMenu = false
                                                            onDeleteOfflineAudioBatch(selectedBookIds)
                                                            isSelectionMode = false
                                                            selectedBookIds = emptySet()
                                                        }
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            AnimatedVisibility(visible = isEditMode) {
                                FullHomeEditPanel(
                                    preferences = preferences,
                                    onHomeTitleChange = onHomeTitleChange,
                                    onLibraryLayoutChange = onLibraryLayoutChange,
                                    onLibraryGridColumnsChange = onLibraryGridColumnsChange,
                                    onToggleShowHeroOnHome = onToggleShowHeroOnHome,
                                    onToggleShowHomeStatsBar = onToggleShowHomeStatsBar,
                                    onToggleShowHomeSearchBar = onToggleShowHomeSearchBar,
                                    onToggleShowHomeFilterChips = onToggleShowHomeFilterChips,
                                    onToggleShowProgressOnCovers = onToggleShowProgressOnCovers,
                                    onMoveHomeSection = onMoveHomeSection,
                                    onResetHome = onResetHomeCustomization
                                )
                            }

                            if (isImporting) {
                                val prog = webImportProgress
                                Surface(
                                    color = theme.primaryContainer.copy(alpha = 0.9f),
                                    shape = RoundedCornerShape(18.dp),
                                    border = BorderStroke(1.dp, theme.glowPrimary.copy(alpha = 0.4f)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("web_import_progress_banner")
                                ) {
                                    Column(modifier = Modifier.padding(14.dp)) {
                                        if (prog != null && prog.second > 0) {
                                            val cur = prog.first.coerceAtLeast(0)
                                            val total = prog.second.coerceAtLeast(1)
                                            val pct = ((cur * 100f) / total).roundToInt().coerceIn(0, 100)
                                            val label = webImportStageText?.takeIf { it.isNotBlank() }
                                                ?: "Extraindo episódio $cur de $total..."
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = label,
                                                    style = MaterialTheme.typography.labelLarge,
                                                    color = theme.onPrimaryContainer,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis,
                                                    modifier = Modifier.weight(1f).padding(end = 8.dp)
                                                )
                                                Text(
                                                    text = "$pct%",
                                                    style = MaterialTheme.typography.labelMedium,
                                                    fontWeight = FontWeight.Bold,
                                                    color = theme.onPrimaryContainer
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(8.dp))
                                            LinearProgressIndicator(
                                                progress = { (cur.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                                                modifier = Modifier.fillMaxWidth()
                                            )
                                        } else {
                                            Text(
                                                text = webImportStageText?.takeIf { it.isNotBlank() }
                                                    ?: "Abrindo e preparando para leitura offline...",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = theme.onPrimaryContainer
                                            )
                                            Spacer(modifier = Modifier.height(8.dp))
                                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                        }
                                    }
                                }
                            }
                        }
                    }

                    orderedSections.forEach { section ->
                        when (section) {
                            HomeSectionType.HERO -> {
                                if (preferences.showHeroOnHome && recentBook != null) {
                                    item(
                                        key = "home_sec_hero",
                                        span = { GridItemSpan(columns) }
                                    ) {
                                        LibraryHeroForMode(
                                            mode = preferences.libraryLayoutMode,
                                            book = recentBook,
                                            onResume = {
                                                if (isEditMode) editDialogBook = recentBook
                                                else onOpenBook(recentBook.id)
                                            }
                                        )
                                    }
                                }
                            }

                            HomeSectionType.STATS -> {
                                if (preferences.showHomeStatsBar && books.isNotEmpty()) {
                                    item(
                                        key = "home_sec_stats",
                                        span = { GridItemSpan(columns) }
                                    ) {
                                        LibraryStatsForMode(
                                            mode = preferences.libraryLayoutMode,
                                            books = books
                                        )
                                    }
                                }
                            }

                            HomeSectionType.SEARCH -> {
                                if (preferences.showHomeSearchBar) {
                                    item(
                                        key = "home_sec_search",
                                        span = { GridItemSpan(columns) }
                                    ) {
                                        LibrarySearchForMode(
                                            mode = preferences.libraryLayoutMode,
                                            searchQuery = searchQuery,
                                            onSearchChange = { searchQuery = it }
                                        )
                                    }
                                }
                            }

                            HomeSectionType.FILTERS -> {
                                if (preferences.showHomeFilterChips) {
                                    item(
                                        key = "home_sec_filters",
                                        span = { GridItemSpan(columns) }
                                    ) {
                                        LibraryFilterChipsForMode(
                                            mode = preferences.libraryLayoutMode,
                                            collectionTags = collectionTags,
                                            selectedCollection = selectedCollection,
                                            onSelectCollection = { selectedCollection = it },
                                            onCreateFolderClick = { showCreateFolderDialog = true }
                                        )
                                    }
                                }
                            }

                            HomeSectionType.BOOKS -> {
                                if (filteredBooks.isEmpty() && !isBooksLoaded) {
                                    items(
                                        count = columns.coerceIn(1, 3),
                                        key = { "home_sec_skeleton_$it" }
                                    ) {
                                        Surface(
                                            color = theme.glassSurface.copy(alpha = 0.45f),
                                            shape = RoundedCornerShape(18.dp),
                                            border = BorderStroke(0.8.dp, theme.glassBorder.copy(alpha = 0.35f)),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(210.dp)
                                        ) {}
                                    }
                                } else if (filteredBooks.isEmpty()) {
                                    item(
                                        key = "home_sec_empty",
                                        span = { GridItemSpan(columns) }
                                    ) {
                                        EmptyLibraryCard(
                                            onImportFile = { showImportSheet = true }
                                        )
                                    }
                                } else {
                                    renderBooksForLayoutMode(
                                        mode = preferences.libraryLayoutMode,
                                        columns = columns,
                                        books = filteredBooks,
                                        isEditMode = isEditMode,
                                        isSelectionMode = isSelectionMode,
                                        selectedBookIds = selectedBookIds,
                                        showProgress = preferences.showProgressOnCovers,
                                        onBookClick = { book ->
                                            if (isEditMode) editDialogBook = book
                                            else onOpenBook(book.id)
                                        },
                                        onToggleBookSelection = { book ->
                                            selectedBookIds = if (book.id in selectedBookIds) {
                                                selectedBookIds - book.id
                                            } else {
                                                selectedBookIds + book.id
                                            }
                                        },
                                        onLongPressBook = { book ->
                                            if (!isEditMode) {
                                                isSelectionMode = true
                                                selectedBookIds = selectedBookIds + book.id
                                            }
                                        },
                                        onEdit = { editDialogBook = it },
                                        onChangeTag = { tagDialogBook = it },
                                        onCheckUpdates = { onCheckUpdatesForBook(it.id) },
                                        onToggleAutoUpdate = { book, enabled -> onToggleAutoUpdate(book.id, enabled) },
                                        onGenerateSmartCover = { onGenerateSmartCover(it.id) },
                                        onExport = { onOpenExportSheet(it) },
                                        onDelete = { onDeleteBook(it.id) }
                                    )
                                }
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
                    text = "Importe EPUB, PDF, MOBI, FB2, DOCX, ODT, RTF, HTML, MD, CBZ e TXT diretamente, ou salve links da web para leitura offline e audiolivro TTS.",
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
                            Text("Importar Um ou Vários Livros", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Selecione 1 ou vários arquivos (EPUB, PDF, MOBI/AZW, FB2, DOCX, ODT, RTF, HTML, MD, CBZ e TXT)",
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

                Card(
                    onClick = {
                        showImportSheet = false
                        showPasteTextDialog = true
                    },
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("import_paste_text_option")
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
                                imageVector = Icons.Rounded.ContentPaste,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier
                                    .padding(10.dp)
                                    .size(24.dp)
                            )
                        }
                        Column {
                            Text("Colar texto copiado", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Cole qualquer texto para ler e ouvir com todas as funções",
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

    if (showPasteTextDialog) {
        val clipboardManager = androidx.compose.ui.platform.LocalClipboardManager.current
        var pastedTitle by remember { mutableStateOf("") }
        var pastedBody by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showPasteTextDialog = false },
            title = { Text("Ler texto copiado") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pastedTitle,
                        onValueChange = { pastedTitle = it },
                        label = { Text("Título (opcional)") },
                        placeholder = { Text("Texto colado") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("paste_text_title_input")
                    )
                    OutlinedButton(
                        onClick = {
                            val clip = clipboardManager.getText()?.text.orEmpty()
                            if (clip.isNotBlank()) pastedBody = clip
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("paste_from_clipboard_button")
                    ) {
                        Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Colar da área de transferência")
                    }
                    OutlinedTextField(
                        value = pastedBody,
                        onValueChange = { pastedBody = it },
                        label = { Text("Texto para ler e narrar") },
                        minLines = 5,
                        maxLines = 10,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("paste_text_body_input")
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (pastedBody.isNotBlank()) {
                            onImportCopiedText(
                                pastedTitle.trim().ifBlank { "Texto colado" },
                                pastedBody.trim()
                            )
                            showPasteTextDialog = false
                        }
                    },
                    enabled = pastedBody.isNotBlank(),
                    modifier = Modifier.testTag("confirm_paste_text_import_button")
                ) {
                    Text("Salvar e ler")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPasteTextDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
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
                        "Cole 1 ou mais links (um por linha) de artigos, livros online ou fanfics (AO3, Spirit, FanFiction, Wattpad, RoyalRoad).",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    OutlinedTextField(
                        value = urlInput,
                        onValueChange = { urlInput = it },
                        label = { Text("URL(s) do artigo ou fanfic") },
                        placeholder = { Text("https://archiveofourown.org/works/...\n(opcional: 1 link por linha)") },
                        singleLine = false,
                        minLines = 2,
                        maxLines = 5,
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
        var coverUrlInput by remember(book.id) { mutableStateOf("") }

        val coverPickerLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.PickVisualMedia()
        ) { uri ->
            if (uri != null) {
                onSetCustomCoverFromUri(book.id, uri)
                editDialogBook = null
            }
        }

        AlertDialog(
            onDismissRequest = { editDialogBook = null },
            title = { Text("Editar Livro & Capa") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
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

                    Text("Importar Imagem da Capa", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        androidx.compose.material3.OutlinedButton(
                            onClick = {
                                coverPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("pick_cover_gallery_btn")
                        ) {
                            Icon(Icons.Rounded.Image, contentDescription = "Galeria", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Galeria", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        androidx.compose.material3.OutlinedButton(
                            onClick = {
                                val rawQuery = listOf(
                                    titleInput.ifBlank { book.title },
                                    authorInput.ifBlank { book.author }.takeUnless {
                                        it.equals("Documento PDF", ignoreCase = true) ||
                                            it.equals("Autor desconhecido", ignoreCase = true)
                                    }.orEmpty(),
                                    "capa livro"
                                ).filter { it.isNotBlank() }.joinToString(" ")
                                googleCoverPickerTarget = book.id to rawQuery
                            },
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("search_google_cover_btn")
                        ) {
                            Icon(Icons.Rounded.Public, contentDescription = "Buscar no Google", modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Google Imagens", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = coverUrlInput,
                            onValueChange = { coverUrlInput = it },
                            label = { Text("Link (URL) da imagem") },
                            placeholder = { Text("https://...") },
                            singleLine = true,
                            leadingIcon = {
                                Icon(Icons.Rounded.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("cover_url_input")
                        )
                        Button(
                            onClick = {
                                if (coverUrlInput.isNotBlank()) {
                                    onSetCustomCoverFromUrl(book.id, coverUrlInput)
                                    editDialogBook = null
                                }
                            },
                            enabled = coverUrlInput.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.testTag("apply_cover_url_btn")
                        ) {
                            Text("Usar")
                        }
                    }

                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            onGenerateSmartCover(book.id)
                            editDialogBook = null
                        },
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("generate_smart_cover_dialog_btn")
                    ) {
                        Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Criar Capa Inteligente")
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

    if (showLayoutPickerSheet) {
        LibraryLayoutPickerSheet(
            currentMode = preferences.libraryLayoutMode,
            currentColumns = preferences.libraryGridColumns,
            onSelectMode = { mode -> onLibraryLayoutChange(mode) },
            onSelectColumns = onLibraryGridColumnsChange,
            onDismiss = { showLayoutPickerSheet = false }
        )
    }

    if (showCreateFolderDialog) {
        var newFolderName by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreateFolderDialog = false },
            icon = { Icon(Icons.Rounded.CreateNewFolder, contentDescription = null, tint = theme.primary) },
            title = { Text("Criar nova pasta") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it.take(32) },
                    label = { Text("Nome da pasta / coleção") },
                    placeholder = { Text("Ex.: Psicologia, Favoritos...") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    enabled = newFolderName.trim().isNotEmpty(),
                    onClick = {
                        val clean = newFolderName.trim()
                        onCreateFolder(clean)
                        selectedCollection = clean
                        showCreateFolderDialog = false
                    }
                ) {
                    Text("Criar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreateFolderDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showMoveFolderDialog) {
        var newFolderInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showMoveFolderDialog = false },
            icon = { Icon(Icons.Rounded.DriveFileMove, contentDescription = null, tint = theme.primary) },
            title = { Text("Mover ${selectedBookIds.size} ${if (selectedBookIds.size == 1) "livro" else "livros"}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        "Escolha uma pasta existente ou crie uma nova abaixo:",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        collectionTags.forEach { folder ->
                            FilterChip(
                                selected = false,
                                onClick = {
                                    onMoveBooksToFolder(selectedBookIds, folder)
                                    isSelectionMode = false
                                    selectedBookIds = emptySet()
                                    showMoveFolderDialog = false
                                },
                                label = { Text(folder) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = newFolderInput,
                        onValueChange = { newFolderInput = it.take(32) },
                        label = { Text("Ou criar nova pasta") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = newFolderInput.trim().isNotEmpty(),
                    onClick = {
                        onMoveBooksToFolder(selectedBookIds, newFolderInput.trim())
                        isSelectionMode = false
                        selectedBookIds = emptySet()
                        showMoveFolderDialog = false
                    }
                ) {
                    Text("Criar e mover")
                }
            },
            dismissButton = {
                TextButton(onClick = { showMoveFolderDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    if (showDeleteSelectedDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteSelectedDialog = false },
            icon = { Icon(Icons.Rounded.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
            title = { Text("Eliminar livros selecionados?") },
            text = {
                Text(
                    "Isso removerá ${selectedBookIds.size} ${if (selectedBookIds.size == 1) "livro" else "livros"}, seus destaques, favoritos e áudios offline da biblioteca."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteBooksBatch(selectedBookIds)
                        isSelectionMode = false
                        selectedBookIds = emptySet()
                        showDeleteSelectedDialog = false
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text("Eliminar")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteSelectedDialog = false }) {
                    Text("Cancelar")
                }
            }
        )
    }

    googleCoverPickerTarget?.let { (targetBookId, searchQ) ->
        InAppGoogleSearchSheet(
            initialQuery = searchQ,
            coverPickerMode = true,
            onSelectCoverImageUrl = { pickedImageUrl ->
                onSetCustomCoverFromUrl(targetBookId, pickedImageUrl)
                googleCoverPickerTarget = null
                editDialogBook = null
            },
            onDismiss = { googleCoverPickerTarget = null }
        )
    }
}

@Composable
internal fun SleekBookProgressBar(
    progress: Float,
    color: Color,
    trackColor: Color,
    modifier: Modifier = Modifier
) {
    val clamped = safeProgressFraction(progress)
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
    val pct = safeProgressPercent(book.progressPercent)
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
                    val heroEta = com.example.engine.ReadingHabitEngine.formatRemainingEtaPt(
                        com.example.engine.ReadingHabitEngine.estimateRemainingMinutesForBook(
                            totalChapters = book.totalChapters,
                            currentChapterIndex = book.currentChapterIndex,
                            progressPercent = book.progressPercent
                        )
                    )
                    Text(
                        text = "${book.author} • Cap. ${book.currentChapterIndex + 1} de ${book.totalChapters} • $heroEta",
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
                        progress = safeProgressFraction(book.progressPercent),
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
internal fun BookCoverArt(
    book: BookEntity,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    showTitleOverlay: Boolean = true,
    showBorder: Boolean = true,
    showTopEndStatusBadge: Boolean = true,
    cornerRadiusDp: Int = if (compact) 12 else 16
) {
    val theme = LocalReaderTheme.current
    val baseColor = remember(book.coverColorHex) {
        runCatching { Color(android.graphics.Color.parseColor(book.coverColorHex)) }
            .getOrDefault(Color(0xFF1B2238))
    }
    val coverBitmap by produceState<ImageBitmap?>(initialValue = null, book.coverImagePath) {
        val path = book.coverImagePath
        value = if (!path.isNullOrBlank()) {
            withContext(Dispatchers.IO) {
                com.example.engine.SafeBitmapDecoder.decodeSampledBitmapFromFile(path, 512, 720)?.asImageBitmap()
            }
        } else {
            null
        }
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
        val decodedCover = coverBitmap
        if (decodedCover != null) {
            Image(
                bitmap = decodedCover,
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
                                Color.Black.copy(alpha = 0.14f),
                                Color.Transparent,
                                Color.Black.copy(alpha = 0.16f)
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
                if (!compact && showTopEndStatusBadge) {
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

            if (showTitleOverlay && coverBitmap == null) {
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
                } else {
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BookGridCoverCard(
    book: BookEntity,
    isEditMode: Boolean,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    showProgress: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit = {},
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var menuExpanded by remember { mutableStateOf(false) }
    val pct = safeProgressPercent(book.progressPercent)

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = theme.glassSurfaceStrong),
        border = BorderStroke(
            width = if (isSelected || isEditMode) 2.dp else 1.dp,
            color = if (isSelected || isEditMode) theme.primary else theme.glassBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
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
                    showTopEndStatusBadge = !isSelectionMode,
                    cornerRadiusDp = 0,
                    modifier = Modifier.fillMaxSize()
                )
                if (isSelectionMode) {
                    SelectionCheckboxBadge(
                        selected = isSelected,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(8.dp)
                    )
                } else if (isEditMode) {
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
                            text = book.author,
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .size(36.dp)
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
                            onGenerateSmartCover = onGenerateSmartCover,
                            onExport = onExport,
                            onDelete = onDelete
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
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
                    Text(
                        text = "Cap. ${book.currentChapterIndex + 1}/${book.totalChapters}",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onSurfaceVariant,
                        maxLines = 1
                    )
                }

                if (showProgress) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SleekBookProgressBar(
                            progress = safeProgressFraction(book.progressPercent),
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
internal fun BookListGlassCard(
    book: BookEntity,
    isEditMode: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit = {},
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var menuExpanded by remember { mutableStateOf(false) }
    val pct = safeProgressPercent(book.progressPercent)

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
                val cardEta = com.example.engine.ReadingHabitEngine.formatRemainingEtaPt(
                    com.example.engine.ReadingHabitEngine.estimateRemainingMinutesForBook(
                        totalChapters = book.totalChapters,
                        currentChapterIndex = book.currentChapterIndex,
                        progressPercent = book.progressPercent
                    )
                )
                Text(
                    text = "${book.author} • Cap. ${book.currentChapterIndex + 1}/${book.totalChapters} • $cardEta",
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
                            progress = safeProgressFraction(book.progressPercent),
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
                        onGenerateSmartCover = onGenerateSmartCover,
                        onExport = onExport,
                        onDelete = onDelete
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun BookCompactShelfCard(
    book: BookEntity,
    isEditMode: Boolean,
    isSelectionMode: Boolean = false,
    isSelected: Boolean = false,
    showProgress: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit = {},
    onEdit: () -> Unit,
    onChangeTag: () -> Unit = {},
    onCheckUpdates: () -> Unit = {},
    onToggleAutoUpdate: (Boolean) -> Unit = {},
    onGenerateSmartCover: () -> Unit = {},
    onExport: () -> Unit = {},
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var menuExpanded by remember(book.id) { mutableStateOf(false) }
    val pct = safeProgressPercent(book.progressPercent)

    Surface(
        color = theme.glassSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(
            width = if (isSelected || isEditMode) 1.8.dp else 1.dp,
            color = if (isSelected || isEditMode) theme.primary else theme.glassBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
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
                        progress = safeProgressFraction(book.progressPercent),
                        color = theme.primary,
                        trackColor = theme.outline.copy(alpha = 0.22f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                    )
                }
            }
            if (isSelectionMode) {
                SelectionCheckboxBadge(selected = isSelected)
            } else if (isEditMode) {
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
                Box {
                    IconButton(onClick = { menuExpanded = true }) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = "Opções do livro",
                            tint = theme.onSurfaceVariant,
                            modifier = Modifier.size(scaledIconSize(19.dp))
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
                        onGenerateSmartCover = onGenerateSmartCover,
                        onExport = onExport,
                        onDelete = onDelete
                    )
                }
            }
        }
    }
}

@Composable
internal fun BookActionsDropdown(
    book: BookEntity,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit = {},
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
            text = { Text("Criar capa inteligente") },
            leadingIcon = { Icon(Icons.Rounded.AutoAwesome, contentDescription = null) },
            onClick = {
                onDismiss()
                onGenerateSmartCover()
            }
        )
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
