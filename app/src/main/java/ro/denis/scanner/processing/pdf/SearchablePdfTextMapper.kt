package ro.denis.scanner.processing.pdf

import ro.denis.scanner.processing.ocr.OcrTextLine
import kotlin.math.max

/** Placement box (bottom-left PDF point coordinates) for an invisible OCR text line. */
data class PdfTextPlacement(
    val xPt: Float,
    val baselineYPt: Float,
    val boxWidthPt: Float,
    val fontSizePt: Float,
)

/**
 * Maps top-left pixel bounding boxes emitted by ML Kit OCR into bottom-left PDF user-space
 * coordinates matching the fitted image box on each page.
 */
object SearchablePdfTextMapper {

    fun mapLine(
        line: OcrTextLine,
        imageWidthPx: Int,
        imageHeightPx: Int,
        layout: PdfPageLayout,
    ): PdfTextPlacement {
        val safeImgW = max(1, imageWidthPx).toFloat()
        val safeImgH = max(1, imageHeightPx).toFloat()
        val scaleX = layout.drawWidth / safeImgW
        val scaleY = layout.drawHeight / safeImgH

        val clampedLeft = line.boundingBox.left.coerceIn(0f, safeImgW)
        val clampedBottom = line.boundingBox.bottom.coerceIn(0f, safeImgH)
        val xPt = layout.drawX + clampedLeft * scaleX
        val boxWidthPt = (line.boundingBox.width * scaleX).coerceAtLeast(1f)
        val boxHeightPt = (line.boundingBox.height * scaleY).coerceAtLeast(1f)
        val bottomYPt = layout.drawY + (safeImgH - clampedBottom) * scaleY
        val baselineYPt = bottomYPt + boxHeightPt * 0.18f
        val fontSizePt = (boxHeightPt * 0.85f).coerceAtLeast(1f)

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
}
