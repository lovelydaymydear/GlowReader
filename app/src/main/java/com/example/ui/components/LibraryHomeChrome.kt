package com.example.ui.components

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
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.MenuBook
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Album
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.Done
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.Menu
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import com.example.data.local.BookEntity
import com.example.data.local.HomeSectionType
import com.example.data.local.LibraryLayoutMode
import com.example.data.local.ReaderPreferences
import com.example.ui.screens.BookCoverArt
import com.example.ui.screens.SleekBookProgressBar
import com.example.ui.theme.AppBrandIconStyle
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.safeProgressFraction
import com.example.ui.theme.safeProgressPercent
import com.example.ui.theme.scaledIconSize
import kotlin.math.roundToInt

@Composable
fun GlowReaderBrandIcon(
    style: AppBrandIconStyle,
    sizeDp: Dp = 38.dp,
    glowEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current
    val corner = (sizeDp * 0.34f).coerceAtLeast(8.dp)
    val shadowElev = if (glowEnabled) 9.dp else 2.dp

    when (style) {
        AppBrandIconStyle.AURA_DUO -> {
            Box(
                modifier = modifier
                    .size(sizeDp)
                    .shadow(shadowElev, RoundedCornerShape(corner), spotColor = theme.glowPrimary)
                    .clip(RoundedCornerShape(corner))
                    .background(Brush.linearGradient(listOf(theme.glowPrimary, theme.glowSecondary))),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoStories,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .size(sizeDp * 0.50f)
                        .offset(y = sizeDp * 0.08f)
                )
                Icon(
                    imageVector = Icons.Rounded.Headphones,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier
                        .size(sizeDp * 0.39f)
                        .offset(y = (-sizeDp * 0.13f))
                )
            }
        }

        AppBrandIconStyle.ORBIT_HALO -> {
            Box(
                modifier = modifier
                    .size(sizeDp)
                    .shadow(shadowElev, CircleShape, spotColor = theme.glowPrimary)
                    .clip(CircleShape)
                    .background(Brush.radialGradient(listOf(theme.primaryContainer, theme.surfaceVariant)))
                    .border(1.5.dp, Brush.linearGradient(listOf(theme.glowPrimary, theme.glowSecondary)), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize().padding(sizeDp * 0.14f)) {
                    drawArc(
                        brush = Brush.sweepGradient(listOf(theme.glowPrimary, theme.glowSecondary, theme.glowPrimary)),
                        startAngle = -35f,
                        sweepAngle = 250f,
                        useCenter = false,
                        style = Stroke(width = size.minDimension * 0.09f, cap = StrokeCap.Round)
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.AutoStories,
                    contentDescription = null,
                    tint = theme.onPrimaryContainer,
                    modifier = Modifier.size(sizeDp * 0.46f)
                )
            }
        }

        AppBrandIconStyle.EDITORIAL_MONOGRAM -> {
            Box(
                modifier = modifier
                    .size(sizeDp)
                    .shadow(shadowElev, RoundedCornerShape(corner * 0.72f), spotColor = theme.glowPrimary)
                    .clip(RoundedCornerShape(corner * 0.72f))
                    .background(theme.surfaceVariant)
                    .border(1.4.dp, theme.primary.copy(alpha = 0.75f), RoundedCornerShape(corner * 0.72f)),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "GR",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Black
                    ),
                    color = theme.primary,
                    maxLines = 1
                )
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = sizeDp * 0.16f)
                        .width((sizeDp * 0.16f).coerceAtLeast(5.dp))
                        .height((sizeDp * 0.28f).coerceAtLeast(9.dp))
                        .clip(RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp))
                        .background(theme.secondary)
                )
            }
        }

        AppBrandIconStyle.NEON_PRISM -> {
            val shape = CutCornerShape(corner * 0.75f)
            Box(
                modifier = modifier
                    .size(sizeDp)
                    .shadow(shadowElev, shape, spotColor = theme.glowPrimary)
                    .clip(shape)
                    .background(Brush.linearGradient(listOf(Color(0xFF0A1020), theme.surfaceVariant)))
                    .border(1.5.dp, Brush.linearGradient(listOf(theme.glowPrimary, theme.glowSecondary)), shape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.GraphicEq,
                    contentDescription = null,
                    tint = theme.glowPrimary,
                    modifier = Modifier.size(sizeDp * 0.56f)
                )
            }
        }

        AppBrandIconStyle.GLASS_FROST -> {
            Box(
                modifier = modifier
                    .size(sizeDp)
                    .shadow(shadowElev, RoundedCornerShape(corner), spotColor = theme.glowSecondary)
                    .clip(RoundedCornerShape(corner))
                    .background(
                        Brush.verticalGradient(
                            listOf(theme.primary.copy(alpha = 0.34f), theme.secondary.copy(alpha = 0.24f))
                        )
                    )
                    .border(1.2.dp, Color.White.copy(alpha = 0.42f), RoundedCornerShape(corner)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.MenuBook,
                    contentDescription = null,
                    tint = theme.onSurface,
                    modifier = Modifier.size(sizeDp * 0.52f)
                )
            }
        }

        AppBrandIconStyle.MINIMAL_INK -> {
            Box(
                modifier = modifier
                    .size(sizeDp)
                    .clip(RoundedCornerShape(corner))
                    .background(theme.onBackground)
                    .border(1.dp, theme.outline.copy(alpha = 0.45f), RoundedCornerShape(corner)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoStories,
                    contentDescription = null,
                    tint = theme.background,
                    modifier = Modifier.size(sizeDp * 0.52f)
                )
            }
        }

        AppBrandIconStyle.VINYL_STAGE -> {
            Box(
                modifier = modifier
                    .size(sizeDp)
                    .shadow(shadowElev, CircleShape, spotColor = theme.glowPrimary)
                    .clip(CircleShape)
                    .background(Brush.sweepGradient(listOf(theme.primary, theme.secondary, theme.primaryContainer, theme.primary))),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(sizeDp * 0.68f)
                        .clip(CircleShape)
                        .background(theme.background),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Album,
                        contentDescription = null,
                        tint = theme.primary,
                        modifier = Modifier.size(sizeDp * 0.54f)
                    )
                }
            }
        }

        AppBrandIconStyle.AURORA_CREST -> {
            Box(
                modifier = modifier
                    .size(sizeDp)
                    .shadow(shadowElev, RoundedCornerShape(corner), spotColor = theme.glowSecondary)
                    .clip(RoundedCornerShape(corner))
                    .background(theme.surface)
                    .border(1.2.dp, theme.primary.copy(alpha = 0.65f), RoundedCornerShape(corner)),
                contentAlignment = Alignment.Center
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    drawLine(
                        brush = Brush.linearGradient(listOf(theme.glowPrimary, theme.glowSecondary)),
                        start = Offset(0f, size.height),
                        end = Offset(size.width, 0f),
                        strokeWidth = size.minDimension * 0.16f
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = theme.onSurface,
                    modifier = Modifier.size(sizeDp * 0.50f)
                )
            }
        }
    }
}

@Composable
fun LibraryHomeHeaderBar(
    preferences: ReaderPreferences,
    booksCount: Int,
    isBooksLoaded: Boolean = true,
    activeColumns: Int,
    isEditMode: Boolean,
    isSelectionMode: Boolean = false,
    hasWebOrFicBooks: Boolean,
    isCheckingUpdates: Boolean,
    isSignedIn: Boolean,
    onOpenLayoutPicker: () -> Unit,
    onToggleEditMode: () -> Unit,
    onToggleSelectionMode: () -> Unit = {},
    onOpenAppMenu: () -> Unit = {},
    onImportClick: () -> Unit = {},
    onCheckAllFicsUpdates: () -> Unit,
    onRequestSignIn: () -> Unit,
    onOpenAccountSheet: () -> Unit = onRequestSignIn
) {
    val theme = LocalReaderTheme.current
    val mode = preferences.libraryLayoutMode
    val displayTitle = preferences.homeTitle.ifBlank { "GlowReader" }
    val colsSuffix = if (preferences.libraryGridColumns in 1..5) " • ${activeColumns} col" else ""

    val isEditorial = mode == LibraryLayoutMode.SPLIT_FEATURE
    val isCyber = mode == LibraryLayoutMode.NEON_CYBER

    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val useSingleRowHeader = maxWidth >= 560.dp

            val brandIcon: @Composable () -> Unit = {
                GlowReaderBrandIcon(
                    style = preferences.appBrandIconStyle,
                    sizeDp = scaledIconSize(38.dp).coerceIn(34.dp, 50.dp),
                    glowEnabled = isCyber || preferences.readerLayoutStyle != com.example.data.local.ReaderLayoutStyle.STUDIO_MINIMAL
                )
            }

            val titleEyebrowAndText: @Composable () -> Unit = {
                if (isEditorial) {
                    Text(
                        text = "EDIÇÃO EM DESTAQUE",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = theme.primary,
                        maxLines = 1
                    )
                }
                Text(
                    text = displayTitle,
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontFamily = if (isEditorial) FontFamily.Serif else MaterialTheme.typography.headlineSmall.fontFamily
                    ),
                    color = theme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val subtitleText = if (!isBooksLoaded && booksCount == 0) {
                "${mode.labelPt}$colsSuffix"
            } else {
                "$booksCount ${if (booksCount == 1) "título" else "títulos"} • ${mode.labelPt}$colsSuffix"
            }

            val appMenuButton: @Composable () -> Unit = {
                Surface(
                    onClick = onOpenAppMenu,
                    color = theme.glassSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, theme.glassBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("open_app_menu_btn")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Menu,
                        contentDescription = "Abrir menu de navegação",
                        tint = theme.onSurface,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(scaledIconSize(20.dp))
                    )
                }
            }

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
                    onClick = onToggleSelectionMode,
                    color = if (isSelectionMode) theme.primary else theme.glassSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, if (isSelectionMode) theme.primary else theme.glassBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("home_select_mode_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Checklist,
                        contentDescription = if (isSelectionMode) "Sair da seleção múltipla" else "Selecionar vários livros",
                        tint = if (isSelectionMode) theme.onPrimary else theme.onSurface,
                        modifier = Modifier
                            .padding(8.dp)
                            .size(scaledIconSize(19.dp))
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
                    onClick = { if (isSignedIn) onOpenAccountSheet() else onRequestSignIn() },
                    color = if (isSignedIn) theme.primaryContainer.copy(alpha = 0.85f) else theme.glassSurface,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, theme.glassBorder),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .testTag("connect_google_pill")
                ) {
                    Icon(
                        imageVector = if (isSignedIn) Icons.Rounded.CloudDone else Icons.Rounded.CloudQueue,
                        contentDescription = if (isSignedIn) "Perfil e nuvem Google" else "Conectar Google",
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
                        brandIcon()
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
                        appMenuButton()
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
                            brandIcon()
                            Column {
                                titleEyebrowAndText()
                            }
                        }
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            appMenuButton()
                            importButton()
                        }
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
        if (isEditorial) {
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
        LibraryLayoutMode.NEON_CYBER -> {
            Card(
                onClick = onResume,
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = theme.glassSurfaceStrong),
                border = BorderStroke(
                    width = 1.6.dp,
                    brush = Brush.linearGradient(listOf(theme.glowPrimary, theme.glowSecondary))
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(16.dp, RoundedCornerShape(20.dp), spotColor = theme.glowPrimary)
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
                        cornerRadiusDp = 12,
                        modifier = Modifier
                            .width(72.dp)
                            .height(104.dp)
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Brush.linearGradient(listOf(theme.glowPrimary, theme.glowSecondary)))
                            )
                            Text(
                                text = "Continuar lendo • $pct%",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = theme.primary
                            )
                        }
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
        LibraryLayoutMode.NEON_CYBER -> 14.dp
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
        LibraryLayoutMode.NEON_CYBER -> 14.dp
        LibraryLayoutMode.CAROUSEL_SHOWCASE -> 26.dp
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
    onSelectCollection: (String) -> Unit,
    onCreateFolderClick: () -> Unit = {}
) {
    val theme = LocalReaderTheme.current
    val corner = when (mode) {
        LibraryLayoutMode.NEON_CYBER -> 12.dp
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
        FilterChip(
            selected = false,
            onClick = onCreateFolderClick,
            shape = RoundedCornerShape(corner),
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.CreateNewFolder,
                    contentDescription = null,
                    tint = theme.primary,
                    modifier = Modifier.size(16.dp)
                )
            },
            colors = FilterChipDefaults.filterChipColors(
                containerColor = theme.primary.copy(alpha = 0.08f),
                labelColor = theme.primary
            ),
            border = FilterChipDefaults.filterChipBorder(
                enabled = true,
                selected = false,
                borderColor = theme.primary.copy(alpha = 0.35f)
            ),
            label = { Text("Nova pasta") },
            modifier = Modifier.testTag("create_folder_chip")
        )
    }
}
