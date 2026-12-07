package ro.denis.scanner.ui.editor

import android.content.ContextWrapper
import android.graphics.Bitmap
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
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
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.domain.model.AppSettings
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.OcrEngine
import ro.denis.scanner.domain.model.OcrLanguageCatalog
import ro.denis.scanner.domain.model.OcrLanguageDownloadState
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.model.PdfExportOptions
import ro.denis.scanner.domain.model.PdfExportResult
import ro.denis.scanner.domain.model.PdfPageSize
import ro.denis.scanner.domain.model.PdfQuality
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.repository.OcrLanguageRepository
import ro.denis.scanner.domain.repository.PdfExportDestination
import ro.denis.scanner.domain.repository.SettingsRepository
import ro.denis.scanner.domain.usecase.AppendScannedPagesUseCase
import ro.denis.scanner.domain.usecase.ApplyPageFilterUseCase
import ro.denis.scanner.domain.usecase.ExportDocumentPdfUseCase
import ro.denis.scanner.processing.filters.PageFilterProcessor
import ro.denis.scanner.processing.ocr.OcrBoundingBox
import ro.denis.scanner.processing.ocr.OcrTextLine
import ro.denis.scanner.processing.ocr.PageOcrEngine
import ro.denis.scanner.processing.ocr.PageOcrResult
import ro.denis.scanner.processing.pdf.FileNameValidationError
import ro.denis.scanner.processing.pdf.PdfGenerator
import ro.denis.scanner.ui.navigation.ScannerRoute
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class PageEditorViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeDocumentRepository
    private lateinit var fileStore: DocumentFileStore
    private lateinit var fakePdfDestination: FakePdfExportDestination
    private lateinit var fakePdfGenerator: FakePdfGenerator
    private lateinit var fakeSettingsRepository: FakeSettingsRepository
    private lateinit var fakePageOcrEngine: FakePageOcrEngine
    private lateinit var fakeOcrLanguageRepository: FakeOcrLanguageRepository
    private lateinit var viewModel: PageEditorViewModel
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
            Document(
                id = 1L,
                name = "Contract",
                createdAt = 1_000L,
                updatedAt = 1_000L,
                pageCount = 2,
                pdfUri = null,
                thumbnailPath = page1Original.absolutePath,
            ),
            listOf(
                Page(10L, 1L, 0, page1Original.absolutePath, null, FilterType.ORIGINAL, 0),
                Page(11L, 1L, 1, page2Original.absolutePath, null, FilterType.ORIGINAL, 0),
            ),
        )
        val dummyContext = ContextWrapper(null)
        val fakeFilterProcessor = FakePageFilterProcessor()
        fakePdfGenerator = FakePdfGenerator()
        fakePdfDestination = FakePdfExportDestination()
        fakeSettingsRepository = FakeSettingsRepository()
        fakePageOcrEngine = FakePageOcrEngine()
        fakeOcrLanguageRepository = FakeOcrLanguageRepository()
        viewModel = PageEditorViewModel(
            savedStateHandle = SavedStateHandle(mapOf(ScannerRoute.PAGE_EDITOR_ARG_ID to 1L)),
            repository = repository,
            appendScannedPagesUseCase = AppendScannedPagesUseCase(dummyContext, repository, fileStore),
            filterProcessor = fakeFilterProcessor,
            applyPageFilterUseCase = ApplyPageFilterUseCase(
                repository,
                fileStore,
                fakeFilterProcessor,
                testDispatcher,
            ),
            exportDocumentPdfUseCase = ExportDocumentPdfUseCase(
                repository = repository,
                pdfGenerator = fakePdfGenerator,
                exportDestination = fakePdfDestination,
            ),
            settingsRepository = fakeSettingsRepository,
            pageOcrEngine = fakePageOcrEngine,
            ocrLanguageRepository = fakeOcrLanguageRepository,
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
        assertEquals(page2Original.absolutePath, viewModel.uiState.value.pages.first().originalPath)
        assertTrue(events.any { it is PageEditorEvent.ShowUndoDelete })

        advanceTimeBy(2_000L)
        viewModel.onUndoDeletePage()
        runCurrent()

        assertEquals(2, viewModel.uiState.value.pages.size)
        assertEquals(page1Original.absolutePath, viewModel.uiState.value.pages[0].originalPath)
        assertEquals(0, viewModel.uiState.value.pages[0].position)
        assertEquals(page2Original.absolutePath, viewModel.uiState.value.pages[1].originalPath)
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

        viewModel.onDeletePageRequested(viewModel.uiState.value.pages[1])
        advanceUntilIdle()
        assertEquals(1, viewModel.uiState.value.pages.size)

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

    @Test
    fun `selecting filter writes processed copy without touching original and Original restores null`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        val page = viewModel.uiState.value.pages.first()
        viewModel.onSelectFilter(FilterType.ENHANCED, page)
        advanceUntilIdle()

        val enhancedPage = viewModel.uiState.value.pages.first { it.id == 10L }
        assertEquals(FilterType.ENHANCED, enhancedPage.filter)
        assertNotNull(enhancedPage.processedPath)
        assertTrue(File(enhancedPage.processedPath!!).exists())
        assertEquals("orig1", page1Original.readText())
        assertEquals(FilterType.ORIGINAL, viewModel.uiState.value.pages[1].filter)

        viewModel.onSelectFilter(FilterType.ORIGINAL, enhancedPage)
        advanceUntilIdle()

        val restoredPage = viewModel.uiState.value.pages.first { it.id == 10L }
        assertEquals(FilterType.ORIGINAL, restoredPage.filter)
        assertNull(restoredPage.processedPath)
        assertFalse(File(enhancedPage.processedPath).exists())
        assertEquals("orig1", page1Original.readText())

        collectJob.cancel()
    }

    @Test
    fun `apply filter to all pages updates every page when toggle is enabled`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        val firstPage = viewModel.uiState.value.pages.first()
        viewModel.onToggleApplyFilterToAll(enabled = true, currentPage = firstPage)
        advanceUntilIdle()

        viewModel.onSelectFilter(FilterType.BLACK_AND_WHITE, firstPage)
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.pages.all { it.filter == FilterType.BLACK_AND_WHITE })
        assertTrue(viewModel.uiState.value.pages.all { it.processedPath != null && File(it.processedPath).exists() })

        collectJob.cancel()
    }

    @Test
    fun `open export prefills name, validates illegal characters, and updates estimate on quality change`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.onOpenExport()
        advanceUntilIdle()

        assertTrue(viewModel.uiState.value.showExportSheet)
        assertEquals("Contract", viewModel.uiState.value.exportFileName)
        assertNull(viewModel.uiState.value.exportFileNameError)
        assertEquals(PdfPageSize.ORIGINAL, viewModel.uiState.value.exportPageSize)
        assertEquals(PdfQuality.MEDIUM, viewModel.uiState.value.exportQuality)
        assertEquals(1_525_000L, viewModel.uiState.value.estimatedPdfSizeBytes)

        viewModel.onExportFileNameChanged("Bad/Name")
        advanceUntilIdle()
        assertEquals(FileNameValidationError.ILLEGAL_CHARS, viewModel.uiState.value.exportFileNameError)

        viewModel.onExportQualitySelected(PdfQuality.LARGE)
        advanceUntilIdle()
        assertEquals(2_825_000L, viewModel.uiState.value.estimatedPdfSizeBytes)

        viewModel.onToggleExportOcr(false)
        advanceUntilIdle()
        assertEquals(2_800_000L, viewModel.uiState.value.estimatedPdfSizeBytes)

        collectJob.cancel()
    }

    @Test
    fun `renaming before export saves renamed pdf file and persists pdfUri on Document`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        val events = mutableListOf<PageEditorEvent>()
        val eventJob = launch { viewModel.events.collect { events += it } }
        advanceUntilIdle()

        viewModel.onOpenExport()
        advanceUntilIdle()
        viewModel.onExportFileNameChanged("  Contract_Semnat ")
        viewModel.onExportPageSizeSelected(PdfPageSize.LETTER)
        viewModel.onSavePdf()
        advanceUntilIdle()

        assertFalse(viewModel.uiState.value.showExportSheet)
        assertEquals(listOf("Contract_Semnat.pdf"), fakePdfDestination.savedNames)
        assertEquals("content://media/external/file/99", viewModel.uiState.value.document?.pdfUri)
        assertEquals(PdfPageSize.LETTER, fakePdfGenerator.lastOptions?.pageSize)
        assertTrue(
            events.any {
                it is PageEditorEvent.ShowFormattedMessage && it.formatArg == "Contract_Semnat.pdf"
            },
        )

        eventJob.cancel()
        collectJob.cancel()
    }

    @Test
    fun `open export uses page size and quality defaults from SettingsRepository`() = runTest {
        fakeSettingsRepository.updateDefaultPageSize(PdfPageSize.A4)
        fakeSettingsRepository.updateDefaultQuality(PdfQuality.SMALL)

        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.onOpenExport()
        advanceUntilIdle()

        assertEquals(PdfPageSize.A4, viewModel.uiState.value.exportPageSize)
        assertEquals(PdfQuality.SMALL, viewModel.uiState.value.exportQuality)
        assertEquals(825_000L, viewModel.uiState.value.estimatedPdfSizeBytes)

        collectJob.cancel()
    }

    @Test
    fun `export with OCR enabled stores recognized text per page in repository`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.onOpenExport()
        advanceUntilIdle()
        viewModel.onToggleExportOcr(true)
        viewModel.onSavePdf()
        advanceUntilIdle()

        assertEquals(true, fakePdfGenerator.lastOptions?.enableOcr)
        assertEquals(
            "OCR text 10",
            viewModel.uiState.value.pages.first { it.id == 10L }.ocrText,
        )
        assertEquals(
            "OCR text 11",
            viewModel.uiState.value.pages.first { it.id == 11L }.ocrText,
        )

        collectJob.cancel()
    }

    @Test
    fun `copy page text runs OCR when uncached, saves Romanian diacritics, and reuses cache`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        val events = mutableListOf<PageEditorEvent>()
        val eventJob = launch { viewModel.events.collect { events += it } }
        advanceUntilIdle()

        val firstPage = viewModel.uiState.value.pages.first()
        assertNull(firstPage.ocrText)

        viewModel.onCopyPageText(firstPage)
        advanceUntilIdle()

        val romanianSample = "Bună dimineața, școală, țară, înot și gând!"
        assertEquals(1, fakePageOcrEngine.recognizeFileCalls)
        assertEquals(romanianSample, viewModel.uiState.value.pages.first().ocrText)
        assertTrue(
            events.any {
                it is PageEditorEvent.CopyTextToClipboard && it.text == romanianSample
            },
        )

        val cachedPage = viewModel.uiState.value.pages.first()
        viewModel.onCopyPageText(cachedPage)
        advanceUntilIdle()
        assertEquals(1, fakePageOcrEngine.recognizeFileCalls)

        eventJob.cancel()
        collectJob.cancel()
    }

    @Test
    fun `precise engine persists choices, blocks without downloads, and passes selected languages on export`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        viewModel.onOpenExport()
        advanceUntilIdle()

        viewModel.onExportOcrEngineSelected(OcrEngine.PRECISE)
        advanceUntilIdle()
        assertEquals(OcrEngine.PRECISE, fakeSettingsRepository.settings.first().ocrEngine)

        // With zero downloaded languages, PRECISE export does not run
        viewModel.onSavePdf()
        advanceUntilIdle()
        assertTrue(fakePdfDestination.savedNames.isEmpty())

        // Download ron and eng, toggle both, and export
        fakeOcrLanguageRepository.markDownloaded("ron")
        fakeOcrLanguageRepository.markDownloaded("eng")
        advanceUntilIdle()
        assertEquals(listOf("ron"), viewModel.uiState.value.exportSelectedOcrLanguages)

        viewModel.onToggleExportOcrLanguage("eng")
        advanceUntilIdle()
        assertEquals(listOf("ron", "eng"), fakeSettingsRepository.settings.first().selectedOcrLanguages)

        viewModel.onSavePdf()
        advanceUntilIdle()

        assertEquals(listOf("Contract.pdf"), fakePdfDestination.savedNames)
        assertEquals(OcrEngine.PRECISE, fakePdfGenerator.lastOptions?.ocrEngine)
        assertEquals(listOf("ron", "eng"), fakePdfGenerator.lastOptions?.ocrLanguages)

        collectJob.cancel()
    }

    @Test
    fun `cancel export aborts in-flight generation and resets state without error`() = runTest {
        fakePdfGenerator.holdCompletion = CompletableDeferred()
        val collectJob = launch { viewModel.uiState.collect {} }
        val events = mutableListOf<PageEditorEvent>()
        val eventJob = launch { viewModel.events.collect { events += it } }
        advanceUntilIdle()

        viewModel.onOpenExport()
        advanceUntilIdle()
        viewModel.onSavePdf()
        runCurrent()

        assertTrue(viewModel.uiState.value.isExporting)

        viewModel.onCancelExport()
        runCurrent()

        assertFalse(viewModel.uiState.value.isExporting)
        assertTrue(events.any { it is PageEditorEvent.ShowMessage && it.messageResId == ro.denis.scanner.R.string.export_cancelled })
        assertFalse(events.any { it is PageEditorEvent.ShowMessage && it.messageResId == ro.denis.scanner.R.string.export_error })

        eventJob.cancel()
        collectJob.cancel()
    }

    private class FakePageOcrEngine : PageOcrEngine {
        var recognizeFileCalls = 0
        private val sampleText = "Bună dimineața, școală, țară, înot și gând!"

        override suspend fun recognizeBitmap(
            bitmap: Bitmap,
            engine: OcrEngine,
            languageCodes: List<String>,
        ): PageOcrResult = PageOcrResult(
            fullText = sampleText,
            lines = listOf(OcrTextLine(sampleText, OcrBoundingBox(0f, 0f, 100f, 20f))),
            imageWidthPx = 100,
            imageHeightPx = 100,
        )

        override suspend fun recognizePage(
            imageFile: File,
            extraRotationDegrees: Int,
            engine: OcrEngine,
            languageCodes: List<String>,
        ): PageOcrResult {
            recognizeFileCalls++
            return PageOcrResult(
                fullText = sampleText,
                lines = listOf(OcrTextLine(sampleText, OcrBoundingBox(0f, 0f, 100f, 20f))),
                imageWidthPx = 1000,
                imageHeightPx = 1400,
            )
        }
    }

    private class FakeOcrLanguageRepository : OcrLanguageRepository {
        private val _states = MutableStateFlow<Map<String, OcrLanguageDownloadState>>(emptyMap())
        override val states: StateFlow<Map<String, OcrLanguageDownloadState>> = _states

        fun markDownloaded(code: String) {
            _states.update { it + (code to OcrLanguageDownloadState.Downloaded(2_000_000L)) }
        }

        override fun refreshInstalled() = Unit
        override suspend fun downloadLanguage(code: String): Result<Unit> = Result.success(Unit)
        override fun cancelDownload(code: String) = Unit
        override suspend fun deleteLanguage(code: String): Boolean = true
        override fun isLanguageDownloaded(code: String): Boolean =
            _states.value[code] is OcrLanguageDownloadState.Downloaded

        override fun getDownloadedRecognitionCodes(): List<String> =
            OcrLanguageCatalog.recognitionLanguages
                .filter { isLanguageDownloaded(it.code) }
                .map { it.code }

        override fun getTessDataParentDir(): File = File(".")
    }

    private class FakeSettingsRepository : SettingsRepository {
        private val state = MutableStateFlow(AppSettings())
        override val settings: Flow<AppSettings> = state

        override suspend fun updateNameTemplate(template: String) {
            state.value = state.value.copy(nameTemplate = template)
        }

        override suspend fun updateDefaultFilter(filter: FilterType) {
            state.value = state.value.copy(defaultFilter = filter)
        }

        override suspend fun updateDefaultQuality(quality: PdfQuality) {
            state.value = state.value.copy(defaultQuality = quality)
        }

        override suspend fun updateDefaultPageSize(pageSize: PdfPageSize) {
            state.value = state.value.copy(defaultPageSize = pageSize)
        }

        override suspend fun updateOcrEngine(engine: OcrEngine) {
            state.value = state.value.copy(ocrEngine = engine)
        }

        override suspend fun updateSelectedOcrLanguages(languageCodes: List<String>) {
            state.value = state.value.copy(selectedOcrLanguages = languageCodes)
        }
    }

    private class FakePdfGenerator : PdfGenerator {
        var lastOptions: PdfExportOptions? = null
        var holdCompletion: CompletableDeferred<Unit>? = null

        override suspend fun estimateSizeBytes(
            pages: List<Page>,
            quality: PdfQuality,
            enableOcr: Boolean,
        ): Long =
            when (quality) {
                PdfQuality.SMALL -> 800_000L
                PdfQuality.MEDIUM -> 1_500_000L
                PdfQuality.LARGE -> 2_800_000L
            } + if (enableOcr) 25_000L else 0L

        override suspend fun generatePdf(
            pages: List<Page>,
            options: PdfExportOptions,
            outputStream: OutputStream,
            onPageOcrText: suspend (Long, String) -> Unit,
            onProgress: (Int, Int) -> Unit,
        ): Long {
            holdCompletion?.await()
            lastOptions = options
            if (options.enableOcr) {
                pages.forEach { page ->
                    onPageOcrText(page.id, "OCR text ${page.id}")
                }
            }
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
            return PdfExportResult("content://media/external/file/99", pdfFileName, size)
        }

        override suspend fun writeToShareCache(
            pdfFileName: String,
            writer: suspend (OutputStream) -> Long,
        ): PdfExportResult {
            val buffer = ByteArrayOutputStream()
            val size = writer(buffer)
            return PdfExportResult("content://ro.denis.scanner.fileprovider/shared_pdfs/$pdfFileName", pdfFileName, size)
        }
    }

    private class FakePageFilterProcessor : PageFilterProcessor {
        override suspend fun generatePreviews(
            sourceFile: File,
            maxDimensionPx: Int,
        ): Map<FilterType, Bitmap> = emptyMap()

        override suspend fun processFullResolution(
            sourceFile: File,
            targetFile: File,
            filter: FilterType,
        ): Boolean {
            targetFile.parentFile?.mkdirs()
            targetFile.writeText("filtered:${filter.name}")
            return true
        }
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

        override suspend fun createPdfDocument(
            name: String,
            pageCount: Int,
            pdfUri: String,
            thumbnailPath: String?,
            createdAt: Long,
        ): Long = 1L

        override suspend fun getDocumentById(documentId: Long): Document? =
            documents.value.firstOrNull { it.id == documentId }

        override suspend fun getStoredPageCount(documentId: Long): Int =
            pages.value.count { it.documentId == documentId }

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

        override suspend fun updatePageOcrText(pageId: Long, ocrText: String?) {
            pages.value = pages.value.map {
                if (it.id == pageId) it.copy(ocrText = ocrText) else it
            }
        }

        override suspend fun updateDocumentPdfUri(documentId: Long, pdfUri: String?) {
            documents.value = documents.value.map {
                if (it.id == documentId) it.copy(pdfUri = pdfUri) else it
            }
        }

        override suspend fun updateThumbnailPath(documentId: Long, thumbnailPath: String?) = Unit

        override suspend fun countDocuments(): Int = documents.first().size
    }
}
