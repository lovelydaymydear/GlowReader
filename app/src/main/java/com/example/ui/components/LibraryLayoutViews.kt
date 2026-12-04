package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Bookmarks
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Reorder
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.ViewColumn
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material.icons.rounded.ViewQuilt
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.BookEntity
import com.example.data.local.LibraryLayoutMode
import com.example.ui.screens.BookActionsDropdown
import com.example.ui.screens.BookCompactShelfCard
import com.example.ui.screens.BookCoverArt
import com.example.ui.screens.BookGridCoverCard
import com.example.ui.screens.BookListGlassCard
import com.example.ui.screens.SleekBookProgressBar
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.scaledIconSize
import kotlin.math.roundToInt

fun libraryLayoutIcon(mode: LibraryLayoutMode): ImageVector = when (mode) {
    LibraryLayoutMode.GRID -> Icons.Rounded.GridView
    LibraryLayoutMode.LIST -> Icons.Rounded.ViewAgenda
    LibraryLayoutMode.COMPACT -> Icons.Rounded.ViewList
    LibraryLayoutMode.BOOKSHELF_3D -> Icons.Rounded.CollectionsBookmark
    LibraryLayoutMode.EDITORIAL_MAGAZINE -> Icons.Rounded.AutoStories
    LibraryLayoutMode.BENTO_MOSAIC -> Icons.Rounded.ViewQuilt
    LibraryLayoutMode.CAROUSEL_SHOWCASE -> Icons.Rounded.ViewCarousel
    LibraryLayoutMode.POSTER_GALLERY -> Icons.Rounded.PhotoLibrary
    LibraryLayoutMode.ARCHIVAL_LEDGER -> Icons.Rounded.FormatListNumbered
    LibraryLayoutMode.SPINE_SHELF -> Icons.Rounded.ViewColumn
    LibraryLayoutMode.MINI_GRID -> Icons.Rounded.Apps
    LibraryLayoutMode.TIMELINE_FEED -> Icons.Rounded.Timeline
    LibraryLayoutMode.WATERFALL_STAGGERED -> Icons.Rounded.Dashboard
    LibraryLayoutMode.MEDIA_CARDS -> Icons.Rounded.Headphones
    LibraryLayoutMode.NEON_CYBER -> Icons.Rounded.Bolt
    LibraryLayoutMode.STACKED_DECK -> Icons.Rounded.Layers
    LibraryLayoutMode.SPLIT_FEATURE -> Icons.Rounded.ViewSidebar
    LibraryLayoutMode.MINIMAL_INDEX -> Icons.Rounded.Reorder
    LibraryLayoutMode.TAG_SHELVES -> Icons.Rounded.Bookmarks
    LibraryLayoutMode.ZEN_PAPER -> Icons.Rounded.MenuBook
}

fun LibraryLayoutMode.gridColumnCount(isWide: Boolean, customColumns: Int = 0): Int {
    if (customColumns in 1..5 &&
        this != LibraryLayoutMode.CAROUSEL_SHOWCASE &&
        this != LibraryLayoutMode.SPINE_SHELF &&
        this != LibraryLayoutMode.STACKED_DECK &&
        this != LibraryLayoutMode.TAG_SHELVES
    ) {
        return customColumns
    }
    return when (this) {
        LibraryLayoutMode.GRID -> if (isWide) 3 else 2
        LibraryLayoutMode.LIST -> if (isWide) 2 else 1
        LibraryLayoutMode.COMPACT -> if (isWide) 2 else 1
        LibraryLayoutMode.BOOKSHELF_3D -> if (isWide) 4 else 3
        LibraryLayoutMode.EDITORIAL_MAGAZINE -> if (isWide) 2 else 1
        LibraryLayoutMode.BENTO_MOSAIC -> if (isWide) 4 else 2
        LibraryLayoutMode.CAROUSEL_SHOWCASE -> 1
        LibraryLayoutMode.POSTER_GALLERY -> if (isWide) 3 else 2
        LibraryLayoutMode.ARCHIVAL_LEDGER -> if (isWide) 2 else 1
        LibraryLayoutMode.SPINE_SHELF -> 1
        LibraryLayoutMode.MINI_GRID -> if (isWide) 5 else 3
        LibraryLayoutMode.TIMELINE_FEED -> if (isWide) 2 else 1
        LibraryLayoutMode.WATERFALL_STAGGERED -> if (isWide) 3 else 2
        LibraryLayoutMode.MEDIA_CARDS -> if (isWide) 2 else 1
        LibraryLayoutMode.NEON_CYBER -> if (isWide) 3 else 2
        LibraryLayoutMode.STACKED_DECK -> 1
        LibraryLayoutMode.SPLIT_FEATURE -> if (isWide) 3 else 2
        LibraryLayoutMode.MINIMAL_INDEX -> if (isWide) 2 else 1
        LibraryLayoutMode.TAG_SHELVES -> 1
        LibraryLayoutMode.ZEN_PAPER -> if (isWide) 2 else 1
    }
}

fun LazyGridScope.renderBooksForLayoutMode(
    mode: LibraryLayoutMode,
    columns: Int,
    books: List<BookEntity>,
    isEditMode: Boolean,
    showProgress: Boolean,
    onBookClick: (BookEntity) -> Unit,
    onEdit: (BookEntity) -> Unit,
    onChangeTag: (BookEntity) -> Unit,
    onCheckUpdates: (BookEntity) -> Unit,
    onToggleAutoUpdate: (BookEntity, Boolean) -> Unit,
    onGenerateSmartCover: (BookEntity) -> Unit,
    onExport: (BookEntity) -> Unit,
    onDelete: (BookEntity) -> Unit
) {
    when (mode) {
        LibraryLayoutMode.GRID -> {
            items(books, key = { it.id }) { book ->
                BookGridCoverCard(
                    book = book,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onClick = { onBookClick(book) },
                    onEdit = { onEdit(book) },
                    onChangeTag = { onChangeTag(book) },
                    onCheckUpdates = { onCheckUpdates(book) },
                    onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                    onGenerateSmartCover = { onGenerateSmartCover(book) },
                    onExport = { onExport(book) },
                    onDelete = { onDelete(book) }
                )
            }
        }

        LibraryLayoutMode.LIST -> {
            items(books, key = { it.id }) { book ->
                BookListGlassCard(
                    book = book,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onClick = { onBookClick(book) },
                    onEdit = { onEdit(book) },
                    onChangeTag = { onChangeTag(book) },
                    onCheckUpdates = { onCheckUpdates(book) },
                    onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                    onGenerateSmartCover = { onGenerateSmartCover(book) },
                    onExport = { onExport(book) },
                    onDelete = { onDelete(book) }
                )
            }
        }

        LibraryLayoutMode.COMPACT -> {
            items(books, key = { it.id }) { book ->
                BookCompactShelfCard(
                    book = book,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onClick = { onBookClick(book) },
                    onEdit = { onEdit(book) },
                    onDelete = { onDelete(book) }
                )
            }
        }

        LibraryLayoutMode.BOOKSHELF_3D -> {
            val slots = columns.coerceAtLeast(1)
            val shelfRows = books.chunked(slots)
            itemsIndexed(
                items = shelfRows,
                key = { rowIdx, row -> "shelf_${rowIdx}_${row.firstOrNull()?.id.orEmpty()}" },
                span = { _, _ -> GridItemSpan(columns) }
            ) { _, rowBooks ->
                Bookshelf3DRow(
                    books = rowBooks,
                    slotsPerShelf = slots,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onBookClick = onBookClick,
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

        LibraryLayoutMode.EDITORIAL_MAGAZINE -> {
            itemsIndexed(
                items = books,
                key = { _, b -> "ed_${b.id}" },
                span = { idx, _ ->
                    if (idx == 0) GridItemSpan(columns) else GridItemSpan(1)
                }
            ) { idx, book ->
                if (idx == 0) {
                    EditorialHeroIssueCard(
                        book = book,
                        isEditMode = isEditMode,
                        showProgress = showProgress,
                        onClick = { onBookClick(book) },
                        onEdit = { onEdit(book) },
                        onChangeTag = { onChangeTag(book) },
                        onCheckUpdates = { onCheckUpdates(book) },
                        onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                        onGenerateSmartCover = { onGenerateSmartCover(book) },
                        onExport = { onExport(book) },
                        onDelete = { onDelete(book) }
                    )
                } else {
                    EditorialIssueRowCard(
                        issueNumber = idx + 1,
                        book = book,
                        isEditMode = isEditMode,
                        showProgress = showProgress,
                        onClick = { onBookClick(book) },
                        onEdit = { onEdit(book) },
                        onChangeTag = { onChangeTag(book) },
                        onCheckUpdates = { onCheckUpdates(book) },
                        onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                        onGenerateSmartCover = { onGenerateSmartCover(book) },
                        onExport = { onExport(book) },
                        onDelete = { onDelete(book) }
                    )
                }
            }
        }

        LibraryLayoutMode.BENTO_MOSAIC -> {
            itemsIndexed(
                items = books,
                key = { _, b -> "bento_${b.id}" },
                span = { idx, _ ->
                    if (idx % 3 == 0) GridItemSpan(columns) else GridItemSpan(1)
                }
            ) { idx, book ->
                BentoMosaicBookTile(
                    book = book,
                    isWideSpan = idx % 3 == 0,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onClick = { onBookClick(book) },
                    onEdit = { onEdit(book) },
                    onChangeTag = { onChangeTag(book) },
                    onCheckUpdates = { onCheckUpdates(book) },
                    onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                    onGenerateSmartCover = { onGenerateSmartCover(book) },
                    onExport = { onExport(book) },
                    onDelete = { onDelete(book) }
                )
            }
        }

        LibraryLayoutMode.CAROUSEL_SHOWCASE -> {
            item(span = { GridItemSpan(columns) }) {
                CarouselShowcaseSection(
                    books = books,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onBookClick = onBookClick,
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

        LibraryLayoutMode.POSTER_GALLERY -> {
            items(books, key = { "poster_${it.id}" }) { book ->
                PosterGalleryBookCard(
                    book = book,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onClick = { onBookClick(book) },
                    onEdit = { onEdit(book) },
                    onChangeTag = { onChangeTag(book) },
                    onCheckUpdates = { onCheckUpdates(book) },
                    onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                    onGenerateSmartCover = { onGenerateSmartCover(book) },
                    onExport = { onExport(book) },
                    onDelete = { onDelete(book) }
                )
            }
        }

        LibraryLayoutMode.ARCHIVAL_LEDGER -> {
            itemsIndexed(books, key = { _, b -> "arch_${b.id}" }) { idx, book ->
                ArchivalLedgerCard(
                    catalogNumber = idx + 1,
                    book = book,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onClick = { onBookClick(book) },
                    onEdit = { onEdit(book) },
                    onChangeTag = { onChangeTag(book) },
                    onCheckUpdates = { onCheckUpdates(book) },
                    onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                    onGenerateSmartCover = { onGenerateSmartCover(book) },
                    onExport = { onExport(book) },
                    onDelete = { onDelete(book) }
                )
            }
        }

        LibraryLayoutMode.SPINE_SHELF -> {
            item(span = { GridItemSpan(columns) }) {
                SpineShelfShowcaseSection(
                    books = books,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onBookClick = onBookClick,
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

        LibraryLayoutMode.MINI_GRID -> {
            items(books, key = { "mini_${it.id}" }) { book ->
                MiniGridBookTile(
                    book = book,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onClick = { onBookClick(book) },
                    onEdit = { onEdit(book) }
                )
            }
        }

        LibraryLayoutMode.TIMELINE_FEED -> {
            itemsIndexed(books, key = { _, b -> "tl_${b.id}" }) { idx, book ->
                TimelineFeedBookCard(
                    index = idx + 1,
                    isLast = idx == books.lastIndex,
                    book = book,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onClick = { onBookClick(book) },
                    onEdit = { onEdit(book) },
                    onChangeTag = { onChangeTag(book) },
                    onCheckUpdates = { onCheckUpdates(book) },
                    onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                    onGenerateSmartCover = { onGenerateSmartCover(book) },
                    onExport = { onExport(book) },
                    onDelete = { onDelete(book) }
                )
            }
        }

        LibraryLayoutMode.WATERFALL_STAGGERED -> {
            itemsIndexed(books, key = { _, b -> "wf_${b.id}" }) { idx, book ->
                WaterfallBookCard(
                    tall = idx % 2 == 1,
                    book = book,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onClick = { onBookClick(book) },
                    onEdit = { onEdit(book) },
                    onChangeTag = { onChangeTag(book) },
                    onCheckUpdates = { onCheckUpdates(book) },
                    onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                    onGenerateSmartCover = { onGenerateSmartCover(book) },
                    onExport = { onExport(book) },
                    onDelete = { onDelete(book) }
                )
            }
        }

        LibraryLayoutMode.MEDIA_CARDS -> {
            items(books, key = { "med_${it.id}" }) { book ->
                MediaAudioStyleBookCard(
                    book = book,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onClick = { onBookClick(book) },
                    onEdit = { onEdit(book) },
                    onChangeTag = { onChangeTag(book) },
                    onCheckUpdates = { onCheckUpdates(book) },
                    onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                    onGenerateSmartCover = { onGenerateSmartCover(book) },
                    onExport = { onExport(book) },
                    onDelete = { onDelete(book) }
                )
            }
        }

        LibraryLayoutMode.NEON_CYBER -> {
            itemsIndexed(books, key = { _, b -> "cyber_${b.id}" }) { idx, book ->
                NeonCyberBookCard(
                    index = idx + 1,
                    book = book,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onClick = { onBookClick(book) },
                    onEdit = { onEdit(book) },
                    onChangeTag = { onChangeTag(book) },
                    onCheckUpdates = { onCheckUpdates(book) },
                    onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                    onGenerateSmartCover = { onGenerateSmartCover(book) },
                    onExport = { onExport(book) },
                    onDelete = { onDelete(book) }
                )
            }
        }

        LibraryLayoutMode.STACKED_DECK -> {
            item(span = { GridItemSpan(columns) }) {
                StackedDeckShowcaseSection(
                    books = books,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onBookClick = onBookClick,
                    onEdit = onEdit,
                    onDelete = onDelete
                )
            }
        }

        LibraryLayoutMode.SPLIT_FEATURE -> {
            itemsIndexed(
                items = books,
                key = { _, b -> "split_${b.id}" },
                span = { idx, _ -> if (idx == 0) GridItemSpan(columns) else GridItemSpan(1) }
            ) { idx, book ->
                if (idx == 0) {
                    EditorialHeroIssueCard(
                        book = book,
                        isEditMode = isEditMode,
                        showProgress = showProgress,
                        onClick = { onBookClick(book) },
                        onEdit = { onEdit(book) },
                        onChangeTag = { onChangeTag(book) },
                        onCheckUpdates = { onCheckUpdates(book) },
                        onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                        onGenerateSmartCover = { onGenerateSmartCover(book) },
                        onExport = { onExport(book) },
                        onDelete = { onDelete(book) }
                    )
                } else {
                    BookGridCoverCard(
                        book = book,
                        isEditMode = isEditMode,
                        showProgress = showProgress,
                        onClick = { onBookClick(book) },
                        onEdit = { onEdit(book) },
                        onChangeTag = { onChangeTag(book) },
                        onCheckUpdates = { onCheckUpdates(book) },
                        onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                        onGenerateSmartCover = { onGenerateSmartCover(book) },
                        onExport = { onExport(book) },
                        onDelete = { onDelete(book) }
                    )
                }
            }
        }

        LibraryLayoutMode.MINIMAL_INDEX -> {
            itemsIndexed(books, key = { _, b -> "minidx_${b.id}" }) { idx, book ->
                MinimalIndexRow(
                    index = idx + 1,
                    book = book,
                    showProgress = showProgress,
                    onClick = { onBookClick(book) },
                    onEdit = { onEdit(book) },
                    isEditMode = isEditMode
                )
            }
        }

        LibraryLayoutMode.TAG_SHELVES -> {
            val grouped = books.groupBy { it.collectionTag.ifBlank { "Geral" } }.entries.toList()
            itemsIndexed(
                items = grouped,
                key = { _, entry -> "tagshelf_${entry.key}" },
                span = { _, _ -> GridItemSpan(columns) }
            ) { _, (tagName, tagBooks) ->
                TagShelfRowSection(
                    tagName = tagName,
                    books = tagBooks,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onBookClick = onBookClick,
                    onEdit = onEdit
                )
            }
        }

        LibraryLayoutMode.ZEN_PAPER -> {
            items(books, key = { "zen_${it.id}" }) { book ->
                ZenPaperBookCard(
                    book = book,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onClick = { onBookClick(book) },
                    onEdit = { onEdit(book) }
                )
            }
        }
    }
}

@Composable
private fun Bookshelf3DRow(
    books: List<BookEntity>,
    slotsPerShelf: Int,
    isEditMode: Boolean,
    showProgress: Boolean,
    onBookClick: (BookEntity) -> Unit,
    onEdit: (BookEntity) -> Unit,
    onChangeTag: (BookEntity) -> Unit,
    onCheckUpdates: (BookEntity) -> Unit,
    onToggleAutoUpdate: (BookEntity, Boolean) -> Unit,
    onGenerateSmartCover: (BookEntity) -> Unit,
    onExport: (BookEntity) -> Unit,
    onDelete: (BookEntity) -> Unit
) {
    val theme = LocalReaderTheme.current
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            for (slot in 0 until slotsPerShelf) {
                val book = books.getOrNull(slot)
                if (book != null) {
                    var menuExpanded by remember(book.id) { mutableStateOf(false) }
                    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onBookClick(book) }
                            .testTag("book_card_${book.id}"),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(0.68f)
                                .shadow(
                                    elevation = 10.dp,
                                    shape = RoundedCornerShape(topStart = 8.dp, topEnd = 12.dp, bottomStart = 4.dp, bottomEnd = 4.dp),
                                    spotColor = Color.Black.copy(alpha = 0.65f)
                                )
                        ) {
                            BookCoverArt(
                                book = book,
                                compact = true,
                                showTitleOverlay = book.coverImagePath.isNullOrBlank(),
                                cornerRadiusDp = 10,
                                modifier = Modifier.fillMaxSize()
                            )
                            Surface(
                                onClick = { if (isEditMode) onEdit(book) else menuExpanded = true },
                                color = Color.Black.copy(alpha = 0.45f),
                                shape = CircleShape,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(5.dp)
                                    .size(26.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (isEditMode) Icons.Rounded.Edit else Icons.Rounded.MoreVert,
                                        contentDescription = "Ações do livro",
                                        tint = Color.White,
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                            BookActionsDropdown(
                                book = book,
                                expanded = menuExpanded,
                                onDismiss = { menuExpanded = false },
                                onEdit = { onEdit(book) },
                                onChangeTag = { onChangeTag(book) },
                                onCheckUpdates = { onCheckUpdates(book) },
                                onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                                onGenerateSmartCover = { onGenerateSmartCover(book) },
                                onExport = { onExport(book) },
                                onDelete = { onDelete(book) }
                            )
                        }
                        if (showProgress) {
                            Spacer(modifier = Modifier.height(4.dp))
                            SleekBookProgressBar(
                                progress = book.progressPercent.toFloat(),
                                color = theme.primary,
                                trackColor = theme.outline.copy(alpha = 0.28f),
                                modifier = Modifier
                                    .fillMaxWidth(0.88f)
                                    .height(4.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = "${book.title}${if (showProgress && pct > 0) " ($pct%)" else ""}",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = theme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    Spacer(modifier = Modifier.weight(1f))
                }
            }
        }

        // 3D wooden / metallic glass shelf plank + recessed shadow under the books
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .height(14.dp)
                .shadow(6.dp, RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp))
                .clip(RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 10.dp, bottomEnd = 10.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            Color(0xFF8B5E3C).copy(alpha = 0.86f),
                            Color(0xFF4E321D).copy(alpha = 0.94f),
                            Color(0xFF23150B).copy(alpha = 0.96f)
                        )
                    )
                )
                .border(
                    width = 0.8.dp,
                    color = Color.White.copy(alpha = 0.22f),
                    shape = RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 10.dp, bottomEnd = 10.dp)
                )
        )
        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun EditorialHeroIssueCard(
    book: BookEntity,
    isEditMode: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var menuExpanded by remember(book.id) { mutableStateOf(false) }
    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = theme.glassSurfaceStrong),
        border = BorderStroke(1.2.dp, if (isEditMode) theme.primary else theme.glassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("book_card_${book.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = theme.primary.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Text(
                        text = "EDIÇÃO EM DESTAQUE • ${book.format}",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = theme.primary,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                    )
                }
                Box {
                    IconButton(onClick = { if (isEditMode) onEdit() else menuExpanded = true }) {
                        Icon(
                            imageVector = if (isEditMode) Icons.Rounded.Edit else Icons.Rounded.MoreVert,
                            contentDescription = "Ações do livro"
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
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BookCoverArt(
                    book = book,
                    showTitleOverlay = false,
                    cornerRadiusDp = 16,
                    modifier = Modifier
                        .width(104.dp)
                        .height(150.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold
                        ),
                        color = theme.onSurface,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "por ${book.author}",
                        style = MaterialTheme.typography.bodyMedium,
                        color = theme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${book.collectionTag} • Capítulo ${book.currentChapterIndex + 1} de ${book.totalChapters}",
                        style = MaterialTheme.typography.labelMedium,
                        color = theme.onSurfaceVariant
                    )
                    if (showProgress) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SleekBookProgressBar(
                                progress = book.progressPercent.toFloat(),
                                color = theme.primary,
                                trackColor = theme.outline.copy(alpha = 0.25f),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(6.dp)
                            )
                            Text(
                                text = "$pct%",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = theme.primary
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorialIssueRowCard(
    issueNumber: Int,
    book: BookEntity,
    isEditMode: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var menuExpanded by remember(book.id) { mutableStateOf(false) }
    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)

    Surface(
        onClick = onClick,
        color = theme.glassSurface,
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, if (isEditMode) theme.primary else theme.glassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("book_card_${book.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = String.format("%02d", issueNumber),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.Bold
                ),
                color = theme.primary.copy(alpha = 0.72f),
                modifier = Modifier.width(34.dp)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Bold
                    ),
                    color = theme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${book.author} • ${book.collectionTag} • ${book.totalChapters} caps",
                    style = MaterialTheme.typography.labelMedium,
                    color = theme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showProgress) {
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
            BookCoverArt(
                book = book,
                compact = true,
                showTitleOverlay = false,
                cornerRadiusDp = 10,
                modifier = Modifier
                    .width(48.dp)
                    .height(68.dp)
            )
            Box {
                IconButton(onClick = { if (isEditMode) onEdit() else menuExpanded = true }) {
                    Icon(
                        imageVector = if (isEditMode) Icons.Rounded.Edit else Icons.Rounded.MoreVert,
                        contentDescription = "Ações"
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

@Composable
private fun BentoMosaicBookTile(
    book: BookEntity,
    isWideSpan: Boolean,
    isEditMode: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var menuExpanded by remember(book.id) { mutableStateOf(false) }
    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = theme.glassSurfaceStrong),
        border = BorderStroke(1.dp, if (isEditMode) theme.primary else theme.glassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("book_card_${book.id}")
    ) {
        if (isWideSpan) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                BookCoverArt(
                    book = book,
                    showTitleOverlay = false,
                    cornerRadiusDp = 16,
                    modifier = Modifier
                        .width(90.dp)
                        .height(126.dp)
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            color = theme.primaryContainer,
                            shape = RoundedCornerShape(8.dp)
                        ) {
                            Text(
                                text = "${book.format} • ${book.collectionTag}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = theme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        Box {
                            IconButton(
                                onClick = { if (isEditMode) onEdit() else menuExpanded = true },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = if (isEditMode) Icons.Rounded.Edit else Icons.Rounded.MoreVert,
                                    contentDescription = "Ações"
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
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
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
                    if (showProgress) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SleekBookProgressBar(
                                progress = book.progressPercent.toFloat(),
                                color = theme.primary,
                                trackColor = theme.outline.copy(alpha = 0.25f),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(6.dp)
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
        } else {
            Column(modifier = Modifier.fillMaxWidth()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(124.dp)
                ) {
                    BookCoverArt(
                        book = book,
                        compact = true,
                        showTitleOverlay = false,
                        showBorder = false,
                        cornerRadiusDp = 0,
                        modifier = Modifier.fillMaxSize()
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                    ) {
                        IconButton(
                            onClick = { if (isEditMode) onEdit() else menuExpanded = true },
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                imageVector = if (isEditMode) Icons.Rounded.Edit else Icons.Rounded.MoreVert,
                                contentDescription = "Ações",
                                tint = Color.White,
                                modifier = Modifier.size(18.dp)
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
                Column(
                    modifier = Modifier.padding(11.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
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
                    if (showProgress) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            SleekBookProgressBar(
                                progress = book.progressPercent.toFloat(),
                                color = theme.primary,
                                trackColor = theme.outline.copy(alpha = 0.25f),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(4.dp)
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
}

@Composable
private fun CarouselShowcaseSection(
    books: List<BookEntity>,
    isEditMode: Boolean,
    showProgress: Boolean,
    onBookClick: (BookEntity) -> Unit,
    onEdit: (BookEntity) -> Unit,
    onChangeTag: (BookEntity) -> Unit,
    onCheckUpdates: (BookEntity) -> Unit,
    onToggleAutoUpdate: (BookEntity, Boolean) -> Unit,
    onGenerateSmartCover: (BookEntity) -> Unit,
    onExport: (BookEntity) -> Unit,
    onDelete: (BookEntity) -> Unit
) {
    val theme = LocalReaderTheme.current
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(horizontal = 2.dp, vertical = 4.dp)
        ) {
            items(books, key = { "car_${it.id}" }) { book ->
                var menuExpanded by remember(book.id) { mutableStateOf(false) }
                val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)
                Card(
                    onClick = { onBookClick(book) },
                    shape = RoundedCornerShape(26.dp),
                    colors = CardDefaults.cardColors(containerColor = theme.glassSurfaceStrong),
                    border = BorderStroke(1.2.dp, if (isEditMode) theme.primary else theme.glowPrimary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .width(226.dp)
                        .shadow(14.dp, RoundedCornerShape(26.dp), spotColor = theme.glowPrimary)
                        .testTag("book_card_${book.id}")
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(270.dp)
                        ) {
                            BookCoverArt(
                                book = book,
                                showTitleOverlay = book.coverImagePath.isNullOrBlank(),
                                cornerRadiusDp = 18,
                                modifier = Modifier.fillMaxSize()
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .padding(8.dp)
                            ) {
                                Surface(
                                    onClick = { if (isEditMode) onEdit(book) else menuExpanded = true },
                                    color = Color.Black.copy(alpha = 0.56f),
                                    shape = CircleShape,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = if (isEditMode) Icons.Rounded.Edit else Icons.Rounded.MoreVert,
                                            contentDescription = "Mais opções",
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                                BookActionsDropdown(
                                    book = book,
                                    expanded = menuExpanded,
                                    onDismiss = { menuExpanded = false },
                                    onEdit = { onEdit(book) },
                                    onChangeTag = { onChangeTag(book) },
                                    onCheckUpdates = { onCheckUpdates(book) },
                                    onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                                    onGenerateSmartCover = { onGenerateSmartCover(book) },
                                    onExport = { onExport(book) },
                                    onDelete = { onDelete(book) }
                                )
                            }
                        }

                        Text(
                            text = book.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = theme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${book.author} • Cap. ${book.currentChapterIndex + 1}/${book.totalChapters}",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (showProgress) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                SleekBookProgressBar(
                                    progress = book.progressPercent.toFloat(),
                                    color = theme.primary,
                                    trackColor = theme.outline.copy(alpha = 0.25f),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(6.dp)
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

        // Quick browse index below carousel
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                text = "Índice rápido da vitrine",
                style = MaterialTheme.typography.labelLarge,
                color = theme.onSurfaceVariant
            )
            books.forEach { book ->
                BookCompactShelfCard(
                    book = book,
                    isEditMode = isEditMode,
                    showProgress = showProgress,
                    onClick = { onBookClick(book) },
                    onEdit = { onEdit(book) },
                    onDelete = { onDelete(book) }
                )
            }
        }
    }
}

@Composable
private fun PosterGalleryBookCard(
    book: BookEntity,
    isEditMode: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var menuExpanded by remember(book.id) { mutableStateOf(false) }
    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.2.dp, if (isEditMode) theme.primary else theme.glassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.68f)
            .testTag("book_card_${book.id}")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            BookCoverArt(
                book = book,
                showTitleOverlay = false,
                showBorder = false,
                cornerRadiusDp = 0,
                modifier = Modifier.fillMaxSize()
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.48f to Color.Transparent,
                            1.0f to Color.Black.copy(alpha = 0.88f)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
            ) {
                Surface(
                    onClick = { if (isEditMode) onEdit() else menuExpanded = true },
                    color = Color.Black.copy(alpha = 0.45f),
                    shape = CircleShape,
                    modifier = Modifier.size(32.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isEditMode) Icons.Rounded.Edit else Icons.Rounded.MoreVert,
                            contentDescription = "Ações do pôster",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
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
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = Color.White,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = book.author,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White.copy(alpha = 0.80f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showProgress) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SleekBookProgressBar(
                            progress = book.progressPercent.toFloat(),
                            color = theme.primary,
                            trackColor = Color.White.copy(alpha = 0.28f),
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                        )
                        Text(
                            text = "$pct%",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ArchivalLedgerCard(
    catalogNumber: Int,
    book: BookEntity,
    isEditMode: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var menuExpanded by remember(book.id) { mutableStateOf(false) }
    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)
    val spineColor = remember(book.coverColorHex) {
        runCatching { Color(android.graphics.Color.parseColor(book.coverColorHex)) }
            .getOrDefault(Color(0xFF0F766E))
    }

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
        border = BorderStroke(1.dp, if (isEditMode) theme.primary else theme.glassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("book_card_${book.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(7.dp)
                    .height(68.dp)
                    .clip(CircleShape)
                    .background(spineColor)
            )
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "#${String.format("%03d", catalogNumber)}",
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold
                        ),
                        color = theme.primary
                    )
                    Surface(
                        color = theme.surfaceVariant,
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = book.format.uppercase(),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                        )
                    }
                    Text(
                        text = book.collectionTag,
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = theme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${book.author} • Cap. ${book.currentChapterIndex + 1}/${book.totalChapters}" +
                        if (showProgress) " • $pct% lido" else "",
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            IconButton(
                onClick = onGenerateSmartCover,
                modifier = Modifier.size(36.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = "Gerar capa inteligente",
                    tint = theme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }

            Box {
                IconButton(
                    onClick = { if (isEditMode) onEdit() else menuExpanded = true },
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(
                        imageVector = if (isEditMode) Icons.Rounded.Edit else Icons.Rounded.MoreVert,
                        contentDescription = "Opções do catálogo"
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

@Composable
private fun SpineShelfShowcaseSection(
    books: List<BookEntity>,
    isEditMode: Boolean,
    showProgress: Boolean,
    onBookClick: (BookEntity) -> Unit,
    onEdit: (BookEntity) -> Unit,
    onChangeTag: (BookEntity) -> Unit,
    onCheckUpdates: (BookEntity) -> Unit,
    onToggleAutoUpdate: (BookEntity, Boolean) -> Unit,
    onGenerateSmartCover: (BookEntity) -> Unit,
    onExport: (BookEntity) -> Unit,
    onDelete: (BookEntity) -> Unit
) {
    val theme = LocalReaderTheme.current
    var focusedId by remember(books) { mutableStateOf(books.firstOrNull()?.id) }
    val focusedBook = books.firstOrNull { it.id == focusedId } ?: books.firstOrNull()

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        // Horizontal row of standing vertical book spines sitting on a shelf base
        Column(modifier = Modifier.fillMaxWidth()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(horizontal = 4.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                itemsIndexed(books, key = { _, b -> "spine_${b.id}" }) { idx, book ->
                    val isSelected = book.id == focusedBook?.id
                    val spineBg = remember(book.coverColorHex) {
                        runCatching { Color(android.graphics.Color.parseColor(book.coverColorHex)) }
                            .getOrDefault(Color(0xFF1E3A5F))
                    }
                    val heightDp = (214 + (idx % 4) * 10).dp
                    Surface(
                        onClick = {
                            if (isSelected) onBookClick(book) else focusedId = book.id
                        },
                        color = spineBg,
                        shape = RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 3.dp, bottomEnd = 3.dp),
                        border = BorderStroke(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) theme.primary else Color.White.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier
                            .width(62.dp)
                            .height(heightDp)
                            .shadow(if (isSelected) 12.dp else 4.dp, RoundedCornerShape(8.dp))
                            .testTag("book_card_${book.id}")
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.horizontalGradient(
                                            listOf(
                                                Color.White.copy(alpha = 0.18f),
                                                Color.Transparent,
                                                Color.Black.copy(alpha = 0.34f)
                                            )
                                        )
                                    )
                            )
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.SpaceBetween
                            ) {
                                Surface(
                                    color = Color.Black.copy(alpha = 0.36f),
                                    shape = RoundedCornerShape(5.dp)
                                ) {
                                    Text(
                                        text = book.format.take(4).uppercase(),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Color.White,
                                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = book.title,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center,
                                        modifier = Modifier
                                            .requiredWidth(136.dp)
                                            .graphicsLayer { rotationZ = -90f }
                                    )
                                }
                                Text(
                                    text = "${book.totalChapters}c",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.85f)
                                )
                            }
                        }
                    }
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(12.dp)
                    .clip(RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                Color(0xFF7C5234),
                                Color(0xFF3E2615)
                            )
                        )
                    )
            )
        }

        // Detail panel for currently selected book spine
        if (focusedBook != null) {
            BookListGlassCard(
                book = focusedBook,
                isEditMode = isEditMode,
                showProgress = showProgress,
                onClick = { onBookClick(focusedBook) },
                onEdit = { onEdit(focusedBook) },
                onChangeTag = { onChangeTag(focusedBook) },
                onCheckUpdates = { onCheckUpdates(focusedBook) },
                onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(focusedBook, enabled) },
                onGenerateSmartCover = { onGenerateSmartCover(focusedBook) },
                onExport = { onExport(focusedBook) },
                onDelete = { onDelete(focusedBook) }
            )
        }
    }
}

@Composable
private fun MiniGridBookTile(
    book: BookEntity,
    isEditMode: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (isEditMode) onEdit() else onClick() }
            .testTag("book_card_${book.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
        ) {
            BookCoverArt(
                book = book,
                compact = true,
                showTitleOverlay = book.coverImagePath.isNullOrBlank(),
                cornerRadiusDp = 12,
                modifier = Modifier.fillMaxSize()
            )
            if (isEditMode) {
                Surface(
                    color = theme.primary,
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(24.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Rounded.Edit, contentDescription = "Editar", tint = theme.onPrimary, modifier = Modifier.size(13.dp))
                    }
                }
            }
        }
        if (showProgress) {
            SleekBookProgressBar(
                progress = book.progressPercent.toFloat(),
                color = theme.primary,
                trackColor = theme.outline.copy(alpha = 0.22f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
            )
        }
        Text(
            text = "${book.title}${if (showProgress && pct > 0) " • $pct%" else ""}",
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = theme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun TimelineFeedBookCard(
    index: Int,
    isLast: Boolean,
    book: BookEntity,
    isEditMode: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var menuExpanded by remember(book.id) { mutableStateOf(false) }
    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("book_card_${book.id}"),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.Top
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.padding(top = 6.dp)
        ) {
            Surface(
                color = theme.primary,
                shape = CircleShape,
                modifier = Modifier.size(22.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Text(
                        text = "$index",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = theme.onPrimary
                    )
                }
            }
            if (!isLast) {
                Box(
                    modifier = Modifier
                        .width(2.dp)
                        .height(74.dp)
                        .background(theme.primary.copy(alpha = 0.35f))
                )
            }
        }
        Card(
            onClick = onClick,
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
            border = BorderStroke(1.dp, if (isEditMode) theme.primary else theme.glassBorder),
            modifier = Modifier.weight(1f)
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                BookCoverArt(
                    book = book,
                    compact = true,
                    showTitleOverlay = false,
                    cornerRadiusDp = 10,
                    modifier = Modifier
                        .width(50.dp)
                        .height(72.dp)
                )
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${book.author} • ${book.collectionTag} • Cap. ${book.currentChapterIndex + 1}/${book.totalChapters}",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (showProgress) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SleekBookProgressBar(
                                progress = book.progressPercent.toFloat(),
                                color = theme.primary,
                                trackColor = theme.outline.copy(alpha = 0.25f),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(4.dp)
                            )
                            Text("$pct%", style = MaterialTheme.typography.labelSmall, color = theme.primary)
                        }
                    }
                }
                Box {
                    IconButton(onClick = { if (isEditMode) onEdit() else menuExpanded = true }) {
                        Icon(if (isEditMode) Icons.Rounded.Edit else Icons.Rounded.MoreVert, contentDescription = "Ações")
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
private fun WaterfallBookCard(
    tall: Boolean,
    book: BookEntity,
    isEditMode: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var menuExpanded by remember(book.id) { mutableStateOf(false) }
    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = theme.glassSurfaceStrong),
        border = BorderStroke(1.dp, if (isEditMode) theme.primary else theme.glassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("book_card_${book.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(if (tall) 196.dp else 142.dp)
            ) {
                BookCoverArt(
                    book = book,
                    showTitleOverlay = false,
                    showBorder = false,
                    cornerRadiusDp = 0,
                    modifier = Modifier.fillMaxSize()
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                ) {
                    Surface(
                        onClick = { if (isEditMode) onEdit() else menuExpanded = true },
                        color = Color.Black.copy(alpha = 0.45f),
                        shape = CircleShape,
                        modifier = Modifier.size(28.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isEditMode) Icons.Rounded.Edit else Icons.Rounded.MoreVert,
                                contentDescription = "Ações",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
                        }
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
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = book.author,
                    style = MaterialTheme.typography.labelSmall,
                    color = theme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showProgress) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SleekBookProgressBar(
                            progress = book.progressPercent.toFloat(),
                            color = theme.primary,
                            trackColor = theme.outline.copy(alpha = 0.25f),
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                        )
                        Text("$pct%", style = MaterialTheme.typography.labelSmall, color = theme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaAudioStyleBookCard(
    book: BookEntity,
    isEditMode: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var menuExpanded by remember(book.id) { mutableStateOf(false) }
    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = theme.glassSurfaceStrong),
        border = BorderStroke(1.dp, if (isEditMode) theme.primary else theme.glowPrimary.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("book_card_${book.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(modifier = Modifier.size(78.dp)) {
                BookCoverArt(
                    book = book,
                    compact = true,
                    showTitleOverlay = false,
                    cornerRadiusDp = 14,
                    modifier = Modifier.fillMaxSize()
                )
                Surface(
                    color = theme.primary.copy(alpha = 0.90f),
                    shape = CircleShape,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(30.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Headphones,
                            contentDescription = null,
                            tint = theme.onPrimary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${book.author} • ${book.totalChapters} faixas/caps",
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showProgress) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SleekBookProgressBar(
                            progress = book.progressPercent.toFloat(),
                            color = theme.primary,
                            trackColor = theme.outline.copy(alpha = 0.25f),
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                        )
                        Text("$pct%", style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold), color = theme.primary)
                    }
                }
            }
            Box {
                IconButton(onClick = { if (isEditMode) onEdit() else menuExpanded = true }) {
                    Icon(if (isEditMode) Icons.Rounded.Edit else Icons.Rounded.MoreVert, contentDescription = "Ações")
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

@Composable
private fun NeonCyberBookCard(
    index: Int,
    book: BookEntity,
    isEditMode: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    var menuExpanded by remember(book.id) { mutableStateOf(false) }
    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)

    Card(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = theme.surface.copy(alpha = 0.92f)),
        border = BorderStroke(1.5.dp, theme.primary.copy(alpha = if (isEditMode) 1f else 0.72f)),
        modifier = Modifier
            .fillMaxWidth()
            .shadow(10.dp, RoundedCornerShape(14.dp), spotColor = theme.glowPrimary)
            .testTag("book_card_${book.id}")
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "ID#${String.format("%02d", index)} [${book.format}]",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold),
                    color = theme.primary
                )
                Box {
                    IconButton(onClick = { if (isEditMode) onEdit() else menuExpanded = true }, modifier = Modifier.size(26.dp)) {
                        Icon(if (isEditMode) Icons.Rounded.Edit else Icons.Rounded.MoreVert, contentDescription = "Ações", modifier = Modifier.size(16.dp))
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
            BookCoverArt(
                book = book,
                showTitleOverlay = false,
                cornerRadiusDp = 8,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
            )
            Text(
                text = book.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (showProgress) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SleekBookProgressBar(
                        progress = book.progressPercent.toFloat(),
                        color = theme.primary,
                        trackColor = theme.outline.copy(alpha = 0.30f),
                        modifier = Modifier
                            .weight(1f)
                            .height(5.dp)
                    )
                    Text("$pct%", style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace), color = theme.primary)
                }
            }
        }
    }
}

@Composable
private fun StackedDeckShowcaseSection(
    books: List<BookEntity>,
    isEditMode: Boolean,
    showProgress: Boolean,
    onBookClick: (BookEntity) -> Unit,
    onEdit: (BookEntity) -> Unit,
    onDelete: (BookEntity) -> Unit
) {
    val theme = LocalReaderTheme.current
    var deckIndex by remember(books) { mutableStateOf(0) }
    val safeIdx = deckIndex.coerceIn(0, (books.size - 1).coerceAtLeast(0))
    val currentBook = books.getOrNull(safeIdx) ?: return
    val pct = (currentBook.progressPercent * 100).roundToInt().coerceIn(0, 100)

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Card(
            onClick = { if (isEditMode) onEdit(currentBook) else onBookClick(currentBook) },
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = theme.glassSurfaceStrong),
            border = BorderStroke(1.4.dp, theme.primary.copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth()
                .shadow(16.dp, RoundedCornerShape(26.dp), spotColor = theme.glowPrimary)
                .testTag("book_card_${currentBook.id}")
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Carta ${safeIdx + 1} de ${books.size} • ${currentBook.collectionTag}",
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = theme.primary
                    )
                    Row {
                        IconButton(onClick = { if (safeIdx > 0) deckIndex-- else deckIndex = books.lastIndex }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Anterior")
                        }
                        IconButton(onClick = { deckIndex = (safeIdx + 1) % books.size }, modifier = Modifier.size(34.dp)) {
                            Icon(Icons.Rounded.ChevronRight, contentDescription = "Próximo")
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    BookCoverArt(
                        book = currentBook,
                        showTitleOverlay = false,
                        cornerRadiusDp = 16,
                        modifier = Modifier
                            .width(102.dp)
                            .height(148.dp)
                    )
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = currentBook.title,
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(currentBook.author, style = MaterialTheme.typography.bodyMedium, color = theme.onSurfaceVariant)
                        if (showProgress) {
                            SleekBookProgressBar(
                                progress = currentBook.progressPercent.toFloat(),
                                color = theme.primary,
                                trackColor = theme.outline.copy(alpha = 0.25f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                            )
                            Text("$pct% lido", style = MaterialTheme.typography.labelSmall, color = theme.primary)
                        }
                    }
                }
            }
        }
        books.forEachIndexed { i, b ->
            BookCompactShelfCard(
                book = b,
                isEditMode = isEditMode,
                showProgress = showProgress,
                onClick = { deckIndex = i; onBookClick(b) },
                onEdit = { onEdit(b) },
                onDelete = { onDelete(b) }
            )
        }
    }
}

@Composable
private fun MinimalIndexRow(
    index: Int,
    book: BookEntity,
    showProgress: Boolean,
    isEditMode: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { if (isEditMode) onEdit() else onClick() }
            .padding(vertical = 8.dp)
            .testTag("book_card_${book.id}")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = String.format("%02d.", index),
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold),
                color = theme.primary
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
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
            }
            if (showProgress) {
                Text("$pct%", style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold), color = theme.primary)
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        HorizontalDivider(color = theme.outline.copy(alpha = 0.2f))
    }
}

@Composable
private fun TagShelfRowSection(
    tagName: String,
    books: List<BookEntity>,
    isEditMode: Boolean,
    showProgress: Boolean,
    onBookClick: (BookEntity) -> Unit,
    onEdit: (BookEntity) -> Unit
) {
    val theme = LocalReaderTheme.current
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Surface(color = theme.primaryContainer, shape = RoundedCornerShape(8.dp)) {
                Text(
                    text = "$tagName (${books.size})",
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                    color = theme.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                )
            }
            HorizontalDivider(modifier = Modifier.weight(1f), color = theme.outline.copy(alpha = 0.25f))
        }
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(books, key = { "ts_${tagName}_${it.id}" }) { book ->
                val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)
                Column(
                    modifier = Modifier
                        .width(114.dp)
                        .clickable { if (isEditMode) onEdit(book) else onBookClick(book) }
                        .testTag("book_card_${book.id}"),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    BookCoverArt(
                        book = book,
                        compact = true,
                        showTitleOverlay = book.coverImagePath.isNullOrBlank(),
                        cornerRadiusDp = 12,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(160.dp)
                    )
                    Text(
                        text = book.title,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (showProgress) {
                        Text("$pct% • Cap. ${book.currentChapterIndex + 1}", style = MaterialTheme.typography.labelSmall, color = theme.primary)
                    }
                }
            }
        }
    }
}

@Composable
private fun ZenPaperBookCard(
    book: BookEntity,
    isEditMode: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onEdit: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val pct = (book.progressPercent * 100).roundToInt().coerceIn(0, 100)
    Surface(
        onClick = { if (isEditMode) onEdit() else onClick() },
        color = theme.surface.copy(alpha = 0.85f),
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, theme.outline.copy(alpha = 0.28f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("book_card_${book.id}")
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            BookCoverArt(
                book = book,
                compact = true,
                showTitleOverlay = false,
                cornerRadiusDp = 10,
                modifier = Modifier
                    .width(56.dp)
                    .height(80.dp)
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = book.author,
                    style = MaterialTheme.typography.bodySmall,
                    color = theme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (showProgress) {
                    SleekBookProgressBar(
                        progress = book.progressPercent.toFloat(),
                        color = theme.primary.copy(alpha = 0.8f),
                        trackColor = theme.outline.copy(alpha = 0.2f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(4.dp)
                    )
                    Text("Capítulo ${book.currentChapterIndex + 1} de ${book.totalChapters} ($pct%)", style = MaterialTheme.typography.labelSmall, color = theme.onSurfaceVariant)
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryLayoutPickerSheet(
    currentMode: LibraryLayoutMode,
    currentColumns: Int = 0,
    onSelectMode: (LibraryLayoutMode) -> Unit,
    onSelectColumns: (Int) -> Unit = {},
    onDismiss: () -> Unit
) {
    val theme = LocalReaderTheme.current
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 18.dp, vertical = 8.dp)
                .testTag("library_layout_picker_sheet"),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.DashboardCustomize,
                    contentDescription = null,
                    tint = theme.primary
                )
                Column {
                    Text("Layouts da Biblioteca (${LibraryLayoutMode.entries.size})", style = MaterialTheme.typography.headlineSmall)
                    Text(
                        "Escolha o estilo visual ideal e quantos livros aparecem por coluna",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant
                    )
                }
            }

            Text(
                text = "Livros por coluna (Modo Grade / Estante)",
                style = MaterialTheme.typography.labelLarge,
                color = theme.primary
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(0, 1, 2, 3, 4, 5).forEach { cols ->
                    val label = if (cols == 0) "Auto" else "$cols col"
                    FilterChip(
                        selected = currentColumns == cols,
                        onClick = { onSelectColumns(cols) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("picker_columns_chip_$cols")
                    )
                }
            }

            HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

            LibraryLayoutMode.entries.forEach { mode ->
                val selected = mode == currentMode
                Surface(
                    onClick = {
                        onSelectMode(mode)
                        onDismiss()
                    },
                    color = if (selected) theme.primaryContainer.copy(alpha = 0.72f) else theme.glassSurface,
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        width = if (selected) 1.6.dp else 1.dp,
                        color = if (selected) theme.primary else theme.glassBorder
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("library_picker_${mode.name}")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = if (selected) theme.primary else theme.surfaceVariant,
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Icon(
                                imageVector = libraryLayoutIcon(mode),
                                contentDescription = null,
                                tint = if (selected) theme.onPrimary else theme.primary,
                                modifier = Modifier
                                    .padding(10.dp)
                                    .size(scaledIconSize(20.dp))
                            )
                        }
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Text(
                                text = mode.labelPt,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = if (selected) theme.onPrimaryContainer else theme.onSurface
                            )
                            Text(
                                text = mode.descriptionPt,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (selected) theme.onPrimaryContainer.copy(alpha = 0.85f) else theme.onSurfaceVariant
                            )
                        }
                        if (selected) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Selecionado",
                                tint = theme.primary
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

