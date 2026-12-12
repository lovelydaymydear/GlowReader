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

    private val ALIGN_WORD_REGEX = Regex("""[\p{L}\p{N}]+(?:['’\-\u2010\u2011][\p{L}\p{N}]+)*""")

    fun isScannedPlaceholderText(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed.contains("(digitalizada ou sem camada de texto)", ignoreCase = true)) return true
        return trimmed.length < 48 && Regex("^Página\\s+\\d+\\b", RegexOption.IGNORE_CASE).containsMatchIn(trimmed)
    }

    fun needsPdfBoxCalibration(boxes: List<PdfWordBox>, chapterText: String): Boolean {
        val trimmed = chapterText.trim()
        if (trimmed.isEmpty() || isScannedPlaceholderText(trimmed)) return false
        if (boxes.isEmpty()) return true
        if (boxes.any { !it.calibrated }) return true

        val allExpectedWords = ALIGN_WORD_REGEX.findAll(trimmed).toList()
        if (allExpectedWords.size < 3) return false
        if (boxes.size < (allExpectedWords.size * 0.78f).toInt().coerceAtLeast(2)) return true

        val sampleBoxes = if (boxes.size <= 60) boxes else {
            val step = (boxes.size / 60).coerceAtLeast(1)
            boxes.filterIndexed { idx, _ -> idx % step == 0 }.take(60)
        }
        var validCount = 0
        for (b in sampleBoxes) {
            if (b.rightNorm <= b.leftNorm || b.bottomNorm <= b.topNorm) continue
            if (b.chapterCharStart < 0 || b.chapterCharEnd > chapterText.length || b.chapterCharEnd <= b.chapterCharStart) {
                continue
            }
            val sliceNorm = normalizeForBoxAlignment(chapterText.substring(b.chapterCharStart, b.chapterCharEnd))
            val boxNorm = normalizeForBoxAlignment(b.text)
            if (boxNorm.isEmpty() || sliceNorm == boxNorm) {
                validCount++
            }
        }
        return validCount.toFloat() / sampleBoxes.size.coerceAtLeast(1) < 0.85f
    }

    fun alignOcrBoxesToChapterText(
        boxes: List<PdfWordBox>,
        chapterText: String
    ): List<PdfWordBox> {
        if (boxes.isEmpty() || chapterText.isEmpty()) return emptyList()
        val rawAlignMatches = ALIGN_WORD_REGEX.findAll(chapterText).toList()
        if (rawAlignMatches.isEmpty()) return alignWordBoxesToCleanedText(boxes, chapterText)

        val tokenNorms = rawAlignMatches.map { normalizeForBoxAlignment(it.value) }
        var tokenCursor = 0
        var lastMatchedTokenIdx = -1
        var lastMatchedNorm = ""
        val aligned = ArrayList<PdfWordBox>(boxes.size)

        for (box in boxes) {
            val boxNorm = normalizeForBoxAlignment(box.text)
            if (boxNorm.isEmpty()) continue

            // Continuation piece of a line-break hyphenated word (e.g. "estraté-" + "gias" -> "estratégias").
            val nextTokenMatchesExactly = tokenCursor <= rawAlignMatches.lastIndex && tokenNorms[tokenCursor] == boxNorm
            if (lastMatchedTokenIdx >= 0 &&
                !nextTokenMatchesExactly &&
                boxNorm.length >= 2 &&
                lastMatchedNorm.length > boxNorm.length &&
                lastMatchedNorm.endsWith(boxNorm)
            ) {
                val range = rawAlignMatches[lastMatchedTokenIdx].range
                aligned.add(
                    box.copy(
                        chapterCharStart = range.first,
                        chapterCharEnd = (range.last + 1).coerceAtMost(chapterText.length)
                    )
                )
                continue
            }

            var matchedIdx = -1
            val maxLook = minOf(tokenCursor + 6, rawAlignMatches.lastIndex)
            for (probe in tokenCursor..maxLook) {
                val tNorm = tokenNorms[probe]
                if (tNorm == boxNorm ||
                    (boxNorm.length >= 3 && (tNorm.startsWith(boxNorm) || boxNorm.startsWith(tNorm)))
                ) {
                    matchedIdx = probe
                    break
                }
            }
            if (matchedIdx < 0 && tokenCursor <= maxLook) {
                for (probe in tokenCursor..maxLook) {
                    val tNorm = tokenNorms[probe]
                    if (boxNorm.length >= 4 && tNorm.length >= 4 && (tNorm.contains(boxNorm) || boxNorm.contains(tNorm))) {
                        matchedIdx = probe
                        break
                    }
                }
            }

            if (matchedIdx >= 0) {
                val range = rawAlignMatches[matchedIdx].range
                aligned.add(
                    box.copy(
                        chapterCharStart = range.first,
                        chapterCharEnd = (range.last + 1).coerceAtMost(chapterText.length)
                    )
                )
                lastMatchedTokenIdx = matchedIdx
                lastMatchedNorm = tokenNorms[matchedIdx]
                tokenCursor = matchedIdx + 1
            } else if (box.chapterCharStart in 0 until chapterText.length) {
                val safeEnd = box.chapterCharEnd.coerceIn(box.chapterCharStart + 1, chapterText.length)
                aligned.add(
                    box.copy(
                        chapterCharStart = box.chapterCharStart,
                        chapterCharEnd = safeEnd
                    )
                )
            }
        }
        return aligned
    }

    private fun normalizeForBoxAlignment(raw: String): String {
        val decomposed = java.text.Normalizer.normalize(raw, java.text.Normalizer.Form.NFD)
        val sb = StringBuilder(decomposed.length)
        for (ch in decomposed) {
            if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt() && ch.isLetterOrDigit()) {
                sb.append(ch.lowercaseChar())
            }
        }
        return sb.toString()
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
