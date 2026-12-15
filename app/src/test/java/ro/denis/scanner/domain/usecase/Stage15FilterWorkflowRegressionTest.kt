package ro.denis.scanner.domain.usecase

import android.graphics.Bitmap
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.model.PdfExportResult
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.processing.crop.CropQuad
import ro.denis.scanner.processing.crop.PageCropProcessor
import ro.denis.scanner.processing.filters.PageFilterProcessor
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class Stage15FilterWorkflowRegressionTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `switching filters never compounds on processed file and deletes stale renders`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fileStore = DocumentFileStore(tempFolder.root, dispatcher)
        val originalFile = fileStore.createOriginalPageFile(1L, "p1.jpg").apply { writeText("raw-capture") }
        val repo = InMemoryRepo(
            Document(1L, "Invoice", 1_000L, 1_000L, 1, null, null),
            listOf(Page(10L, 1L, 0, originalFile.absolutePath, null, FilterType.ORIGINAL, 0)),
        )
        val recordingProcessor = RecordingFilterProcessor()
        val applyUseCase = ApplyPageFilterUseCase(repo, fileStore, recordingProcessor, dispatcher)

        val p1 = applyUseCase.applyToPage(repo.firstPage(), FilterType.COLOR_ENHANCED, intensity = 70).getOrThrow()
        assertEquals(originalFile.absolutePath, recordingProcessor.lastSourcePath)
        val firstProcessed = File(p1.processedPath!!)
        assertTrue(firstProcessed.exists())
        assertTrue(firstProcessed.name.contains("_v2_"))

        val p2 = applyUseCase.applyToPage(p1, FilterType.BW_ENHANCED, intensity = 85).getOrThrow()
        assertEquals(originalFile.absolutePath, recordingProcessor.lastSourcePath)
        assertFalse(firstProcessed.exists())
        assertTrue(File(p2.processedPath!!).exists())
        assertEquals(85, p2.filterIntensity)

        val restored = applyUseCase.applyToPage(p2, FilterType.ORIGINAL).getOrThrow()
        assertNull(restored.processedPath)
        assertFalse(File(p2.processedPath!!).exists())
        assertEquals("raw-capture", originalFile.readText())
    }

    @Test
    fun `crop and reset preserve custom filterIntensity when active filter is reapplied`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fileStore = DocumentFileStore(tempFolder.root, dispatcher)
        val originalFile = fileStore.createOriginalPageFile(1L, "p1.jpg").apply { writeText("raw-capture") }
        val repo = InMemoryRepo(
            Document(1L, "Contract", 1_000L, 1_000L, 1, null, null),
            listOf(
                Page(
                    id = 10L,
                    documentId = 1L,
                    position = 0,
                    originalPath = originalFile.absolutePath,
                    processedPath = null,
                    filter = FilterType.TEXT_HANDWRITING,
                    rotation = 0,
                    filterIntensity = 92,
                ),
            ),
        )
        val recordingProcessor = RecordingFilterProcessor()
        val filterUseCase = ApplyPageFilterUseCase(repo, fileStore, recordingProcessor, dispatcher)
        val cropProcessor = object : PageCropProcessor {
            override suspend fun detectDocumentQuad(imageFile: File, rotationDegrees: Int): CropQuad? = null
            override suspend fun warpPerspective(sourceFile: File, rotationDegrees: Int, quad: CropQuad, targetFile: File): Boolean {
                targetFile.parentFile?.mkdirs()
                targetFile.writeText("cropped-copy")
                return true
            }
        }
        val cropUseCase = ApplyPageCropUseCase(repo, fileStore, cropProcessor, filterUseCase, dispatcher)

        val afterCrop = cropUseCase.applyCrop(
            page = repo.firstPage(),
            sourceFile = originalFile,
            rotationDegrees = 0,
            quad = CropQuad.defaultInset(),
            isFromOriginal = true,
        ).getOrThrow()

        assertEquals(FilterType.TEXT_HANDWRITING, afterCrop.filter)
        assertEquals(92, afterCrop.filterIntensity)
        assertEquals(92, recordingProcessor.lastIntensity)
        assertNotNull(afterCrop.croppedPath)
        assertEquals(afterCrop.croppedPath, recordingProcessor.lastSourcePath)

        val afterReset = cropUseCase.resetToOriginal(afterCrop).getOrThrow()
        assertNull(afterReset.croppedPath)
        assertEquals(92, afterReset.filterIntensity)
        assertEquals(92, recordingProcessor.lastIntensity)
        assertEquals(originalFile.absolutePath, recordingProcessor.lastSourcePath)
    }

    @Test
    fun `export after filter change uses processedPath displayPath`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val fileStore = DocumentFileStore(tempFolder.root, dispatcher)
        val originalFile = fileStore.createOriginalPageFile(1L, "orig.jpg").apply { writeText("raw") }
        val repo = InMemoryRepo(
            Document(1L, "Doc", 1_000L, 1_000L, 1, null, null),
            listOf(Page(10L, 1L, 0, originalFile.absolutePath, null, FilterType.ORIGINAL, 0)),
        )
        val recordingProcessor = RecordingFilterProcessor()
        val applyUseCase = ApplyPageFilterUseCase(repo, fileStore, recordingProcessor, dispatcher)
        val filtered = applyUseCase.applyToPage(repo.firstPage(), FilterType.CLEAN_DOCUMENT, 77).getOrThrow()

        var exportedPagePath: String? = null
        val exportUseCase = ExportDocumentPdfUseCase(
            repository = repo,
            pdfGenerator = object : ro.denis.scanner.processing.pdf.PdfGenerator {
                override suspend fun estimateSizeBytes(pages: List<Page>, quality: ro.denis.scanner.domain.model.PdfQuality, enableOcr: Boolean): Long = 100L
                override suspend fun generatePdf(
                    pages: List<Page>,
                    options: ro.denis.scanner.domain.model.PdfExportOptions,
                    outputStream: java.io.OutputStream,
                    onPageOcrText: suspend (Long, String) -> Unit,
                    onProgress: (Int, Int) -> Unit,
                ): Long {
                    exportedPagePath = pages.first().displayPath
                    outputStream.write("%PDF-1.4\n%%EOF".toByteArray())
                    return 14L
                }
            },
            exportDestination = object : ro.denis.scanner.domain.repository.PdfExportDestination {
                override suspend fun writeToPublicDocuments(pdfFileName: String, writer: suspend (java.io.OutputStream) -> Long): PdfExportResult {
                    val out = java.io.ByteArrayOutputStream()
                    val size = writer(out)
                    return PdfExportResult("content://docs/$pdfFileName", pdfFileName, size)
                }

                override suspend fun writeToShareCache(pdfFileName: String, writer: suspend (java.io.OutputStream) -> Long): PdfExportResult =
                    writeToPublicDocuments(pdfFileName, writer)
            },
        )

        val result = exportUseCase.savePdf(1L, listOf(filtered), "Doc", ro.denis.scanner.domain.model.PdfExportOptions())
        assertTrue(result.isSuccess)
        assertEquals(filtered.processedPath, exportedPagePath)
    }

    private class RecordingFilterProcessor : PageFilterProcessor {
        var lastSourcePath: String? = null
        var lastIntensity: Int? = null
        override suspend fun generatePreviews(sourceFile: File, maxDimensionPx: Int, intensity: Int, rotationDegrees: Int): Map<FilterType, Bitmap> = emptyMap()
        override suspend fun generateSinglePreview(sourceFile: File, filter: FilterType, intensity: Int, maxDimensionPx: Int, rotationDegrees: Int): Bitmap? = null
        override suspend fun processFullResolution(sourceFile: File, targetFile: File, filter: FilterType, intensity: Int): Boolean {
            lastSourcePath = sourceFile.absolutePath
            lastIntensity = intensity
            targetFile.parentFile?.mkdirs()
            targetFile.writeText("filtered:${filter.name}:$intensity")
            return true
        }
    }

    private class InMemoryRepo(doc: Document, initPages: List<Page>) : DocumentRepository {
        private val docs = MutableStateFlow(listOf(doc))
        private val pages = MutableStateFlow(initPages)
        suspend fun firstPage(): Page = pages.first().first()
        override fun observeDocuments(query: String): Flow<List<Document>> = docs
        override fun observeDocument(documentId: Long): Flow<Document?> = docs.map { it.firstOrNull { d -> d.id == documentId } }
        override fun observePages(documentId: Long): Flow<List<Page>> = pages.map { it.filter { p -> p.documentId == documentId } }
        override suspend fun createDocument(name: String, createdAt: Long): Long = 1L
        override suspend fun createPdfDocument(name: String, pageCount: Int, pdfUri: String, thumbnailPath: String?, createdAt: Long): Long = 1L
        override suspend fun getDocumentById(documentId: Long): Document? = docs.value.firstOrNull { it.id == documentId }
        override suspend fun getStoredPageCount(documentId: Long): Int = pages.value.count { it.documentId == documentId }
        override suspend fun renameDocument(documentId: Long, newName: String) = Unit
        override suspend fun deleteDocument(documentId: Long) = Unit
        override suspend fun addPage(documentId: Long, originalPath: String, position: Int?, filter: FilterType, rotation: Int, updatedAt: Long, sourceDpi: Float?): Long = 0L
        override suspend fun updatePage(page: Page) {
            pages.value = pages.value.map { if (it.id == page.id) page else it }
        }
        override suspend fun rotatePageClockwise(pageId: Long): Page? = null
        override suspend fun replacePageOriginal(pageId: Long, newOriginalPath: String): Page? = null
        override suspend fun deletePage(pageId: Long) = Unit
        override suspend fun deletePageKeepingFiles(pageId: Long): Page? = null
        override suspend fun restorePage(page: Page): Long = 0L
        override suspend fun purgePageFiles(page: Page) = Unit
        override suspend fun reorderPages(documentId: Long, orderedPageIds: List<Long>) = Unit
        override suspend fun updatePageOcrText(pageId: Long, ocrText: String?) = Unit
        override suspend fun updateDocumentPdfUri(documentId: Long, pdfUri: String?) {
            docs.value = docs.value.map { if (it.id == documentId) it.copy(pdfUri = pdfUri) else it }
        }
        override suspend fun updateThumbnailPath(documentId: Long, thumbnailPath: String?) = Unit
        override suspend fun countDocuments(): Int = docs.value.size
    }
}
