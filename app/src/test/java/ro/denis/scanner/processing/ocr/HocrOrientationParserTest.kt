package ro.denis.scanner.processing.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

class HocrOrientationParserTest {

    @Test
    fun `detects dominant textangle 90 180 and 270 from hOCR lines`() {
        val rotated90 = """
            <div class='ocr_page'>
              <span class='ocr_line' id='line_1' title='bbox 10 10 50 200; textangle 90'>Unu</span>
              <span class='ocr_line' id='line_2' title='bbox 60 10 100 200; textangle 90'>Doi</span>
              <span class='ocr_line' id='line_3' title='bbox 110 10 150 200'>Trei</span>
            </div>
        """.trimIndent()
        assertEquals(90, HocrOrientationParser.detectClockwiseCorrectionDegrees(rotated90))

        val upsideDown = """
            <div class='ocr_page'>
              <span class='ocr_line' id='line_1' title='bbox 10 10 200 50; textangle 180'>Text</span>
              <span class='ocr_line' id='line_2' title='bbox 10 60 200 100; textangle 180'>Invers</span>
            </div>
        """.trimIndent()
        assertEquals(180, HocrOrientationParser.detectClockwiseCorrectionDegrees(upsideDown))

        val rotated270 = """
            <span class='ocr_line' title='bbox 10 10 50 200; textangle 270'>Vertical</span>
        """.trimIndent()
        assertEquals(270, HocrOrientationParser.detectClockwiseCorrectionDegrees(rotated270))
    }

    @Test
    fun `returns zero when lines are upright or hOCR is blank`() {
        val upright = """
            <span class='ocr_line' title='bbox 10 10 200 40'>Bună ziua</span>
            <span class='ocr_line' title='bbox 10 50 200 80'>România</span>
        """.trimIndent()
        assertEquals(0, HocrOrientationParser.detectClockwiseCorrectionDegrees(upright))
        assertEquals(0, HocrOrientationParser.detectClockwiseCorrectionDegrees(""))
        assertEquals(0, HocrOrientationParser.detectClockwiseCorrectionDegrees(null))
    }
}
