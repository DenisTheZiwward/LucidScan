package ro.denis.scanner.data.storage

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ro.denis.scanner.domain.model.FilterType
import java.io.File

class DocumentFileStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `original and processed paths follow filesDir layout and keep originals untouched`() {
        val store = DocumentFileStore(tempFolder.root)

        val original = store.createOriginalPageFile(docId = 42L, fileName = "page_1.jpg")
        original.writeText("raw-original")
        val processed = store.createProcessedPageFile(
            docId = 42L,
            pageId = 7L,
            filter = FilterType.COLOR_ENHANCED,
            rotation = 90,
            intensity = 60,
        )
        processed.writeText("filtered-copy")

        assertEquals(
            File(tempFolder.root, "documents/42/original/page_1.jpg").path,
            original.path,
        )
        assertEquals(
            File(tempFolder.root, "documents/42/processed/page_7_color_enhanced_i60_r90.jpg").path,
            processed.path,
        )
        assertTrue(original.exists())
        assertTrue(processed.exists())
        assertEquals("raw-original", original.readText())
    }

    @Test
    fun `deleteDocumentDirectory removes original and processed directories recursively`() = runTest {
        val store = DocumentFileStore(tempFolder.root)
        val original = store.createOriginalPageFile(docId = 9L, fileName = "p1.jpg").apply {
            writeText("data")
        }
        val processed = store.createProcessedPageFile(
            docId = 9L,
            pageId = 1L,
            filter = FilterType.BW_ENHANCED,
            rotation = 0,
        ).apply {
            writeText("bw")
        }

        assertTrue(original.exists())
        assertTrue(processed.exists())

        val deleted = store.deleteDocumentDirectory(9L)

        assertTrue(deleted)
        assertFalse(store.documentDir(9L).exists())
    }

    @Test
    fun `thumbnailFile lives inside document directory separate from original`() {
        val store = DocumentFileStore(tempFolder.root)
        val thumb = store.thumbnailFile(docId = 15L)

        assertEquals(
            File(tempFolder.root, "documents/15/thumbnail.jpg").path,
            thumb.path,
        )
        assertTrue(store.documentDir(15L).exists())
    }
}
