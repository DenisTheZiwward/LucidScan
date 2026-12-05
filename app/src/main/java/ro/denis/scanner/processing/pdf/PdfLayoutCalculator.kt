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

/** Computes A4, US Letter, and aspect-matched Auto page boxes in PDF points. */
object PdfLayoutCalculator {
    const val A4_WIDTH_PT = 595f
    const val A4_HEIGHT_PT = 842f
    const val LETTER_WIDTH_PT = 612f
    const val LETTER_HEIGHT_PT = 792f
    const val STANDARD_MARGIN_PT = 18f
    const val AUTO_LONG_EDGE_PT = 842f

    fun calculate(
        pageSize: PdfPageSize,
        imageWidthPx: Int,
        imageHeightPx: Int,
    ): PdfPageLayout {
        val imgW = max(1, imageWidthPx).toFloat()
        val imgH = max(1, imageHeightPx).toFloat()

        return when (pageSize) {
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

            PdfPageSize.AUTO -> {
                val (pageW, pageH) = if (imgW >= imgH) {
                    AUTO_LONG_EDGE_PT to (AUTO_LONG_EDGE_PT * (imgH / imgW))
                } else {
                    (AUTO_LONG_EDGE_PT * (imgW / imgH)) to AUTO_LONG_EDGE_PT
                }
                PdfPageLayout(
                    pageWidthPt = pageW,
                    pageHeightPt = pageH,
                    drawX = 0f,
                    drawY = 0f,
                    drawWidth = pageW,
                    drawHeight = pageH,
                )
            }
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
