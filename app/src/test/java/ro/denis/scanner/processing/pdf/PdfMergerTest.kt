package ro.denis.scanner.processing.pdf

import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDResources
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.common.PDStream
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File

class PdfMergerTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `merges 3-page and 5-page PDFs with reorder, rotation, deletion, preserving text streams`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val pdfA = createRawTextPdf("DocA", pageCount = 3, fileName = "docA.pdf")
        val pdfB = createRawTextPdf("DocB", pageCount = 5, fileName = "docB.pdf")
        val scratchDir = tempFolder.newFolder("scratch")

        // Move page 0 of DocB to position 0, rotate DocA page 1 by +90 deg, delete DocA page 2 -> 7 pages
        val specs = listOf(
            LocalPdfMergePageSpec(pdfB, pageIndex = 0, extraRotationDegrees = 0),
            LocalPdfMergePageSpec(pdfA, pageIndex = 0, extraRotationDegrees = 0),
            LocalPdfMergePageSpec(pdfA, pageIndex = 1, extraRotationDegrees = 90),
            LocalPdfMergePageSpec(pdfB, pageIndex = 1, extraRotationDegrees = 0),
            LocalPdfMergePageSpec(pdfB, pageIndex = 2, extraRotationDegrees = 0),
            LocalPdfMergePageSpec(pdfB, pageIndex = 3, extraRotationDegrees = 0),
            LocalPdfMergePageSpec(pdfB, pageIndex = 4, extraRotationDegrees = 0),
        )

        val progressUpdates = mutableListOf<Pair<Int, Int>>()
        val outBytes = ByteArrayOutputStream()
        val merger = PdfMergerImpl(context = null, ioDispatcher = dispatcher)
        val writtenSize = merger.mergeLocalFiles(
            pages = specs,
            outputStream = outBytes,
            scratchDir = scratchDir,
        ) { done, total ->
            progressUpdates += done to total
        }

        val mergedFile = tempFolder.newFile("merged.pdf").apply {
            writeBytes(outBytes.toByteArray())
        }
        assertTrue(writtenSize > 0L)
        assertEquals(7, progressUpdates.last().first)
        assertEquals(7, progressUpdates.last().second)

        PDDocument.load(mergedFile).use { resultDoc ->
            assertEquals(7, resultDoc.numberOfPages)
            assertEquals(90, resultDoc.getPage(2).rotation)
            assertEquals(0, resultDoc.getPage(0).rotation)

            val pageContents = (0 until 7).map { idx ->
                resultDoc.getPage(idx).contents.use { it.readBytes().toString(Charsets.ISO_8859_1) }
            }

            assertTrue(pageContents[0].contains("DocB-1"))
            assertTrue(pageContents[1].contains("DocA-1"))
            assertTrue(pageContents[2].contains("DocA-2"))
            assertTrue(pageContents[3].contains("DocB-2"))
            assertTrue(pageContents[4].contains("DocB-3"))
            assertTrue(pageContents[5].contains("DocB-4"))
            assertTrue(pageContents[6].contains("DocB-5"))
            assertFalse(pageContents.any { it.contains("DocA-3") })
        }
    }

    private fun createRawTextPdf(prefix: String, pageCount: Int, fileName: String): File {
        val file = tempFolder.newFile(fileName)
        PDDocument().use { doc ->
            val fontDict = COSDictionary().apply {
                setItem(COSName.TYPE, COSName.FONT)
                setItem(COSName.SUBTYPE, COSName.TYPE1)
                setItem(COSName.BASE_FONT, COSName.getPDFName("Helvetica"))
            }
            val fontMap = COSDictionary().apply {
                setItem(COSName.getPDFName("F1"), fontDict)
            }
            val resourceDict = COSDictionary().apply {
                setItem(COSName.FONT, fontMap)
            }
            val resources = PDResources(resourceDict)

            for (i in 1..pageCount) {
                val page = PDPage(PDRectangle.A4).apply {
                    this.resources = resources
                }
                val commands = "BT /F1 14 Tf 72 700 Td ($prefix-$i selectable OCR text) Tj ET\n"
                    .toByteArray(Charsets.ISO_8859_1)
                val contentStream = PDStream(doc, commands.inputStream())
                page.setContents(contentStream)
                doc.addPage(page)
            }
            doc.save(file)
        }
        return file
    }
}
