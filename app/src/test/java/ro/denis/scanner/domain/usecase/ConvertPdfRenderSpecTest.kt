package ro.denis.scanner.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.denis.scanner.domain.model.PdfPageSize
import ro.denis.scanner.processing.pdf.PdfLayoutCalculator

class ConvertPdfRenderSpecTest {

    @Test
    fun `a4 page renders at 200 dpi without cap and exports back to exact a4 points`() {
        val spec = ConvertPdfToEditableUseCase.computeRenderSpec(
            pageWidthPt = 595f,
            pageHeightPt = 842f,
        )

        assertEquals(200f, spec.effectiveDpi, 0.01f)
        assertEquals(1653, spec.widthPx)
        assertEquals(2339, spec.heightPx)

        val layout = PdfLayoutCalculator.calculate(
            pageSize = PdfPageSize.ORIGINAL,
            imageWidthPx = spec.widthPx,
            imageHeightPx = spec.heightPx,
            sourceDpi = spec.effectiveDpi,
        )
        assertEquals(595f, layout.pageWidthPt, 1.0f)
        assertEquals(842f, layout.pageHeightPt, 1.0f)
        assertEquals(0f, layout.drawX, 0.01f)
        assertEquals(0f, layout.drawY, 0.01f)
    }

    @Test
    fun `oversized pdf page caps long edge at 3500 px and scales effective dpi to preserve physical size`() {
        val sourceWidthPt = 1190f
        val sourceHeightPt = 1684f

        val spec = ConvertPdfToEditableUseCase.computeRenderSpec(
            pageWidthPt = sourceWidthPt,
            pageHeightPt = sourceHeightPt,
        )

        assertEquals(3500, spec.heightPx)
        assertTrue(spec.widthPx < 3500)
        assertTrue(spec.effectiveDpi < 200f)

        val layout = PdfLayoutCalculator.calculate(
            pageSize = PdfPageSize.ORIGINAL,
            imageWidthPx = spec.widthPx,
            imageHeightPx = spec.heightPx,
            sourceDpi = spec.effectiveDpi,
        )
        assertEquals(sourceWidthPt, layout.pageWidthPt, 1.0f)
        assertEquals(sourceHeightPt, layout.pageHeightPt, 1.0f)
    }

    @Test
    fun `narrow receipt pdf preserves narrow aspect ratio and physical size`() {
        val spec = ConvertPdfToEditableUseCase.computeRenderSpec(
            pageWidthPt = 226f,
            pageHeightPt = 900f,
        )

        assertEquals(200f, spec.effectiveDpi, 0.01f)

        val layout = PdfLayoutCalculator.calculate(
            pageSize = PdfPageSize.ORIGINAL,
            imageWidthPx = spec.widthPx,
            imageHeightPx = spec.heightPx,
            sourceDpi = spec.effectiveDpi,
        )
        assertEquals(226f, layout.pageWidthPt, 1.0f)
        assertEquals(900f, layout.pageHeightPt, 1.0f)
    }
}
