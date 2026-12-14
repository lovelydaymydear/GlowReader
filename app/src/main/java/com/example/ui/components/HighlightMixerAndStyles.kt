package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.CropSquare
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.FormatStrikethrough
import androidx.compose.material.icons.rounded.FormatUnderlined
import androidx.compose.material.icons.rounded.Gradient
import androidx.compose.material.icons.rounded.Label
import androidx.compose.material.icons.rounded.LinearScale
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.Waves
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.ResolvedTextDirection
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.CustomHighlightColor
import com.example.ui.theme.HighlightInkColor
import com.example.ui.theme.HighlightMarkStyle
import com.example.ui.theme.LocalReaderTheme
import com.example.ui.theme.colorToHexRgb
import com.example.ui.theme.mixHighlightColors
import com.example.ui.theme.safeProgressPercent
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

fun HighlightMarkStyle.icon(): ImageVector = when (this) {
    HighlightMarkStyle.FILL -> Icons.Rounded.Brush
    HighlightMarkStyle.NEON_GLOW -> Icons.Rounded.AutoAwesome
    HighlightMarkStyle.GRADIENT_WASH -> Icons.Rounded.Gradient
    HighlightMarkStyle.SOFT_PILL -> Icons.Rounded.Label
    HighlightMarkStyle.CALLIGRAPHY_TAPE -> Icons.Rounded.AutoFixHigh
    HighlightMarkStyle.UNDERLINE -> Icons.Rounded.FormatUnderlined
    HighlightMarkStyle.DOUBLE_UNDERLINE -> Icons.Rounded.DragHandle
    HighlightMarkStyle.DASHED_UNDERLINE -> Icons.Rounded.LinearScale
    HighlightMarkStyle.DOTTED_UNDERLINE -> Icons.Rounded.MoreHoriz
    HighlightMarkStyle.WAVY -> Icons.Rounded.Waves
    HighlightMarkStyle.OUTLINE -> Icons.Rounded.CropSquare
    HighlightMarkStyle.BRACKET_SIDE -> Icons.Rounded.Code
    HighlightMarkStyle.STRIKETHROUGH -> Icons.Rounded.FormatStrikethrough
}

data class TextLineBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

private fun isHiddenOrSpaceGlyph(ch: Char): Boolean {
    return ch.isWhitespace() ||
        ch == '\u00A0' || ch == '\u2007' || ch == '\u202F' ||
        ch == '\u200B' || ch == '\u200C' || ch == '\u200D' ||
        ch == '\uFEFF' || ch == '\u00AD'
}

internal fun adjustJustifiedSpanBounds(
    lineText: String,
    sliceStartInLine: Int,
    sliceEndInLine: Int,
    rawSliceLeft: Float,
    rawSliceRight: Float,
    rawFullLineLeft: Float,
    rawFullLineRight: Float,
    actualLineLeft: Float,
    actualLineRight: Float,
    lineHeightPx: Float,
    brokeMidWordWithHyphen: Boolean,
    isJustifiedLine: Boolean
): Pair<Float, Float> {
    if (!isJustifiedLine || lineText.isEmpty() || sliceEndInLine <= sliceStartInLine) {
        return rawSliceLeft to rawSliceRight
    }
    var firstVisible = -1
    var lastVisible = -1
    for (i in lineText.indices) {
        if (!isHiddenOrSpaceGlyph(lineText[i])) {
            if (firstVisible < 0) firstVisible = i
            lastVisible = i
        }
    }
    if (firstVisible < 0 || lastVisible <= firstVisible) {
        return rawSliceLeft to rawSliceRight
    }

    var totalGaps = 0
    var gapsBeforeStart = 0
    var gapsBeforeLastChar = 0
    val safeStart = sliceStartInLine.coerceIn(0, lineText.length - 1)
    val safeLast = (sliceEndInLine - 1).coerceIn(safeStart, lineText.length - 1)
    var inGap = false
    for (i in (firstVisible + 1)..lastVisible) {
        val isWs = isHiddenOrSpaceGlyph(lineText[i])
        if (isWs && !inGap) {
            totalGaps++
            if (i <= safeStart) gapsBeforeStart++
            if (i <= safeLast) gapsBeforeLastChar++
            inGap = true
        } else if (!isWs) {
            inGap = false
        }
    }
    if (totalGaps <= 0) {
        return rawSliceLeft to rawSliceRight
    }

    val autoHyphenEst = if (brokeMidWordWithHyphen) (lineHeightPx * 0.24f).coerceAtLeast(0f) else 0f
    val rawLineSpan = rawFullLineRight - rawFullLineLeft
    val actualLineSpan = (actualLineRight - actualLineLeft) - autoHyphenEst
    val extraGap = actualLineSpan - rawLineSpan
    val baseShift = actualLineLeft - rawFullLineLeft
    if (extraGap <= 1.5f && kotlin.math.abs(baseShift) <= 1.5f) {
        return rawSliceLeft to rawSliceRight
    }

    val perGapShift = if (extraGap > 1.5f) extraGap / totalGaps.toFloat() else 0f
    val adjLeft = (rawSliceLeft + baseShift + gapsBeforeStart * perGapShift)
        .coerceIn(actualLineLeft, actualLineRight)
    val adjRight = (rawSliceRight + baseShift + gapsBeforeLastChar * perGapShift)
        .coerceIn(adjLeft, actualLineRight)
    return adjLeft to adjRight
}

fun computeSpanLineBounds(
    layout: TextLayoutResult,
    textLength: Int,
    startOffset: Int,
    endOffset: Int,
    trimWordEdgePunctuation: Boolean = false
): List<TextLineBounds> {
    val layoutText = layout.layoutInput.text
    val effectiveLen = minOf(textLength, layoutText.length)
    if (effectiveLen <= 0 || layout.lineCount <= 0) return emptyList()
    var trimStart = startOffset.coerceIn(0, effectiveLen - 1)
    var trimEnd = endOffset.coerceIn(trimStart + 1, effectiveLen)
    while (trimStart < trimEnd && isHiddenOrSpaceGlyph(layoutText[trimStart])) {
        trimStart++
    }
    while (trimEnd > trimStart && isHiddenOrSpaceGlyph(layoutText[trimEnd - 1])) {
        trimEnd--
    }
    if (trimWordEdgePunctuation && trimEnd > trimStart) {
        var hasAlnum = false
        for (i in trimStart until trimEnd) {
            if (layoutText[i].isLetterOrDigit()) {
                hasAlnum = true
                break
            }
        }
        if (hasAlnum) {
            while (trimStart < trimEnd && !layoutText[trimStart].isLetterOrDigit()) {
                trimStart++
            }
            while (trimEnd > trimStart && !layoutText[trimEnd - 1].isLetterOrDigit()) {
                trimEnd--
            }
        }
    }
    val safeStart = trimStart
    val safeEnd = trimEnd
    if (safeEnd <= safeStart) return emptyList()

    val isJustifyConfigured = layout.layoutInput.style.textAlign == TextAlign.Justify

    return runCatching {
        val startLine = layout.getLineForOffset(safeStart).coerceIn(0, layout.lineCount - 1)
        val endLine = layout.getLineForOffset((safeEnd - 1).coerceAtLeast(safeStart))
            .coerceIn(startLine, layout.lineCount - 1)
        buildList {
            for (line in startLine..endLine) {
                val fullLineStart = layout.getLineStart(line).coerceIn(0, effectiveLen)
                val fullLineEnd = layout.getLineEnd(line, visibleEnd = true).coerceIn(fullLineStart, effectiveLen)
                val lineStart = if (line == startLine) safeStart else fullLineStart
                val lineEnd = if (line == endLine) safeEnd else fullLineEnd
                val clampedStart = lineStart.coerceIn(fullLineStart, fullLineEnd)
                val clampedEnd = lineEnd.coerceIn(clampedStart, fullLineEnd)
                if (clampedEnd <= clampedStart) continue

                var minLeft = Float.MAX_VALUE
                var maxRight = -Float.MAX_VALUE
                for (c in clampedStart until clampedEnd) {
                    if (isHiddenOrSpaceGlyph(layoutText[c])) continue
                    val box = layout.getBoundingBox(c)
                    if (box.width > 0.2f) {
                        if (box.left < minLeft) minLeft = box.left
                        if (box.right > maxRight) maxRight = box.right
                    }
                }
                if (minLeft < Float.MAX_VALUE && maxRight > minLeft) {
                    val lineTop = layout.getLineTop(line)
                    val lineBottom = layout.getLineBottom(line)
                    val isJustifiedLine = isJustifyConfigured &&
                        line < layout.lineCount - 1 &&
                        fullLineEnd < effectiveLen &&
                        layoutText[fullLineEnd] != '\n'

                    var finalLeft = minLeft
                    var finalRight = maxRight
                    if (isJustifiedLine && fullLineEnd > fullLineStart) {
                        var fullMinLeft = Float.MAX_VALUE
                        var fullMaxRight = -Float.MAX_VALUE
                        for (c in fullLineStart until fullLineEnd) {
                            if (isHiddenOrSpaceGlyph(layoutText[c])) continue
                            val box = layout.getBoundingBox(c)
                            if (box.width > 0.2f) {
                                if (box.left < fullMinLeft) fullMinLeft = box.left
                                if (box.right > fullMaxRight) fullMaxRight = box.right
                            }
                        }
                        if (fullMinLeft < Float.MAX_VALUE && fullMaxRight > fullMinLeft) {
                            val brokeMidWordWithHyphen = !isHiddenOrSpaceGlyph(layoutText[fullLineEnd - 1]) &&
                                !isHiddenOrSpaceGlyph(layoutText[fullLineEnd]) &&
                                layoutText[fullLineEnd - 1].isLetter() &&
                                layoutText[fullLineEnd].isLetter()
                            val isLtr = layout.getParagraphDirection(line) == ResolvedTextDirection.Ltr
                            val justifiedLeft = if (isLtr) {
                                minOf(layout.getLineLeft(line), fullMinLeft).coerceAtLeast(0f)
                            } else {
                                layout.getLineLeft(line)
                            }
                            val justifiedRight = maxOf(layout.getLineRight(line), layout.size.width.toFloat())
                            val adjusted = adjustJustifiedSpanBounds(
                                lineText = layoutText.subSequence(fullLineStart, fullLineEnd).toString(),
                                sliceStartInLine = clampedStart - fullLineStart,
                                sliceEndInLine = clampedEnd - fullLineStart,
                                rawSliceLeft = minLeft,
                                rawSliceRight = maxRight,
                                rawFullLineLeft = fullMinLeft,
                                rawFullLineRight = fullMaxRight,
                                actualLineLeft = justifiedLeft,
                                actualLineRight = justifiedRight,
                                lineHeightPx = (lineBottom - lineTop).coerceAtLeast(1f),
                                brokeMidWordWithHyphen = brokeMidWordWithHyphen,
                                isJustifiedLine = true
                            )
                            finalLeft = adjusted.first
                            finalRight = adjusted.second
                        }
                    }

                    add(
                        TextLineBounds(
                            left = finalLeft,
                            top = lineTop,
                            right = finalRight,
                            bottom = lineBottom
                        )
                    )
                }
            }
        }
    }.getOrDefault(emptyList())
}

fun DrawScope.drawHighlightBackgroundOrUnderline(
    boundsList: List<TextLineBounds>,
    style: HighlightMarkStyle,
    swatchColor: Color,
    fillBgColor: Color,
    isDark: Boolean,
    opacityScale: Float = 0.78f
) {
    val alphaFactor = opacityScale.coerceIn(0.25f, 1.0f)
    val corner = CornerRadius(6.dp.toPx(), 6.dp.toPx())
    val pillCorner = CornerRadius(14.dp.toPx(), 14.dp.toPx())
    val padX = 2.5.dp.toPx()
    val padY = 1.dp.toPx()
    for ((idx, b) in boundsList.withIndex()) {
        val width = (b.right - b.left).coerceAtLeast(1f)
        val height = (b.bottom - b.top).coerceAtLeast(1f)
        val boxTop = b.top + padY
        val boxHeight = (height - padY * 2f).coerceAtLeast(4f)
        when (style) {
            HighlightMarkStyle.FILL -> {
                drawRoundRect(
                    color = fillBgColor.copy(alpha = ((if (isDark) 0.78f else 0.85f) * alphaFactor).coerceIn(0.18f, 0.96f)),
                    topLeft = Offset(b.left - padX, boxTop),
                    size = Size(width + padX * 2f, boxHeight),
                    cornerRadius = corner
                )
            }
            HighlightMarkStyle.NEON_GLOW -> {
                val glowPadX = padX + 3.dp.toPx()
                val glowPadY = 2.5.dp.toPx()
                drawRoundRect(
                    color = swatchColor.copy(alpha = (0.24f * alphaFactor).coerceIn(0.08f, 0.36f)),
                    topLeft = Offset(b.left - glowPadX, b.top - glowPadY * 0.4f),
                    size = Size(width + glowPadX * 2f, height + glowPadY * 0.8f),
                    cornerRadius = CornerRadius(10.dp.toPx(), 10.dp.toPx())
                )
                drawRoundRect(
                    color = fillBgColor.copy(alpha = ((if (isDark) 0.65f else 0.74f) * alphaFactor).coerceIn(0.18f, 0.90f)),
                    topLeft = Offset(b.left - padX, boxTop),
                    size = Size(width + padX * 2f, boxHeight),
                    cornerRadius = corner
                )
                val edgeY = b.bottom - 1.6.dp.toPx()
                drawLine(
                    color = swatchColor.copy(alpha = (0.95f * alphaFactor).coerceIn(0.4f, 1f)),
                    start = Offset(b.left, edgeY),
                    end = Offset(b.right, edgeY),
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            HighlightMarkStyle.GRADIENT_WASH -> {
                val gradBrush = Brush.horizontalGradient(
                    colors = listOf(
                        swatchColor.copy(alpha = (0.14f * alphaFactor).coerceIn(0.06f, 0.28f)),
                        fillBgColor.copy(alpha = ((if (isDark) 0.78f else 0.86f) * alphaFactor).coerceIn(0.20f, 0.92f)),
                        swatchColor.copy(alpha = (0.38f * alphaFactor).coerceIn(0.12f, 0.56f))
                    ),
                    startX = b.left - padX,
                    endX = b.right + padX
                )
                drawRoundRect(
                    brush = gradBrush,
                    topLeft = Offset(b.left - padX, boxTop),
                    size = Size(width + padX * 2f, boxHeight),
                    cornerRadius = corner
                )
            }
            HighlightMarkStyle.SOFT_PILL -> {
                drawRoundRect(
                    color = swatchColor.copy(alpha = (0.22f * alphaFactor).coerceIn(0.10f, 0.36f)),
                    topLeft = Offset(b.left - padX - 1.5.dp.toPx(), boxTop),
                    size = Size(width + (padX + 1.5.dp.toPx()) * 2f, boxHeight),
                    cornerRadius = pillCorner
                )
                drawRoundRect(
                    color = swatchColor.copy(alpha = (0.72f * alphaFactor).coerceIn(0.30f, 0.92f)),
                    topLeft = Offset(b.left - padX - 1.5.dp.toPx(), boxTop),
                    size = Size(width + (padX + 1.5.dp.toPx()) * 2f, boxHeight),
                    cornerRadius = pillCorner,
                    style = Stroke(width = 1.2.dp.toPx())
                )
            }
            HighlightMarkStyle.CALLIGRAPHY_TAPE -> {
                val skewInset = 3.dp.toPx()
                val tapePath = Path().apply {
                    moveTo(b.left - padX + skewInset, boxTop)
                    lineTo(b.right + padX + skewInset, boxTop)
                    lineTo(b.right + padX - skewInset, boxTop + boxHeight)
                    lineTo(b.left - padX - skewInset, boxTop + boxHeight)
                    close()
                }
                drawPath(
                    path = tapePath,
                    color = fillBgColor.copy(alpha = ((if (isDark) 0.70f else 0.78f) * alphaFactor).coerceIn(0.20f, 0.90f))
                )
                drawLine(
                    color = swatchColor.copy(alpha = (0.65f * alphaFactor).coerceIn(0.25f, 0.90f)),
                    start = Offset(b.left - padX + skewInset, boxTop + 0.8.dp.toPx()),
                    end = Offset(b.right + padX + skewInset, boxTop + 0.8.dp.toPx()),
                    strokeWidth = 1.3.dp.toPx()
                )
            }
            HighlightMarkStyle.OUTLINE -> {
                drawRoundRect(
                    color = swatchColor.copy(alpha = ((if (isDark) 0.16f else 0.14f) * alphaFactor).coerceIn(0.05f, 0.28f)),
                    topLeft = Offset(b.left - padX, boxTop),
                    size = Size(width + padX * 2f, boxHeight),
                    cornerRadius = corner
                )
                drawRoundRect(
                    color = swatchColor,
                    topLeft = Offset(b.left - padX, boxTop),
                    size = Size(width + padX * 2f, boxHeight),
                    cornerRadius = corner,
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }
            HighlightMarkStyle.BRACKET_SIDE -> {
                drawRoundRect(
                    color = swatchColor.copy(alpha = (0.12f * alphaFactor).coerceIn(0.04f, 0.24f)),
                    topLeft = Offset(b.left - padX, boxTop),
                    size = Size(width + padX * 2f, boxHeight),
                    cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                )
                val bracketArm = 4.5.dp.toPx()
                val strokeW = 2.dp.toPx()
                if (idx == 0) {
                    val lx = b.left - padX
                    drawLine(swatchColor, Offset(lx, boxTop), Offset(lx, boxTop + boxHeight), strokeWidth = strokeW, cap = StrokeCap.Round)
                    drawLine(swatchColor, Offset(lx, boxTop), Offset(lx + bracketArm, boxTop), strokeWidth = strokeW, cap = StrokeCap.Round)
                    drawLine(swatchColor, Offset(lx, boxTop + boxHeight), Offset(lx + bracketArm, boxTop + boxHeight), strokeWidth = strokeW, cap = StrokeCap.Round)
                }
                if (idx == boundsList.lastIndex) {
                    val rx = b.right + padX
                    drawLine(swatchColor, Offset(rx, boxTop), Offset(rx, boxTop + boxHeight), strokeWidth = strokeW, cap = StrokeCap.Round)
                    drawLine(swatchColor, Offset(rx - bracketArm, boxTop), Offset(rx, boxTop), strokeWidth = strokeW, cap = StrokeCap.Round)
                    drawLine(swatchColor, Offset(rx - bracketArm, boxTop + boxHeight), Offset(rx, boxTop + boxHeight), strokeWidth = strokeW, cap = StrokeCap.Round)
                }
            }
            HighlightMarkStyle.UNDERLINE -> {
                val y = b.bottom - 2.2.dp.toPx()
                drawLine(
                    color = swatchColor.copy(alpha = (0.30f * alphaFactor).coerceIn(0.12f, 0.45f)),
                    start = Offset(b.left, y),
                    end = Offset(b.right, y),
                    strokeWidth = 5.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = swatchColor,
                    start = Offset(b.left, y),
                    end = Offset(b.right, y),
                    strokeWidth = 2.4.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
            HighlightMarkStyle.DOUBLE_UNDERLINE -> {
                val y1 = b.bottom - 4.4.dp.toPx()
                val y2 = b.bottom - 1.3.dp.toPx()
                val strokeW = 1.6.dp.toPx()
                drawLine(
                    color = swatchColor,
                    start = Offset(b.left, y1),
                    end = Offset(b.right, y1),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = swatchColor,
                    start = Offset(b.left, y2),
                    end = Offset(b.right, y2),
                    strokeWidth = strokeW,
                    cap = StrokeCap.Round
                )
            }
            HighlightMarkStyle.DASHED_UNDERLINE -> {
                val y = b.bottom - 2.2.dp.toPx()
                val dashPath = Path().apply {
                    moveTo(b.left, y)
                    lineTo(b.right, y)
                }
                drawPath(
                    path = dashPath,
                    color = swatchColor,
                    style = Stroke(
                        width = 2.2.dp.toPx(),
                        cap = StrokeCap.Round,
                        pathEffect = PathEffect.dashPathEffect(
                            intervals = floatArrayOf(7.dp.toPx(), 4.5.dp.toPx()),
                            phase = 0f
                        )
                    )
                )
            }
            HighlightMarkStyle.DOTTED_UNDERLINE -> {
                val y = b.bottom - 2.2.dp.toPx()
                val spacing = 5.2.dp.toPx()
                val radius = 1.35.dp.toPx()
                var x = b.left + radius
                while (x <= b.right - radius) {
                    drawCircle(
                        color = swatchColor,
                        radius = radius,
                        center = Offset(x, y)
                    )
                    x += spacing
                }
            }
            HighlightMarkStyle.WAVY -> {
                val baseY = b.bottom - 2.6.dp.toPx()
                val amplitude = 2.0.dp.toPx()
                val wavelength = 7.0.dp.toPx()
                val step = 1.5.dp.toPx()
                val path = Path()
                var x = b.left
                var first = true
                while (x <= b.right) {
                    val phase = ((x - b.left) / wavelength) * (2f * PI.toFloat())
                    val y = baseY + sin(phase) * amplitude
                    if (first) {
                        path.moveTo(x, y)
                        first = false
                    } else {
                        path.lineTo(x, y)
                    }
                    x += step
                }
                if (x > b.right) {
                    val phase = ((b.right - b.left) / wavelength) * (2f * PI.toFloat())
                    path.lineTo(b.right, baseY + sin(phase) * amplitude)
                }
                drawPath(
                    path = path,
                    color = swatchColor,
                    style = Stroke(width = 1.9.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            HighlightMarkStyle.STRIKETHROUGH -> {
                // Drawn over text in drawHighlightForegroundOverlay
            }
        }
    }
}

fun DrawScope.drawHighlightForegroundOverlay(
    boundsList: List<TextLineBounds>,
    style: HighlightMarkStyle,
    swatchColor: Color
) {
    if (style != HighlightMarkStyle.STRIKETHROUGH) return
    val strokeW = 2.6.dp.toPx()
    val haloW = 5.0.dp.toPx()
    val padX = 1.5.dp.toPx()
    for (b in boundsList) {
        val y = b.top + (b.bottom - b.top) * 0.53f
        val startX = (b.left - padX).coerceAtLeast(0f)
        val endX = (b.right + padX).coerceAtLeast(startX + 2f)
        drawLine(
            color = swatchColor.copy(alpha = 0.28f),
            start = Offset(startX, y),
            end = Offset(endX, y),
            strokeWidth = haloW,
            cap = StrokeCap.Round
        )
        drawLine(
            color = swatchColor.copy(alpha = 0.98f),
            start = Offset(startX, y),
            end = Offset(endX, y),
            strokeWidth = strokeW,
            cap = StrokeCap.Round
        )
    }
}

private data class MixerPigment(val name: String, val color: Color)

private val creativePigments = listOf(
    MixerPigment("Ciano Neon", Color(0xFF00E5FF)),
    MixerPigment("Magenta", Color(0xFFFF2CF7)),
    MixerPigment("Ouro Solar", Color(0xFFFFD60A)),
    MixerPigment("Menta Viva", Color(0xFF00F5A0)),
    MixerPigment("Rosa Choque", Color(0xFFFF3D7F)),
    MixerPigment("Violeta", Color(0xFFB967FF)),
    MixerPigment("Ouro Rosé", Color(0xFFF497AD)),
    MixerPigment("Pêssego", Color(0xFFFFB088)),
    MixerPigment("Lilás Pastel", Color(0xFFD0A3FF)),
    MixerPigment("Matchá", Color(0xFF8BE070)),
    MixerPigment("Lima Neon", Color(0xFFB8FF2C)),
    MixerPigment("Tangerina", Color(0xFFFF7A00)),
    MixerPigment("Azul Elétrico", Color(0xFF3B82FF)),
    MixerPigment("Rubi", Color(0xFFFF334B)),
    MixerPigment("Branco Luz", Color(0xFFFFFFFF)),
    MixerPigment("Carvão", Color(0xFF1F2937))
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HighlightColorAndMixerCard(
    defaultStyle: HighlightMarkStyle,
    highlightOpacity: Float = 0.78f,
    customColors: List<CustomHighlightColor>,
    onDefaultStyleChange: (HighlightMarkStyle) -> Unit,
    onHighlightOpacityChange: (Float) -> Unit = {},
    onAddCustomColor: (name: String, hex: String) -> Unit,
    onRemoveCustomColor: (id: String) -> Unit
) {
    val theme = LocalReaderTheme.current
    var pigmentAIndex by remember { mutableIntStateOf(0) } // Ciano Neon
    var pigmentBIndex by remember { mutableIntStateOf(4) } // Rosa Choque
    var mixFraction by remember { mutableFloatStateOf(0.5f) }
    var vibrancy by remember { mutableFloatStateOf(1.12f) }
    var customName by remember { mutableStateOf("") }

    val pigmentA = creativePigments[pigmentAIndex]
    val pigmentB = creativePigments[pigmentBIndex]
    val mixedColor = remember(pigmentA, pigmentB, mixFraction, vibrancy) {
        mixHighlightColors(
            colorA = pigmentA.color,
            colorB = pigmentB.color,
            fraction = mixFraction,
            vibrancy = vibrancy
        )
    }
    val mixedHex = remember(mixedColor) { colorToHexRgb(mixedColor) }
    val suggestedName = remember(pigmentA, pigmentB, mixFraction) {
        when {
            mixFraction <= 0.15f -> pigmentA.name
            mixFraction >= 0.85f -> pigmentB.name
            else -> "${pigmentA.name.split(" ").first()} + ${pigmentB.name.split(" ").first()}"
        }
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = theme.glassSurface),
        border = BorderStroke(1.dp, theme.glassBorder),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("highlight_color_mixer_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.ColorLens, contentDescription = null, tint = theme.primary)
                Column {
                    Text("Cores Vivas, Estilos & Misturador", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Crie cores brilhantes e escolha como marcar, sublinhar ou rasurar o texto",
                        style = MaterialTheme.typography.bodySmall,
                        color = theme.onSurfaceVariant
                    )
                }
            }

            // Default Markup Style picker
            Text("Estilo estético padrão (${HighlightMarkStyle.entries.size} estilos)", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HighlightMarkStyle.entries.forEach { style ->
                    FilterChip(
                        selected = defaultStyle == style,
                        onClick = { onDefaultStyleChange(style) },
                        leadingIcon = {
                            Icon(style.icon(), contentDescription = null, modifier = Modifier.size(16.dp))
                        },
                        label = { Text(style.shortLabelPt) },
                        modifier = Modifier.testTag("default_mark_style_${style.name}")
                    )
                }
            }

            // Highlight Transparency / Intensity slider
            Text(
                text = "Intensidade & Transparência (${safeProgressPercent(highlightOpacity)}%)",
                style = MaterialTheme.typography.labelLarge
            )
            Slider(
                value = highlightOpacity,
                onValueChange = onHighlightOpacityChange,
                valueRange = 0.30f..1.0f,
                modifier = Modifier.testTag("highlight_opacity_slider")
            )

            // Vivid & Pastel Preset Palette
            Text("Paleta estética (${HighlightInkColor.entries.size} cores)", style = MaterialTheme.typography.labelLarge)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HighlightInkColor.entries.forEach { ink ->
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.width(58.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .clip(CircleShape)
                                .background(ink.swatch)
                                .border(1.5.dp, Color.White.copy(alpha = 0.65f), CircleShape)
                        )
                        Spacer(modifier = Modifier.height(3.dp))
                        Text(
                            text = ink.labelPt,
                            style = MaterialTheme.typography.labelSmall,
                            color = theme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            if (customColors.isNotEmpty()) {
                Text("Suas cores misturadas (${customColors.size})", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    customColors.forEach { custom ->
                        Surface(
                            color = theme.surfaceVariant.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(14.dp),
                            border = BorderStroke(1.dp, custom.swatch.copy(alpha = 0.6f))
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 8.dp, end = 4.dp, top = 5.dp, bottom = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(18.dp)
                                        .clip(CircleShape)
                                        .background(custom.swatch)
                                        .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                                )
                                Text(
                                    text = custom.name,
                                    style = MaterialTheme.typography.labelMedium,
                                    maxLines = 1
                                )
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .clickable { onRemoveCustomColor(custom.id) }
                                        .testTag("remove_custom_color_${custom.id}"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = "Remover cor ${custom.name}",
                                        modifier = Modifier.size(14.dp),
                                        tint = theme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = theme.outline.copy(alpha = 0.25f))

            // Color Mixer Studio
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(Icons.Rounded.AutoFixHigh, contentDescription = null, tint = theme.primary, modifier = Modifier.size(18.dp))
                Text("Misturador de Cores Criativas", style = MaterialTheme.typography.titleSmall, color = theme.primary)
            }

            Text("Cor A: ${pigmentA.name}", style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                creativePigments.forEachIndexed { idx, pigment ->
                    val selected = idx == pigmentAIndex
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(pigment.color)
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) theme.onBackground else theme.outline.copy(alpha = 0.5f),
                                shape = CircleShape
                            )
                            .clickable { pigmentAIndex = idx }
                            .testTag("mixer_color_a_$idx")
                    )
                }
            }

            Text("Cor B: ${pigmentB.name}", style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                creativePigments.forEachIndexed { idx, pigment ->
                    val selected = idx == pigmentBIndex
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(pigment.color)
                            .border(
                                width = if (selected) 3.dp else 1.dp,
                                color = if (selected) theme.onBackground else theme.outline.copy(alpha = 0.5f),
                                shape = CircleShape
                            )
                            .clickable { pigmentBIndex = idx }
                            .testTag("mixer_color_b_$idx")
                    )
                }
            }

            // Live Gradient Bar + Mix Ratio Slider
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Proporção da mistura (${safeProgressPercent(mixFraction)}%)",
                    style = MaterialTheme.typography.labelLarge
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(mixedColor)
                            .border(1.5.dp, Color.White, CircleShape)
                    )
                    Text(
                        text = mixedHex,
                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                        color = theme.primary
                    )
                }
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(10.dp)
                    .clip(RoundedCornerShape(5.dp))
                    .background(Brush.horizontalGradient(listOf(pigmentA.color, mixedColor, pigmentB.color)))
            )
            Slider(
                value = mixFraction,
                onValueChange = { mixFraction = it },
                valueRange = 0f..1f,
                modifier = Modifier.testTag("mixer_ratio_slider")
            )

            Text(
                text = "Brilho & Vivacidade (${String.format("%.2fx", vibrancy)})",
                style = MaterialTheme.typography.labelLarge
            )
            Slider(
                value = vibrancy,
                onValueChange = { vibrancy = it },
                valueRange = 0.6f..1.4f,
                modifier = Modifier.testTag("mixer_vibrancy_slider")
            )

            // Live 6-style preview on reader background
            Surface(
                color = theme.background,
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, mixedColor.copy(alpha = 0.5f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Prévia nos ${HighlightMarkStyle.entries.size} estilos estéticos:",
                        style = MaterialTheme.typography.labelSmall,
                        color = theme.onSurfaceVariant
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        HighlightMarkStyle.entries.forEach { style ->
                            MixerStyleSampleWord(
                                word = style.shortLabelPt,
                                style = style,
                                swatchColor = mixedColor,
                                opacityScale = highlightOpacity,
                                isDark = theme.isDark,
                                textColor = theme.onBackground
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = customName,
                    onValueChange = { customName = it },
                    placeholder = { Text(suggestedName) },
                    label = { Text("Nome da cor") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = theme.background.copy(alpha = 0.6f),
                        unfocusedContainerColor = theme.background.copy(alpha = 0.4f)
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("mixer_color_name_input")
                )
                Button(
                    onClick = {
                        val finalName = customName.trim().ifBlank { suggestedName }
                        onAddCustomColor(finalName, mixedHex)
                        customName = ""
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.testTag("save_mixed_color_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Salvar")
                }
            }
        }
    }
}

@Composable
private fun MixerStyleSampleWord(
    word: String,
    style: HighlightMarkStyle,
    swatchColor: Color,
    opacityScale: Float,
    isDark: Boolean,
    textColor: Color
) {
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    val fillBg = remember(swatchColor, isDark) {
        if (isDark) {
            Color(
                red = (swatchColor.red * 0.42f + 0.05f).coerceIn(0f, 1f),
                green = (swatchColor.green * 0.42f + 0.05f).coerceIn(0f, 1f),
                blue = (swatchColor.blue * 0.42f + 0.05f).coerceIn(0f, 1f)
            )
        } else {
            Color(
                red = (swatchColor.red * 0.42f + 0.58f).coerceIn(0f, 1f),
                green = (swatchColor.green * 0.42f + 0.58f).coerceIn(0f, 1f),
                blue = (swatchColor.blue * 0.42f + 0.58f).coerceIn(0f, 1f)
            )
        }
    }
    val usesLightFill = style == HighlightMarkStyle.FILL ||
        style == HighlightMarkStyle.NEON_GLOW ||
        style == HighlightMarkStyle.GRADIENT_WASH ||
        style == HighlightMarkStyle.CALLIGRAPHY_TAPE
    val adjustedTextColor = if (usesLightFill && fillBg.luminance() > 0.6f && opacityScale > 0.65f) {
        Color(0xFF12151E)
    } else {
        textColor
    }

    Text(
        text = word,
        style = MaterialTheme.typography.bodyLarge.copy(fontSize = 15.sp),
        color = adjustedTextColor,
        onTextLayout = { layout = it },
        modifier = Modifier
            .padding(horizontal = 4.dp, vertical = 2.dp)
            .drawWithContent {
                val tl = layout
                val bounds = if (tl != null) computeSpanLineBounds(tl, word.length, 0, word.length) else emptyList()
                drawHighlightBackgroundOrUnderline(bounds, style, swatchColor, fillBg, isDark, opacityScale)
                drawContent()
                drawHighlightForegroundOverlay(bounds, style, swatchColor)
            }
    )
}
