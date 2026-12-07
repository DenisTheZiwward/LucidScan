package ro.denis.scanner.processing.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ro.denis.scanner.domain.model.PdfPageSize
import java.io.ByteArrayOutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale

class JpegPdfWriterTest {

    @Test
    fun `writes valid 5-page PDF under Romanian locale with exact 20-byte xref entries`() {
        val originalLocale = Locale.getDefault()
        Locale.setDefault(Locale.forLanguageTag("ro-RO"))
        try {
            val out = ByteArrayOutputStream()
            val writer = JpegPdfWriter(out)
            val jpegBytes = minimalJpeg(components = 3)
            val layout = PdfLayoutCalculator.calculate(PdfPageSize.A4, 1200, 1600)

            repeat(5) {
                writer.addJpegPage(
                    jpegBytes = jpegBytes,
                    imageWidthPx = 1200,
                    imageHeightPx = 1600,
                    layout = layout,
                )
            }
            val totalBytes = writer.finish()
            val bytes = out.toByteArray()
            assertEquals(totalBytes, bytes.size.toLong())

            val pdfText = String(bytes, StandardCharsets.US_ASCII)
            assertTrue(pdfText.startsWith("%PDF-1.4\n"))
            assertTrue(pdfText.endsWith("%%EOF\n"))
            assertTrue(pdfText.contains("/Count 5"))
            assertEquals(5, Regex("/Filter /DCTDecode").findAll(pdfText).count())
            assertTrue(pdfText.contains("/MediaBox [0 0 595.00 842.00]"))
            assertTrue(pdfText.contains("/Creator (Lucid Scan) /Producer (Lucid Scan)"))
            assertTrue(pdfText.contains("/Info 18 0 R"))

            // Verify every xref offset points accurately to `<objId> 0 obj`
            val startxrefMatch = Regex("startxref\\n(\\d+)\\n%%EOF").find(pdfText)
            requireNotNull(startxrefMatch)
            val xrefOffset = startxrefMatch.groupValues[1].toInt()
            assertEquals("xref\n", pdfText.substring(xrefOffset, xrefOffset + 5))

            val xrefBlock = pdfText.substring(xrefOffset)
            val entryLines = xrefBlock.lineSequence().drop(2).take(19).toList()
            assertEquals(19, entryLines.size) // obj 0 + catalog(1) + pages(2) + 5*3 page objects + info(18)
            assertEquals("0000000000 65535 f ", entryLines[0])
            for (objId in 1..18) {
                val line = entryLines[objId]
                assertEquals(19, line.length) // + \n = strictly 20 bytes
                assertTrue(line.endsWith(" 00000 n "))
                val offset = line.substring(0, 10).toInt()
                val expectedPrefix = "$objId 0 obj\n"
                assertEquals(expectedPrefix, pdfText.substring(offset, offset + expectedPrefix.length))
            }
        } finally {
            Locale.setDefault(originalLocale)
        }
    }

    @Test
    fun `detects grayscale SOF0 marker and writes DeviceGray`() {
        val out = ByteArrayOutputStream()
        val writer = JpegPdfWriter(out)
        val grayJpeg = minimalJpeg(components = 1)
        val layout = PdfLayoutCalculator.calculate(PdfPageSize.ORIGINAL, 800, 1000)

        writer.addJpegPage(grayJpeg, 800, 1000, layout)
        writer.finish()

        val pdfText = String(out.toByteArray(), StandardCharsets.US_ASCII)
        assertTrue(pdfText.contains("/ColorSpace /DeviceGray"))
    }

    private fun minimalJpeg(components: Int): ByteArray = byteArrayOf(
        0xFF.toByte(), 0xD8.toByte(), // SOI
        0xFF.toByte(), 0xC0.toByte(), // SOF0
        0x00, 0x0B, // length
        0x08, // 8-bit precision
        0x00, 0x10, // height 16
        0x00, 0x10, // width 16
        components.toByte(),
        0x01, 0x11, 0x00,
        0xFF.toByte(), 0xD9.toByte(), // EOI
    )
}
