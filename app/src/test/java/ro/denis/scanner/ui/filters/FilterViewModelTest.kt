package ro.denis.scanner.ui.filters

import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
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
import ro.denis.scanner.domain.usecase.ApplyPageFilterUseCase
import ro.denis.scanner.processing.filters.PageFilterProcessor
import ro.denis.scanner.ui.navigation.ScannerRoute
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class FilterViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeDocumentRepository
    private lateinit var fileStore: DocumentFileStore
    private lateinit var fakeProcessor: FakePageFilterProcessor
    private lateinit var viewModel: FilterViewModel
    private lateinit var page1Original: File
    private lateinit var page2Original: File

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = FakeDocumentRepository()
        fileStore = DocumentFileStore(tempFolder.root, testDispatcher)
        page1Original = fileStore.createOriginalPageFile(1L, "p1.jpg").apply { writeText("orig1") }
        page2Original = fileStore.createOriginalPageFile(1L, "p2.jpg").apply { writeText("orig2") }
        repository.seedDocument(
            Document(1L, "Contract", 1_000L, 1_000L, 2, null, page1Original.absolutePath),
            listOf(
                Page(10L, 1L, 0, page1Original.absolutePath, null, FilterType.ORIGINAL, 0),
                Page(11L, 1L, 1, page2Original.absolutePath, null, FilterType.ORIGINAL, 0),
            ),
        )
        fakeProcessor = FakePageFilterProcessor()
        viewModel = FilterViewModel(
            savedStateHandle = SavedStateHandle(
                mapOf(
                    ScannerRoute.FILTERS_ARG_DOC_ID to 1L,
                    ScannerRoute.FILTERS_ARG_PAGE_INDEX to 0,
                ),
            ),
            repository = repository,
            filterProcessor = fakeProcessor,
            applyPageFilterUseCase = ApplyPageFilterUseCase(
                repository = repository,
                fileStore = fileStore,
                filterProcessor = fakeProcessor,
                ioDispatcher = testDispatcher,
            ),
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `apply filter with intensity persists processed copy without touching original and Original restores null`() = runTest {
        val events = mutableListOf<FilterEvent>()
        val eventJob = launch { viewModel.events.collect { events += it } }
        advanceUntilIdle()

        viewModel.onSelectFilter(FilterType.COLOR_ENHANCED)
        viewModel.onIntensityChanged(75)
        viewModel.onApplyFilter()
        advanceUntilIdle()

        val updatedPage1 = repository.currentPages().first { it.id == 10L }
        assertEquals(FilterType.COLOR_ENHANCED, updatedPage1.filter)
        assertEquals(75, updatedPage1.filterIntensity)
        assertNotNull(updatedPage1.processedPath)
        assertTrue(File(updatedPage1.processedPath!!).exists())
        assertEquals("orig1", page1Original.readText())
        assertEquals(FilterType.ORIGINAL, repository.currentPages().first { it.id == 11L }.filter)
        assertTrue(events.contains(FilterEvent.NavigateBack))

        // Switch back to ORIGINAL restores null processedPath
        viewModel.onSelectFilter(FilterType.ORIGINAL)
        viewModel.onApplyFilter()
        advanceUntilIdle()
        val restored = repository.currentPages().first { it.id == 10L }
        assertEquals(FilterType.ORIGINAL, restored.filter)
        assertNull(restored.processedPath)
        assertEquals("orig1", page1Original.readText())

        eventJob.cancel()
    }

    @Test
    fun `apply filter with ALL scope updates every page`() = runTest {
        advanceUntilIdle()

        viewModel.onSelectFilter(FilterType.CLEAN_DOCUMENT)
        viewModel.onIntensityChanged(80)
        viewModel.onSelectScope(FilterApplyScope.ALL)
        viewModel.onApplyFilter()
        advanceUntilIdle()

        assertTrue(repository.currentPages().all { it.filter == FilterType.CLEAN_DOCUMENT && it.filterIntensity == 80 })
        assertTrue(repository.currentPages().all { it.processedPath != null && File(it.processedPath).exists() })
    }

    private class FakePageFilterProcessor : PageFilterProcessor {
        override suspend fun generatePreviews(sourceFile: File, maxDimensionPx: Int, intensity: Int, rotationDegrees: Int): Map<FilterType, Bitmap> = emptyMap()
        override suspend fun generateSinglePreview(sourceFile: File, filter: FilterType, intensity: Int, maxDimensionPx: Int, rotationDegrees: Int): Bitmap? = null
        override suspend fun processFullResolution(
            sourceFile: File,
            targetFile: File,
            filter: FilterType,
            intensity: Int,
        ): Boolean {
            targetFile.parentFile?.mkdirs()
            targetFile.writeText("filtered:${filter.name}:$intensity")
            return true
        }
    }

    private class FakeDocumentRepository : DocumentRepository {
        private val documents = MutableStateFlow<List<Document>>(emptyList())
        private val pages = MutableStateFlow<List<Page>>(emptyList())

        fun seedDocument(doc: Document, docPages: List<Page>) {
            documents.value = listOf(doc)
            pages.value = docPages
        }

        fun currentPages(): List<Page> = pages.value

        override fun observeDocuments(query: String): Flow<List<Document>> = documents
        override fun observeDocument(documentId: Long): Flow<Document?> =
            documents.map { list -> list.firstOrNull { it.id == documentId } }
        override fun observePages(documentId: Long): Flow<List<Page>> =
            pages.map { list -> list.filter { it.documentId == documentId }.sortedBy { it.position } }
        override suspend fun createDocument(name: String, createdAt: Long): Long = 1L
        override suspend fun createPdfDocument(name: String, pageCount: Int, pdfUri: String, thumbnailPath: String?, createdAt: Long): Long = 1L
        override suspend fun getDocumentById(documentId: Long): Document? = documents.value.firstOrNull { it.id == documentId }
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
        override suspend fun updateDocumentPdfUri(documentId: Long, pdfUri: String?) = Unit
        override suspend fun updateThumbnailPath(documentId: Long, thumbnailPath: String?) = Unit
        override suspend fun countDocuments(): Int = documents.value.size
    }
}
