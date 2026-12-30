package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ReaderLayoutStyle
import com.example.ui.theme.AppBrandIconStyle
import com.example.ui.theme.AppIconPack
import com.example.ui.theme.AppTabPosition
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.PlayerVisualStyle
import com.example.ui.theme.resolveLayoutProfile

@Composable
fun LayoutThemePickerSection(
    selectedLayoutStyle: ReaderLayoutStyle,
    selectedTabPosition: AppTabPosition,
    selectedIconPack: AppIconPack,
    selectedBrandIconStyle: AppBrandIconStyle = AppBrandIconStyle.AURA_DUO,
    selectedPlayerStyle: PlayerVisualStyle = PlayerVisualStyle.AUTO_BY_LAYOUT,
    onSelectLayoutStyle: (ReaderLayoutStyle) -> Unit,
    onSelectTabPosition: (AppTabPosition) -> Unit,
    onSelectIconPack: (AppIconPack) -> Unit,
    onSelectBrandIconStyle: (AppBrandIconStyle) -> Unit = {},
    onSelectPlayerStyle: (PlayerVisualStyle) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val theme = LocalReaderTheme.current

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                Icons.Rounded.Layers,
                contentDescription = null,
                tint = theme.primary,
                modifier = Modifier.size(com.example.ui.theme.scaledIconSize(18.dp))
            )
            Text(
                text = "Estruturas & Layouts do App (${ReaderLayoutStyle.entries.size} modelos)",
                style = MaterialTheme.typography.labelLarge
            )
        }

        // Visual layout theme cards with miniature screen schematics
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ReaderLayoutStyle.entries.forEach { style ->
                val isSelected = selectedLayoutStyle == style
                val previewProfile = remember(style) {
                    resolveLayoutProfile(style)
                }

                Surface(
                    onClick = { onSelectLayoutStyle(style) },
                    color = if (isSelected) theme.primaryContainer.copy(alpha = 0.85f) else theme.surfaceVariant.copy(alpha = 0.58f),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(
                        width = if (isSelected) 2.2.dp else 1.dp,
                        color = if (isSelected) theme.primary else theme.glassBorder
                    ),
                    modifier = Modifier
                        .width(166.dp)
                        .testTag("layout_theme_card_${style.name}")
                ) {
                    Column(
                        modifier = Modifier.padding(11.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Mini Schematic Diagram of App Tab Position + Icons + Player
                        LayoutMiniSchematic(
                            tabPosition = previewProfile.effectiveTabPosition,
                            playerStyle = previewProfile.playerStyle,
                            tabIcon = previewProfile.appIcons.library.selected,
                            playIcon = previewProfile.playerIcons.play,
                            isSelected = isSelected
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = style.labelPt,
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                color = if (isSelected) theme.onPrimaryContainer else theme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "Selecionado",
                                    tint = theme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }

                        Text(
                            text = style.descriptionPt,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) theme.onPrimaryContainer.copy(alpha = 0.85f) else theme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        // Menu style triggered by the 3-dash ≡ button next to Import
        Text(
            text = "Estilo do Menu (3 Traços ≡)",
            style = MaterialTheme.typography.labelLarge
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppTabPosition.entries.forEach { pos ->
                FilterChip(
                    selected = selectedTabPosition == pos,
                    onClick = { onSelectTabPosition(pos) },
                    label = { Text(pos.labelPt, maxLines = 1) },
                    modifier = Modifier.testTag("tab_pos_chip_${pos.name}")
                )
            }
        }
        val activeMenuPos = if (selectedTabPosition == AppTabPosition.AUTO_BY_LAYOUT) {
            resolveLayoutProfile(selectedLayoutStyle).effectiveTabPosition
        } else {
            selectedTabPosition
        }
        Text(
            text = if (selectedTabPosition == AppTabPosition.AUTO_BY_LAYOUT) {
                "Do tema (${activeMenuPos.labelPt}): ${activeMenuPos.descriptionPt}"
            } else {
                selectedTabPosition.descriptionPt
            },
            style = MaterialTheme.typography.labelSmall,
            color = theme.onSurfaceVariant
        )

        Text(
            text = "Ícones do App & Player de Áudio (${AppIconPack.entries.size - 1} pacotes)",
            style = MaterialTheme.typography.labelLarge
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AppIconPack.entries.forEach { pack ->
                FilterChip(
                    selected = selectedIconPack == pack,
                    onClick = { onSelectIconPack(pack) },
                    label = { Text(pack.labelPt, maxLines = 1) },
                    modifier = Modifier.testTag("icon_pack_chip_${pack.name}")
                )
            }
        }

        Text(
            text = "Ícone & Marca do App (${AppBrandIconStyle.entries.size} designs)",
            style = MaterialTheme.typography.labelLarge
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            AppBrandIconStyle.entries.forEach { style ->
                val isSelected = selectedBrandIconStyle == style
                Surface(
                    onClick = { onSelectBrandIconStyle(style) },
                    color = if (isSelected) theme.primaryContainer.copy(alpha = 0.86f) else theme.surfaceVariant.copy(alpha = 0.56f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) theme.primary else theme.glassBorder
                    ),
                    modifier = Modifier
                        .width(126.dp)
                        .testTag("brand_icon_card_${style.name}")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxWidth()) {
                            GlowReaderBrandIcon(
                                style = style,
                                sizeDp = 42.dp,
                                modifier = Modifier.align(Alignment.Center)
                            )
                            if (isSelected) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "Selecionado",
                                    tint = theme.primary,
                                    modifier = Modifier
                                        .size(16.dp)
                                        .align(Alignment.TopEnd)
                                )
                            }
                        }
                        Text(
                            text = style.labelPt,
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = if (isSelected) theme.onPrimaryContainer else theme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = style.descriptionPt,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) theme.onPrimaryContainer.copy(alpha = 0.82f) else theme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }

        Text(
            text = "Modelo do Player de Áudio (${PlayerVisualStyle.concreteStyles.size} estilos modernos)",
            style = MaterialTheme.typography.labelLarge
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            PlayerVisualStyle.entries.forEach { pStyle ->
                val isSelected = selectedPlayerStyle == pStyle
                val previewStyle = if (pStyle == PlayerVisualStyle.AUTO_BY_LAYOUT) {
                    resolveLayoutProfile(selectedLayoutStyle).playerStyle
                } else {
                    pStyle
                }
                Surface(
                    onClick = { onSelectPlayerStyle(pStyle) },
                    color = if (isSelected) theme.primaryContainer.copy(alpha = 0.88f) else theme.surfaceVariant.copy(alpha = 0.56f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(
                        width = if (isSelected) 2.dp else 1.dp,
                        color = if (isSelected) theme.primary else theme.glassBorder
                    ),
                    modifier = Modifier
                        .width(148.dp)
                        .testTag("player_style_card_${pStyle.name}")
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        PlayerStyleMiniSchematic(
                            playerStyle = previewStyle,
                            isSelected = isSelected
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = pStyle.labelPt,
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = if (isSelected) theme.onPrimaryContainer else theme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            if (isSelected) {
                                Icon(
                                    Icons.Rounded.CheckCircle,
                                    contentDescription = "Selecionado",
                                    tint = theme.primary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        Text(
                            text = pStyle.descriptionPt,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isSelected) theme.onPrimaryContainer.copy(alpha = 0.82f) else theme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PlayerStyleMiniSchematic(
    playerStyle: PlayerVisualStyle,
    isSelected: Boolean
) {
    val theme = LocalReaderTheme.current
    val accent = if (isSelected) theme.primary else theme.primary.copy(alpha = 0.78f)
    val trackBg = theme.onBackground.copy(alpha = 0.16f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(theme.background.copy(alpha = 0.9f))
            .border(0.8.dp, theme.outline.copy(alpha = 0.28f), RoundedCornerShape(10.dp))
            .padding(horizontal = 6.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        when (playerStyle) {
            PlayerVisualStyle.SPLIT_MORPH -> {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(accent.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.6f)
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                }
            }

            PlayerVisualStyle.WAVEFORM_PULSE, PlayerVisualStyle.NEON_EQUALIZER -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(if (playerStyle == PlayerVisualStyle.NEON_EQUALIZER) 6.dp else 12.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val heights = listOf(6, 12, 9, 15, 7, 13, 10, 6)
                        heights.forEachIndexed { i, h ->
                            Box(
                                modifier = Modifier
                                    .width(2.5.dp)
                                    .height(h.dp)
                                    .clip(CircleShape)
                                    .background(if (i < 5) accent else trackBg)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(if (playerStyle == PlayerVisualStyle.NEON_EQUALIZER) RoundedCornerShape(5.dp) else CircleShape)
                            .background(accent)
                    )
                }
            }

            PlayerVisualStyle.VINYL_DISC -> {
                Row(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(10.dp))
                        .background(accent.copy(alpha = 0.14f))
                        .padding(horizontal = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(theme.onBackground.copy(alpha = 0.85f))
                            .border(2.dp, accent, CircleShape)
                    )
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(trackBg)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(accent)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                }
            }

            PlayerVisualStyle.DYNAMIC_ISLAND -> {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.84f)
                        .height(22.dp)
                        .clip(CircleShape)
                        .background(theme.onBackground.copy(alpha = 0.88f))
                        .border(1.dp, accent, CircleShape)
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.55f)
                                .height(2.5.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                        Box(
                            modifier = Modifier
                                .size(12.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                    }
                }
            }

            else -> {
                val shape = when (playerStyle) {
                    PlayerVisualStyle.SPOTIFY_PILL -> CircleShape
                    PlayerVisualStyle.ULTRA_MINIMAL_BAR, PlayerVisualStyle.EDITORIAL_PAPER -> RoundedCornerShape(4.dp)
                    else -> RoundedCornerShape(9.dp)
                }
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(shape)
                        .background(accent.copy(alpha = 0.14f))
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(CircleShape)
                            .background(trackBg)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(0.58f)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(accent)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(width = 24.dp, height = 5.dp)
                                .clip(CircleShape)
                                .background(trackBg)
                        )
                        Box(
                            modifier = Modifier
                                .size(13.dp)
                                .clip(CircleShape)
                                .background(accent)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LayoutMiniSchematic(
    tabPosition: AppTabPosition,
    playerStyle: PlayerVisualStyle,
    tabIcon: androidx.compose.ui.graphics.vector.ImageVector,
    playIcon: androidx.compose.ui.graphics.vector.ImageVector,
    isSelected: Boolean
) {
    val theme = LocalReaderTheme.current
    val navColor = if (isSelected) theme.primary else theme.primary.copy(alpha = 0.72f)
    val contentLineColor = theme.onBackground.copy(alpha = 0.2f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(64.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(theme.background.copy(alpha = 0.88f))
            .border(1.dp, theme.outline.copy(alpha = 0.3f), RoundedCornerShape(12.dp))
            .padding(5.dp)
    ) {
        when (tabPosition) {
            AppTabPosition.HEADER_DROPDOWN, AppTabPosition.AUTO_BY_LAYOUT -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(tabIcon, contentDescription = null, tint = navColor, modifier = Modifier.size(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Rounded.Menu, contentDescription = null, tint = navColor, modifier = Modifier.size(10.dp))
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(navColor.copy(alpha = 0.65f))
                                )
                            }
                        }
                        MiniContentAndPlayer(contentLineColor, navColor, playerStyle, playIcon)
                    }
                    // Tiny floating dropdown preview top-right
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 11.dp)
                            .width(42.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(navColor.copy(alpha = 0.28f))
                            .border(0.7.dp, navColor.copy(alpha = 0.6f), RoundedCornerShape(6.dp))
                            .padding(3.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        repeat(3) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(2.5.dp)
                                    .clip(CircleShape)
                                    .background(navColor.copy(alpha = 0.72f))
                            )
                        }
                    }
                }
            }

            AppTabPosition.SIDE_DRAWER -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Icon(Icons.Rounded.Menu, contentDescription = null, tint = navColor, modifier = Modifier.size(10.dp))
                        }
                        MiniContentAndPlayer(contentLineColor, navColor, playerStyle, playIcon)
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .width(34.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(7.dp))
                            .background(navColor.copy(alpha = 0.30f))
                            .border(0.8.dp, navColor.copy(alpha = 0.65f), RoundedCornerShape(7.dp))
                            .padding(4.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(tabIcon, contentDescription = null, tint = navColor, modifier = Modifier.size(8.dp))
                        repeat(3) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(3.dp)
                                    .clip(CircleShape)
                                    .background(navColor.copy(alpha = 0.7f))
                            )
                        }
                    }
                }
            }

            AppTabPosition.COMMAND_HUB -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Icon(tabIcon, contentDescription = null, tint = navColor, modifier = Modifier.size(9.dp))
                            Icon(Icons.Rounded.Menu, contentDescription = null, tint = navColor, modifier = Modifier.size(9.dp))
                        }
                        MiniContentAndPlayer(contentLineColor, navColor, playerStyle, playIcon)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth(0.74f)
                            .clip(RoundedCornerShape(7.dp))
                            .background(theme.background.copy(alpha = 0.92f))
                            .border(0.9.dp, navColor.copy(alpha = 0.75f), RoundedCornerShape(7.dp))
                            .padding(4.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        repeat(2) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                repeat(2) {
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(10.dp)
                                            .clip(RoundedCornerShape(3.dp))
                                            .background(navColor.copy(alpha = 0.34f))
                                    )
                                }
                            }
                        }
                    }
                }
            }

            AppTabPosition.BOTTOM_SHEET_MENU -> {
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Icon(Icons.Rounded.Menu, contentDescription = null, tint = navColor, modifier = Modifier.size(10.dp))
                        }
                        MiniContentAndPlayer(contentLineColor, navColor, playerStyle, playIcon)
                    }
                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .height(28.dp)
                            .clip(RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp))
                            .background(theme.background.copy(alpha = 0.92f))
                            .border(0.8.dp, navColor.copy(alpha = 0.7f), RoundedCornerShape(topStart = 9.dp, topEnd = 9.dp))
                            .padding(4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .width(16.dp)
                                .height(2.dp)
                                .clip(CircleShape)
                                .background(navColor.copy(alpha = 0.65f))
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            repeat(3) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(12.dp)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(navColor.copy(alpha = 0.32f))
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
private fun MiniContentAndPlayer(
    lineColor: androidx.compose.ui.graphics.Color,
    accentColor: androidx.compose.ui.graphics.Color,
    playerStyle: PlayerVisualStyle,
    playIcon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(0.75f)
                .height(3.dp)
                .clip(CircleShape)
                .background(lineColor)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(0.55f)
                .height(3.dp)
                .clip(CircleShape)
                .background(lineColor)
        )
        Spacer(modifier = Modifier.height(1.dp))
        val playerShape = when (playerStyle) {
            PlayerVisualStyle.SPOTIFY_PILL, PlayerVisualStyle.DYNAMIC_ISLAND -> CircleShape
            PlayerVisualStyle.NEON_EQUALIZER -> RoundedCornerShape(4.dp)
            else -> RoundedCornerShape(7.dp)
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(14.dp)
                .clip(playerShape)
                .background(accentColor.copy(alpha = 0.16f))
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.65f)
                    .height(2.5.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.6f))
            )
            Icon(
                imageVector = playIcon,
                contentDescription = null,
                tint = accentColor,
                modifier = Modifier.size(10.dp)
            )
        }
    }
}
