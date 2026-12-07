package ro.denis.scanner.processing.pdf

import ro.denis.scanner.processing.ocr.OcrBoundingBox
import ro.denis.scanner.processing.ocr.OcrTextLine
import ro.denis.scanner.processing.ocr.OcrWord
import kotlin.math.max

/** Placement box (bottom-left PDF point coordinates) for an invisible OCR text run. */
data class PdfTextPlacement(
    val xPt: Float,
    val baselineYPt: Float,
    val boxWidthPt: Float,
    val fontSizePt: Float,
)

/**
 * Maps top-left pixel bounding boxes emitted by OCR into bottom-left PDF user-space
 * coordinates matching the fitted image box on each page.
 */
object SearchablePdfTextMapper {

    fun mapLine(
        line: OcrTextLine,
        imageWidthPx: Int,
        imageHeightPx: Int,
        layout: PdfPageLayout,
    ): PdfTextPlacement = mapBox(
        box = line.boundingBox,
        imageWidthPx = imageWidthPx,
        imageHeightPx = imageHeightPx,
        layout = layout,
        baselineOffsetFraction = LINE_BASELINE_FRACTION,
        fontHeightFraction = LINE_FONT_HEIGHT_FRACTION,
    )

    fun mapWord(
        word: OcrWord,
        imageWidthPx: Int,
        imageHeightPx: Int,
        layout: PdfPageLayout,
    ): PdfTextPlacement = mapBox(
        box = word.boundingBox,
        imageWidthPx = imageWidthPx,
        imageHeightPx = imageHeightPx,
        layout = layout,
        baselineOffsetFraction = WORD_BASELINE_FRACTION,
        fontHeightFraction = WORD_FONT_HEIGHT_FRACTION,
    )

    fun mapBox(
        box: OcrBoundingBox,
        imageWidthPx: Int,
        imageHeightPx: Int,
        layout: PdfPageLayout,
        baselineOffsetFraction: Float = WORD_BASELINE_FRACTION,
        fontHeightFraction: Float = WORD_FONT_HEIGHT_FRACTION,
    ): PdfTextPlacement {
        val safeImgW = max(1, imageWidthPx).toFloat()
        val safeImgH = max(1, imageHeightPx).toFloat()
        val scaleX = layout.drawWidth / safeImgW
        val scaleY = layout.drawHeight / safeImgH

        val clampedLeft = box.left.coerceIn(0f, safeImgW)
        val clampedBottom = box.bottom.coerceIn(0f, safeImgH)
        val xPt = layout.drawX + clampedLeft * scaleX
        val boxWidthPt = (box.width * scaleX).coerceAtLeast(1f)
        val boxHeightPt = (box.height * scaleY).coerceAtLeast(1f)
        val bottomYPt = layout.drawY + (safeImgH - clampedBottom) * scaleY
        val baselineYPt = bottomYPt + boxHeightPt * baselineOffsetFraction
        val fontSizePt = (boxHeightPt * fontHeightFraction).coerceAtLeast(1f)

        return PdfTextPlacement(
            xPt = xPt,
            baselineYPt = baselineYPt,
            boxWidthPt = boxWidthPt,
            fontSizePt = fontSizePt,
        )
    }

    fun computeHorizontalScalingPercent(
        targetWidthPt: Float,
        naturalWidthPt: Float,
    ): Float {
        if (naturalWidthPt <= 0f || targetWidthPt <= 0f) return 100f
        return ((targetWidthPt / naturalWidthPt) * 100f).coerceIn(25f, 400f)
    }

    private const val LINE_BASELINE_FRACTION = 0.18f
    private const val LINE_FONT_HEIGHT_FRACTION = 0.85f
    private const val WORD_BASELINE_FRACTION = 0.14f
    private const val WORD_FONT_HEIGHT_FRACTION = 0.88f
}
