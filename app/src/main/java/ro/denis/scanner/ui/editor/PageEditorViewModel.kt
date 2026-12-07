package ro.denis.scanner.ui.editor

import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.OcrEngine
import ro.denis.scanner.domain.model.OcrLanguageCatalog
import ro.denis.scanner.domain.model.OcrLanguageDownloadState
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.model.PdfExportOptions
import ro.denis.scanner.domain.model.PdfPageSize
import ro.denis.scanner.domain.model.PdfQuality
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.repository.OcrLanguageRepository
import ro.denis.scanner.domain.repository.SettingsRepository
import ro.denis.scanner.domain.usecase.AppendScannedPagesUseCase
import ro.denis.scanner.domain.usecase.ApplyPageFilterUseCase
import ro.denis.scanner.domain.usecase.ExportDocumentPdfUseCase
import ro.denis.scanner.processing.filters.PageFilterProcessor
import ro.denis.scanner.processing.ocr.PageOcrEngine
import ro.denis.scanner.processing.pdf.FileNameValidationError
import ro.denis.scanner.processing.pdf.PdfFileNameValidator
import ro.denis.scanner.ui.navigation.ScannerRoute
import java.io.File
import javax.inject.Inject

/** One-shot events emitted by [PageEditorViewModel]. */
sealed interface PageEditorEvent {
    data class ShowMessage(@param:StringRes val messageResId: Int) : PageEditorEvent
    data class ShowFormattedMessage(
        @param:StringRes val messageResId: Int,
        val formatArg: String,
    ) : PageEditorEvent

    data class ShowUndoDelete(val restoredPosition: Int) : PageEditorEvent
    data object DismissUndoSnackbar : PageEditorEvent
    data class ScrollToPage(val index: Int) : PageEditorEvent
    data class CopyTextToClipboard(val text: String) : PageEditorEvent
    data class SharePdf(val uri: Uri, val displayFileName: String) : PageEditorEvent
    data object NavigateBack : PageEditorEvent
}

private data class FilterUiStateSlice(
    val showSheet: Boolean = false,
    val applyToAll: Boolean = false,
    val previews: Map<FilterType, ImageBitmap> = emptyMap(),
    val isGeneratingPreviews: Boolean = false,
    val isApplying: Boolean = false,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
)

private data class ExportUiStateSlice(
    val showSheet: Boolean = false,
    val fileName: String = "",
    val fileNameError: FileNameValidationError? = null,
    val pageSize: PdfPageSize = PdfPageSize.ORIGINAL,
    val quality: PdfQuality = PdfQuality.MEDIUM,
    val enableOcr: Boolean = true,
    val ocrEngine: OcrEngine = OcrEngine.RAPID,
    val selectedOcrLanguages: List<String> = emptyList(),
    val estimatedSizeBytes: Long? = null,
    val isExporting: Boolean = false,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
)

/**
 * ViewModel managing page rotation, recropping, deletion with 5s Undo, appending, renaming,
 * OpenCV filter previews/application, and offline PDF export.
 */
@HiltViewModel
class PageEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: DocumentRepository,
    private val appendScannedPagesUseCase: AppendScannedPagesUseCase,
    private val filterProcessor: PageFilterProcessor,
    private val applyPageFilterUseCase: ApplyPageFilterUseCase,
    private val exportDocumentPdfUseCase: ExportDocumentPdfUseCase,
    private val settingsRepository: SettingsRepository,
    private val pageOcrEngine: PageOcrEngine,
    private val ocrLanguageRepository: OcrLanguageRepository,
) : ViewModel() {

    val documentId: Long = checkNotNull(
        savedStateHandle.get<Long>(ScannerRoute.PAGE_EDITOR_ARG_ID),
    )

    private val isBusy = MutableStateFlow(false)
    private val showRenameSheet = MutableStateFlow(false)
    private val showDeleteDocumentSheet = MutableStateFlow(false)
    private val filterState = MutableStateFlow(FilterUiStateSlice())
    private val exportState = MutableStateFlow(ExportUiStateSlice())

    private val _events = MutableSharedFlow<PageEditorEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PageEditorEvent> = _events.asSharedFlow()

    private var pendingDeletedPage: Page? = null
    private var undoExpiryJob: Job? = null
    private var previewJob: Job? = null
    private var applyFilterJob: Job? = null
    private var estimateJob: Job? = null
    private var exportJob: Job? = null
    private var cachedPreviewKey: String? = null
    private var rawPreviewBitmaps: Map<FilterType, Bitmap> = emptyMap()

    val uiState: StateFlow<PageEditorUiState> = combine(
        repository.observeDocument(documentId),
        repository.observePages(documentId),
        isBusy,
        showRenameSheet,
        showDeleteDocumentSheet,
        filterState,
        exportState,
        ocrLanguageRepository.states,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val document = values[0] as Document?
        @Suppress("UNCHECKED_CAST")
        val pages = values[1] as List<Page>
        val busy = values[2] as Boolean
        val renameVisible = values[3] as Boolean
        val deleteVisible = values[4] as Boolean
        val filters = values[5] as FilterUiStateSlice
        val export = values[6] as ExportUiStateSlice
        @Suppress("UNCHECKED_CAST")
        val ocrStates = values[7] as Map<String, OcrLanguageDownloadState>

        val downloadedLanguages = OcrLanguageCatalog.recognitionLanguages.filter { language ->
            ocrStates[language.code] is OcrLanguageDownloadState.Downloaded
        }
        val downloadedCodes = downloadedLanguages.map { it.code }.toSet()
        val hasOsd = ocrStates[OcrLanguageCatalog.OSD_CODE] is OcrLanguageDownloadState.Downloaded
        val effectiveSelectedLanguages = export.selectedOcrLanguages
            .filter { it in downloadedCodes }
            .ifEmpty {
                val defaultCode = downloadedLanguages.firstOrNull { it.code == "ron" }?.code
                    ?: downloadedLanguages.firstOrNull()?.code
                listOfNotNull(defaultCode)
            }

        PageEditorUiState(
            document = document,
            pages = pages,
            isLoading = false,
            isBusy = busy,
            showRenameSheet = renameVisible,
            showDeleteDocumentSheet = deleteVisible,
            showFiltersSheet = filters.showSheet,
            applyFilterToAllPages = filters.applyToAll,
            filterPreviews = filters.previews,
            isGeneratingPreviews = filters.isGeneratingPreviews,
            isApplyingFilter = filters.isApplying,
            filterProgressDone = filters.progressDone,
            filterProgressTotal = filters.progressTotal,
            showExportSheet = export.showSheet,
            exportFileName = export.fileName,
            exportFileNameError = export.fileNameError,
            exportPageSize = export.pageSize,
            exportQuality = export.quality,
            exportEnableOcr = export.enableOcr,
            exportOcrEngine = export.ocrEngine,
            exportSelectedOcrLanguages = effectiveSelectedLanguages,
            downloadedOcrLanguages = downloadedLanguages,
            hasOsdPack = hasOsd,
            estimatedPdfSizeBytes = export.estimatedSizeBytes,
            isExporting = export.isExporting,
            exportProgressDone = export.progressDone,
            exportProgressTotal = export.progressTotal,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PageEditorUiState(),
    )

    fun onOpenRename() {
        showRenameSheet.value = true
    }

    fun onDismissRename() {
        showRenameSheet.value = false
    }

    fun onConfirmRename(newName: String) {
        showRenameSheet.value = false
        val trimmed = newName.trim()
        val currentName = uiState.value.document?.name
        if (trimmed.isEmpty() || trimmed == currentName) return
        viewModelScope.launch {
            repository.renameDocument(documentId, trimmed)
        }
    }

    fun onRotatePage(pageId: Long) {
        viewModelScope.launch {
            repository.rotatePageClockwise(pageId)
        }
    }

    fun onOpenFilters(currentPage: Page) {
        filterState.value = filterState.value.copy(showSheet = true)
        ensurePreviewsForPage(currentPage)
    }

    fun onDismissFilters() {
        filterState.value = filterState.value.copy(showSheet = false)
    }

    fun onFilterPageChanged(currentPage: Page) {
        if (filterState.value.showSheet) {
            ensurePreviewsForPage(currentPage)
        }
    }

    fun onToggleApplyFilterToAll(enabled: Boolean, currentPage: Page?) {
        filterState.value = filterState.value.copy(applyToAll = enabled)
        if (enabled && currentPage != null) {
            val targets = uiState.value.pages.filter { it.filter != currentPage.filter }
            if (targets.isNotEmpty()) {
                launchFilterApplication(currentPage.filter, targets)
            }
        }
    }

    fun onSelectFilter(filter: FilterType, currentPage: Page) {
        val applyToAll = filterState.value.applyToAll
        val targets = if (applyToAll) {
            uiState.value.pages
        } else {
            listOf(currentPage)
        }
        launchFilterApplication(filter, targets)
    }

    private fun launchFilterApplication(
        filter: FilterType,
        targets: List<Page>,
    ) {
        if (targets.isEmpty()) return
        applyFilterJob?.cancel()
        applyFilterJob = viewModelScope.launch {
            filterState.value = filterState.value.copy(
                isApplying = true,
                progressDone = 0,
                progressTotal = targets.size,
            )
            val result = if (targets.size == 1) {
                applyPageFilterUseCase.applyToPage(targets.first(), filter).map { Unit }
            } else {
                applyPageFilterUseCase.applyToAllPages(targets, filter) { done, total ->
                    filterState.value = filterState.value.copy(
                        progressDone = done,
                        progressTotal = total,
                    )
                }
            }
            filterState.value = filterState.value.copy(
                isApplying = false,
                progressDone = 0,
                progressTotal = 0,
            )
            if (result.isFailure) {
                _events.tryEmit(PageEditorEvent.ShowMessage(R.string.filters_error))
            }
        }
    }

    private fun ensurePreviewsForPage(page: Page) {
        val sourceFile = File(page.editableSourcePath)
        val key = "${page.id}:${sourceFile.absolutePath}:${sourceFile.lastModified()}"
        if (key == cachedPreviewKey && filterState.value.previews.isNotEmpty()) return

        previewJob?.cancel()
        cachedPreviewKey = key
        filterState.value = filterState.value.copy(
            isGeneratingPreviews = true,
            previews = emptyMap(),
        )
        previewJob = viewModelScope.launch {
            val generated = filterProcessor.generatePreviews(sourceFile, maxDimensionPx = 400)
            if (cachedPreviewKey != key) {
                generated.values.forEach { if (!it.isRecycled) it.recycle() }
                return@launch
            }
            val oldBitmaps = rawPreviewBitmaps
            rawPreviewBitmaps = generated
            filterState.value = filterState.value.copy(
                isGeneratingPreviews = false,
                previews = generated.mapValues { (_, bmp) -> bmp.asImageBitmap() },
            )
            oldBitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    fun onDeletePageRequested(page: Page) {
        if (uiState.value.pages.size <= 1) {
            showDeleteDocumentSheet.value = true
            return
        }

        viewModelScope.launch {
            flushPendingDeletedPage()
            val deleted = repository.deletePageKeepingFiles(page.id) ?: return@launch
            pendingDeletedPage = deleted
            _events.tryEmit(PageEditorEvent.ShowUndoDelete(deleted.position))
            undoExpiryJob = viewModelScope.launch {
                delay(UNDO_TIMEOUT_MS)
                val expired = pendingDeletedPage
                if (expired != null && expired.id == deleted.id) {
                    pendingDeletedPage = null
                    repository.purgePageFiles(expired)
                    _events.tryEmit(PageEditorEvent.DismissUndoSnackbar)
                }
            }
        }
    }

    fun onUndoDeletePage() {
        val toRestore = pendingDeletedPage ?: return
        undoExpiryJob?.cancel()
        undoExpiryJob = null
        pendingDeletedPage = null
        viewModelScope.launch {
            repository.restorePage(toRestore)
            _events.tryEmit(PageEditorEvent.ScrollToPage(toRestore.position))
        }
    }

    fun onDismissDeleteDocument() {
        showDeleteDocumentSheet.value = false
    }

    fun onConfirmDeleteDocument() {
        showDeleteDocumentSheet.value = false
        viewModelScope.launch {
            flushPendingDeletedPage()
            repository.deleteDocument(documentId)
            _events.tryEmit(PageEditorEvent.NavigateBack)
        }
    }

    fun onAdditionalPagesCaptured(pageUris: List<Uri>) {
        if (pageUris.isEmpty() || isBusy.value) return
        viewModelScope.launch {
            isBusy.value = true
            val currentCount = uiState.value.pages.size
            val result = appendScannedPagesUseCase(documentId, pageUris, currentCount)
            isBusy.value = false
            result.fold(
                onSuccess = { firstAddedIndex ->
                    _events.tryEmit(PageEditorEvent.ScrollToPage(firstAddedIndex))
                },
                onFailure = {
                    _events.tryEmit(PageEditorEvent.ShowMessage(R.string.editor_add_pages_error))
                },
            )
        }
    }

    fun onScanLaunchError(@StringRes messageResId: Int) {
        _events.tryEmit(PageEditorEvent.ShowMessage(messageResId))
    }

    fun onOpenExport() {
        val current = uiState.value
        if (current.pages.isEmpty()) return
        ocrLanguageRepository.refreshInstalled()
        val initialName = current.document?.name.orEmpty()
        exportState.value = exportState.value.copy(
            showSheet = true,
            fileName = initialName,
            fileNameError = PdfFileNameValidator.validate(initialName),
            estimatedSizeBytes = null,
        )
        viewModelScope.launch {
            val savedSettings = settingsRepository.settings.first()
            val downloadedCodes = ocrLanguageRepository.getDownloadedRecognitionCodes().toSet()
            val restoredLanguages = savedSettings.selectedOcrLanguages.filter { it in downloadedCodes }
            exportState.value = exportState.value.copy(
                pageSize = savedSettings.defaultPageSize,
                quality = savedSettings.defaultQuality,
                ocrEngine = savedSettings.ocrEngine,
                selectedOcrLanguages = restoredLanguages,
            )
            refreshEstimatedSize(current.pages, savedSettings.defaultQuality)
        }
    }

    fun onDismissExport() {
        if (exportState.value.isExporting) return
        estimateJob?.cancel()
        exportState.value = exportState.value.copy(showSheet = false)
    }

    fun onExportFileNameChanged(newName: String) {
        exportState.value = exportState.value.copy(
            fileName = newName,
            fileNameError = PdfFileNameValidator.validate(newName),
        )
    }

    fun onExportPageSizeSelected(pageSize: PdfPageSize) {
        exportState.value = exportState.value.copy(pageSize = pageSize)
    }

    fun onExportQualitySelected(quality: PdfQuality) {
        if (exportState.value.quality == quality) return
        exportState.value = exportState.value.copy(
            quality = quality,
            estimatedSizeBytes = null,
        )
        refreshEstimatedSize(uiState.value.pages, quality)
    }

    fun onToggleExportOcr(enabled: Boolean) {
        if (exportState.value.enableOcr == enabled) return
        exportState.value = exportState.value.copy(enableOcr = enabled)
        refreshEstimatedSize(uiState.value.pages, exportState.value.quality, enabled)
    }

    fun onExportOcrEngineSelected(engine: OcrEngine) {
        if (exportState.value.ocrEngine == engine) return
        exportState.value = exportState.value.copy(ocrEngine = engine)
        viewModelScope.launch {
            settingsRepository.updateOcrEngine(engine)
        }
    }

    fun onToggleExportOcrLanguage(code: String) {
        val current = uiState.value.exportSelectedOcrLanguages
        val updatedSet = if (code in current) {
            current.toMutableSet().apply { remove(code) }
        } else {
            current.toMutableSet().apply { add(code) }
        }
        val ordered = OcrLanguageCatalog.recognitionLanguages
            .map { it.code }
            .filter { it in updatedSet }
        exportState.value = exportState.value.copy(selectedOcrLanguages = ordered)
        viewModelScope.launch {
            settingsRepository.updateSelectedOcrLanguages(ordered)
        }
    }

    fun onCopyPageText(page: Page) {
        if (isBusy.value) return
        val cached = page.ocrText?.trim()
        if (!cached.isNullOrEmpty()) {
            _events.tryEmit(PageEditorEvent.CopyTextToClipboard(cached))
            _events.tryEmit(PageEditorEvent.ShowMessage(R.string.editor_ocr_copied))
            return
        }

        viewModelScope.launch {
            isBusy.value = true
            try {
                val savedSettings = settingsRepository.settings.first()
                val downloaded = ocrLanguageRepository.getDownloadedRecognitionCodes()
                val activeLanguages = savedSettings.selectedOcrLanguages
                    .filter { it in downloaded }
                    .ifEmpty { downloaded.take(1) }
                val effectiveEngine =
                    if (savedSettings.ocrEngine == OcrEngine.PRECISE && activeLanguages.isNotEmpty()) {
                        OcrEngine.PRECISE
                    } else {
                        OcrEngine.RAPID
                    }
                val result = pageOcrEngine.recognizePage(
                    imageFile = File(page.displayPath),
                    extraRotationDegrees = page.rotation,
                    engine = effectiveEngine,
                    languageCodes = activeLanguages,
                )
                repository.updatePageOcrText(page.id, result.fullText)
                isBusy.value = false
                if (result.fullText.isBlank()) {
                    _events.tryEmit(PageEditorEvent.ShowMessage(R.string.editor_ocr_no_text))
                } else {
                    _events.tryEmit(PageEditorEvent.CopyTextToClipboard(result.fullText))
                    _events.tryEmit(PageEditorEvent.ShowMessage(R.string.editor_ocr_copied))
                }
            } catch (_: Throwable) {
                isBusy.value = false
                _events.tryEmit(PageEditorEvent.ShowMessage(R.string.editor_ocr_error))
            }
        }
    }

    fun onSavePdf() {
        launchExport(share = false)
    }

    fun onSharePdf() {
        launchExport(share = true)
    }

    fun onCancelExport() {
        if (!exportState.value.isExporting) return
        exportJob?.cancel()
        exportJob = null
        exportState.value = exportState.value.copy(
            isExporting = false,
            progressDone = 0,
            progressTotal = 0,
        )
        _events.tryEmit(PageEditorEvent.ShowMessage(R.string.export_cancelled))
    }

    fun onStoragePermissionDenied() {
        _events.tryEmit(PageEditorEvent.ShowMessage(R.string.export_permission_denied))
    }

    private fun refreshEstimatedSize(
        pages: List<Page>,
        quality: PdfQuality,
        enableOcr: Boolean = exportState.value.enableOcr,
    ) {
        estimateJob?.cancel()
        if (pages.isEmpty()) {
            exportState.value = exportState.value.copy(estimatedSizeBytes = 0L)
            return
        }
        estimateJob = viewModelScope.launch {
            val estimate = exportDocumentPdfUseCase.estimateSizeBytes(pages, quality, enableOcr)
            exportState.value = exportState.value.copy(estimatedSizeBytes = estimate)
        }
    }

    private fun launchExport(share: Boolean) {
        val currentUi = uiState.value
        val currentExport = exportState.value
        val pages = currentUi.pages
        if (currentExport.isExporting || pages.isEmpty()) return

        val validationError = PdfFileNameValidator.validate(currentExport.fileName)
        if (validationError != null) {
            exportState.value = currentExport.copy(fileNameError = validationError)
            return
        }

        val activeLanguages = currentUi.exportSelectedOcrLanguages
        if (currentExport.enableOcr &&
            currentExport.ocrEngine == OcrEngine.PRECISE &&
            activeLanguages.isEmpty()
        ) {
            return
        }

        val options = PdfExportOptions(
            pageSize = currentExport.pageSize,
            quality = currentExport.quality,
            enableOcr = currentExport.enableOcr,
            ocrEngine = currentExport.ocrEngine,
            ocrLanguages = activeLanguages,
        )
        exportJob?.cancel()
        exportJob = viewModelScope.launch {
            exportState.value = exportState.value.copy(
                isExporting = true,
                progressDone = 0,
                progressTotal = pages.size,
            )
            val progressCallback: (Int, Int) -> Unit = { done, total ->
                exportState.value = exportState.value.copy(
                    progressDone = done,
                    progressTotal = total,
                )
            }
            try {
                val result = if (share) {
                    exportDocumentPdfUseCase.sharePdf(
                        documentId = documentId,
                        pages = pages,
                        rawName = currentExport.fileName,
                        options = options,
                        onProgress = progressCallback,
                    )
                } else {
                    exportDocumentPdfUseCase.savePdf(
                        documentId = documentId,
                        pages = pages,
                        rawName = currentExport.fileName,
                        options = options,
                        onProgress = progressCallback,
                    )
                }

                result.fold(
                    onSuccess = { exported ->
                        exportState.value = exportState.value.copy(
                            isExporting = false,
                            showSheet = false,
                            progressDone = 0,
                            progressTotal = 0,
                        )
                        if (share) {
                            _events.tryEmit(
                                PageEditorEvent.SharePdf(
                                    uri = exported.uri.toUri(),
                                    displayFileName = exported.displayFileName,
                                ),
                            )
                        } else {
                            _events.tryEmit(
                                PageEditorEvent.ShowFormattedMessage(
                                    messageResId = R.string.export_saved_message,
                                    formatArg = exported.displayFileName,
                                ),
                            )
                        }
                    },
                    onFailure = {
                        exportState.value = exportState.value.copy(
                            isExporting = false,
                            progressDone = 0,
                            progressTotal = 0,
                        )
                        _events.tryEmit(PageEditorEvent.ShowMessage(R.string.export_error))
                    },
                )
            } catch (_: CancellationException) {
                exportState.value = exportState.value.copy(
                    isExporting = false,
                    progressDone = 0,
                    progressTotal = 0,
                )
            }
        }
    }

    private suspend fun flushPendingDeletedPage() {
        undoExpiryJob?.cancel()
        undoExpiryJob = null
        val stale = pendingDeletedPage ?: return
        pendingDeletedPage = null
        repository.purgePageFiles(stale)
    }

    override fun onCleared() {
        undoExpiryJob?.cancel()
        previewJob?.cancel()
        applyFilterJob?.cancel()
        estimateJob?.cancel()
        exportJob?.cancel()
        rawPreviewBitmaps.values.forEach { if (!it.isRecycled) it.recycle() }
        rawPreviewBitmaps = emptyMap()
        val stale = pendingDeletedPage
        pendingDeletedPage = null
        if (stale != null) {
            CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
                repository.purgePageFiles(stale)
            }
        }
        super.onCleared()
    }

    companion object {
        const val UNDO_TIMEOUT_MS = 5_000L
    }
}
