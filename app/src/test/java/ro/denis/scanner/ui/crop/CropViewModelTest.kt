package ro.denis.scanner.ui.crop

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.usecase.ApplyPageCropUseCase
import ro.denis.scanner.domain.usecase.ApplyPageFilterUseCase
import ro.denis.scanner.processing.crop.CropQuad
import ro.denis.scanner.processing.crop.NormalizedPoint
import ro.denis.scanner.processing.crop.PageCropProcessor
import ro.denis.scanner.processing.filters.PageFilterProcessor
import ro.denis.scanner.ui.navigation.ScannerRoute
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class CropViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeDocumentRepository
    private lateinit var fileStore: DocumentFileStore
    private lateinit var cropProcessor: FakePageCropProcessor
    private lateinit var filterProcessorCapture: FakePageFilterProcessor
    private lateinit var viewModel: CropViewModel
    private lateinit var originalFile: File

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = FakeDocumentRepository()
        fileStore = DocumentFileStore(tempFolder.root, testDispatcher)
        cropProcessor = FakePageCropProcessor()
        filterProcessorCapture = FakePageFilterProcessor()
        originalFile = fileStore.createOriginalPageFile(DOC_ID, "first_capture.jpg").apply {
            writeText("first-capture")
        }
        repository.seed(
            Document(DOC_ID, "Doc", 1_000L, 1_000L, 1, null, originalFile.absolutePath),
            listOf(Page(PAGE_ID, DOC_ID, 0, originalFile.absolutePath, null, FilterType.ORIGINAL, 0)),
        )
        val filterUseCase = ApplyPageFilterUseCase(
            repository = repository,
            fileStore = fileStore,
            filterProcessor = filterProcessorCapture,
            ioDispatcher = testDispatcher,
        )
        val cropUseCase = ApplyPageCropUseCase(
            repository = repository,
            fileStore = fileStore,
            cropProcessor = cropProcessor,
            applyPageFilterUseCase = filterUseCase,
            ioDispatcher = testDispatcher,
        )
        viewModel = CropViewModel(
            savedStateHandle = SavedStateHandle(
                mapOf(
                    ScannerRoute.CROP_ARG_DOC_ID to DOC_ID,
                    ScannerRoute.CROP_ARG_PAGE_ID to PAGE_ID,
                ),
            ),
            repository = repository,
            cropProcessor = cropProcessor,
            applyPageCropUseCase = cropUseCase,
            defaultDispatcher = testDispatcher,
            previewLoader = { _, _ -> null },
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `moving corners and applying writes cropped copy while reset restores first capture`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        val events = mutableListOf<CropEvent>()
        val eventJob = launch { viewModel.events.collect { events += it } }
        advanceUntilIdle()

        viewModel.onMoveCorner(0, NormalizedPoint(0.15f, 0.18f))
        viewModel.onRotateClockwise()
        advanceUntilIdle()

        assertEquals(90, viewModel.uiState.value.rotationDegrees)

        viewModel.onApply()
        advanceUntilIdle()

        val afterApply = repository.observePages(DOC_ID).first().first()
        assertNotNull(afterApply.croppedPath)
        assertTrue(File(afterApply.croppedPath!!).exists())
        assertEquals(0, afterApply.rotation)
        assertEquals("first-capture", originalFile.readText())
        assertTrue(events.contains(CropEvent.NavigateBack))

        viewModel.onResetToOriginal()
        advanceUntilIdle()

        val afterReset = repository.observePages(DOC_ID).first().first()
        assertNull(afterReset.croppedPath)
        assertNull(afterReset.processedPath)
        assertEquals(originalFile.absolutePath, afterReset.displayPath)
        assertFalse(File(afterApply.croppedPath).exists())
        assertEquals(CropQuad.FULL_IMAGE, viewModel.uiState.value.quad)

        eventJob.cancel()
        collectJob.cancel()
    }

    @Test
    fun `auto detect updates quad when OpenCV finds a document boundary`() = runTest {
        val detected = CropQuad(
            NormalizedPoint(0.12f, 0.14f),
            NormalizedPoint(0.88f, 0.16f),
            NormalizedPoint(0.86f, 0.90f),
            NormalizedPoint(0.10f, 0.88f),
        )
        cropProcessor.detectedQuad = detected

        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.onAutoDetect()
        advanceUntilIdle()

        assertEquals(detected, viewModel.uiState.value.quad)
        collectJob.cancel()
    }

    @Test
    fun `crop and reset preserve custom page filterIntensity instead of resetting to 60`() = runTest {
        val customPage = Page(
            id = PAGE_ID,
            documentId = DOC_ID,
            position = 0,
            originalPath = originalFile.absolutePath,
            processedPath = null,
            filter = FilterType.COLOR_ENHANCED,
            rotation = 0,
            filterIntensity = 85,
        )
        repository.seed(
            Document(DOC_ID, "Doc", 1_000L, 1_000L, 1, null, originalFile.absolutePath),
            listOf(customPage),
        )
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.onMoveCorner(0, NormalizedPoint(0.15f, 0.15f))
        viewModel.onApply()
        advanceUntilIdle()

        val cropped = repository.observePages(DOC_ID).first().first()
        assertEquals(FilterType.COLOR_ENHANCED, cropped.filter)
        assertEquals(85, cropped.filterIntensity)
        assertEquals(85, filterProcessorCapture.lastAppliedIntensity)

        viewModel.onResetToOriginal()
        advanceUntilIdle()

        val reset = repository.observePages(DOC_ID).first().first()
        assertEquals(FilterType.COLOR_ENHANCED, reset.filter)
        assertEquals(85, reset.filterIntensity)
        assertEquals(85, filterProcessorCapture.lastAppliedIntensity)

        collectJob.cancel()
    }

    private class FakePageCropProcessor : PageCropProcessor {
        var detectedQuad: CropQuad? = null

        override suspend fun detectDocumentQuad(
            imageFile: File,
            rotationDegrees: Int,
        ): CropQuad? = detectedQuad

        override suspend fun warpPerspective(
            sourceFile: File,
            rotationDegrees: Int,
            quad: CropQuad,
            targetFile: File,
        ): Boolean {
            targetFile.parentFile?.mkdirs()
            targetFile.writeText("warped-crop")
            return true
        }
    }

    private class FakePageFilterProcessor : PageFilterProcessor {
        var lastAppliedIntensity: Int? = null
        override suspend fun generatePreviews(sourceFile: File, maxDimensionPx: Int, intensity: Int, rotationDegrees: Int): Map<FilterType, Bitmap> = emptyMap()
        override suspend fun generateSinglePreview(sourceFile: File, filter: FilterType, intensity: Int, maxDimensionPx: Int, rotationDegrees: Int): Bitmap? = null
        override suspend fun processFullResolution(sourceFile: File, targetFile: File, filter: FilterType, intensity: Int): Boolean {
            lastAppliedIntensity = intensity
            return true
        }
    }

    private class FakeDocumentRepository : DocumentRepository {
        private val documents = MutableStateFlow<List<Document>>(emptyList())
        private val pages = MutableStateFlow<List<Page>>(emptyList())

        fun seed(doc: Document, initialPages: List<Page>) {
            documents.value = listOf(doc)
            pages.value = initialPages
        }

        override fun observeDocuments(query: String): Flow<List<Document>> = documents
        override fun observeDocument(documentId: Long): Flow<Document?> = documents.map { it.firstOrNull() }
        override fun observePages(documentId: Long): Flow<List<Page>> = pages
        override suspend fun createDocument(name: String, createdAt: Long): Long = DOC_ID
        override suspend fun createPdfDocument(
            name: String,
            pageCount: Int,
            pdfUri: String,
            thumbnailPath: String?,
            createdAt: Long,
        ): Long = DOC_ID
        override suspend fun getDocumentById(documentId: Long): Document? =
            documents.value.firstOrNull { it.id == documentId }
        override suspend fun getStoredPageCount(documentId: Long): Int =
            pages.value.count { it.documentId == documentId }
        override suspend fun renameDocument(documentId: Long, newName: String) = Unit
        override suspend fun deleteDocument(documentId: Long) = Unit
        override suspend fun addPage(documentId: Long, originalPath: String, position: Int?, filter: FilterType, rotation: Int, updatedAt: Long, sourceDpi: Float?): Long = PAGE_ID
        override suspend fun updatePage(page: Page) {
            pages.value = pages.value.map { if (it.id == page.id) page else it }
        }
        override suspend fun rotatePageClockwise(pageId: Long): Page? = null
        override suspend fun replacePageOriginal(pageId: Long, newOriginalPath: String): Page? = null
        override suspend fun deletePage(pageId: Long) = Unit
        override suspend fun deletePageKeepingFiles(pageId: Long): Page? = null
        override suspend fun restorePage(page: Page): Long = PAGE_ID
        override suspend fun purgePageFiles(page: Page) = Unit
        override suspend fun reorderPages(documentId: Long, orderedPageIds: List<Long>) = Unit
        override suspend fun updatePageOcrText(pageId: Long, ocrText: String?) = Unit
        override suspend fun updateDocumentPdfUri(documentId: Long, pdfUri: String?) = Unit
        override suspend fun updateThumbnailPath(documentId: Long, thumbnailPath: String?) = Unit
        override suspend fun countDocuments(): Int = 1
    }

    private companion object {
        const val DOC_ID = 7L
        const val PAGE_ID = 77L
    }
}
