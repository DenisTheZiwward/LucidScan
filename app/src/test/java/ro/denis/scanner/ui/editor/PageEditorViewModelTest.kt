package ro.denis.scanner.ui.editor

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
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.usecase.AppendScannedPagesUseCase
import ro.denis.scanner.domain.usecase.ReplacePageFromScanUseCase
import ro.denis.scanner.ui.navigation.ScannerRoute

@OptIn(ExperimentalCoroutinesApi::class)
class PageEditorViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeDocumentRepository
    private lateinit var viewModel: PageEditorViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = FakeDocumentRepository()
        repository.seedDocument(
            Document(
                id = 1L,
                name = "Contract",
                createdAt = 1_000L,
                updatedAt = 1_000L,
                pageCount = 2,
                pdfUri = null,
                thumbnailPath = "/tmp/p1.jpg",
            ),
            listOf(
                Page(10L, 1L, 0, "/tmp/p1.jpg", null, FilterType.ORIGINAL, 0),
                Page(11L, 1L, 1, "/tmp/p2.jpg", null, FilterType.ORIGINAL, 0),
            ),
        )
        val fileStore = DocumentFileStore(tempFolder.root)
        val dummyContext = ContextWrapper(null)
        viewModel = PageEditorViewModel(
            savedStateHandle = SavedStateHandle(mapOf(ScannerRoute.PAGE_EDITOR_ARG_ID to 1L)),
            repository = repository,
            appendScannedPagesUseCase = AppendScannedPagesUseCase(dummyContext, repository, fileStore),
            replacePageFromScanUseCase = ReplacePageFromScanUseCase(dummyContext, repository, fileStore),
        )
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `rotatePageClockwise cycles 0 to 90 to 180 to 270 to 0 immediately`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        val rotations = mutableListOf<Int>()
        repeat(4) {
            viewModel.onRotatePage(10L)
            advanceUntilIdle()
            rotations += viewModel.uiState.value.pages.first { it.id == 10L }.rotation
        }

        assertEquals(listOf(90, 180, 270, 0), rotations)
        collectJob.cancel()
    }

    @Test
    fun `renameDocument updates document name immediately`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.onConfirmRename("  Contract Actualizat  ")
        advanceUntilIdle()

        assertEquals("Contract Actualizat", viewModel.uiState.value.document?.name)
        collectJob.cancel()
    }

    @Test
    fun `delete non-last page removes immediately and undo restores at original position`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        val events = mutableListOf<PageEditorEvent>()
        val eventJob = launch { viewModel.events.collect { events += it } }
        advanceUntilIdle()

        val firstPage = viewModel.uiState.value.pages.first()
        viewModel.onDeletePageRequested(firstPage)
        runCurrent()

        assertEquals(1, viewModel.uiState.value.pages.size)
        assertEquals("/tmp/p2.jpg", viewModel.uiState.value.pages.first().originalPath)
        assertTrue(events.any { it is PageEditorEvent.ShowUndoDelete })

        advanceTimeBy(2_000L)
        viewModel.onUndoDeletePage()
        runCurrent()

        assertEquals(2, viewModel.uiState.value.pages.size)
        assertEquals("/tmp/p1.jpg", viewModel.uiState.value.pages[0].originalPath)
        assertEquals(0, viewModel.uiState.value.pages[0].position)
        assertEquals("/tmp/p2.jpg", viewModel.uiState.value.pages[1].originalPath)
        assertEquals(1, viewModel.uiState.value.pages[1].position)

        eventJob.cancel()
        collectJob.cancel()
    }

    @Test
    fun `deleting last page prompts confirmation and confirming deletes document`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        val events = mutableListOf<PageEditorEvent>()
        val eventJob = launch { viewModel.events.collect { events += it } }
        advanceUntilIdle()

        // Remove second page and expire undo
        viewModel.onDeletePageRequested(viewModel.uiState.value.pages[1])
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.pages.size)

        // Attempt deleting the only remaining page
        viewModel.onDeletePageRequested(viewModel.uiState.value.pages.first())
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.showDeleteDocumentSheet)
        assertEquals(1, viewModel.uiState.value.pages.size)

        viewModel.onConfirmDeleteDocument()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.showDeleteDocumentSheet)
        assertEquals(0, repository.countDocuments())
        assertTrue(events.contains(PageEditorEvent.NavigateBack))

        eventJob.cancel()
        collectJob.cancel()
    }

    private class FakeDocumentRepository : DocumentRepository {
        private val documents = MutableStateFlow<List<Document>>(emptyList())
        private val pages = MutableStateFlow<List<Page>>(emptyList())
        private var nextPageId = 100L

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

        override suspend fun createDocument(name: String, createdAt: Long): Long = 1L

        override suspend fun renameDocument(documentId: Long, newName: String) {
            documents.value = documents.value.map {
                if (it.id == documentId) it.copy(name = newName) else it
            }
        }

        override suspend fun deleteDocument(documentId: Long) {
            documents.value = documents.value.filterNot { it.id == documentId }
            pages.value = pages.value.filterNot { it.documentId == documentId }
        }

        override suspend fun addPage(
            documentId: Long,
            originalPath: String,
            position: Int?,
            filter: FilterType,
            rotation: Int,
            updatedAt: Long,
        ): Long {
            val id = nextPageId++
            val pos = position ?: pages.value.count { it.documentId == documentId }
            pages.value = pages.value + Page(id, documentId, pos, originalPath, null, filter, rotation)
            return id
        }

        override suspend fun updatePage(page: Page) {
            pages.value = pages.value.map { if (it.id == page.id) page else it }
        }

        override suspend fun rotatePageClockwise(pageId: Long): Page? {
            var rotated: Page? = null
            pages.value = pages.value.map {
                if (it.id == pageId) {
                    it.copy(rotation = (it.rotation + 90) % 360).also { r -> rotated = r }
                } else {
                    it
                }
            }
            return rotated
        }

        override suspend fun replacePageOriginal(pageId: Long, newOriginalPath: String): Page? = null

        override suspend fun deletePage(pageId: Long) {
            deletePageKeepingFiles(pageId)
        }

        override suspend fun deletePageKeepingFiles(pageId: Long): Page? {
            val target = pages.value.firstOrNull { it.id == pageId } ?: return null
            val remaining = pages.value
                .filterNot { it.id == pageId }
                .sortedBy { it.position }
                .mapIndexed { idx, p -> p.copy(position = idx) }
            pages.value = remaining
            return target
        }

        override suspend fun restorePage(page: Page): Long {
            val id = nextPageId++
            val shifted = pages.value.map {
                if (it.documentId == page.documentId && it.position >= page.position) {
                    it.copy(position = it.position + 1)
                } else {
                    it
                }
            }
            pages.value = shifted + page.copy(id = id)
            return id
        }

        override suspend fun purgePageFiles(page: Page) = Unit

        override suspend fun reorderPages(documentId: Long, orderedPageIds: List<Long>) = Unit

        override suspend fun updateDocumentPdfUri(documentId: Long, pdfUri: String?) = Unit

        override suspend fun updateThumbnailPath(documentId: Long, thumbnailPath: String?) = Unit

        override suspend fun countDocuments(): Int = documents.first().size
    }
}
