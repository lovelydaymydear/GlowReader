package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.BookEntity
import com.example.data.local.HomeSectionType
import com.example.data.local.LibraryLayoutMode
import com.example.data.local.ReaderPreferences
import com.example.ui.screens.BookCoverArt
import com.example.ui.screens.SleekBookProgressBar
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.safeProgressFraction
import com.example.ui.theme.safeProgressPercent
import com.example.ui.theme.scaledIconSize
import kotlin.math.roundToInt

@Composable
fun LibraryHomeHeaderBar(
    preferences: ReaderPreferences,
    booksCount: Int,
    activeColumns: Int,
    isEditMode: Boolean,
    hasWebOrFicBooks: Boolean,
    isCheckingUpdates: Boolean,
    isSignedIn: Boolean,
    onOpenLayoutPicker: () -> Unit,
    onToggleEditMode: () -> Unit,
    onImportClick: () -> Unit = {},
    onCheckAllFicsUpdates: () -> Unit,
    onRequestSignIn: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val mode = preferences.libraryLayoutMode
    val displayTitle = preferences.homeTitle.ifBlank { "GlowReader" }
    val colsSuffix = if (preferences.libraryGridColumns in 1..5) " • ${activeColumns} col" else ""

    val isEditorial = mode == LibraryLayoutMode.EDITORIAL_MAGAZINE || mode == LibraryLayoutMode.SPLIT_FEATURE || mode == LibraryLayoutMode.ZEN_PAPER
    val isCyber = mode == LibraryLayoutMode.NEON_CYBER || mode == LibraryLayoutMode.ARCHIVAL_LEDGER
    val isMinimal = mode == LibraryLayoutMode.MINIMAL_INDEX || mode == LibraryLayoutMode.COMPACT

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val useSingleRowHeader = maxWidth >= 560.dp

            val brandIcon: @Composable () -> Unit = {
                Box(
                    modifier = Modifier
                        .size(scaledIconSize(44.dp).coerceIn(38.dp, 58.dp))
                        .shadow(
                            elevation = if (isCyber) 16.dp else 10.dp,
                            shape = RoundedCornerShape(if (isCyber) 10.dp else 14.dp),
                            spotColor = theme.glowPrimary
                        )
                        .clip(RoundedCornerShape(if (isCyber) 10.dp else 14.dp))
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
            }

            val titleEyebrowAndText: @Composable () -> Unit = {
                if (isEditorial) {
                    Text(
                        text = "EDIÇÃO LITERÁRIA",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = theme.primary,
                        maxLines = 1
                    )
                } else if (isCyber) {
                    Text(
                        text = "// LIBRARY.OS",
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                        color = theme.primary,
                        maxLines = 1
                    )
                }
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFamily = when {
                            isEditorial -> FontFamily.Serif
                            isCyber -> FontFamily.Monospace
                            else -> MaterialTheme.typography.headlineSmall.fontFamily
                        }
                    ),
                    color = theme.onBackground,
                    maxLines = if (useSingleRowHeader) 1 else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val subtitleText = "$booksCount ${if (booksCount == 1) "título" else "títulos"} • ${mode.labelPt}$colsSuffix"

            val importButton: @Composable () -> Unit = {
                Surface(
                    onClick = onImportClick,
                    color = theme.primary.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, theme.primary.copy(alpha = 0.48f)),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("import_book_fab")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = "Importar livro ou link",
                        tint = theme.primary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(scaledIconSize(20.dp))
                    )
                }
            }

            val utilityButtons: @Composable () -> Unit = {
                Surface(
                    onClick = onOpenLayoutPicker,
                    color = theme.glassSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (isCyber) theme.primary else theme.glassBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("home_layout_cycle_button")
                ) {
                    Icon(
                        imageVector = libraryLayoutIcon(mode),
                        contentDescription = "Escolher layout e colunas (${LibraryLayoutMode.entries.size} estilos)",
                        tint = theme.primary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(scaledIconSize(20.dp))
                    )
                }

                Surface(
                    onClick = onToggleEditMode,
                    color = if (isEditMode) theme.primary else theme.glassSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (isEditMode) theme.primary else theme.glassBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("home_edit_mode_button")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = if (isEditMode) 9.dp else 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (isEditMode) Icons.Rounded.Done else Icons.Rounded.Edit,
                            contentDescription = if (isEditMode) "Concluir edição" else "Editar página inicial",
                            tint = if (isEditMode) theme.onPrimary else theme.onSurface,
                            modifier = Modifier.size(scaledIconSize(19.dp))
                        )
                        if (isEditMode) {
                            Text(
                                text = "OK",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = theme.onPrimary
                            )
                        }
                    }
                }

                if (hasWebOrFicBooks) {
                    Surface(
                        onClick = { if (!isCheckingUpdates) onCheckAllFicsUpdates() },
                        color = theme.glassSurface,
                        shape = RoundedCornerShape(14.dp),
                        border = BorderStroke(1.dp, theme.glassBorder),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("check_all_fics_updates_btn")
                    ) {
                        if (isCheckingUpdates) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(scaledIconSize(18.dp)),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Verificar novos capítulos das fanfics",
                                tint = theme.primary,
                                modifier = Modifier
                                    .padding(8.dp)
                                    .size(scaledIconSize(20.dp))
                            )
                        }
                    }
                }

                Surface(
                    onClick = { if (!isSignedIn) onRequestSignIn() },
                    color = if (isSignedIn) theme.primaryContainer.copy(alpha = 0.85f) else theme.glassSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, theme.glassBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("connect_google_pill")
                ) {
                    Icon(
                        imageVector = if (isSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.CloudQueue,
                        contentDescription = if (isSignedIn) "Nuvem conectada" else "Conectar Google",
                        tint = if (isSignedIn) theme.onPrimaryContainer else theme.primary,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(scaledIconSize(20.dp))
                    )
                }
            }

            if (useSingleRowHeader) {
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
                        if (!isMinimal) {
                            brandIcon()
                        }
                        Column {
                            titleEyebrowAndText()
                            Text(
                                text = subtitleText,
                                style = MaterialTheme.typography.labelMedium,
                                color = theme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        importButton()
                        utilityButtons()
                    }
                }
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 6.dp)
                        ) {
                            if (!isMinimal) {
                                brandIcon()
                            }
                            Column {
                                titleEyebrowAndText()
                            }
                        }
                        importButton()
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = subtitleText,
                            style = MaterialTheme.typography.labelMedium,
                            color = theme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(end = 6.dp)
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(0.dp)
                        ) {
                            utilityButtons()
                        }
                    }
                }
            }
        }
        if (isMinimal || isEditorial) {
            HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))
        }
    }
}

@Composable
fun FullHomeEditPanel(
    preferences: ReaderPreferences,
    onHomeTitleChange: (String) -> Unit,
    onLibraryLayoutChange: (LibraryLayoutMode) -> Unit,
    onLibraryGridColumnsChange: (Int) -> Unit,
    onToggleShowHeroOnHome: (Boolean) -> Unit,
    onToggleShowHomeStatsBar: (Boolean) -> Unit,
    onToggleShowHomeSearchBar: (Boolean) -> Unit,
    onToggleShowHomeFilterChips: (Boolean) -> Unit,
    onToggleShowProgressOnCovers: (Boolean) -> Unit,
    onMoveHomeSection: (HomeSectionType, Int) -> Unit,
    onResetHome: () -> Unit
) {
    val theme = LocalReaderTheme.current
    Surface(
        color = theme.glassSurfaceStrong,
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.2.dp, theme.glowPrimary.copy(alpha = 0.55f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("home_edit_panel")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Editor da Página Inicial (${LibraryLayoutMode.entries.size} layouts)",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = theme.primary
                )
                OutlinedButton(
                    onClick = onResetHome,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Rounded.RestartAlt, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Padrão", style = MaterialTheme.typography.labelSmall)
                }
            }

            OutlinedTextField(
                value = preferences.homeTitle,
                onValueChange = onHomeTitleChange,
                label = { Text("Título da Página Inicial") },
                placeholder = { Text("GlowReader") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("home_title_input")
            )

            Text(
                text = "Estante & Visual (${LibraryLayoutMode.entries.size} estilos)",
                style = MaterialTheme.typography.labelLarge
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LibraryLayoutMode.entries.forEach { mode ->
                    FilterChip(
                        selected = preferences.libraryLayoutMode == mode,
                        onClick = { onLibraryLayoutChange(mode) },
                        leadingIcon = {
                            Icon(
                                imageVector = libraryLayoutIcon(mode),
                                contentDescription = null,
                                modifier = Modifier.size(16.dp)
                            )
                        },
                        label = { Text(mode.labelPt, maxLines = 1) },
                        modifier = Modifier.testTag("library_mode_${mode.name}")
                    )
                }
            }
            Text(
                text = preferences.libraryLayoutMode.descriptionPt,
                style = MaterialTheme.typography.labelSmall,
                color = theme.onSurfaceVariant
            )

            Text(
                text = "Livros por coluna (Modo Grade / Estante)",
                style = MaterialTheme.typography.labelLarge
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(0, 1, 2, 3, 4, 5).forEach { cols ->
                    val label = if (cols == 0) "Auto" else if (cols == 1) "1 col" else "$cols cols"
                    FilterChip(
                        selected = preferences.libraryGridColumns == cols,
                        onClick = { onLibraryGridColumnsChange(cols) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("home_columns_chip_$cols")
                    )
                }
            }

            Text("Seções Visíveis", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = preferences.showHeroOnHome,
                    onClick = { onToggleShowHeroOnHome(!preferences.showHeroOnHome) },
                    label = { Text("Continuar Lendo") }
                )
                FilterChip(
                    selected = preferences.showHomeStatsBar,
                    onClick = { onToggleShowHomeStatsBar(!preferences.showHomeStatsBar) },
                    label = { Text("Painel Resumo") }
                )
                FilterChip(
                    selected = preferences.showHomeSearchBar,
                    onClick = { onToggleShowHomeSearchBar(!preferences.showHomeSearchBar) },
                    label = { Text("Busca") }
                )
                FilterChip(
                    selected = preferences.showHomeFilterChips,
                    onClick = { onToggleShowHomeFilterChips(!preferences.showHomeFilterChips) },
                    label = { Text("Coleções") }
                )
                FilterChip(
                    selected = preferences.showProgressOnCovers,
                    onClick = { onToggleShowProgressOnCovers(!preferences.showProgressOnCovers) },
                    label = { Text("Progresso nas Capas") }
                )
            }

            Text("Ordem das Seções na Página Inicial", style = MaterialTheme.typography.labelLarge)
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                preferences.homeSectionOrder.forEachIndexed { idx, section ->
                    Surface(
                        color = theme.background.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, theme.glassBorder),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${idx + 1}. ${section.labelPt}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = theme.onSurface
                            )
                            Row {
                                IconButton(
                                    onClick = { onMoveHomeSection(section, -1) },
                                    enabled = idx > 0,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.ArrowUpward,
                                        contentDescription = "Mover ${section.labelPt} para cima",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                IconButton(
                                    onClick = { onMoveHomeSection(section, 1) },
                                    enabled = idx < preferences.homeSectionOrder.lastIndex,
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        Icons.Rounded.ArrowDownward,
                                        contentDescription = "Mover ${section.labelPt} para baixo",
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Text(
                text = "Toque em qualquer livro abaixo para editar capa, cor, título ou coleção.",
                style = MaterialTheme.typography.labelSmall,
                color = theme.onSurfaceVariant
            )
        }
    }
}

@Composable
fun LibraryHeroForMode(
    mode: LibraryLayoutMode,
    book: BookEntity,
    onResume: () -> Unit
) {
    val theme = LocalReaderTheme.current
    val pct = safeProgressPercent(book.progressPercent)

    when (mode) {
        LibraryLayoutMode.MINIMAL_INDEX,
        LibraryLayoutMode.ZEN_PAPER,
        LibraryLayoutMode.COMPACT -> {
            Surface(
                onClick = onResume,
                color = theme.glassSurface,
                shape = RoundedCornerShape(18.dp),
                border = BorderStroke(1.dp, theme.glassBorder),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("hero_continue_reading_card")
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BookCoverArt(
                        book = book,
                        compact = true,
                        showTitleOverlay = false,
                        cornerRadiusDp = 10,
                        modifier = Modifier
                            .width(52.dp)
                            .height(74.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "CONTINUAR LENDO • $pct%",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                            color = theme.primary
                        )
                        Text(
                            text = book.title,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = if (mode == LibraryLayoutMode.ZEN_PAPER) FontFamily.Serif else MaterialTheme.typography.titleMedium.fontFamily,
                                fontWeight = FontWeight.Bold
                            ),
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
                        SleekBookProgressBar(
                            progress = safeProgressFraction(book.progressPercent),
                            color = theme.primary,
                            trackColor = theme.outline.copy(alpha = 0.25f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                        )
                    }
                    Surface(
                        color = theme.primary,
                        shape = CircleShape,
                        modifier = Modifier.size(42.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = "Retomar leitura",
                                tint = theme.onPrimary
                            )
                        }
                    }
                }
            }
        }

        LibraryLayoutMode.NEON_CYBER,
        LibraryLayoutMode.ARCHIVAL_LEDGER -> {
            Card(
                onClick = onResume,
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = theme.glassSurfaceStrong),
                border = BorderStroke(1.5.dp, theme.primary),
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(16.dp, RoundedCornerShape(16.dp), spotColor = theme.glowPrimary)
                    .testTag("hero_continue_reading_card")
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    BookCoverArt(
                        book = book,
                        showTitleOverlay = false,
                        cornerRadiusDp = 10,
                        modifier = Modifier
                            .width(72.dp)
                            .height(104.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = ">> SESSÃO ATIVA [${book.format}] • $pct%",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold
                            ),
                            color = theme.primary
                        )
                        Text(
                            text = book.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = theme.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${book.author} • Cap. ${book.currentChapterIndex + 1} de ${book.totalChapters}",
                            style = MaterialTheme.typography.bodySmall,
                            color = theme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        SleekBookProgressBar(
                            progress = safeProgressFraction(book.progressPercent),
                            color = theme.primary,
                            trackColor = theme.outline.copy(alpha = 0.28f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                        )
                    }
                }
            }
        }

        else -> {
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
    }
}

@Composable
fun LibraryStatsForMode(
    mode: LibraryLayoutMode,
    books: List<BookEntity>
) {
    val theme = LocalReaderTheme.current
    val inProgress = books.count { it.progressPercent in 0.01..0.99 }
    val completed = books.count { it.progressPercent >= 0.99 }
    val webCount = books.count { !it.sourceUrl.isNullOrBlank() }

    val corner = when (mode) {
        LibraryLayoutMode.NEON_CYBER, LibraryLayoutMode.ARCHIVAL_LEDGER -> 10.dp
        LibraryLayoutMode.ZEN_PAPER, LibraryLayoutMode.MINIMAL_INDEX -> 14.dp
        else -> 18.dp
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        HomeStatChip(
            label = "Total",
            value = "${books.size}",
            corner = corner,
            highlight = mode == LibraryLayoutMode.NEON_CYBER,
            modifier = Modifier.weight(1f)
        )
        HomeStatChip(
            label = "Lendo",
            value = "$inProgress",
            corner = corner,
            highlight = false,
            modifier = Modifier.weight(1f)
        )
        HomeStatChip(
            label = if (webCount > 0) "Links/Fics" else "Concluídos",
            value = "${if (webCount > 0) webCount else completed}",
            corner = corner,
            highlight = false,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun HomeStatChip(
    label: String,
    value: String,
    corner: androidx.compose.ui.unit.Dp,
    highlight: Boolean,
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current
    Surface(
        color = theme.glassSurface,
        shape = RoundedCornerShape(corner),
        border = BorderStroke(1.dp, if (highlight) theme.primary else theme.glassBorder),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = theme.primary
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
fun LibrarySearchForMode(
    mode: LibraryLayoutMode,
    searchQuery: String,
    onSearchChange: (String) -> Unit
) {
    val theme = LocalReaderTheme.current
    val corner = when (mode) {
        LibraryLayoutMode.NEON_CYBER, LibraryLayoutMode.ARCHIVAL_LEDGER -> 10.dp
        LibraryLayoutMode.CAROUSEL_SHOWCASE, LibraryLayoutMode.MEDIA_CARDS -> 26.dp
        else -> 18.dp
    }
    OutlinedTextField(
        value = searchQuery,
        onValueChange = onSearchChange,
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
        shape = RoundedCornerShape(corner),
        colors = OutlinedTextFieldDefaults.colors(
            focusedContainerColor = theme.glassSurfaceStrong,
            unfocusedContainerColor = theme.glassSurface,
            focusedBorderColor = theme.primary,
            unfocusedBorderColor = if (mode == LibraryLayoutMode.NEON_CYBER) theme.primary.copy(alpha = 0.55f) else theme.glassBorder
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("library_search_input")
    )
}

@Composable
fun LibraryFilterChipsForMode(
    mode: LibraryLayoutMode,
    collectionTags: List<String>,
    selectedCollection: String,
    onSelectCollection: (String) -> Unit
) {
    val theme = LocalReaderTheme.current
    val corner = when (mode) {
        LibraryLayoutMode.NEON_CYBER, LibraryLayoutMode.ARCHIVAL_LEDGER -> 8.dp
        else -> 14.dp
    }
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
                onClick = { onSelectCollection(tag) },
                shape = RoundedCornerShape(corner),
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
