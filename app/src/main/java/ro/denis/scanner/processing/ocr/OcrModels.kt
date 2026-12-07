package ro.denis.scanner.processing.ocr

/** Axis-aligned bounding box in source bitmap pixel coordinates (top-left origin). */
data class OcrBoundingBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

/** Single recognized word paired with its pixel bounding box in reading order. */
data class OcrWord(
    val text: String,
    val boundingBox: OcrBoundingBox,
)

/** Recognized single line of text paired with its pixel bounding box and optional words. */
data class OcrTextLine(
    val text: String,
    val boundingBox: OcrBoundingBox,
    val words: List<OcrWord> = emptyList(),
)

/** Logical layout block (e.g. a column or paragraph) preserving reading order without merging columns. */
data class OcrTextBlock(
    val lines: List<OcrTextLine>,
)

/** Result of running offline OCR on a scanned page image. */
data class PageOcrResult(
    val fullText: String,
    val lines: List<OcrTextLine>,
    val imageWidthPx: Int,
    val imageHeightPx: Int,
    val blocks: List<OcrTextBlock> = if (lines.isEmpty()) emptyList() else listOf(OcrTextBlock(lines)),
)
