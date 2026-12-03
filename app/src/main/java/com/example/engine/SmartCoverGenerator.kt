package com.example.engine

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File
import java.io.FileOutputStream
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class SmartCoverGenerator(private val context: Context) {

    enum class CoverStyle {
        AURORA_ORB,
        BOTANICAL_ARC,
        GEOMETRIC_GRID,
        CLASSICAL_FRAME,
        CONSTELLATION
    }

    private data class CoverPalette(
        val bgTop: Int,
        val bgBottom: Int,
        val accent: Int,
        val accentSoft: Int,
        val textPrimary: Int,
        val textSecondary: Int,
        val hexString: String
    )

    private val palettes = listOf(
        CoverPalette(
            bgTop = Color.rgb(16, 26, 48),
            bgBottom = Color.rgb(34, 52, 92),
            accent = Color.rgb(56, 189, 248),
            accentSoft = Color.rgb(14, 116, 144),
            textPrimary = Color.WHITE,
            textSecondary = Color.rgb(203, 213, 225),
            hexString = "#1B2A4A"
        ),
        CoverPalette(
            bgTop = Color.rgb(24, 48, 40),
            bgBottom = Color.rgb(15, 30, 26),
            accent = Color.rgb(52, 211, 153),
            accentSoft = Color.rgb(16, 185, 129),
            textPrimary = Color.WHITE,
            textSecondary = Color.rgb(209, 250, 229),
            hexString = "#1E3F35"
        ),
        CoverPalette(
            bgTop = Color.rgb(68, 28, 34),
            bgBottom = Color.rgb(38, 16, 24),
            accent = Color.rgb(251, 146, 60),
            accentSoft = Color.rgb(217, 119, 6),
            textPrimary = Color.WHITE,
            textSecondary = Color.rgb(254, 215, 170),
            hexString = "#5B232C"
        ),
        CoverPalette(
            bgTop = Color.rgb(44, 28, 72),
            bgBottom = Color.rgb(22, 16, 42),
            accent = Color.rgb(192, 132, 252),
            accentSoft = Color.rgb(139, 92, 246),
            textPrimary = Color.WHITE,
            textSecondary = Color.rgb(233, 213, 255),
            hexString = "#38225D"
        ),
        CoverPalette(
            bgTop = Color.rgb(28, 52, 74),
            bgBottom = Color.rgb(15, 29, 44),
            accent = Color.rgb(250, 204, 21),
            accentSoft = Color.rgb(234, 179, 8),
            textPrimary = Color.WHITE,
            textSecondary = Color.rgb(226, 232, 240),
            hexString = "#213E59"
        ),
        CoverPalette(
            bgTop = Color.rgb(66, 42, 24),
            bgBottom = Color.rgb(36, 22, 14),
            accent = Color.rgb(245, 158, 11),
            accentSoft = Color.rgb(180, 83, 9),
            textPrimary = Color.rgb(255, 251, 235),
            textSecondary = Color.rgb(253, 230, 138),
            hexString = "#4D301C"
        )
    )

    private val coversDir: File
        get() = File(context.filesDir, "covers").apply { mkdirs() }

    fun generateCover(
        bookId: String,
        title: String,
        author: String,
        format: String,
        collectionTag: String = "",
        styleSeed: Int? = null
    ): Pair<String?, String?> {
        return runCatching {
            val width = 600
            val height = 900
            val cleanTitle = title.trim().ifBlank { "Livro sem Título" }
            val cleanAuthor = author.trim().ifBlank { "Autor Desconhecido" }
            val seedBase = abs((cleanTitle + cleanAuthor + bookId).hashCode())
            val effectiveSeed = styleSeed ?: seedBase

            val palette = palettes[abs(effectiveSeed) % palettes.size]
            val styles = CoverStyle.entries
            val style = styles[abs(effectiveSeed / palettes.size + (styleSeed ?: 0)) % styles.size]

            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)

            // 1. Background linear gradient
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, width.toFloat(), height.toFloat(),
                    palette.bgTop, palette.bgBottom,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), bgPaint)

            // 2. Style-specific artwork
            when (style) {
                CoverStyle.AURORA_ORB -> drawAuroraStyle(canvas, width, height, palette)
                CoverStyle.BOTANICAL_ARC -> drawBotanicalStyle(canvas, width, height, palette)
                CoverStyle.GEOMETRIC_GRID -> drawGeometricStyle(canvas, width, height, palette)
                CoverStyle.CLASSICAL_FRAME -> drawClassicalFrameStyle(canvas, width, height, palette)
                CoverStyle.CONSTELLATION -> drawConstellationStyle(canvas, width, height, palette, effectiveSeed)
            }

            // 3. Subtle spine crease on the left edge for book realism
            val spinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = LinearGradient(
                    0f, 0f, 28f, 0f,
                    Color.argb(115, 0, 0, 0),
                    Color.TRANSPARENT,
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, 28f, height.toFloat(), spinePaint)

            val highlightLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(42, 255, 255, 255)
                strokeWidth = 2f
            }
            canvas.drawLine(22f, 0f, 22f, height.toFloat(), highlightLine)

            // 4. Top badge pill (FORMAT / TAG)
            val badgeLabel = (collectionTag.takeIf { it.isNotBlank() && !it.equals("Todos", true) }
                ?: format).uppercase().take(18)
            val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(54, Color.red(palette.accent), Color.green(palette.accent), Color.blue(palette.accent))
            }
            val pillBorder = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(175, Color.red(palette.accent), Color.green(palette.accent), Color.blue(palette.accent))
                this.style = Paint.Style.STROKE
                strokeWidth = 2f
            }
            val pillTextPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.accent
                textSize = 20f
                typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
                letterSpacing = 0.08f
            }
            val pillTextW = pillTextPaint.measureText(badgeLabel)
            val pillRect = RectF(58f, 58f, (58f + pillTextW + 34f).coerceAtMost(width - 56f), 102f)
            canvas.drawRoundRect(pillRect, 22f, 22f, pillPaint)
            canvas.drawRoundRect(pillRect, 22f, 22f, pillBorder)
            canvas.drawText(badgeLabel, pillRect.left + 17f, pillRect.top + 29f, pillTextPaint)

            // 5. Title typography (StaticLayout wrapped cleanly)
            val isClassic = style == CoverStyle.CLASSICAL_FRAME || style == CoverStyle.BOTANICAL_ARC
            val titleSize = when {
                cleanTitle.length > 75 -> 36f
                cleanTitle.length > 42 -> 44f
                cleanTitle.length > 20 -> 52f
                else -> 60f
            }
            val titlePaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.textPrimary
                textSize = titleSize
                typeface = Typeface.create(
                    if (isClassic) Typeface.SERIF else Typeface.SANS_SERIF,
                    Typeface.BOLD
                )
                setShadowLayer(8f, 0f, 3f, Color.argb(110, 0, 0, 0))
            }
            val textWidth = width - 116
            val titleLayout = StaticLayout.Builder
                .obtain(cleanTitle, 0, cleanTitle.length, titlePaint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setLineSpacing(6f, 1.05f)
                .setMaxLines(6)
                .build()

            val titleTop = when (style) {
                CoverStyle.AURORA_ORB, CoverStyle.CONSTELLATION -> 440f
                CoverStyle.GEOMETRIC_GRID -> 480f
                CoverStyle.CLASSICAL_FRAME -> 270f
                CoverStyle.BOTANICAL_ARC -> 320f
            }.coerceAtMost(height - 230f - titleLayout.height)

            canvas.save()
            canvas.translate(58f, titleTop.coerceAtLeast(150f))
            titleLayout.draw(canvas)
            canvas.restore()

            // Accent separator bar
            val dividerY = (titleTop.coerceAtLeast(150f) + titleLayout.height + 26f).coerceAtMost(height - 150f)
            val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.accent
            }
            canvas.drawRoundRect(RectF(58f, dividerY, 152f, dividerY + 6f), 3f, 3f, barPaint)

            // 6. Author typography
            val authorPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                color = palette.textSecondary
                textSize = 28f
                typeface = Typeface.create(
                    if (isClassic) Typeface.SERIF else Typeface.SANS_SERIF,
                    Typeface.NORMAL
                )
            }
            val authorLayout = StaticLayout.Builder
                .obtain(cleanAuthor, 0, cleanAuthor.length, authorPaint, textWidth)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setMaxLines(2)
                .build()
            canvas.save()
            canvas.translate(58f, (dividerY + 24f).coerceAtMost(height - 115f))
            authorLayout.draw(canvas)
            canvas.restore()

            val suffix = if (styleSeed != null) "_${abs(styleSeed) % 1000}" else ""
            val destFile = File(coversDir, "${bookId}_smart_cover${suffix}.jpg")
            FileOutputStream(destFile).use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, out)
            }
            bitmap.recycle()
            destFile.absolutePath to palette.hexString
        }.getOrDefault(null to null)
    }

    private fun drawAuroraStyle(canvas: Canvas, w: Int, h: Int, palette: CoverPalette) {
        val orb1 = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                w * 0.72f, h * 0.28f, w * 0.52f,
                intArrayOf(
                    Color.argb(145, Color.red(palette.accent), Color.green(palette.accent), Color.blue(palette.accent)),
                    Color.argb(40, Color.red(palette.accentSoft), Color.green(palette.accentSoft), Color.blue(palette.accentSoft)),
                    Color.TRANSPARENT
                ),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(w * 0.72f, h * 0.28f, w * 0.52f, orb1)

        val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(65, Color.red(palette.accent), Color.green(palette.accent), Color.blue(palette.accent))
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        canvas.drawCircle(w * 0.55f, h * 0.29f, 140f, ringPaint)
        canvas.drawCircle(w * 0.55f, h * 0.29f, 195f, ringPaint)
    }

    private fun drawBotanicalStyle(canvas: Canvas, w: Int, h: Int, palette: CoverPalette) {
        val archPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(46, Color.red(palette.accent), Color.green(palette.accent), Color.blue(palette.accent))
        }
        val archRect = RectF(78f, 130f, w - 58f, h - 80f)
        canvas.drawRoundRect(archRect, 260f, 260f, archPaint)

        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(120, Color.red(palette.accent), Color.green(palette.accent), Color.blue(palette.accent))
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
        }
        canvas.drawRoundRect(RectF(94f, 146f, w - 74f, h - 96f), 240f, 240f, strokePaint)
    }

    private fun drawGeometricStyle(canvas: Canvas, w: Int, h: Int, palette: CoverPalette) {
        val accentFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(60, Color.red(palette.accent), Color.green(palette.accent), Color.blue(palette.accent))
        }
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(45, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 2f
        }
        canvas.drawRoundRect(RectF(w * 0.45f, 95f, w - 54f, 345f), 24f, 24f, accentFill)
        canvas.drawCircle(w * 0.26f, 260f, 98f, linePaint)
        val path = Path().apply {
            moveTo(64f, 405f)
            lineTo(w - 54f, 210f)
        }
        canvas.drawPath(path, linePaint)
    }

    private fun drawClassicalFrameStyle(canvas: Canvas, w: Int, h: Int, palette: CoverPalette) {
        val outer = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(150, Color.red(palette.accent), Color.green(palette.accent), Color.blue(palette.accent))
            style = Paint.Style.STROKE
            strokeWidth = 3f
        }
        val inner = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(80, 255, 255, 255)
            style = Paint.Style.STROKE
            strokeWidth = 1.5f
        }
        canvas.drawRect(38f, 32f, w - 26f, h - 32f, outer)
        canvas.drawRect(50f, 44f, w - 38f, h - 44f, inner)
    }

    private fun drawConstellationStyle(canvas: Canvas, w: Int, h: Int, palette: CoverPalette, seed: Int) {
        val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(210, 255, 255, 255)
        }
        val linkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(85, Color.red(palette.accent), Color.green(palette.accent), Color.blue(palette.accent))
            strokeWidth = 2f
        }
        val points = (0 until 9).map { idx ->
            val angle = (seed + idx * 53) * 0.65
            val px = 90f + ((abs(cos(angle)) * (w - 160)).toFloat())
            val py = 140f + ((idx % 5) * 52f + abs(sin(angle)).toFloat() * 45f)
            px to py
        }
        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]
            canvas.drawLine(a.first, a.second, b.first, b.second, linkPaint)
        }
        points.forEachIndexed { idx, (x, y) ->
            canvas.drawCircle(x, y, if (idx % 3 == 0) 6f else 3.5f, starPaint)
        }
    }
}
