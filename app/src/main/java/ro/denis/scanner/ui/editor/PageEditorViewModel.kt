package ro.denis.scanner.ui.editor

import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.StringRes
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.usecase.AppendScannedPagesUseCase
import ro.denis.scanner.domain.usecase.ApplyPageFilterUseCase
import ro.denis.scanner.domain.usecase.ReplacePageFromScanUseCase
import ro.denis.scanner.processing.filters.PageFilterProcessor
import ro.denis.scanner.ui.navigation.ScannerRoute
import java.io.File
import javax.inject.Inject

/** One-shot events emitted by [PageEditorViewModel]. */
sealed interface PageEditorEvent {
    data class ShowMessage(@param:StringRes val messageResId: Int) : PageEditorEvent
    data class ShowUndoDelete(val restoredPosition: Int) : PageEditorEvent
    data object DismissUndoSnackbar : PageEditorEvent
    data class ScrollToPage(val index: Int) : PageEditorEvent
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

/**
 * ViewModel managing page rotation, recropping, deletion with 5s Undo, appending, renaming, and
 * OpenCV filter previews/application.
 */
@HiltViewModel
class PageEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: DocumentRepository,
    private val appendScannedPagesUseCase: AppendScannedPagesUseCase,
    private val replacePageFromScanUseCase: ReplacePageFromScanUseCase,
    private val filterProcessor: PageFilterProcessor,
    private val applyPageFilterUseCase: ApplyPageFilterUseCase,
) : ViewModel() {

    val documentId: Long = checkNotNull(
        savedStateHandle.get<Long>(ScannerRoute.PAGE_EDITOR_ARG_ID),
    )

    private val isBusy = MutableStateFlow(false)
    private val showRenameSheet = MutableStateFlow(false)
    private val showDeleteDocumentSheet = MutableStateFlow(false)
    private val filterState = MutableStateFlow(FilterUiStateSlice())

    private val _events = MutableSharedFlow<PageEditorEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PageEditorEvent> = _events.asSharedFlow()

    private var pendingDeletedPage: Page? = null
    private var undoExpiryJob: Job? = null
    private var previewJob: Job? = null
    private var applyFilterJob: Job? = null
    private var cachedPreviewKey: String? = null
    private var rawPreviewBitmaps: Map<FilterType, Bitmap> = emptyMap()

    val uiState: StateFlow<PageEditorUiState> = combine(
        repository.observeDocument(documentId),
        repository.observePages(documentId),
        isBusy,
        showRenameSheet,
        showDeleteDocumentSheet,
        filterState,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val document = values[0] as Document?
        @Suppress("UNCHECKED_CAST")
        val pages = values[1] as List<Page>
        val busy = values[2] as Boolean
        val renameVisible = values[3] as Boolean
        val deleteVisible = values[4] as Boolean
        val filters = values[5] as FilterUiStateSlice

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
        val sourceFile = File(page.originalPath)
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

    fun onRecropPageCaptured(pageId: Long, pageUri: Uri) {
        if (isBusy.value) return
        viewModelScope.launch {
            isBusy.value = true
            val result = replacePageFromScanUseCase(documentId, pageId, pageUri)
            isBusy.value = false
            if (result.isSuccess) {
                cachedPreviewKey = null
            } else {
                _events.tryEmit(PageEditorEvent.ShowMessage(R.string.editor_recrop_error))
            }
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

    fun onStubActionClick(@StringRes messageResId: Int) {
        _events.tryEmit(PageEditorEvent.ShowMessage(messageResId))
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
