package ro.denis.scanner.processing.pdf

import org.junit.Assert.assertTrue
import org.junit.Test
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.PdfQuality

class PdfSizeEstimatorTest {

    @Test
    fun `estimated size scales monotonically across presets and stays in low MB for 5 Medium pages`() {
        val fiveColorPages = List(5) {
            PageEstimateInput(
                widthPx = 3000,
                heightPx = 4000,
                fileSizeBytes = 1_600_000L,
                filter = FilterType.ORIGINAL,
            )
        }

        val small = PdfSizeEstimator.estimateBytes(fiveColorPages, PdfQuality.SMALL)
        val medium = PdfSizeEstimator.estimateBytes(fiveColorPages, PdfQuality.MEDIUM)
        val large = PdfSizeEstimator.estimateBytes(fiveColorPages, PdfQuality.LARGE)

        assertTrue(small < medium)
        assertTrue(medium < large)

        val oneMb = 1024L * 1024L
        assertTrue("Expected 5 Medium pages between 0.5 MB and 4.0 MB, got $medium", medium in (oneMb / 2)..(4 * oneMb))
    }

    @Test
    fun `black and white pages estimate smaller than color pages`() {
        val colorPage = listOf(PageEstimateInput(2000, 3000, 0L, FilterType.COLOR_ENHANCED))
        val bwPage = listOf(PageEstimateInput(2000, 3000, 0L, FilterType.BW_ENHANCED))

        assertTrue(
            PdfSizeEstimator.estimateBytes(bwPage, PdfQuality.MEDIUM) <
                PdfSizeEstimator.estimateBytes(colorPage, PdfQuality.MEDIUM),
        )
    }
}
