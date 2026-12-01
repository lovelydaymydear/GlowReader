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
    onSelectLayoutStyle: (ReaderLayoutStyle) -> Unit,
    onSelectTabPosition: (AppTabPosition) -> Unit,
    onSelectIconPack: (AppIconPack) -> Unit,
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
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Temas de Layout (${ReaderLayoutStyle.entries.size} estilos visuais)",
                style = MaterialTheme.typography.labelLarge
            )
        }

        // 8 visual layout theme cards with miniature screen schematics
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

        // Optional independent overrides: Tab Position & Icon/Player Pack
        Text(
            text = "Posição das Abas do App",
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

        Text(
            text = "Ícones do App & Player de Áudio",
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
            AppTabPosition.TOP_BAR -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(navColor.copy(alpha = 0.28f))
                            .padding(horizontal = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(tabIcon, contentDescription = null, tint = navColor, modifier = Modifier.size(10.dp))
                        repeat(3) {
                            Box(
                                modifier = Modifier
                                    .size(width = 16.dp, height = 4.dp)
                                    .clip(CircleShape)
                                    .background(navColor.copy(alpha = 0.5f))
                            )
                        }
                    }
                    MiniContentAndPlayer(contentLineColor, navColor, playerStyle, playIcon)
                }
            }

            AppTabPosition.SIDE_RAIL -> {
                Row(
                    modifier = Modifier.fillMaxSize(),
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .width(18.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(6.dp))
                            .background(navColor.copy(alpha = 0.28f))
                            .padding(vertical = 4.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.SpaceBetween
                    ) {
                        Icon(tabIcon, contentDescription = null, tint = navColor, modifier = Modifier.size(10.dp))
                        repeat(2) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(navColor.copy(alpha = 0.55f))
                            )
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.Bottom
                    ) {
                        MiniContentAndPlayer(contentLineColor, navColor, playerStyle, playIcon)
                    }
                }
            }

            AppTabPosition.BOTTOM_FLOATING_PILL -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    MiniContentAndPlayer(contentLineColor, navColor, playerStyle, playIcon)
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .fillMaxWidth(0.84f)
                            .height(14.dp)
                            .clip(CircleShape)
                            .background(navColor.copy(alpha = 0.30f))
                            .border(0.8.dp, navColor.copy(alpha = 0.7f), CircleShape)
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(tabIcon, contentDescription = null, tint = navColor, modifier = Modifier.size(9.dp))
                        repeat(3) {
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(navColor.copy(alpha = 0.65f))
                            )
                        }
                    }
                }
            }

            AppTabPosition.BOTTOM_BAR, AppTabPosition.AUTO_BY_LAYOUT -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.SpaceBetween
                ) {
                    MiniContentAndPlayer(contentLineColor, navColor, playerStyle, playIcon)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(14.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(navColor.copy(alpha = 0.24f))
                            .padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(tabIcon, contentDescription = null, tint = navColor, modifier = Modifier.size(9.dp))
                        repeat(3) {
                            Box(
                                modifier = Modifier
                                    .size(width = 14.dp, height = 4.dp)
                                    .clip(CircleShape)
                                    .background(navColor.copy(alpha = 0.55f))
                            )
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
            PlayerVisualStyle.FLOATING_CAPSULE -> CircleShape
            PlayerVisualStyle.CYBER_RIBBON -> RoundedCornerShape(4.dp)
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
