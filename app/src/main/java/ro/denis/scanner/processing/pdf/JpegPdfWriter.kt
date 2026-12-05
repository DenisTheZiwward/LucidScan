package ro.denis.scanner.processing.pdf

import java.io.OutputStream
import java.nio.charset.StandardCharsets
import java.util.Locale

/**
 * Pure-Kotlin streaming PDF 1.4 writer that embeds pre-compressed JPEG images directly using
 * `/DCTDecode` XObjects with exact cross-reference offsets and `Locale.US` numeric formatting.
 */
class JpegPdfWriter(
    targetStream: OutputStream,
    private val appProducer: String = DEFAULT_PRODUCER,
) {

    private val countingOut = CountingOutputStream(targetStream)
    private val offsets = mutableMapOf<Int, Long>()
    private val pageObjIds = mutableListOf<Int>()
    private var nextObjId = 3
    private var finished = false

    init {
        writeAscii("%PDF-1.4\n")
        // Standard 4-byte binary marker comment recommending binary transfer
        countingOut.write(
            byteArrayOf(
                0x25.toByte(),
                0xE2.toByte(),
                0xE3.toByte(),
                0xCF.toByte(),
                0xD3.toByte(),
                0x0A.toByte(),
            ),
        )
        // Object 1: Document Catalog
        offsets[1] = countingOut.bytesWritten
        writeAscii("1 0 obj\n<< /Type /Catalog /Pages 2 0 R >>\nendobj\n")
    }

    fun addJpegPage(
        jpegBytes: ByteArray,
        imageWidthPx: Int,
        imageHeightPx: Int,
        layout: PdfPageLayout,
    ) {
        check(!finished) { "Cannot add pages after finish() has been called" }
        require(jpegBytes.isNotEmpty()) { "JPEG stream must not be empty" }
        require(imageWidthPx > 0 && imageHeightPx > 0) { "Image dimensions must be positive" }

        val imgObjId = nextObjId++
        val contentObjId = nextObjId++
        val pageObjId = nextObjId++

        val colorSpace = if (detectJpegComponentCount(jpegBytes) == 1) {
            "/DeviceGray"
        } else {
            "/DeviceRGB"
        }

        // Image XObject
        offsets[imgObjId] = countingOut.bytesWritten
        writeAscii(
            "$imgObjId 0 obj\n" +
                "<< /Type /XObject /Subtype /Image /Width $imageWidthPx /Height $imageHeightPx " +
                "/ColorSpace $colorSpace /BitsPerComponent 8 /Filter /DCTDecode " +
                "/Length ${jpegBytes.size} >>\nstream\n",
        )
        countingOut.write(jpegBytes)
        writeAscii("\nendstream\nendobj\n")

        // Page Content Stream (white background + CTM placing image on the page box)
        val pageW = fmt(layout.pageWidthPt)
        val pageH = fmt(layout.pageHeightPt)
        val drawW = fmt(layout.drawWidth)
        val drawH = fmt(layout.drawHeight)
        val drawX = fmt(layout.drawX)
        val drawY = fmt(layout.drawY)
        val contentStream = buildString {
            append("1 1 1 rg 0 0 ").append(pageW).append(' ').append(pageH).append(" re f\n")
            append("q\n")
            append(drawW).append(" 0 0 ").append(drawH).append(' ')
                .append(drawX).append(' ').append(drawY).append(" cm\n")
            append("/Im0 Do\n")
            append("Q\n")
        }.toByteArray(StandardCharsets.US_ASCII)

        offsets[contentObjId] = countingOut.bytesWritten
        writeAscii("$contentObjId 0 obj\n<< /Length ${contentStream.size} >>\nstream\n")
        countingOut.write(contentStream)
        writeAscii("endstream\nendobj\n")

        // Page Object
        offsets[pageObjId] = countingOut.bytesWritten
        writeAscii(
            "$pageObjId 0 obj\n" +
                "<< /Type /Page /Parent 2 0 R /MediaBox [0 0 $pageW $pageH] " +
                "/Resources << /ProcSet [/PDF /ImageC /ImageB] /XObject << /Im0 $imgObjId 0 R >> >> " +
                "/Contents $contentObjId 0 R >>\nendobj\n",
        )

        pageObjIds += pageObjId
    }

    fun finish(): Long {
        check(!finished) { "finish() already called" }
        require(pageObjIds.isNotEmpty()) { "Cannot finish a PDF with zero pages" }
        finished = true

        // Object 2: Pages Tree
        offsets[2] = countingOut.bytesWritten
        val kids = pageObjIds.joinToString(separator = " ") { "$it 0 R" }
        writeAscii("2 0 obj\n<< /Type /Pages /Kids [$kids] /Count ${pageObjIds.size} >>\nendobj\n")

        // Document Info Dictionary (Creator / Producer)
        val infoObjId = nextObjId++
        val escapedProducer = escapePdfLiteralString(appProducer)
        offsets[infoObjId] = countingOut.bytesWritten
        writeAscii(
            "$infoObjId 0 obj\n" +
                "<< /Creator ($escapedProducer) /Producer ($escapedProducer) >>\n" +
                "endobj\n",
        )

        // Cross-reference table
        val xrefOffset = countingOut.bytesWritten
        writeAscii("xref\n0 $nextObjId\n")
        writeAscii("0000000000 65535 f \n")
        for (objId in 1 until nextObjId) {
            val offset = offsets[objId]
                ?: error("Missing byte offset for PDF object $objId")
            writeAscii(String.format(Locale.US, "%010d 00000 n \n", offset))
        }

        writeAscii(
            "trailer\n<< /Size $nextObjId /Root 1 0 R /Info $infoObjId 0 R >>\n" +
                "startxref\n$xrefOffset\n%%EOF\n",
        )
        countingOut.flush()
        return countingOut.bytesWritten
    }

    private fun escapePdfLiteralString(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace("(", "\\(")
            .replace(")", "\\)")

    private fun writeAscii(text: String) {
        countingOut.write(text.toByteArray(StandardCharsets.US_ASCII))
    }

    private fun fmt(value: Float): String = String.format(Locale.US, "%.2f", value)

    private fun detectJpegComponentCount(jpeg: ByteArray): Int {
        if (jpeg.size < 4 || jpeg[0] != 0xFF.toByte() || jpeg[1] != 0xD8.toByte()) return 3
        var index = 2
        while (index + 4 < jpeg.size) {
            if (jpeg[index] != 0xFF.toByte()) {
                index++
                continue
            }
            while (index < jpeg.size && jpeg[index] == 0xFF.toByte()) {
                index++
            }
            if (index >= jpeg.size) break
            val marker = jpeg[index].toInt() and 0xFF
            index++
            if (marker == 0x00 || marker == 0x01 || marker in 0xD0..0xD9) {
                continue
            }
            if (index + 1 >= jpeg.size) break
            val segmentLength = ((jpeg[index].toInt() and 0xFF) shl 8) or
                (jpeg[index + 1].toInt() and 0xFF)
            if (segmentLength < 2 || index + segmentLength > jpeg.size) break
            // SOF0..SOF2: byte at index + 7 holds number of color components
            if (marker == 0xC0 || marker == 0xC1 || marker == 0xC2) {
                return if (index + 7 < jpeg.size) jpeg[index + 7].toInt() and 0xFF else 3
            }
            if (marker == 0xDA) break // SOS reached
            index += segmentLength
        }
        return 3
    }

    private class CountingOutputStream(private val delegate: OutputStream) : OutputStream() {
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            delegate.write(b)
            bytesWritten += 1L
        }

        override fun write(b: ByteArray) {
            delegate.write(b)
            bytesWritten += b.size.toLong()
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            delegate.write(b, off, len)
            bytesWritten += len.toLong()
        }

        override fun flush() {
            delegate.flush()
        }
    }

    companion object {
        const val DEFAULT_PRODUCER = "Lucid Scan"
    }
}
