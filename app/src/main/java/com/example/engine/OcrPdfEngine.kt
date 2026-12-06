package com.example.engine

import android.graphics.Bitmap
import com.example.data.local.PdfWordBox
import com.example.data.remote.PdfAiStructuredPage
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.Text
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.math.max

/**
 * Offline multi-language OCR engine backed by ML Kit Text Recognition.
 * Accurately recognizes Portuguese, English, Spanish, French, German, and Italian
 * with normalized per-word bounding boxes for PDF highlighting and TTS sync.
 */
object OcrPdfEngine {

    val supportedLanguages = listOf(
        "Português",
        "Inglês",
        "Espanhol",
        "Francês",
        "Alemão",
        "Italiano"
    )

    suspend fun recognizePdfPage(
        bitmap: Bitmap,
        language: String = "Português"
    ): Result<PdfAiStructuredPage> = withContext(Dispatchers.Default) {
        if (bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) {
            return@withContext Result.failure(IllegalArgumentException("Imagem da página inválida para OCR."))
        }

        runCatching {
            val visionText = recognizeBitmapAsync(bitmap)
            buildStructuredExtract(
                visionText = visionText,
                bitmapWidth = bitmap.width.toFloat().coerceAtLeast(1f),
                bitmapHeight = bitmap.height.toFloat().coerceAtLeast(1f),
                language = language
            )
        }
    }

    private suspend fun recognizeBitmapAsync(bitmap: Bitmap): Text =
        suspendCancellableCoroutine { cont ->
            val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
            val image = InputImage.fromBitmap(bitmap, 0)
            recognizer.process(image)
                .addOnSuccessListener { result ->
                    runCatching { recognizer.close() }
                    if (cont.isActive) cont.resume(result)
                }
                .addOnFailureListener { err ->
                    runCatching { recognizer.close() }
                    if (cont.isActive) cont.cancel(err)
                }
        }

    private fun buildStructuredExtract(
        visionText: Text,
        bitmapWidth: Float,
        bitmapHeight: Float,
        language: String
    ): PdfAiStructuredPage {
        val rawBlocks = visionText.textBlocks
        if (rawBlocks.isEmpty()) {
            return PdfAiStructuredPage(
                cleanText = "",
                wordBoxes = emptyList()
            )
        }

        // Order blocks intelligently: detect 2-column magazine/book spreads vs single column
        val orderedBlocks = orderBlocksInReadingFlow(rawBlocks, bitmapWidth)

        val textBuilder = StringBuilder()
        val wordBoxes = mutableListOf<PdfWordBox>()

        for (block in orderedBlocks) {
            val lines = block.lines.sortedBy { it.boundingBox?.top ?: 0 }
            if (lines.isEmpty()) continue

            if (textBuilder.isNotEmpty()) {
                textBuilder.append("\n\n")
            }

            for ((lineIdx, line) in lines.withIndex()) {
                val sortedElements = line.elements.sortedBy { it.boundingBox?.left ?: 0 }
                val endsWithHyphen = sortedElements.lastOrNull()?.text?.let {
                    it.length >= 2 && (it.endsWith("-") || it.endsWith("\u00AD"))
                } ?: false

                val nextLineFirstStartsLower = lines.getOrNull(lineIdx + 1)
                    ?.elements
                    ?.firstOrNull()
                    ?.text
                    ?.firstOrNull()
                    ?.isLowerCase() == true

                for ((elemIdx, element) in sortedElements.withIndex()) {
                    var token = element.text.trim()
                    if (token.isEmpty()) continue

                    val isLastOnLine = elemIdx == sortedElements.lastIndex
                    val shouldJoinHyphen = isLastOnLine && endsWithHyphen && nextLineFirstStartsLower
                    if (shouldJoinHyphen) {
                        token = token.dropLast(1)
                    }

                    if (textBuilder.isNotEmpty()) {
                        val lastCh = textBuilder[textBuilder.length - 1]
                        val prevJoined = lineIdx > 0 && textBuilder.length >= 1 && lastCh == '\u0000'
                        if (prevJoined) {
                            textBuilder.deleteCharAt(textBuilder.length - 1)
                        } else if (lastCh != '\n' && !token.matches(Regex("^[,.;:!?%\\)\\]]$"))) {
                            textBuilder.append(' ')
                        }
                    }

                    val charStart = textBuilder.length
                    textBuilder.append(token)
                    val charEnd = textBuilder.length

                    val rect = element.boundingBox
                    if (rect != null && charEnd > charStart) {
                        val leftNorm = (rect.left / bitmapWidth).coerceIn(0f, 1f)
                        val topNorm = (rect.top / bitmapHeight).coerceIn(0f, 1f)
                        val rightNorm = (max(rect.right, rect.left + 2) / bitmapWidth).coerceIn(leftNorm, 1f)
                        val bottomNorm = (max(rect.bottom, rect.top + 2) / bitmapHeight).coerceIn(topNorm, 1f)
                        wordBoxes.add(
                            PdfWordBox(
                                text = token,
                                leftNorm = leftNorm,
                                topNorm = topNorm,
                                rightNorm = rightNorm,
                                bottomNorm = bottomNorm,
                                chapterCharStart = charStart,
                                chapterCharEnd = charEnd
                            )
                        )
                    }

                    if (shouldJoinHyphen) {
                        // Sentinel char removed immediately before first element of next line
                        textBuilder.append('\u0000')
                    }
                }
            }
        }

        val cleaned = textBuilder.toString()
            .replace("\u0000", "")
            .replace(Regex("[ \\t]{2,}"), " ")
            .replace(Regex("\\n{3,}"), "\n\n")
            .trim()

        if (cleaned.isBlank()) {
            return PdfAiStructuredPage(cleanText = "", wordBoxes = emptyList())
        }

        // Align wordBox offsets accurately if normalization trimmed leading/collapsed spaces
        val alignedBoxes = alignWordBoxesToCleanedText(wordBoxes, cleaned)
        return PdfAiStructuredPage(
            cleanText = cleaned,
            wordBoxes = alignedBoxes
        )
    }

    private fun orderBlocksInReadingFlow(
        blocks: List<Text.TextBlock>,
        pageWidth: Float
    ): List<Text.TextBlock> {
        val withBoxes = blocks.filter { it.boundingBox != null }
        if (withBoxes.size < 2) return blocks

        val midX = pageWidth * 0.5f
        val leftBlocks = withBoxes.filter { (it.boundingBox!!.right) <= midX + pageWidth * 0.04f }
        val rightBlocks = withBoxes.filter { (it.boundingBox!!.left) >= midX - pageWidth * 0.04f }
        val spanningBlocks = withBoxes.filter {
            it.boundingBox!!.left < midX - pageWidth * 0.06f &&
                it.boundingBox!!.right > midX + pageWidth * 0.06f
        }

        // Only treat as true multi-column page if left and right clusters are well populated
        val isTwoColumn = leftBlocks.size >= 2 && rightBlocks.size >= 2 && spanningBlocks.size <= 1
        return if (isTwoColumn) {
            val topHeaders = spanningBlocks.sortedBy { it.boundingBox!!.top }
            topHeaders +
                leftBlocks.sortedBy { it.boundingBox!!.top } +
                rightBlocks.sortedBy { it.boundingBox!!.top }
        } else {
            withBoxes.sortedWith(
                compareBy<Text.TextBlock> { (it.boundingBox!!.top / 24) }
                    .thenBy { it.boundingBox!!.left }
            )
        }
    }

    private fun alignWordBoxesToCleanedText(
        boxes: List<PdfWordBox>,
        cleanedText: String
    ): List<PdfWordBox> {
        if (boxes.isEmpty()) return emptyList()
        var cursor = 0
        return boxes.map { box ->
            val maxLook = minOf(cursor + 12, cleanedText.length)
            val idx = cleanedText.indexOf(box.text, startIndex = cursor)
            if (idx in cursor..maxLook) {
                cursor = (idx + box.text.length).coerceAtMost(cleanedText.length)
                box.copy(chapterCharStart = idx, chapterCharEnd = cursor)
            } else {
                val safeStart = box.chapterCharStart.coerceIn(0, cleanedText.length)
                val safeEnd = box.chapterCharEnd.coerceIn(safeStart, cleanedText.length)
                cursor = safeEnd
                box.copy(chapterCharStart = safeStart, chapterCharEnd = safeEnd)
            }
        }
    }
}
