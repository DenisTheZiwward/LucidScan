package ro.denis.scanner.ui.merge

import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.StringRes
import androidx.core.net.toUri
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.MergePageItem
import ro.denis.scanner.domain.model.MergePdfSource
import ro.denis.scanner.domain.model.PdfMergePageSpec
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.usecase.ConvertPdfToEditableUseCase
import ro.denis.scanner.domain.usecase.DocumentNameFormatter
import ro.denis.scanner.domain.usecase.MergeDocumentsPdfUseCase
import ro.denis.scanner.domain.usecase.PdfConversionException
import ro.denis.scanner.processing.pdf.FileNameValidationError
import ro.denis.scanner.processing.pdf.PdfFileNameValidator
import ro.denis.scanner.processing.pdf.PdfPageThumbnailLoader
import ro.denis.scanner.ui.home.PdfConversionProgress
import ro.denis.scanner.ui.navigation.ScannerRoute
import javax.inject.Inject

/** One-shot events emitted by [MergeViewModel]. */
sealed interface MergeEvent {
    data class ShowMessage(@param:StringRes val messageResId: Int) : MergeEvent
    data class ShowFormattedMessage(
        @param:StringRes val messageResId: Int,
        val formatArg: String,
    ) : MergeEvent

    data object ShowUndoDeletePage : MergeEvent
    data object DismissUndoSnackbar : MergeEvent
    data class ShareMergedPdf(val uri: Uri, val displayFileName: String) : MergeEvent
    data class OpenEditableDocument(val documentId: Long) : MergeEvent
    data object NavigateDone : MergeEvent
}

private data class DeletedMergePage(
    val item: MergePageItem,
    val index: Int,
)

/**
 * ViewModel orchestrating multi-PDF merging: loading pages from chosen PDFs without page limits,
 * reordering source PDFs or individual pages, rotating pages 90°, deleting with 5s Undo, lazy
 * `PdfRenderer` thumbnails, and non-rasterizing PdfBox export.
 */
@HiltViewModel
class MergeViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: DocumentRepository,
    private val thumbnailLoader: PdfPageThumbnailLoader,
    private val mergeDocumentsPdfUseCase: MergeDocumentsPdfUseCase,
    private val convertPdfToEditableUseCase: ConvertPdfToEditableUseCase,
) : ViewModel() {

    private val requestedDocIds: List<Long> = savedStateHandle
        .get<String>(ScannerRoute.MERGE_ARG_IDS)
        .orEmpty()
        .split(",")
        .mapNotNull { it.trim().toLongOrNull() }
        .distinct()

    private val _uiState = MutableStateFlow(MergeUiState())
    val uiState: StateFlow<MergeUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<MergeEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<MergeEvent> = _events.asSharedFlow()

    private var pendingDeletedPage: DeletedMergePage? = null
    private var undoExpiryJob: Job? = null
    private var mergeExportJob: Job? = null
    private var conversionJob: Job? = null

    init {
        loadSourcesAndPages()
    }

    private fun loadSourcesAndPages() {
        viewModelScope.launch {
            if (requestedDocIds.isEmpty()) {
                _uiState.update { it.copy(isLoading = false) }
                _events.tryEmit(MergeEvent.ShowMessage(R.string.merge_load_error))
                return@launch
            }

            val loadedSources = mutableListOf<MergePdfSource>()
            val loadedPages = mutableListOf<MergePageItem>()
            var hadLoadFailure = false

            requestedDocIds.forEachIndexed { index, docId ->
                val doc = repository.getDocumentById(docId)
                val uri = doc?.pdfUri
                if (doc == null || uri.isNullOrBlank()) {
                    hadLoadFailure = true
                    return@forEachIndexed
                }
                val count = runCatching { thumbnailLoader.getPageCount(uri) }.getOrDefault(0)
                if (count <= 0) {
                    hadLoadFailure = true
                    return@forEachIndexed
                }

                loadedSources += MergePdfSource(
                    documentId = doc.id,
                    name = doc.name,
                    pdfUri = uri,
                    colorIndex = index,
                    totalPages = count,
                )
                for (pageIndex in 0 until count) {
                    loadedPages += MergePageItem(
                        id = "${doc.id}_$pageIndex",
                        sourceDocumentId = doc.id,
                        sourceName = doc.name,
                        sourceUri = uri,
                        sourcePageIndex = pageIndex,
                        colorIndex = index,
                        rotationDegrees = 0,
                    )
                }
            }

            _uiState.update {
                it.copy(
                    isLoading = false,
                    sources = loadedSources,
                    pages = loadedPages,
                )
            }
            if (hadLoadFailure) {
                _events.tryEmit(MergeEvent.ShowMessage(R.string.merge_load_error))
            }
        }
    }

    suspend fun loadThumbnail(sourceUri: String, pageIndex: Int): Bitmap? =
        thumbnailLoader.loadThumbnail(sourceUri, pageIndex)

    suspend fun loadHighResPage(sourceUri: String, pageIndex: Int): Bitmap? =
        thumbnailLoader.loadThumbnail(sourceUri, pageIndex, targetWidthPx = HIGH_RES_PREVIEW_WIDTH_PX)

    fun onMoveSource(fromIndex: Int, toIndex: Int) {
        _uiState.update { current ->
            val sources = current.sources
            if (fromIndex !in sources.indices || toIndex !in sources.indices || fromIndex == toIndex) {
                return@update current
            }
            val reorderedSources = sources.toMutableList().apply {
                add(toIndex, removeAt(fromIndex))
            }
            val pagesBySource = current.pages.groupBy { it.sourceDocumentId }
            val regroupedPages = reorderedSources.flatMap { source ->
                pagesBySource[source.documentId].orEmpty()
            }
            current.copy(sources = reorderedSources, pages = regroupedPages)
        }
    }

    fun onMovePage(fromIndex: Int, toIndex: Int) {
        _uiState.update { current ->
            val pages = current.pages
            if (fromIndex !in pages.indices || toIndex !in pages.indices || fromIndex == toIndex) {
                return@update current
            }
            val mutable = pages.toMutableList().apply {
                add(toIndex, removeAt(fromIndex))
            }
            current.copy(pages = mutable)
        }
    }

    fun onRotatePage(pageId: String) {
        _uiState.update { current ->
            val updated = current.pages.map { item ->
                if (item.id == pageId) {
                    item.copy(rotationDegrees = (item.rotationDegrees + 90) % 360)
                } else {
                    item
                }
            }
            current.copy(pages = updated)
        }
    }

    fun onDeletePage(pageId: String) {
        val currentPages = _uiState.value.pages
        val index = currentPages.indexOfFirst { it.id == pageId }
        if (index < 0) return
        val removed = currentPages[index]

        undoExpiryJob?.cancel()
        pendingDeletedPage = DeletedMergePage(removed, index)
        _uiState.update { state ->
            state.copy(pages = state.pages.filterNot { it.id == pageId })
        }
        _events.tryEmit(MergeEvent.ShowUndoDeletePage)

        undoExpiryJob = viewModelScope.launch {
            delay(UNDO_TIMEOUT_MS)
            val currentPending = pendingDeletedPage
            if (currentPending != null && currentPending.item.id == removed.id) {
                pendingDeletedPage = null
                _events.tryEmit(MergeEvent.DismissUndoSnackbar)
            }
        }
    }

    fun onUndoDeletePage() {
        val pending = pendingDeletedPage ?: return
        undoExpiryJob?.cancel()
        undoExpiryJob = null
        pendingDeletedPage = null
        _uiState.update { state ->
            val mutable = state.pages.toMutableList()
            val insertAt = pending.index.coerceIn(0, mutable.size)
            mutable.add(insertAt, pending.item)
            state.copy(pages = mutable)
        }
        _events.tryEmit(MergeEvent.DismissUndoSnackbar)
    }

    fun onOpenExport() {
        val pages = _uiState.value.pages
        if (pages.isEmpty()) {
            _events.tryEmit(MergeEvent.ShowMessage(R.string.merge_empty_error))
            return
        }
        val defaultName = DocumentNameFormatter.defaultMergedName()
        _uiState.update {
            it.copy(
                showExportSheet = true,
                exportFileName = defaultName,
                exportFileNameError = PdfFileNameValidator.validate(defaultName),
            )
        }
    }

    fun onDismissExport() {
        if (_uiState.value.isMerging) return
        _uiState.update { it.copy(showExportSheet = false) }
    }

    fun onExportFileNameChanged(newName: String) {
        _uiState.update {
            it.copy(
                exportFileName = newName,
                exportFileNameError = PdfFileNameValidator.validate(newName),
            )
        }
    }

    fun onSaveMergedPdf() {
        launchMergeExport(share = false)
    }

    fun onShareMergedPdf() {
        launchMergeExport(share = true)
    }

    fun onStoragePermissionDenied() {
        _events.tryEmit(MergeEvent.ShowMessage(R.string.export_permission_denied))
    }

    fun onCancelMerge() {
        if (!_uiState.value.isMerging) return
        mergeExportJob?.cancel()
        mergeExportJob = null
        _uiState.update {
            it.copy(
                isMerging = false,
                progressDone = 0,
                progressTotal = 0,
            )
        }
        _events.tryEmit(MergeEvent.ShowMessage(R.string.merge_cancelled))
    }

    private fun launchMergeExport(share: Boolean) {
        val current = _uiState.value
        if (current.isMerging || current.pages.isEmpty()) return

        val validationError = PdfFileNameValidator.validate(current.exportFileName)
        if (validationError != null) {
            _uiState.update { it.copy(exportFileNameError = validationError) }
            return
        }

        val pageSpecs = current.pages.map { item ->
            PdfMergePageSpec(
                sourceUri = item.sourceUri,
                pageIndex = item.sourcePageIndex,
                extraRotationDegrees = item.rotationDegrees,
            )
        }

        mergeExportJob?.cancel()
        mergeExportJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isMerging = true,
                    progressDone = 0,
                    progressTotal = pageSpecs.size,
                )
            }
            val progressCallback: (Int, Int) -> Unit = { done, total ->
                _uiState.update {
                    it.copy(
                        progressDone = done,
                        progressTotal = total,
                    )
                }
            }

            try {
                val result = if (share) {
                    mergeDocumentsPdfUseCase.shareMergedPdf(
                        pages = pageSpecs,
                        rawName = current.exportFileName,
                        onProgress = progressCallback,
                    )
                } else {
                    mergeDocumentsPdfUseCase.saveMergedPdf(
                        pages = pageSpecs,
                        rawName = current.exportFileName,
                        onProgress = progressCallback,
                    )
                }

                result.fold(
                    onSuccess = { outcome ->
                        _uiState.update {
                            it.copy(
                                isMerging = false,
                                showExportSheet = false,
                                progressDone = 0,
                                progressTotal = 0,
                            )
                        }
                        if (share) {
                            _events.tryEmit(
                                MergeEvent.ShareMergedPdf(
                                    uri = outcome.exportResult.uri.toUri(),
                                    displayFileName = outcome.exportResult.displayFileName,
                                ),
                            )
                        } else {
                            _events.tryEmit(
                                MergeEvent.ShowFormattedMessage(
                                    messageResId = R.string.export_saved_message,
                                    formatArg = outcome.exportResult.displayFileName,
                                ),
                            )
                        }
                        _events.tryEmit(MergeEvent.NavigateDone)
                    },
                    onFailure = {
                        _uiState.update {
                            it.copy(
                                isMerging = false,
                                progressDone = 0,
                                progressTotal = 0,
                            )
                        }
                        _events.tryEmit(MergeEvent.ShowMessage(R.string.merge_error))
                    },
                )
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        isMerging = false,
                        progressDone = 0,
                        progressTotal = 0,
                    )
                }
            }
        }
    }

    fun onConvertToEditableClick() {
        val sources = _uiState.value.sources
        if (sources.size != 1 || conversionJob?.isActive == true) return
        val sourceDocId = sources.first().documentId
        conversionJob = viewModelScope.launch {
            _uiState.update { it.copy(conversionProgress = PdfConversionProgress(0, 0)) }
            try {
                val result = convertPdfToEditableUseCase.convertExistingDocument(
                    sourceDocumentId = sourceDocId,
                ) { done, total ->
                    _uiState.update {
                        it.copy(conversionProgress = PdfConversionProgress(done, total))
                    }
                }
                result.fold(
                    onSuccess = { newDocId ->
                        _events.tryEmit(MergeEvent.OpenEditableDocument(newDocId))
                    },
                    onFailure = { error ->
                        val msgRes = if (error is PdfConversionException.EncryptedPdf) {
                            R.string.pdf_convert_encrypted_error
                        } else {
                            R.string.pdf_convert_error
                        }
                        _events.tryEmit(MergeEvent.ShowMessage(msgRes))
                    },
                )
            } finally {
                _uiState.update { it.copy(conversionProgress = null) }
                conversionJob = null
            }
        }
    }

    fun onCancelConversion() {
        conversionJob?.cancel()
        conversionJob = null
        _uiState.update { it.copy(conversionProgress = null) }
    }

    override fun onCleared() {
        undoExpiryJob?.cancel()
        mergeExportJob?.cancel()
        conversionJob?.cancel()
        thumbnailLoader.release()
        super.onCleared()
    }

    private companion object {
        const val UNDO_TIMEOUT_MS = 5_000L
        const val HIGH_RES_PREVIEW_WIDTH_PX = 1400
    }
}
