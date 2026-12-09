package ro.denis.scanner.processing.filters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentFilterParamsTest {

    @Test
    fun `adaptiveBlockSize is always odd and clamped to 17_65`() {
        listOf(100, 400, 1200, 2400, 4000).forEach { dim ->
            val blockSize = DocumentFilterParams.adaptiveBlockSize(dim)
            assertTrue("Expected odd blockSize for $dim, got $blockSize", blockSize % 2 == 1)
            assertTrue(blockSize in 17..65)
        }
    }

    @Test
    fun `shadowClosingKernelSize is always odd and clamped to 9_25`() {
        listOf(100, 200, 320).forEach { dim ->
            val k = DocumentFilterParams.shadowClosingKernelSize(dim)
            assertTrue(k % 2 == 1)
            assertTrue(k in 9..25)
        }
    }

    @Test
    fun `thresholdOffsetForIntensity decreases monotonically as intensity increases`() {
        val low = DocumentFilterParams.thresholdOffsetForIntensity(0)
        val mid = DocumentFilterParams.thresholdOffsetForIntensity(60)
        val high = DocumentFilterParams.thresholdOffsetForIntensity(100)
        assertTrue(low > mid && mid > high)
    }

    @Test
    fun `unsharpSigma scales within bounded range`() {
        assertEquals(0.85, DocumentFilterParams.unsharpSigma(400), 1e-6)
        assertEquals(3.2, DocumentFilterParams.unsharpSigma(4000), 1e-6)
    }
}
