package ro.denis.scanner.processing.filters

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DocumentFilterParamsTest {

    @Test
    fun `adaptiveBlockSize is always odd and clamped to 15_51`() {
        listOf(100, 400, 1200, 2400, 4000).forEach { dim ->
            val blockSize = DocumentFilterParams.adaptiveBlockSize(dim)
            assertTrue("Expected odd blockSize for $dim, got $blockSize", blockSize % 2 == 1)
            assertTrue(blockSize in 15..51)
        }
    }

    @Test
    fun `shadowEstimationScale keeps 400px previews at 1_0 and downscales 4000px scans`() {
        assertEquals(1.0, DocumentFilterParams.shadowEstimationScale(400), 1e-6)
        assertEquals(0.15, DocumentFilterParams.shadowEstimationScale(4000), 1e-6)
    }

    @Test
    fun `morphOpenKernelSize skips tiny previews and uses 3px for full scans`() {
        assertEquals(0, DocumentFilterParams.morphOpenKernelSize(400))
        assertEquals(2, DocumentFilterParams.morphOpenKernelSize(900))
        assertEquals(3, DocumentFilterParams.morphOpenKernelSize(3000))
    }

    @Test
    fun `unsharpSigma scales within bounded range`() {
        assertEquals(1.0, DocumentFilterParams.unsharpSigma(400, forBinary = false), 1e-6)
        assertEquals(3.5, DocumentFilterParams.unsharpSigma(4000, forBinary = false), 1e-6)
        assertEquals(2.5, DocumentFilterParams.unsharpSigma(4000, forBinary = true), 1e-6)
    }
}
