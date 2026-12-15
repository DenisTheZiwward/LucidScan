package ro.denis.scanner.ui.home

import android.content.ContextWrapper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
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
import ro.denis.scanner.data.storage.PdfAvailabilityChecker
import ro.denis.scanner.data.storage.ThumbnailGenerator
import ro.denis.scanner.domain.model.AppSettings
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.OcrEngine
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.model.PdfExportOptions
import ro.denis.scanner.domain.model.PdfExportResult
import ro.denis.scanner.domain.model.PdfPageSize
import ro.denis.scanner.domain.model.PdfQuality
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.repository.PdfExportDestination
import ro.denis.scanner.domain.repository.SettingsRepository
import ro.denis.scanner.domain.usecase.ApplyPageFilterUseCase
import ro.denis.scanner.domain.usecase.ExportDocumentPdfUseCase
import ro.denis.scanner.domain.usecase.ImportExternalPdfUseCase
import ro.denis.scanner.domain.usecase.ImportScannedPagesUseCase
import ro.denis.scanner.processing.filters.PageFilterProcessor
import ro.denis.scanner.processing.pdf.PdfGenerator
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class HomeViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeDocumentRepository
    private lateinit var pdfChecker: FakePdfAvailabilityChecker
    private lateinit var viewModel: HomeViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = FakeDocumentRepository()
        repository.seedDocuments(
            Document(1L, "Doc Unexported", 1_000L, 1_000L, 2, null, null),
            Document(2L, "Doc Exported A", 2_000L, 2_000L, 3, "content://pdf/a", null),
            Document(3L, "Doc Exported B", 3_000L, 3_000L, 5, "content://pdf/b", null),
        )
        pdfChecker = FakePdfAvailabilityChecker()
        val dummyContext = ContextWrapper(null)
        val fileStore = DocumentFileStore(tempFolder.root, testDispatcher)
        val fakeSettings = FakeSettingsRepository()
        viewModel = HomeViewModel(
            repository = repository,
            importScannedPagesUseCase = ImportScannedPagesUseCase(
                context = dummyContext,
                repository = repository,
                fileStore = fileStore,
                thumbnailGenerator = ThumbnailGenerator(),
                settingsRepository = fakeSettings,
                applyPageFilterUseCase = ApplyPageFilterUseCase(
                    repository = repository,
                    fileStore = fileStore,
                    filterProcessor = object : PageFilterProcessor {
                        override suspend fun generatePreviews(
                            sourceFile: File,
                            maxDimensionPx: Int,
                            intensity: Int,
                            rotationDegrees: Int,
                        ): Map<FilterType, android.graphics.Bitmap> = emptyMap()

                        override suspend fun generateSinglePreview(
                            sourceFile: File,
                            filter: FilterType,
                            intensity: Int,
                            maxDimensionPx: Int,
                            rotationDegrees: Int,
                        ): android.graphics.Bitmap? = null

                        override suspend fun processFullResolution(
                            sourceFile: File,
                            targetFile: File,
                            filter: FilterType,
                            intensity: Int,
                        ): Boolean = true
                    },
                    ioDispatcher = testDispatcher,
                ),
            ),
            importExternalPdfUseCase = ImportExternalPdfUseCase(dummyContext, repository, fileStore),
            convertPdfToEditableUseCase = ro.denis.scanner.domain.usecase.ConvertPdfToEditableUseCase(dummyContext, repository, fileStore),
            exportDocumentPdfUseCase = ExportDocumentPdfUseCase(
                repository = repository,
                pdfGenerator = FakePdfGenerator(),
                exportDestination = FakePdfExportDestination(),
            ),
            settingsRepository = fakeSettings,
            pdfAvailabilityChecker = pdfChecker,
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `long press enters ordered selection mode, tap toggles, and unselect all exits`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isSelectionMode)

        val docs = viewModel.uiState.value.documents
        viewModel.onDocumentLongPress(docs[2])
        runCurrent()
        assertTrue(viewModel.uiState.value.isSelectionMode)
        assertEquals(listOf(3L), viewModel.uiState.value.selectedDocumentIds)

        viewModel.onDocumentClick(docs[1])
        runCurrent()
        assertEquals(listOf(3L, 2L), viewModel.uiState.value.selectedDocumentIds)

        // Tap already selected doc removes it cleanly
        viewModel.onDocumentClick(docs[2])
        runCurrent()
        assertEquals(listOf(2L), viewModel.uiState.value.selectedDocumentIds)

        viewModel.onDocumentClick(docs[1])
        runCurrent()
        assertFalse(viewModel.uiState.value.isSelectionMode)

        collectJob.cancel()
    }

    @Test
    fun `merge navigates in selection order when all PDFs are readable, otherwise offers export`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        val events = mutableListOf<HomeEvent>()
        val eventJob = launch { viewModel.events.collect { events += it } }
        advanceUntilIdle()

        val doc1 = viewModel.uiState.value.documents.first { it.id == 1L }
        val doc2 = viewModel.uiState.value.documents.first { it.id == 2L }
        val doc3 = viewModel.uiState.value.documents.first { it.id == 3L }

        // Select Doc3 then Doc2 -> order must be [3, 2]
        viewModel.onDocumentLongPress(doc3)
        viewModel.onDocumentClick(doc2)
        runCurrent()
        viewModel.onRequestMergeSelected()
        advanceUntilIdle()

        assertTrue(events.any { it is HomeEvent.NavigateToMerge && it.documentIds == listOf(3L, 2L) })
        assertFalse(viewModel.uiState.value.isSelectionMode)

        // Now select Doc1 (unexported) + Doc2 -> prompts to export Doc1 first
        viewModel.onDocumentLongPress(doc1)
        viewModel.onDocumentClick(doc2)
        runCurrent()
        viewModel.onRequestMergeSelected()
        runCurrent()
        assertEquals(listOf(doc1), viewModel.uiState.value.unexportedForMerge)

        // Export and merge completes export and navigates to merge
        viewModel.onConfirmExportAndMerge()
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.unexportedForMerge.isEmpty())
        assertTrue(events.any { it is HomeEvent.NavigateToMerge && it.documentIds == listOf(1L, 2L) })

        eventJob.cancel()
        collectJob.cancel()
    }

    @Test
    fun `batch delete removes all selected documents and clears selection`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        val docs = viewModel.uiState.value.documents
        viewModel.onDocumentLongPress(docs[0])
        viewModel.onDocumentClick(docs[1])
        runCurrent()
        viewModel.onRequestDeleteSelected()
        runCurrent()
        assertEquals(2, viewModel.uiState.value.deleteDocuments.size)

        viewModel.onConfirmDelete()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.isSelectionMode)
        assertEquals(1, viewModel.uiState.value.documents.size)

        collectJob.cancel()
    }

    @Test
    fun `tapping imported pdf opens in-app pdf editor and card menu open with exports if needed`() = runTest {
        repository.storedPageCounts[2L] = 0
        repository.storedPageCounts[1L] = 2
        val collectJob = launch { viewModel.uiState.collect {} }
        val events = mutableListOf<HomeEvent>()
        val eventJob = launch { viewModel.events.collect { events += it } }
        advanceUntilIdle()

        val importedDoc = viewModel.uiState.value.documents.first { it.id == 2L }
        viewModel.onDocumentClick(importedDoc)
        advanceUntilIdle()
        assertTrue(events.any { it is HomeEvent.NavigateToMerge && it.documentIds == listOf(2L) })

        val unexportedDoc = viewModel.uiState.value.documents.first { it.id == 1L }
        viewModel.onOpenWithDocument(unexportedDoc)
        advanceUntilIdle()
        assertTrue(events.any { it is HomeEvent.OpenPdfWith && it.title == unexportedDoc.name })

        eventJob.cancel()
        collectJob.cancel()
    }

    private class FakePdfAvailabilityChecker : PdfAvailabilityChecker {
        override fun isReadablePdf(uriString: String?): Boolean = !uriString.isNullOrBlank()
    }

    private class FakeSettingsRepository : SettingsRepository {
        private val flow = MutableStateFlow(AppSettings())
        override val settings: Flow<AppSettings> = flow
        override suspend fun updateNameTemplate(template: String) = Unit
        override suspend fun updateDefaultFilter(filter: FilterType) = Unit
        override suspend fun updateDefaultQuality(quality: PdfQuality) = Unit
        override suspend fun updateDefaultPageSize(pageSize: PdfPageSize) = Unit
        override suspend fun updateOcrEngine(engine: OcrEngine) = Unit
        override suspend fun updateSelectedOcrLanguages(languageCodes: List<String>) = Unit
        override suspend fun updatePdfImportMode(mode: ro.denis.scanner.domain.model.PdfImportMode) = Unit
    }

    private class FakePdfGenerator : PdfGenerator {
        override suspend fun estimateSizeBytes(pages: List<Page>, quality: PdfQuality, enableOcr: Boolean): Long = 1_000L
        override suspend fun generatePdf(
            pages: List<Page>,
            options: PdfExportOptions,
            outputStream: OutputStream,
            onPageOcrText: suspend (Long, String) -> Unit,
            onProgress: (Int, Int) -> Unit,
        ): Long {
            val bytes = "%PDF-1.4\n%%EOF\n".toByteArray()
            outputStream.write(bytes)
            return bytes.size.toLong()
        }
    }

    private class FakePdfExportDestination : PdfExportDestination {
        override suspend fun writeToPublicDocuments(pdfFileName: String, writer: suspend (OutputStream) -> Long): PdfExportResult {
            val size = writer(ByteArrayOutputStream())
            return PdfExportResult("content://pdf/$pdfFileName", pdfFileName, size)
        }
        override suspend fun writeToShareCache(pdfFileName: String, writer: suspend (OutputStream) -> Long): PdfExportResult {
            val size = writer(ByteArrayOutputStream())
            return PdfExportResult("content://share/$pdfFileName", pdfFileName, size)
        }
    }

    private class FakeDocumentRepository : DocumentRepository {
        private val docs = MutableStateFlow<List<Document>>(emptyList())
        val storedPageCounts = mutableMapOf<Long, Int>()

        fun seedDocuments(vararg items: Document) {
            docs.value = items.toList()
        }

        override fun observeDocuments(query: String): Flow<List<Document>> = docs
        override fun observeDocument(documentId: Long): Flow<Document?> =
            docs.map { list -> list.firstOrNull { it.id == documentId } }
        override fun observePages(documentId: Long): Flow<List<Page>> = MutableStateFlow(
            listOf(Page(100L, documentId, 0, "orig.jpg", null, FilterType.ORIGINAL, 0)),
        )
        override suspend fun createDocument(name: String, createdAt: Long): Long = 99L
        override suspend fun createPdfDocument(name: String, pageCount: Int, pdfUri: String, thumbnailPath: String?, createdAt: Long): Long = 99L
        override suspend fun getDocumentById(documentId: Long): Document? = docs.value.firstOrNull { it.id == documentId }
        override suspend fun getStoredPageCount(documentId: Long): Int = storedPageCounts[documentId] ?: 1
        override suspend fun renameDocument(documentId: Long, newName: String) = Unit
        override suspend fun deleteDocument(documentId: Long) {
            docs.value = docs.value.filterNot { it.id == documentId }
        }
        override suspend fun addPage(documentId: Long, originalPath: String, position: Int?, filter: FilterType, rotation: Int, updatedAt: Long, sourceDpi: Float?): Long = 100L
        override suspend fun updatePage(page: Page) = Unit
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
        override suspend fun countDocuments(): Int = 1
    }
}
