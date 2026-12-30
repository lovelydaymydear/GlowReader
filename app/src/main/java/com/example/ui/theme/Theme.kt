package com.example.ui.theme

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.local.ReaderLayoutStyle

@Immutable
data class ResolvedReaderTheme(
    val mode: ReaderThemeMode,
    val accentOption: AccentColorOption,
    val displayName: String,
    val description: String,
    val isDark: Boolean,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val onBackground: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val primary: Color,
    val onPrimary: Color,
    val primaryContainer: Color,
    val onPrimaryContainer: Color,
    val secondary: Color,
    val outline: Color,
    val segmentHighlight: Color,
    val wordHighlightBg: Color,
    val wordHighlightText: Color,
    val glowPrimary: Color,
    val glowSecondary: Color,
    val glassSurface: Color,
    val glassSurfaceStrong: Color,
    val glassBorder: Color
)

fun resolveReaderTheme(
    themeMode: ReaderThemeMode,
    accentOption: AccentColorOption = AccentColorOption.THEME_DEFAULT,
    bookCoverColorHex: String? = null
): ResolvedReaderTheme {
    val coverPalette = if (themeMode.isBookCoverDynamic) {
        deriveBookCoverPalette(themeMode, bookCoverColorHex)
    } else null

    val baseBackground = coverPalette?.background ?: themeMode.background
    val baseSurface = coverPalette?.surface ?: themeMode.surface
    val baseSurfaceVariant = coverPalette?.surfaceVariant ?: themeMode.surfaceVariant
    val baseOnBackground = coverPalette?.onBackground ?: themeMode.onBackground
    val baseOnSurface = coverPalette?.onSurface ?: themeMode.onSurface
    val baseOnSurfaceVariant = coverPalette?.onSurfaceVariant ?: themeMode.onSurfaceVariant
    val basePrimary = coverPalette?.primary ?: themeMode.primary
    val baseOnPrimary = coverPalette?.onPrimary ?: themeMode.onPrimary
    val basePrimaryContainer = coverPalette?.primaryContainer ?: themeMode.primaryContainer
    val baseOnPrimaryContainer = coverPalette?.onPrimaryContainer ?: themeMode.onPrimaryContainer
    val baseSecondary = coverPalette?.secondary ?: themeMode.secondary
    val baseOutline = coverPalette?.outline ?: themeMode.outline
    val baseSegmentHighlight = coverPalette?.segmentHighlight ?: themeMode.segmentHighlight
    val baseWordHighlightBg = coverPalette?.wordHighlightBg ?: themeMode.wordHighlightBg
    val baseWordHighlightText = coverPalette?.wordHighlightText ?: themeMode.wordHighlightText
    val baseGlowPrimary = coverPalette?.glowPrimary ?: themeMode.glowPrimary
    val baseGlowSecondary = coverPalette?.glowSecondary ?: themeMode.glowSecondary

    val coverAccents = if (accentOption == AccentColorOption.BOOK_COVER) {
        deriveBookCoverAccents(bookCoverColorHex, themeMode.isDark)
    } else null

    val primary = coverAccents?.first ?: accentOption.primaryOverride ?: basePrimary
    val secondary = coverAccents?.second ?: accentOption.secondaryOverride ?: baseSecondary
    val glowPrimary = coverAccents?.first ?: accentOption.primaryOverride ?: baseGlowPrimary
    val glowSecondary = coverAccents?.second ?: accentOption.secondaryOverride ?: baseGlowSecondary

    val onPrimary = if (accentOption == AccentColorOption.THEME_DEFAULT) {
        baseOnPrimary
    } else {
        if (primary.luminance() > 0.48f) Color(0xFF0A0E18) else Color(0xFFFFFFFF)
    }

    val primaryContainer = if (accentOption == AccentColorOption.THEME_DEFAULT) {
        basePrimaryContainer
    } else {
        if (themeMode.isDark) {
            Color(
                red = (primary.red * 0.34f + baseSurface.red * 0.66f).coerceIn(0f, 1f),
                green = (primary.green * 0.34f + baseSurface.green * 0.66f).coerceIn(0f, 1f),
                blue = (primary.blue * 0.34f + baseSurface.blue * 0.66f).coerceIn(0f, 1f)
            )
        } else {
            Color(
                red = (primary.red * 0.22f + 0.78f).coerceIn(0f, 1f),
                green = (primary.green * 0.22f + 0.78f).coerceIn(0f, 1f),
                blue = (primary.blue * 0.22f + 0.78f).coerceIn(0f, 1f)
            )
        }
    }

    val onPrimaryContainer = if (accentOption == AccentColorOption.THEME_DEFAULT) {
        baseOnPrimaryContainer
    } else {
        if (themeMode.isDark) Color(0xFFF6FAFF) else Color(0xFF141824)
    }

    val glassSurface = baseSurface.copy(alpha = if (themeMode.isDark) 0.72f else 0.78f)
    val glassSurfaceStrong = baseSurface.copy(alpha = if (themeMode.isDark) 0.86f else 0.88f)
    val glassBorder = glowPrimary.copy(alpha = if (themeMode.isDark) 0.36f else 0.28f)

    return ResolvedReaderTheme(
        mode = themeMode,
        accentOption = accentOption,
        displayName = themeMode.displayName,
        description = themeMode.description,
        isDark = themeMode.isDark,
        background = baseBackground,
        surface = baseSurface,
        surfaceVariant = baseSurfaceVariant,
        onBackground = baseOnBackground,
        onSurface = baseOnSurface,
        onSurfaceVariant = baseOnSurfaceVariant,
        primary = primary,
        onPrimary = onPrimary,
        primaryContainer = primaryContainer,
        onPrimaryContainer = onPrimaryContainer,
        secondary = secondary,
        outline = baseOutline,
        segmentHighlight = if (accentOption == AccentColorOption.THEME_DEFAULT) {
            baseSegmentHighlight
        } else {
            primary.copy(alpha = if (themeMode.isDark) 0.22f else 0.16f)
        },
        wordHighlightBg = if (accentOption == AccentColorOption.THEME_DEFAULT) {
            baseWordHighlightBg
        } else {
            primary
        },
        wordHighlightText = if (accentOption == AccentColorOption.THEME_DEFAULT) {
            baseWordHighlightText
        } else {
            onPrimary
        },
        glowPrimary = glowPrimary,
        glowSecondary = glowSecondary,
        glassSurface = glassSurface,
        glassSurfaceStrong = glassSurfaceStrong,
        glassBorder = glassBorder
    )
}

val LocalReaderTheme = staticCompositionLocalOf {
    resolveReaderTheme(ReaderThemeMode.AURORA_GLOW)
}

val LocalUiIconScale = staticCompositionLocalOf { 1.0f }

@Composable
fun scaledIconSize(base: Dp): Dp = base * LocalUiIconScale.current.safeFiniteCoerced(1.0f, 0.75f, 1.45f)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(10.dp),
    small = RoundedCornerShape(14.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(30.dp)
)

@Composable
fun LuminaLeitorTheme(
    themeMode: ReaderThemeMode = ReaderThemeMode.AURORA_GLOW,
    accentOption: AccentColorOption = AccentColorOption.THEME_DEFAULT,
    layoutStyle: ReaderLayoutStyle = ReaderLayoutStyle.GLOW_GLASS,
    tabPositionOverride: AppTabPosition = AppTabPosition.AUTO_BY_LAYOUT,
    iconPackOverride: AppIconPack = AppIconPack.AUTO_BY_LAYOUT,
    playerStyleOverride: PlayerVisualStyle = PlayerVisualStyle.AUTO_BY_LAYOUT,
    uiFontOption: UiFontOption = UiFontOption.SYSTEM_DEFAULT,
    uiFontScale: Float = 1.0f,
    uiIconScale: Float = 1.0f,
    activeBookCoverHex: String? = null,
    content: @Composable () -> Unit
) {
    val resolved = remember(themeMode, accentOption, activeBookCoverHex) {
        resolveReaderTheme(themeMode, accentOption, activeBookCoverHex)
    }
    val layoutProfile = remember(layoutStyle, tabPositionOverride, iconPackOverride, playerStyleOverride) {
        resolveLayoutProfile(layoutStyle, tabPositionOverride, iconPackOverride, playerStyleOverride)
    }
    val dynamicTypography = remember(uiFontOption, uiFontScale) {
        buildAppTypography(uiFontOption, uiFontScale)
    }
    val clampedIconScale = uiIconScale.safeFiniteCoerced(1.0f, 0.75f, 1.45f)

    val colorScheme = if (resolved.isDark) {
        darkColorScheme(
            primary = resolved.primary,
            onPrimary = resolved.onPrimary,
            primaryContainer = resolved.primaryContainer,
            onPrimaryContainer = resolved.onPrimaryContainer,
            secondary = resolved.secondary,
            background = resolved.background,
            onBackground = resolved.onBackground,
            surface = resolved.surface,
            onSurface = resolved.onSurface,
            surfaceVariant = resolved.surfaceVariant,
            onSurfaceVariant = resolved.onSurfaceVariant,
            outline = resolved.outline
        )
    } else {
        lightColorScheme(
            primary = resolved.primary,
            onPrimary = resolved.onPrimary,
            primaryContainer = resolved.primaryContainer,
            onPrimaryContainer = resolved.onPrimaryContainer,
            secondary = resolved.secondary,
            background = resolved.background,
            onBackground = resolved.onBackground,
            surface = resolved.surface,
            onSurface = resolved.onSurface,
            surfaceVariant = resolved.surfaceVariant,
            onSurfaceVariant = resolved.onSurfaceVariant,
            outline = resolved.outline
        )
    }

    CompositionLocalProvider(
        LocalReaderTheme provides resolved,
        LocalLayoutProfile provides layoutProfile,
        LocalUiIconScale provides clampedIconScale
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = dynamicTypography,
            shapes = AppShapes
        ) {
            CompositionLocalProvider(
                LocalContentColor provides resolved.onBackground
            ) {
                content()
            }
        }
    }
}

@Composable
fun AmbientGlowBackdrop(
    modifier: Modifier = Modifier,
    intensity: Float = 1f,
    content: @Composable BoxScope.() -> Unit
) {
    val theme = LocalReaderTheme.current
    val primaryAlpha = (if (theme.isDark) 0.24f else 0.16f) * intensity
    val secondaryAlpha = (if (theme.isDark) 0.20f else 0.14f) * intensity

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(theme.background)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w > 0f && h > 0f) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            theme.glowPrimary.copy(alpha = primaryAlpha.coerceIn(0f, 0.45f)),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.16f, h * 0.12f),
                        radius = w * 0.78f
                    ),
                    radius = w * 0.78f,
                    center = Offset(w * 0.16f, h * 0.12f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            theme.glowSecondary.copy(alpha = secondaryAlpha.coerceIn(0f, 0.45f)),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.88f, h * 0.46f),
                        radius = w * 0.85f
                    ),
                    radius = w * 0.85f,
                    center = Offset(w * 0.88f, h * 0.46f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            theme.glowPrimary.copy(alpha = (primaryAlpha * 0.65f).coerceIn(0f, 0.35f)),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.25f, h * 0.90f),
                        radius = w * 0.72f
                    ),
                    radius = w * 0.72f,
                    center = Offset(w * 0.25f, h * 0.90f)
                )
            }
        }
        content()
    }
}
