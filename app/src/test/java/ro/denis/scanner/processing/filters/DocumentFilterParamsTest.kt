package ro.denis.scanner.processing.filters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.denis.scanner.domain.model.FilterType

class DocumentFilterParamsTest {

    @Test
    fun `sauvolaWindowSize is always odd, proportional up to 4096px, and clamped 25_115`() {
        val dims = listOf(400, 1200, 2480, 3500, 4096)
        val windows = dims.map { dim ->
            val w = DocumentFilterParams.sauvolaWindowSize(dim)
            assertTrue("Expected odd window for $dim, got $w", w % 2 == 1)
            assertTrue("Expected $w in 25..115", w in 25..115)
            w
        }
        assertTrue(windows[1] < windows[2])
        assertTrue(windows[2] < windows[3])
        assertTrue(windows[3] <= windows[4])
    }

    @Test
    fun `bleedDilationKernel is always odd and scales across resolutions`() {
        val w1200 = DocumentFilterParams.bleedDilationKernel(1200)
        val w2480 = DocumentFilterParams.bleedDilationKernel(2480)
        val w4096 = DocumentFilterParams.bleedDilationKernel(4096)

        assertTrue(w1200 % 2 == 1 && w2480 % 2 == 1 && w4096 % 2 == 1)
        assertTrue(w1200 < w2480 && w2480 <= w4096)
    }

    @Test
    fun `minSpeckleAreaPx scales quadratically rather than linearly`() {
        val a1200 = DocumentFilterParams.minSpeckleAreaPx(1200)
        val a2400 = DocumentFilterParams.minSpeckleAreaPx(2400)
        val a3600 = DocumentFilterParams.minSpeckleAreaPx(3600)

        assertEquals(3, a1200)
        assertEquals(12, a2400) // 4x area for 2x edge
        assertEquals(27, a3600) // 9x area for 3x edge
    }

    @Test
    fun `sauvolaKForIntensity decreases monotonically as intensity increases`() {
        val low = DocumentFilterParams.sauvolaKForIntensity(0)
        val mid = DocumentFilterParams.sauvolaKForIntensity(60)
        val high = DocumentFilterParams.sauvolaKForIntensity(100)
        assertTrue(low > mid && mid > high)
    }

    @Test
    fun `unsharpSigma scales linearly within bounded range`() {
        assertEquals(0.8, DocumentFilterParams.unsharpSigma(400), 1e-6)
        assertEquals(4.5, DocumentFilterParams.unsharpSigma(4200), 1e-6)
    }

    @Test
    fun `computeInSampleSize subsamples tall narrow receipts using OR logic`() {
        // Width 900 is < 1800, height 6000 is >> 1800 -> must still subsample cleanly by 2!
        assertEquals(2, DocumentFilterParams.computeInSampleSize(900, 6000, 1800))
        assertEquals(1, DocumentFilterParams.computeInSampleSize(1000, 1400, 1800))
    }

    @Test
    fun `selectBinarizationMethod chooses appropriate algorithm by contrast stats`() {
        assertEquals(
            BinarizationMethod.OTSU_SAUVOLA_HYBRID,
            DocumentFilterParams.selectBinarizationMethod(paperStdDev = 6.0, contrastGap = 150.0, darkInkMedian = 30.0, intensity = 60),
        )
        assertEquals(
            BinarizationMethod.SAUVOLA_WOLF_HYBRID,
            DocumentFilterParams.selectBinarizationMethod(paperStdDev = 15.0, contrastGap = 60.0, darkInkMedian = 140.0, intensity = 60),
        )
        assertEquals(
            BinarizationMethod.SAUVOLA_STANDARD,
            DocumentFilterParams.selectBinarizationMethod(paperStdDev = 20.0, contrastGap = 120.0, darkInkMedian = 50.0, intensity = 60),
        )
    }

    @Test
    fun `preview cache key changes on filter, intensity, rotation, resolution, and version`() {
        val base = DocumentFilterParams.buildPreviewCacheKey("/a.jpg", 10L, FilterType.COLOR_ENHANCED, 60, 0, 1200, 2)
        assertNotEquals(base, DocumentFilterParams.buildPreviewCacheKey("/a.jpg", 10L, FilterType.BW_ENHANCED, 60, 0, 1200, 2))
        assertNotEquals(base, DocumentFilterParams.buildPreviewCacheKey("/a.jpg", 10L, FilterType.COLOR_ENHANCED, 75, 0, 1200, 2))
        assertNotEquals(base, DocumentFilterParams.buildPreviewCacheKey("/a.jpg", 10L, FilterType.COLOR_ENHANCED, 60, 90, 1200, 2))
        assertNotEquals(base, DocumentFilterParams.buildPreviewCacheKey("/a.jpg", 10L, FilterType.COLOR_ENHANCED, 60, 0, 220, 2))
        assertNotEquals(base, DocumentFilterParams.buildPreviewCacheKey("/a.jpg", 10L, FilterType.COLOR_ENHANCED, 60, 0, 1200, 1))
    }
}
