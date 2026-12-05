package ro.denis.scanner.processing.ocr

/** Axis-aligned line bounding box in source bitmap pixel coordinates (top-left origin). */
data class OcrBoundingBox(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
}

/** Recognized single line of text paired with its pixel bounding box. */
data class OcrTextLine(
    val text: String,
    val boundingBox: OcrBoundingBox,
)

/** Result of running offline OCR on a scanned page image. */
data class PageOcrResult(
    val fullText: String,
    val lines: List<OcrTextLine>,
    val imageWidthPx: Int,
    val imageHeightPx: Int,
)
