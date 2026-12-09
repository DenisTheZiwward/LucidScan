package ro.denis.scanner.processing.pdf

import ro.denis.scanner.domain.model.PdfPageSize
import kotlin.math.max

/** Placement box (in PDF points, 1/72 inch) for an image on a PDF page. */
data class PdfPageLayout(
    val pageWidthPt: Float,
    val pageHeightPt: Float,
    val drawX: Float,
    val drawY: Float,
    val drawWidth: Float,
    val drawHeight: Float,
)

/**
 * Computes Original (exact 200 DPI physical image dimensions, zero margins), A4, and US Letter
 * page boxes in PDF points (`72 pt = 1 inch`).
 */
object PdfLayoutCalculator {
    const val A4_WIDTH_PT = 595f
    const val A4_HEIGHT_PT = 842f
    const val LETTER_WIDTH_PT = 612f
    const val LETTER_HEIGHT_PT = 792f
    const val STANDARD_MARGIN_PT = 18f
    const val ORIGINAL_DPI = 200f
    const val PDF_POINTS_PER_INCH = 72f

    fun calculate(
        pageSize: PdfPageSize,
        imageWidthPx: Int,
        imageHeightPx: Int,
        sourceDpi: Float? = null,
    ): PdfPageLayout {
        val imgW = max(1, imageWidthPx).toFloat()
        val imgH = max(1, imageHeightPx).toFloat()

        return when (pageSize) {
            PdfPageSize.ORIGINAL -> {
                val dpi = sourceDpi?.takeIf { it > 0f } ?: ORIGINAL_DPI
                val pointsPerPixel = PDF_POINTS_PER_INCH / dpi
                val pageW = (imgW * pointsPerPixel).coerceAtLeast(1f)
                val pageH = (imgH * pointsPerPixel).coerceAtLeast(1f)
                PdfPageLayout(
                    pageWidthPt = pageW,
                    pageHeightPt = pageH,
                    drawX = 0f,
                    drawY = 0f,
                    drawWidth = pageW,
                    drawHeight = pageH,
                )
            }

            PdfPageSize.A4 -> fitCentered(
                pageWidthPt = A4_WIDTH_PT,
                pageHeightPt = A4_HEIGHT_PT,
                marginPt = STANDARD_MARGIN_PT,
                imgWidth = imgW,
                imgHeight = imgH,
            )

            PdfPageSize.LETTER -> fitCentered(
                pageWidthPt = LETTER_WIDTH_PT,
                pageHeightPt = LETTER_HEIGHT_PT,
                marginPt = STANDARD_MARGIN_PT,
                imgWidth = imgW,
                imgHeight = imgH,
            )
        }
    }

    private fun fitCentered(
        pageWidthPt: Float,
        pageHeightPt: Float,
        marginPt: Float,
        imgWidth: Float,
        imgHeight: Float,
    ): PdfPageLayout {
        val availW = (pageWidthPt - 2f * marginPt).coerceAtLeast(1f)
        val availH = (pageHeightPt - 2f * marginPt).coerceAtLeast(1f)
        val scale = minOf(availW / imgWidth, availH / imgHeight)
        val drawW = imgWidth * scale
        val drawH = imgHeight * scale
        val drawX = (pageWidthPt - drawW) * 0.5f
        val drawY = (pageHeightPt - drawH) * 0.5f
        return PdfPageLayout(
            pageWidthPt = pageWidthPt,
            pageHeightPt = pageHeightPt,
            drawX = drawX,
            drawY = drawY,
            drawWidth = drawW,
            drawHeight = drawH,
        )
    }
}
