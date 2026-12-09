package ro.denis.scanner.ui.merge

import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.model.PdfExportResult
import ro.denis.scanner.domain.model.PdfMergePageSpec
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.repository.PdfExportDestination
import ro.denis.scanner.domain.usecase.MergeDocumentsPdfUseCase
import ro.denis.scanner.processing.pdf.PdfMerger
import ro.denis.scanner.processing.pdf.PdfPageThumbnailLoader
import ro.denis.scanner.ui.navigation.ScannerRoute
import java.io.ByteArrayOutputStream
import java.io.OutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class MergeViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeDocumentRepository
    private lateinit var thumbnailLoader: FakeThumbnailLoader
    private lateinit var fakePdfMerger: FakePdfMerger
    private lateinit var fakeExportDestination: FakePdfExportDestination
    private lateinit var viewModel: MergeViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = FakeDocumentRepository()
        repository.seedDocuments(
            Document(1L, "DocA", 1_000L, 1_000L, 3, "content://pdf/docA", null),
            Document(2L, "DocB", 2_000L, 2_000L, 5, "content://pdf/docB", null),
        )
        thumbnailLoader = FakeThumbnailLoader(
            counts = mapOf(
                "content://pdf/docA" to 3,
                "content://pdf/docB" to 5,
            ),
        )
        fakePdfMerger = FakePdfMerger()
        fakeExportDestination = FakePdfExportDestination()
        val fileStore = DocumentFileStore(tempFolder.root, testDispatcher)
        val mergeUseCase = MergeDocumentsPdfUseCase(
            context = ContextWrapper(null),
            repository = repository,
            fileStore = fileStore,
            pdfMerger = fakePdfMerger,
            exportDestination = fakeExportDestination,
            ioDispatcher = testDispatcher,
        )
        viewModel = MergeViewModel(
            savedStateHandle = SavedStateHandle(mapOf(ScannerRoute.MERGE_ARG_IDS to "1,2")),
            repository = repository,
            thumbnailLoader = thumbnailLoader,
            mergeDocumentsPdfUseCase = mergeUseCase,
            convertPdfToEditableUseCase = ro.denis.scanner.domain.usecase.ConvertPdfToEditableUseCase(
                ContextWrapper(null),
                repository,
                fileStore,
            ),
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `loads 3-page and 5-page PDFs, reorders page from second PDF, rotates, deletes with undo, and exports 7 pages`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isLoading)
        assertEquals(2, viewModel.uiState.value.sources.size)
        assertEquals(8, viewModel.uiState.value.pages.size)

        // Move first page of DocB (index 3) to position 0
        viewModel.onMovePage(fromIndex = 3, toIndex = 0)
        assertEquals("2_0", viewModel.uiState.value.pages[0].id)

        // Rotate second item (DocA page 0) 90 degrees
        val targetRotateId = viewModel.uiState.value.pages[1].id
        viewModel.onRotatePage(targetRotateId)
        assertEquals(90, viewModel.uiState.value.pages.first { it.id == targetRotateId }.rotationDegrees)

        // Delete DocA page 2 and undo, then delete again permanently for this export
        viewModel.onDeletePage("1_2")
        assertEquals(7, viewModel.uiState.value.pages.size)
        viewModel.onUndoDeletePage()
        assertEquals(8, viewModel.uiState.value.pages.size)
        viewModel.onDeletePage("1_2")
        advanceTimeBy(5_100L)
        runCurrent()
        assertEquals(7, viewModel.uiState.value.pages.size)

        viewModel.onOpenExport()
        assertTrue(viewModel.uiState.value.showExportSheet)
        assertTrue(viewModel.uiState.value.exportFileName.startsWith("Merged_"))

        viewModel.onExportFileNameChanged("Contract_Final")
        viewModel.onSaveMergedPdf()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.showExportSheet)
        assertEquals(listOf("Contract_Final.pdf"), fakeExportDestination.savedNames)
        assertEquals(7, fakePdfMerger.lastSpecs.size)
        assertEquals("content://pdf/docB", fakePdfMerger.lastSpecs[0].sourceUri)
        assertEquals(0, fakePdfMerger.lastSpecs[0].pageIndex)
        assertEquals(90, fakePdfMerger.lastSpecs[1].extraRotationDegrees)
        assertTrue(repository.createdPdfDocs.any { it.name == "Contract_Final" && it.pageCount == 7 })

        collectJob.cancel()
    }

    @Test
    fun `reordering source PDFs regroups surviving pages by new source order`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.onMoveSource(fromIndex = 0, toIndex = 1)
        assertEquals(listOf(2L, 1L), viewModel.uiState.value.sources.map { it.documentId })
        assertEquals(
            listOf("2_0", "2_1", "2_2", "2_3", "2_4", "1_0", "1_1", "1_2"),
            viewModel.uiState.value.pages.map { it.id },
        )

        collectJob.cancel()
    }

    private class FakeThumbnailLoader(
        private val counts: Map<String, Int>,
    ) : PdfPageThumbnailLoader {
        override suspend fun getPageCount(pdfUri: String): Int = counts[pdfUri] ?: 0
        override suspend fun loadThumbnail(pdfUri: String, pageIndex: Int, targetWidthPx: Int): Bitmap? = null
        override fun release() = Unit
    }

    private class FakePdfMerger : PdfMerger {
        var lastSpecs: List<PdfMergePageSpec> = emptyList()

        override suspend fun mergePages(
            pages: List<PdfMergePageSpec>,
            outputStream: OutputStream,
            onProgress: (Int, Int) -> Unit,
        ): Long {
            lastSpecs = pages
            val bytes = "%PDF-1.4\n%%EOF\n".toByteArray()
            outputStream.write(bytes)
            onProgress(pages.size, pages.size)
            return bytes.size.toLong()
        }
    }

    private class FakePdfExportDestination : PdfExportDestination {
        val savedNames = mutableListOf<String>()

        override suspend fun writeToPublicDocuments(
            pdfFileName: String,
            writer: suspend (OutputStream) -> Long,
        ): PdfExportResult {
            savedNames += pdfFileName
            val buffer = ByteArrayOutputStream()
            val size = writer(buffer)
            return PdfExportResult("content://media/external/file/500", pdfFileName, size)
        }

        override suspend fun writeToShareCache(
            pdfFileName: String,
            writer: suspend (OutputStream) -> Long,
        ): PdfExportResult {
            val buffer = ByteArrayOutputStream()
            val size = writer(buffer)
            return PdfExportResult("content://ro.denis.scanner.fileprovider/exports/$pdfFileName", pdfFileName, size)
        }
    }

    private class FakeDocumentRepository : DocumentRepository {
        private val documents = MutableStateFlow<List<Document>>(emptyList())
        val createdPdfDocs = mutableListOf<Document>()
        private var nextDocId = 50L

        fun seedDocuments(vararg docs: Document) {
            documents.value = docs.toList()
        }

        override fun observeDocuments(query: String): Flow<List<Document>> = documents
        override fun observeDocument(documentId: Long): Flow<Document?> =
            documents.map { list -> list.firstOrNull { it.id == documentId } }
        override fun observePages(documentId: Long): Flow<List<Page>> = MutableStateFlow(emptyList())
        override suspend fun createDocument(name: String, createdAt: Long): Long = nextDocId++
        override suspend fun createPdfDocument(
            name: String,
            pageCount: Int,
            pdfUri: String,
            thumbnailPath: String?,
            createdAt: Long,
        ): Long {
            val id = nextDocId++
            val doc = Document(id, name, createdAt, createdAt, pageCount, pdfUri, thumbnailPath)
            createdPdfDocs += doc
            documents.value = documents.value + doc
            return id
        }
        override suspend fun getDocumentById(documentId: Long): Document? =
            documents.value.firstOrNull { it.id == documentId }
        override suspend fun getStoredPageCount(documentId: Long): Int = 0
        override suspend fun renameDocument(documentId: Long, newName: String) = Unit
        override suspend fun deleteDocument(documentId: Long) = Unit
        override suspend fun addPage(documentId: Long, originalPath: String, position: Int?, filter: FilterType, rotation: Int, updatedAt: Long, sourceDpi: Float?): Long = 0L
        override suspend fun updatePage(page: Page) = Unit
        override suspend fun rotatePageClockwise(pageId: Long): Page? = null
        override suspend fun replacePageOriginal(pageId: Long, newOriginalPath: String): Page? = null
        override suspend fun deletePage(pageId: Long) = Unit
        override suspend fun deletePageKeepingFiles(pageId: Long): Page? = null
        override suspend fun restorePage(page: Page): Long = 0L
        override suspend fun purgePageFiles(page: Page) = Unit
        override suspend fun reorderPages(documentId: Long, orderedPageIds: List<Long>) = Unit
        override suspend fun updatePageOcrText(pageId: Long, ocrText: String?) = Unit
        override suspend fun updateDocumentPdfUri(documentId: Long, pdfUri: String?) = Unit
        override suspend fun updateThumbnailPath(documentId: Long, thumbnailPath: String?) = Unit
        override suspend fun countDocuments(): Int = documents.value.size
    }
}
