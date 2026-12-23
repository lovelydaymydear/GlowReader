package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DashboardCustomize
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OfflinePin
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.ViewCarousel
import androidx.compose.material.icons.rounded.ViewQuilt
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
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
import com.example.ui.screens.SleekBookProgressBar
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.safeProgressFraction
import com.example.ui.theme.safeProgressPercent
import com.example.ui.theme.scaledIconSize

fun libraryLayoutIcon(mode: LibraryLayoutMode): ImageVector = when (mode) {
    LibraryLayoutMode.GRID -> Icons.Rounded.GridView
    LibraryLayoutMode.BOOKSHELF_3D -> Icons.Rounded.CollectionsBookmark
    LibraryLayoutMode.BENTO_MOSAIC -> Icons.Rounded.ViewQuilt
    LibraryLayoutMode.CAROUSEL_SHOWCASE -> Icons.Rounded.ViewCarousel
    LibraryLayoutMode.POSTER_GALLERY -> Icons.Rounded.PhotoLibrary
    LibraryLayoutMode.MINI_GRID -> Icons.Rounded.Apps
    LibraryLayoutMode.WATERFALL_STAGGERED -> Icons.Rounded.Dashboard
    LibraryLayoutMode.NEON_CYBER -> Icons.Rounded.Bolt
    LibraryLayoutMode.SPLIT_FEATURE -> Icons.Rounded.ViewSidebar
}

fun LibraryLayoutMode.gridColumnCount(isWide: Boolean, customColumns: Int = 0): Int {
    if (customColumns in 1..5 && this != LibraryLayoutMode.CAROUSEL_SHOWCASE) {
        return customColumns
    }
    return when (this) {
        LibraryLayoutMode.GRID -> if (isWide) 3 else 2
        LibraryLayoutMode.BOOKSHELF_3D -> if (isWide) 4 else 3
        LibraryLayoutMode.BENTO_MOSAIC -> if (isWide) 4 else 2
        LibraryLayoutMode.CAROUSEL_SHOWCASE -> 1
        LibraryLayoutMode.POSTER_GALLERY -> if (isWide) 3 else 2
        LibraryLayoutMode.MINI_GRID -> if (isWide) 5 else 3
        LibraryLayoutMode.WATERFALL_STAGGERED -> if (isWide) 3 else 2
        LibraryLayoutMode.NEON_CYBER -> if (isWide) 3 else 2
        LibraryLayoutMode.SPLIT_FEATURE -> if (isWide) 3 else 2
    }
}

private fun formatAccentColor(format: String): Color = when (format.uppercase()) {
    "PDF" -> Color(0xFFF43F5E)
    "EPUB" -> Color(0xFF06B6D4)
    "MOBI" -> Color(0xFFF59E0B)
    "WEB" -> Color(0xFF10B981)
    else -> Color(0xFFA855F7)
}

@Composable
internal fun SelectionCheckboxBadge(
    selected: Boolean,
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current
    Box(
        modifier = modifier
            .size(26.dp)
            .shadow(4.dp, CircleShape)
            .clip(CircleShape)
            .background(if (selected) theme.primary else Color.Black.copy(alpha = 0.55f))
            .border(
                width = 2.dp,
                color = if (selected) Color.White else Color.White.copy(alpha = 0.85f),
                shape = CircleShape
            ),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            Icon(
                imageVector = Icons.Rounded.Check,
                contentDescription = "Selecionado",
                tint = theme.onPrimary,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CoverMenuOverlayButton(
    book: BookEntity,
    isEditMode: Boolean,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    darkBackdrop: Boolean = true,
    visualSizeDp: Int = 30,
    iconSizeDp: Int = 17
) {
    val theme = LocalReaderTheme.current
    var menuExpanded by remember(book.id) { mutableStateOf(false) }

    Box(modifier = modifier) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(visualSizeDp.dp)
                .clip(CircleShape)
                .background(
                    if (darkBackdrop) Color.Black.copy(alpha = 0.52f)
                    else theme.surfaceVariant.copy(alpha = 0.72f)
                )
                .combinedClickable(
                    onClick = { if (isEditMode) onEdit() else menuExpanded = true },
                    onLongClick = { menuExpanded = true }
                )
        ) {
            Icon(
                imageVector = if (isEditMode) Icons.Rounded.Edit else Icons.Rounded.MoreVert,
                contentDescription = "Ações do livro",
                tint = if (darkBackdrop) Color.White else theme.onSurface,
                modifier = Modifier.size(scaledIconSize(iconSizeDp.dp))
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

fun LazyGridScope.renderBooksForLayoutMode(
    mode: LibraryLayoutMode,
    columns: Int,
    books: List<BookEntity>,
    isEditMode: Boolean,
    isSelectionMode: Boolean = false,
    selectedBookIds: Set<String> = emptySet(),
    showProgress: Boolean,
    onBookClick: (BookEntity) -> Unit,
    onToggleBookSelection: (BookEntity) -> Unit = {},
    onLongPressBook: (BookEntity) -> Unit = {},
    onEdit: (BookEntity) -> Unit,
    onChangeTag: (BookEntity) -> Unit,
    onCheckUpdates: (BookEntity) -> Unit,
    onToggleAutoUpdate: (BookEntity, Boolean) -> Unit,
    onGenerateSmartCover: (BookEntity) -> Unit,
    onExport: (BookEntity) -> Unit,
    onDelete: (BookEntity) -> Unit
) {
    val handleClick: (BookEntity) -> Unit = { book ->
        if (isSelectionMode) onToggleBookSelection(book)
        else onBookClick(book)
    }

    when (mode) {
        LibraryLayoutMode.GRID -> {
            items(books, key = { it.id }) { book ->
                BookGridCoverCard(
                    book = book,
                    isEditMode = isEditMode,
                    isSelectionMode = isSelectionMode,
                    isSelected = book.id in selectedBookIds,
                    showProgress = showProgress,
                    onClick = { handleClick(book) },
                    onLongClick = { onLongPressBook(book) },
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
                    isSelectionMode = isSelectionMode,
                    selectedBookIds = selectedBookIds,
                    showProgress = showProgress,
                    onBookClick = handleClick,
                    onLongPressBook = onLongPressBook,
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
                    isSelectionMode = isSelectionMode,
                    isSelected = book.id in selectedBookIds,
                    showProgress = showProgress,
                    onClick = { handleClick(book) },
                    onLongClick = { onLongPressBook(book) },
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
                    isSelectionMode = isSelectionMode,
                    selectedBookIds = selectedBookIds,
                    showProgress = showProgress,
                    onBookClick = handleClick,
                    onLongPressBook = onLongPressBook,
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
                    isSelectionMode = isSelectionMode,
                    isSelected = book.id in selectedBookIds,
                    showProgress = showProgress,
                    onClick = { handleClick(book) },
                    onLongClick = { onLongPressBook(book) },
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

        LibraryLayoutMode.MINI_GRID -> {
            items(books, key = { "mini_${it.id}" }) { book ->
                MiniGridBookTile(
                    book = book,
                    isEditMode = isEditMode,
                    isSelectionMode = isSelectionMode,
                    isSelected = book.id in selectedBookIds,
                    showProgress = showProgress,
                    onClick = { handleClick(book) },
                    onLongClick = { onLongPressBook(book) },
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
                    isSelectionMode = isSelectionMode,
                    isSelected = book.id in selectedBookIds,
                    showProgress = showProgress,
                    onClick = { handleClick(book) },
                    onLongClick = { onLongPressBook(book) },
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
                    isSelectionMode = isSelectionMode,
                    isSelected = book.id in selectedBookIds,
                    showProgress = showProgress,
                    onClick = { handleClick(book) },
                    onLongClick = { onLongPressBook(book) },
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

        LibraryLayoutMode.SPLIT_FEATURE -> {
            itemsIndexed(
                items = books,
                key = { _, b -> "split_${b.id}" },
                span = { idx, _ -> if (idx == 0) GridItemSpan(columns) else GridItemSpan(1) }
            ) { idx, book ->
                if (idx == 0) {
                    SplitHeroBookCard(
                        book = book,
                        isEditMode = isEditMode,
                        isSelectionMode = isSelectionMode,
                        isSelected = book.id in selectedBookIds,
                        showProgress = showProgress,
                        onClick = { handleClick(book) },
                        onLongClick = { onLongPressBook(book) },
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
                        isSelectionMode = isSelectionMode,
                        isSelected = book.id in selectedBookIds,
                        showProgress = showProgress,
                        onClick = { handleClick(book) },
                        onLongClick = { onLongPressBook(book) },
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
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Bookshelf3DRow(
    books: List<BookEntity>,
    slotsPerShelf: Int,
    isEditMode: Boolean,
    isSelectionMode: Boolean,
    selectedBookIds: Set<String>,
    showProgress: Boolean,
    onBookClick: (BookEntity) -> Unit,
    onLongPressBook: (BookEntity) -> Unit,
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
                    val isSelected = book.id in selectedBookIds
                    val pct = safeProgressPercent(book.progressPercent)
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .combinedClickable(
                                onClick = { onBookClick(book) },
                                onLongClick = { onLongPressBook(book) }
                            )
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
                                .then(
                                    if (isSelected) {
                                        Modifier.border(
                                            2.5.dp,
                                            theme.primary,
                                            RoundedCornerShape(10.dp)
                                        )
                                    } else Modifier
                                )
                        ) {
                            BookCoverArt(
                                book = book,
                                compact = true,
                                showTitleOverlay = book.coverImagePath.isNullOrBlank(),
                                showTopEndStatusBadge = false,
                                cornerRadiusDp = 10,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (isSelectionMode) {
                                SelectionCheckboxBadge(
                                    selected = isSelected,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .padding(5.dp)
                                )
                            } else {
                                CoverMenuOverlayButton(
                                    book = book,
                                    isEditMode = isEditMode,
                                    onEdit = { onEdit(book) },
                                    onChangeTag = { onChangeTag(book) },
                                    onCheckUpdates = { onCheckUpdates(book) },
                                    onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                                    onGenerateSmartCover = { onGenerateSmartCover(book) },
                                    onExport = { onExport(book) },
                                    onDelete = { onDelete(book) },
                                    visualSizeDp = 28,
                                    iconSizeDp = 15,
                                    modifier = Modifier.align(Alignment.BottomEnd)
                                )
                            }
                        }
                        if (showProgress) {
                            Spacer(modifier = Modifier.height(4.dp))
                            SleekBookProgressBar(
                                progress = safeProgressFraction(book.progressPercent),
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
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(12.dp)
                .shadow(6.dp, RoundedCornerShape(8.dp))
                .clip(RoundedCornerShape(8.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(
                            theme.primary.copy(alpha = 0.30f),
                            theme.surfaceVariant.copy(alpha = 0.90f),
                            Color.Black.copy(alpha = 0.35f)
                        )
                    )
                )
        )
        Spacer(modifier = Modifier.height(6.dp))
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SplitHeroBookCard(
    book: BookEntity,
    isEditMode: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val pct = safeProgressPercent(book.progressPercent)

    Card(
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = theme.glassSurfaceStrong),
        border = BorderStroke(
            width = if (isSelected || isEditMode) 2.dp else 1.2.dp,
            color = if (isSelected || isEditMode) theme.primary else theme.glassBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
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
                if (isSelectionMode) {
                    SelectionCheckboxBadge(selected = isSelected)
                } else {
                    CoverMenuOverlayButton(
                        book = book,
                        isEditMode = isEditMode,
                        onEdit = onEdit,
                        onChangeTag = onChangeTag,
                        onCheckUpdates = onCheckUpdates,
                        onToggleAutoUpdate = onToggleAutoUpdate,
                        onGenerateSmartCover = onGenerateSmartCover,
                        onExport = onExport,
                        onDelete = onDelete,
                        darkBackdrop = false,
                        visualSizeDp = 34,
                        iconSizeDp = 18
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
                                progress = safeProgressFraction(book.progressPercent),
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BentoMosaicBookTile(
    book: BookEntity,
    isWideSpan: Boolean,
    isEditMode: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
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
                        if (isSelectionMode) {
                            SelectionCheckboxBadge(selected = isSelected)
                        } else {
                            CoverMenuOverlayButton(
                                book = book,
                                isEditMode = isEditMode,
                                onEdit = onEdit,
                                onChangeTag = onChangeTag,
                                onCheckUpdates = onCheckUpdates,
                                onToggleAutoUpdate = onToggleAutoUpdate,
                                onGenerateSmartCover = onGenerateSmartCover,
                                onExport = onExport,
                                onDelete = onDelete,
                                darkBackdrop = false,
                                visualSizeDp = 32,
                                iconSizeDp = 18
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
                                progress = safeProgressFraction(book.progressPercent),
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
                        .height(142.dp)
                ) {
                    BookCoverArt(
                        book = book,
                        compact = true,
                        showTitleOverlay = false,
                        showBorder = false,
                        showTopEndStatusBadge = false,
                        cornerRadiusDp = 0,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (isSelectionMode) {
                        SelectionCheckboxBadge(
                            selected = isSelected,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                        )
                    } else {
                        CoverMenuOverlayButton(
                            book = book,
                            isEditMode = isEditMode,
                            onEdit = onEdit,
                            onChangeTag = onChangeTag,
                            onCheckUpdates = onCheckUpdates,
                            onToggleAutoUpdate = onToggleAutoUpdate,
                            onGenerateSmartCover = onGenerateSmartCover,
                            onExport = onExport,
                            onDelete = onDelete,
                            visualSizeDp = 30,
                            iconSizeDp = 16,
                            modifier = Modifier.align(Alignment.TopEnd)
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
                                progress = safeProgressFraction(book.progressPercent),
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun CarouselShowcaseSection(
    books: List<BookEntity>,
    isEditMode: Boolean,
    isSelectionMode: Boolean,
    selectedBookIds: Set<String>,
    showProgress: Boolean,
    onBookClick: (BookEntity) -> Unit,
    onLongPressBook: (BookEntity) -> Unit,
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
                val isSelected = book.id in selectedBookIds
                val pct = safeProgressPercent(book.progressPercent)
                Card(
                    shape = RoundedCornerShape(26.dp),
                    colors = CardDefaults.cardColors(containerColor = theme.glassSurfaceStrong),
                    border = BorderStroke(
                        width = if (isSelected || isEditMode) 2.dp else 1.2.dp,
                        color = if (isSelected || isEditMode) theme.primary else theme.glowPrimary.copy(alpha = 0.45f)
                    ),
                    modifier = Modifier
                        .width(226.dp)
                        .shadow(14.dp, RoundedCornerShape(26.dp), spotColor = theme.glowPrimary)
                        .combinedClickable(
                            onClick = { onBookClick(book) },
                            onLongClick = { onLongPressBook(book) }
                        )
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
                            if (isSelectionMode) {
                                SelectionCheckboxBadge(
                                    selected = isSelected,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(8.dp)
                                )
                            } else {
                                CoverMenuOverlayButton(
                                    book = book,
                                    isEditMode = isEditMode,
                                    onEdit = { onEdit(book) },
                                    onChangeTag = { onChangeTag(book) },
                                    onCheckUpdates = { onCheckUpdates(book) },
                                    onToggleAutoUpdate = { enabled -> onToggleAutoUpdate(book, enabled) },
                                    onGenerateSmartCover = { onGenerateSmartCover(book) },
                                    onExport = { onExport(book) },
                                    onDelete = { onDelete(book) },
                                    visualSizeDp = 34,
                                    iconSizeDp = 18,
                                    modifier = Modifier.align(Alignment.BottomEnd)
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
                                    progress = safeProgressFraction(book.progressPercent),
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
                    isSelectionMode = isSelectionMode,
                    isSelected = book.id in selectedBookIds,
                    showProgress = showProgress,
                    onClick = { onBookClick(book) },
                    onLongClick = { onLongPressBook(book) },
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
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PosterGalleryBookCard(
    book: BookEntity,
    isEditMode: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val pct = safeProgressPercent(book.progressPercent)

    Card(
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(
            width = if (isSelected || isEditMode) 2.2.dp else 1.2.dp,
            color = if (isSelected || isEditMode) theme.primary else theme.glassBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.68f)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag("book_card_${book.id}")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            BookCoverArt(
                book = book,
                showTitleOverlay = false,
                showBorder = false,
                showTopEndStatusBadge = false,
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
            if (isSelectionMode) {
                SelectionCheckboxBadge(
                    selected = isSelected,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                )
            } else {
                CoverMenuOverlayButton(
                    book = book,
                    isEditMode = isEditMode,
                    onEdit = onEdit,
                    onChangeTag = onChangeTag,
                    onCheckUpdates = onCheckUpdates,
                    onToggleAutoUpdate = onToggleAutoUpdate,
                    onGenerateSmartCover = onGenerateSmartCover,
                    onExport = onExport,
                    onDelete = onDelete,
                    visualSizeDp = 32,
                    iconSizeDp = 18,
                    modifier = Modifier.align(Alignment.TopEnd)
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
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = book.author,
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.82f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (book.isOfflineAvailable) {
                        Icon(
                            imageVector = Icons.Rounded.OfflinePin,
                            contentDescription = "Offline",
                            tint = Color.White.copy(alpha = 0.82f),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
                if (showProgress) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        SleekBookProgressBar(
                            progress = safeProgressFraction(book.progressPercent),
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MiniGridBookTile(
    book: BookEntity,
    isEditMode: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val pct = safeProgressPercent(book.progressPercent)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag("book_card_${book.id}"),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(0.68f)
                .then(
                    if (isSelected) {
                        Modifier.border(2.5.dp, theme.primary, RoundedCornerShape(12.dp))
                    } else Modifier
                )
        ) {
            BookCoverArt(
                book = book,
                compact = true,
                showTitleOverlay = book.coverImagePath.isNullOrBlank(),
                showTopEndStatusBadge = false,
                cornerRadiusDp = 12,
                modifier = Modifier.fillMaxSize()
            )
            if (isSelectionMode) {
                SelectionCheckboxBadge(
                    selected = isSelected,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                )
            } else {
                CoverMenuOverlayButton(
                    book = book,
                    isEditMode = isEditMode,
                    onEdit = onEdit,
                    onChangeTag = onChangeTag,
                    onCheckUpdates = onCheckUpdates,
                    onToggleAutoUpdate = onToggleAutoUpdate,
                    onGenerateSmartCover = onGenerateSmartCover,
                    onExport = onExport,
                    onDelete = onDelete,
                    visualSizeDp = 26,
                    iconSizeDp = 15,
                    modifier = Modifier.align(Alignment.TopEnd)
                )
            }
        }
        if (showProgress) {
            SleekBookProgressBar(
                progress = safeProgressFraction(book.progressPercent),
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun WaterfallBookCard(
    tall: Boolean,
    book: BookEntity,
    isEditMode: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val pct = safeProgressPercent(book.progressPercent)

    Card(
        shape = RoundedCornerShape(20.dp),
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
                    .height(if (tall) 202.dp else 148.dp)
            ) {
                BookCoverArt(
                    book = book,
                    showTitleOverlay = false,
                    showBorder = false,
                    showTopEndStatusBadge = false,
                    cornerRadiusDp = 0,
                    modifier = Modifier.fillMaxSize()
                )
                if (isSelectionMode) {
                    SelectionCheckboxBadge(
                        selected = isSelected,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    )
                } else {
                    CoverMenuOverlayButton(
                        book = book,
                        isEditMode = isEditMode,
                        onEdit = onEdit,
                        onChangeTag = onChangeTag,
                        onCheckUpdates = onCheckUpdates,
                        onToggleAutoUpdate = onToggleAutoUpdate,
                        onGenerateSmartCover = onGenerateSmartCover,
                        onExport = onExport,
                        onDelete = onDelete,
                        visualSizeDp = 30,
                        iconSizeDp = 16,
                        modifier = Modifier.align(Alignment.TopEnd)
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
                            progress = safeProgressFraction(book.progressPercent),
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NeonCyberBookCard(
    index: Int,
    book: BookEntity,
    isEditMode: Boolean,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    showProgress: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onEdit: () -> Unit,
    onChangeTag: () -> Unit,
    onCheckUpdates: () -> Unit,
    onToggleAutoUpdate: (Boolean) -> Unit,
    onGenerateSmartCover: () -> Unit,
    onExport: () -> Unit,
    onDelete: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val pct = safeProgressPercent(book.progressPercent)
    val fmtColor = formatAccentColor(book.format)
    val cardShape = RoundedCornerShape(18.dp)
    val neonBrush = remember(theme.glowPrimary, theme.glowSecondary, isSelected) {
        if (isSelected) {
            Brush.linearGradient(listOf(theme.primary, theme.primary))
        } else {
            Brush.linearGradient(listOf(theme.glowPrimary, theme.glowSecondary))
        }
    }

    Card(
        shape = cardShape,
        colors = CardDefaults.cardColors(containerColor = theme.surface.copy(alpha = 0.96f)),
        border = BorderStroke(if (isSelected || isEditMode) 2.2.dp else 1.5.dp, neonBrush),
        modifier = Modifier
            .fillMaxWidth()
            .shadow(12.dp, cardShape, spotColor = theme.glowPrimary.copy(alpha = 0.55f))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag("book_card_${book.id}")
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.76f)
                    .padding(start = 8.dp, end = 8.dp, top = 8.dp)
            ) {
                BookCoverArt(
                    book = book,
                    showTitleOverlay = false,
                    showBorder = false,
                    showTopEndStatusBadge = false,
                    cornerRadiusDp = 12,
                    modifier = Modifier.fillMaxSize()
                )
                // Bottom-left neon index & format color indicator
                Surface(
                    color = Color.Black.copy(alpha = 0.62f),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(fmtColor)
                        )
                        Text(
                            text = String.format("%02d", index),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = Color.White
                        )
                    }
                }
                if (isSelectionMode) {
                    SelectionCheckboxBadge(
                        selected = isSelected,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                    )
                } else {
                    CoverMenuOverlayButton(
                        book = book,
                        isEditMode = isEditMode,
                        onEdit = onEdit,
                        onChangeTag = onChangeTag,
                        onCheckUpdates = onCheckUpdates,
                        onToggleAutoUpdate = onToggleAutoUpdate,
                        onGenerateSmartCover = onGenerateSmartCover,
                        onExport = onExport,
                        onDelete = onDelete,
                        visualSizeDp = 30,
                        iconSizeDp = 17,
                        modifier = Modifier.align(Alignment.TopEnd)
                    )
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 9.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Text(
                    text = book.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = theme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = book.author,
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (book.isOfflineAvailable) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Rounded.OfflinePin,
                            contentDescription = "Offline",
                            tint = fmtColor,
                            modifier = Modifier.size(14.dp)
                        )
                    }
                }
                if (showProgress) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(5.dp)
                                .clip(RoundedCornerShape(999.dp))
                                .background(theme.outline.copy(alpha = 0.24f))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(safeProgressFraction(book.progressPercent).coerceAtLeast(0.02f))
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(neonBrush)
                            )
                        }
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
