package ro.denis.scanner.processing.pdf

import org.junit.Assert.assertEquals
import org.junit.Test
import ro.denis.scanner.domain.model.PdfPageSize

class PdfLayoutCalculatorTest {

    @Test
    fun `A4 centers image proportionally within 18pt margins`() {
        val portrait = PdfLayoutCalculator.calculate(PdfPageSize.A4, 1500, 2000)
        assertEquals(PdfLayoutCalculator.A4_WIDTH_PT, portrait.pageWidthPt, 0.01f)
        assertEquals(PdfLayoutCalculator.A4_HEIGHT_PT, portrait.pageHeightPt, 0.01f)
        assertEquals(portrait.drawX, portrait.pageWidthPt - (portrait.drawX + portrait.drawWidth), 0.05f)
        assertEquals(portrait.drawY, portrait.pageHeightPt - (portrait.drawY + portrait.drawHeight), 0.05f)
        assertEquals(18f, portrait.drawX, 0.05f)

        val landscape = PdfLayoutCalculator.calculate(PdfPageSize.A4, 2000, 1000)
        assertEquals(18f, landscape.drawX, 0.05f)
        assertEquals(landscape.drawWidth / landscape.drawHeight, 2f, 0.01f)
    }

    @Test
    fun `Letter uses 612x792pt page box with centered fitted image`() {
        val layout = PdfLayoutCalculator.calculate(PdfPageSize.LETTER, 1200, 1600)
        assertEquals(612f, layout.pageWidthPt, 0.01f)
        assertEquals(792f, layout.pageHeightPt, 0.01f)
        assertEquals(layout.drawY, 18f, 0.05f)
        assertEquals(1200f / 1600f, layout.drawWidth / layout.drawHeight, 0.01f)
    }

    @Test
    fun `Auto matches image aspect ratio with zero margins`() {
        val portrait = PdfLayoutCalculator.calculate(PdfPageSize.AUTO, 1200, 2400)
        assertEquals(421f, portrait.pageWidthPt, 0.05f)
        assertEquals(842f, portrait.pageHeightPt, 0.05f)
        assertEquals(0f, portrait.drawX, 0.01f)
        assertEquals(0f, portrait.drawY, 0.01f)
        assertEquals(421f, portrait.drawWidth, 0.05f)
        assertEquals(842f, portrait.drawHeight, 0.05f)

        val landscape = PdfLayoutCalculator.calculate(PdfPageSize.AUTO, 2400, 1200)
        assertEquals(842f, landscape.pageWidthPt, 0.05f)
        assertEquals(421f, landscape.pageHeightPt, 0.05f)
    }
}
