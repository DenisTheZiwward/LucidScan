package ro.denis.scanner.ui.editor

import android.net.Uri
import androidx.annotation.StringRes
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
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.usecase.AppendScannedPagesUseCase
import ro.denis.scanner.domain.usecase.ReplacePageFromScanUseCase
import ro.denis.scanner.ui.navigation.ScannerRoute
import javax.inject.Inject

/** One-shot events emitted by [PageEditorViewModel]. */
sealed interface PageEditorEvent {
    data class ShowMessage(@param:StringRes val messageResId: Int) : PageEditorEvent
    data class ShowUndoDelete(val restoredPosition: Int) : PageEditorEvent
    data object DismissUndoSnackbar : PageEditorEvent
    data class ScrollToPage(val index: Int) : PageEditorEvent
    data object NavigateBack : PageEditorEvent
}

/** ViewModel managing page rotation, recropping, deletion with 5s Undo, appending, and renaming. */
@HiltViewModel
class PageEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: DocumentRepository,
    private val appendScannedPagesUseCase: AppendScannedPagesUseCase,
    private val replacePageFromScanUseCase: ReplacePageFromScanUseCase,
) : ViewModel() {

    val documentId: Long = checkNotNull(
        savedStateHandle.get<Long>(ScannerRoute.PAGE_EDITOR_ARG_ID),
    )

    private val isBusy = MutableStateFlow(false)
    private val showRenameSheet = MutableStateFlow(false)
    private val showDeleteDocumentSheet = MutableStateFlow(false)

    private val _events = MutableSharedFlow<PageEditorEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<PageEditorEvent> = _events.asSharedFlow()

    private var pendingDeletedPage: Page? = null
    private var undoExpiryJob: Job? = null

    val uiState: StateFlow<PageEditorUiState> = combine(
        repository.observeDocument(documentId),
        repository.observePages(documentId),
        isBusy,
        showRenameSheet,
        showDeleteDocumentSheet,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val document = values[0] as Document?
        @Suppress("UNCHECKED_CAST")
        val pages = values[1] as List<Page>
        val busy = values[2] as Boolean
        val renameVisible = values[3] as Boolean
        val deleteVisible = values[4] as Boolean

        PageEditorUiState(
            document = document,
            pages = pages,
            isLoading = false,
            isBusy = busy,
            showRenameSheet = renameVisible,
            showDeleteDocumentSheet = deleteVisible,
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
            if (result.isFailure) {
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
