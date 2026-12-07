package ro.denis.scanner.processing.pdf

import org.junit.Assert.assertEquals
import org.junit.Test
import ro.denis.scanner.domain.model.PdfPageSize

class PdfLayoutCalculatorTest {

    @Test
    fun `Original matches image aspect ratio at 200 DPI with zero margins`() {
        // Narrow receipt scan: 600 x 2000 px at 200 DPI -> (600 * 72 / 200) x (2000 * 72 / 200) = 216 x 720 pt
        val narrow = PdfLayoutCalculator.calculate(PdfPageSize.ORIGINAL, 600, 2000)
        assertEquals(216f, narrow.pageWidthPt, 0.01f)
        assertEquals(720f, narrow.pageHeightPt, 0.01f)
        assertEquals(0f, narrow.drawX, 0.01f)
        assertEquals(0f, narrow.drawY, 0.01f)
        assertEquals(216f, narrow.drawWidth, 0.01f)
        assertEquals(720f, narrow.drawHeight, 0.01f)

        val landscape = PdfLayoutCalculator.calculate(PdfPageSize.ORIGINAL, 2000, 1000)
        assertEquals(720f, landscape.pageWidthPt, 0.01f)
        assertEquals(360f, landscape.pageHeightPt, 0.01f)
    }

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
}
