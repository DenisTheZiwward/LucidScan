package ro.denis.scanner.processing.pdf

import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.PdfQuality
import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Input dimensions and metadata needed to estimate a single page's compressed PDF size. */
data class PageEstimateInput(
    val widthPx: Int,
    val heightPx: Int,
    val fileSizeBytes: Long,
    val filter: FilterType,
)

/**
 * Pure heuristic estimator for exported PDF file size before generation.
 */
object PdfSizeEstimator {
    private const val PDF_HEADER_OVERHEAD_BYTES = 1_024L
    private const val OCR_SUBSET_FONT_OVERHEAD_BYTES = 24_576L
    private const val OCR_PER_PAGE_TEXT_BYTES = 1_024L
    private const val PER_PAGE_OVERHEAD_BYTES = 2_048L
    private const val MIN_PAGE_BYTES = 8_192L

    fun estimateBytes(
        pages: List<PageEstimateInput>,
        quality: PdfQuality,
        enableOcr: Boolean = false,
    ): Long {
        if (pages.isEmpty()) return 0L

        var total = PDF_HEADER_OVERHEAD_BYTES +
            if (enableOcr) OCR_SUBSET_FONT_OVERHEAD_BYTES else 0L
        val baseBpp = when (quality) {
            PdfQuality.SMALL -> 0.115
            PdfQuality.MEDIUM -> 0.170
            PdfQuality.LARGE -> 0.240
        }
        val qualityRatio = when (quality) {
            PdfQuality.SMALL -> 0.55
            PdfQuality.MEDIUM -> 0.80
            PdfQuality.LARGE -> 1.15
        }

        pages.forEach { page ->
            val srcW = max(1, page.widthPx)
            val srcH = max(1, page.heightPx)
            val longEdge = max(srcW, srcH)
            val scale = min(1.0, quality.maxLongEdgePx.toDouble() / longEdge.toDouble())
            val targetW = max(1, (srcW * scale).roundToInt())
            val targetH = max(1, (srcH * scale).roundToInt())
            val targetPixels = targetW.toLong() * targetH.toLong()
            val sourcePixels = srcW.toLong() * srcH.toLong()

            val filterFactor = when (page.filter) {
                FilterType.BW_ENHANCED -> 0.62

                FilterType.GRAYSCALE_ENHANCED -> 0.78

                FilterType.PHOTO_PRINT -> 1.12

                FilterType.ORIGINAL,
                FilterType.COLOR_ENHANCED,
                FilterType.CLEAN_DOCUMENT,
                FilterType.TEXT_HANDWRITING,
                -> 1.0
            }

            val bppEstimate = (targetPixels * baseBpp * filterFactor).toLong()
            val pageBytes = if (page.fileSizeBytes > 0L && sourcePixels > 0L) {
                val pixelRatio = targetPixels.toDouble() / sourcePixels.toDouble()
                val sourceScaled = (page.fileSizeBytes * pixelRatio * qualityRatio).toLong()
                ((bppEstimate + sourceScaled) / 2L).coerceAtLeast(MIN_PAGE_BYTES)
            } else {
                bppEstimate.coerceAtLeast(MIN_PAGE_BYTES)
            }
            total += pageBytes + PER_PAGE_OVERHEAD_BYTES +
                if (enableOcr) OCR_PER_PAGE_TEXT_BYTES else 0L
        }
        return total
    }

    fun formatMegabytes(bytes: Long): String {
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb < 0.1) {
            String.format(Locale.getDefault(), "< %.1f MB", 0.1)
        } else {
            String.format(Locale.getDefault(), "~%.1f MB", mb)
        }
    }
}
