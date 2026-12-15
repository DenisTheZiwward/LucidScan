package ro.denis.scanner.ui.reorder

import android.content.ContextWrapper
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
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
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
import ro.denis.scanner.domain.usecase.AppendScannedPagesUseCase
import ro.denis.scanner.ui.navigation.ScannerRoute

@OptIn(ExperimentalCoroutinesApi::class)
class ReorderViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeDocumentRepository
    private lateinit var viewModel: ReorderViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = FakeDocumentRepository()
        val fileStore = DocumentFileStore(tempFolder.root, testDispatcher)
        val initialPages = (0 until 6).map { index ->
            val id = (index + 1).toLong()
            Page(
                id = id,
                documentId = DOC_ID,
                position = index,
                originalPath = "/tmp/p$id.jpg",
                processedPath = null,
                filter = FilterType.ORIGINAL,
                rotation = 0,
            )
        }
        repository.seedDocument(
            Document(
                id = DOC_ID,
                name = "Test Doc",
                createdAt = 1_000L,
                updatedAt = 1_000L,
                pageCount = 6,
                pdfUri = null,
                thumbnailPath = "/tmp/p1.jpg",
            ),
            initialPages,
        )
        val dummyContext = ContextWrapper(null)
        val dummySettings = object : ro.denis.scanner.domain.repository.SettingsRepository {
            override val settings: Flow<ro.denis.scanner.domain.model.AppSettings> = MutableStateFlow(
                ro.denis.scanner.domain.model.AppSettings(defaultFilter = FilterType.ORIGINAL),
            )
            override suspend fun updateNameTemplate(template: String) = Unit
            override suspend fun updateDefaultFilter(filter: FilterType) = Unit
            override suspend fun updateDefaultQuality(quality: ro.denis.scanner.domain.model.PdfQuality) = Unit
            override suspend fun updateDefaultPageSize(pageSize: ro.denis.scanner.domain.model.PdfPageSize) = Unit
            override suspend fun updateOcrEngine(engine: ro.denis.scanner.domain.model.OcrEngine) = Unit
            override suspend fun updateSelectedOcrLanguages(languageCodes: List<String>) = Unit
            override suspend fun updatePdfImportMode(mode: ro.denis.scanner.domain.model.PdfImportMode) = Unit
        }
        viewModel = ReorderViewModel(
            savedStateHandle = SavedStateHandle(mapOf(ScannerRoute.REORDER_ARG_ID to DOC_ID)),
            repository = repository,
            appendScannedPagesUseCase = AppendScannedPagesUseCase(
                context = dummyContext,
                repository = repository,
                fileStore = fileStore,
                settingsRepository = dummySettings,
                applyPageFilterUseCase = ro.denis.scanner.domain.usecase.ApplyPageFilterUseCase(
                    repository = repository,
                    fileStore = fileStore,
                    filterProcessor = object : ro.denis.scanner.processing.filters.PageFilterProcessor {
                        override suspend fun generatePreviews(sourceFile: java.io.File, maxDimensionPx: Int, intensity: Int, rotationDegrees: Int): Map<FilterType, android.graphics.Bitmap> = emptyMap()
                        override suspend fun generateSinglePreview(sourceFile: java.io.File, filter: FilterType, intensity: Int, maxDimensionPx: Int, rotationDegrees: Int): android.graphics.Bitmap? = null
                        override suspend fun processFullResolution(sourceFile: java.io.File, targetFile: java.io.File, filter: FilterType, intensity: Int): Boolean = true
                    },
                    ioDispatcher = testDispatcher,
                ),
            ),
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `reordering 6 pages updates live order during drag and persists on drop`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L), viewModel.uiState.value.pages.map { it.id })

        viewModel.onDragStarted()
        // Move page 1 (index 0) to index 4 -> [2, 3, 4, 5, 1, 6]
        viewModel.onMove(0, 4)
        // Move page 6 (index 5) to index 1 -> [2, 6, 3, 4, 5, 1]
        viewModel.onMove(5, 1)
        runCurrent()

        val expectedIds = listOf(2L, 6L, 3L, 4L, 5L, 1L)
        assertEquals(expectedIds, viewModel.uiState.value.pages.map { it.id })
        assertEquals(listOf(0, 1, 2, 3, 4, 5), viewModel.uiState.value.pages.map { it.position })
        assertTrue(repository.reorderCalls.isEmpty())

        viewModel.onDragStopped()
        advanceUntilIdle()

        assertEquals(listOf(DOC_ID to expectedIds), repository.reorderCalls)
        assertEquals(
            expectedIds,
            repository.observePages(DOC_ID).first().map { it.id },
        )
        assertEquals(expectedIds, viewModel.uiState.value.pages.map { it.id })

        collectJob.cancel()
    }

    @Test
    fun `dropping without moving does not trigger repository reorder`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.onDragStarted()
        viewModel.onDragStopped()
        advanceUntilIdle()

        assertTrue(repository.reorderCalls.isEmpty())
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L), viewModel.uiState.value.pages.map { it.id })

        collectJob.cancel()
    }

    @Test
    fun `out of bounds move targeting footer tile is ignored safely`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.onDragStarted()
        viewModel.onMove(0, 6)
        viewModel.onMove(-1, 2)
        viewModel.onMove(2, 2)
        viewModel.onDragStopped()
        advanceUntilIdle()

        assertTrue(repository.reorderCalls.isEmpty())
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L, 6L), viewModel.uiState.value.pages.map { it.id })

        collectJob.cancel()
    }

    private class FakeDocumentRepository : DocumentRepository {
        private val documents = MutableStateFlow<List<Document>>(emptyList())
        private val pages = MutableStateFlow<List<Page>>(emptyList())
        val reorderCalls = mutableListOf<Pair<Long, List<Long>>>()

        fun seedDocument(doc: Document, docPages: List<Page>) {
            documents.value = listOf(doc)
            pages.value = docPages
        }

        override fun observeDocuments(query: String): Flow<List<Document>> = documents

        override fun observeDocument(documentId: Long): Flow<Document?> =
            documents.map { list -> list.firstOrNull { it.id == documentId } }

        override fun observePages(documentId: Long): Flow<List<Page>> =
            pages.map { list ->
                list.filter { it.documentId == documentId }.sortedBy { it.position }
            }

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

        override suspend fun addPage(
            documentId: Long,
            originalPath: String,
            position: Int?,
            filter: FilterType,
            rotation: Int,
            updatedAt: Long,
            sourceDpi: Float?,
        ): Long = 0L

        override suspend fun updatePage(page: Page) = Unit

        override suspend fun rotatePageClockwise(pageId: Long): Page? = null

        override suspend fun replacePageOriginal(pageId: Long, newOriginalPath: String): Page? = null

        override suspend fun deletePage(pageId: Long) = Unit

        override suspend fun deletePageKeepingFiles(pageId: Long): Page? = null

        override suspend fun restorePage(page: Page): Long = 0L

        override suspend fun purgePageFiles(page: Page) = Unit

        override suspend fun reorderPages(documentId: Long, orderedPageIds: List<Long>) {
            reorderCalls += documentId to orderedPageIds
            val orderMap = orderedPageIds.withIndex().associate { (index, id) -> id to index }
            pages.value = pages.value.map { page ->
                if (page.documentId == documentId) {
                    val newPos = orderMap[page.id] ?: page.position
                    page.copy(position = newPos)
                } else {
                    page
                }
            }
        }

        override suspend fun updatePageOcrText(pageId: Long, ocrText: String?) = Unit

        override suspend fun updateDocumentPdfUri(documentId: Long, pdfUri: String?) = Unit

        override suspend fun updateThumbnailPath(documentId: Long, thumbnailPath: String?) = Unit

        override suspend fun countDocuments(): Int = documents.first().size
    }

    private companion object {
        const val DOC_ID = 42L
    }
}
