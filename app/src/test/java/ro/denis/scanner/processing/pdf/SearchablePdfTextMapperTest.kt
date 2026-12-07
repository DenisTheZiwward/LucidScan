package ro.denis.scanner.processing.pdf

import org.junit.Assert.assertEquals
import org.junit.Test
import ro.denis.scanner.domain.model.PdfPageSize
import ro.denis.scanner.processing.ocr.OcrBoundingBox
import ro.denis.scanner.processing.ocr.OcrTextLine
import ro.denis.scanner.processing.ocr.OcrWord

class SearchablePdfTextMapperTest {

    @Test
    fun `maps top-left OCR pixel bounding box into centered A4 PDF coordinates`() {
        val layout = PdfLayoutCalculator.calculate(PdfPageSize.A4, 1000, 2000)
        // Line covers x=[100..500], y=[0..100] at the very top of the image
        val line = OcrTextLine(
            text = "Bună dimineața, școală și țară",
            boundingBox = OcrBoundingBox(left = 100f, top = 0f, right = 500f, bottom = 100f),
        )

        val placement = SearchablePdfTextMapper.mapLine(
            line = line,
            imageWidthPx = 1000,
            imageHeightPx = 2000,
            layout = layout,
        )

        val scale = layout.drawHeight / 2000f
        assertEquals(layout.drawX + 100f * scale, placement.xPt, 0.05f)
        assertEquals(400f * scale, placement.boxWidthPt, 0.05f)
        val expectedBottomY = layout.drawY + (2000f - 100f) * scale
        val boxHeight = 100f * scale
        assertEquals(expectedBottomY + boxHeight * 0.18f, placement.baselineYPt, 0.05f)
        assertEquals(boxHeight * 0.85f, placement.fontSizePt, 0.05f)
    }

    @Test
    fun `maps individual word boxes for column-safe selection alignment`() {
        val layout = PdfLayoutCalculator.calculate(PdfPageSize.ORIGINAL, 1000, 1400)
        val leftColumnWord = OcrWord(
            text = "Ingrediente",
            boundingBox = OcrBoundingBox(left = 80f, top = 200f, right = 280f, bottom = 240f),
        )
        val rightColumnWord = OcrWord(
            text = "Ingredients",
            boundingBox = OcrBoundingBox(left = 540f, top = 200f, right = 740f, bottom = 240f),
        )

        val leftPlacement = SearchablePdfTextMapper.mapWord(leftColumnWord, 1000, 1400, layout)
        val rightPlacement = SearchablePdfTextMapper.mapWord(rightColumnWord, 1000, 1400, layout)
        val scale = layout.drawWidth / 1000f
        assertEquals(80f * scale, leftPlacement.xPt, 0.05f)
        assertEquals(540f * scale, rightPlacement.xPt, 0.05f)
        assertEquals(leftPlacement.baselineYPt, rightPlacement.baselineYPt, 0.01f)
    }

    @Test
    fun `computeHorizontalScalingPercent matches target box width and clamps extremes`() {
        assertEquals(125f, SearchablePdfTextMapper.computeHorizontalScalingPercent(125f, 100f), 0.01f)
        assertEquals(400f, SearchablePdfTextMapper.computeHorizontalScalingPercent(800f, 100f), 0.01f)
        assertEquals(25f, SearchablePdfTextMapper.computeHorizontalScalingPercent(10f, 100f), 0.01f)
        assertEquals(100f, SearchablePdfTextMapper.computeHorizontalScalingPercent(100f, 0f), 0.01f)
    }
}
