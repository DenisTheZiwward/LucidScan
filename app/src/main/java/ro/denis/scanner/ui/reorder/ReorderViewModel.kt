package ro.denis.scanner.ui.reorder

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.usecase.AppendScannedPagesUseCase
import ro.denis.scanner.ui.navigation.ScannerRoute
import javax.inject.Inject

/** One-shot UI events emitted by [ReorderViewModel]. */
sealed interface ReorderEvent {
    data class ShowMessage(@param:StringRes val messageResId: Int) : ReorderEvent
}

/**
 * ViewModel for the Reorder Pages screen.
 *
 * Maintains a responsive in-memory ordering while a page is actively dragged so Room updates
 * never fight ongoing drag gestures, and persists the new page positions to Room on drop.
 */
@HiltViewModel
class ReorderViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: DocumentRepository,
    private val appendScannedPagesUseCase: AppendScannedPagesUseCase,
) : ViewModel() {

    val documentId: Long = checkNotNull(
        savedStateHandle.get<Long>(ScannerRoute.REORDER_ARG_ID),
    )

    private val persistedPages = MutableStateFlow<List<Page>>(emptyList())
    private val isLoaded = MutableStateFlow(false)
    private val localOrder = MutableStateFlow<List<Page>?>(null)
    private val isBusy = MutableStateFlow(false)

    private val _events = MutableSharedFlow<ReorderEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<ReorderEvent> = _events.asSharedFlow()

    private var isDragging = false
    private var hasPendingReorder = false
    private var committedOrderIds: List<Long>? = null
    private var commitJob: Job? = null

    val uiState: StateFlow<ReorderUiState> = combine(
        persistedPages,
        localOrder,
        isLoaded,
        isBusy,
    ) { dbPages, pendingOrder, loaded, busy ->
        ReorderUiState(
            pages = pendingOrder ?: dbPages,
            isLoading = !loaded,
            isBusy = busy,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ReorderUiState(),
    )

    init {
        viewModelScope.launch {
            repository.observePages(documentId).collect { dbPages ->
                persistedPages.value = dbPages
                isLoaded.value = true
                if (!isDragging) {
                    val expectedIds = committedOrderIds
                    val dbIds = dbPages.map { it.id }
                    if (
                        expectedIds == null ||
                        dbIds == expectedIds ||
                        dbPages.size != localOrder.value?.size
                    ) {
                        localOrder.value = null
                        committedOrderIds = null
                    }
                }
            }
        }
    }

    fun onDragStarted() {
        isDragging = true
    }

    fun onMove(fromIndex: Int, toIndex: Int) {
        val current = localOrder.value ?: persistedPages.value
        if (fromIndex !in current.indices || toIndex !in current.indices || fromIndex == toIndex) {
            return
        }
        val reordered = current.toMutableList().apply {
            add(toIndex, removeAt(fromIndex))
        }.mapIndexed { index, page ->
            page.copy(position = index)
        }
        localOrder.value = reordered
        hasPendingReorder = true
    }

    fun onDragStopped() {
        isDragging = false
        if (!hasPendingReorder) {
            if (committedOrderIds == null) {
                localOrder.value = null
            }
            return
        }

        val ordered = localOrder.value ?: return
        val orderedIds = ordered.map { it.id }
        hasPendingReorder = false
        committedOrderIds = orderedIds

        val previousJob = commitJob
        commitJob = viewModelScope.launch {
            previousJob?.join()
            try {
                withContext(NonCancellable) {
                    repository.reorderPages(documentId, orderedIds)
                }
            } catch (_: Throwable) {
                if (committedOrderIds == orderedIds) {
                    committedOrderIds = null
                    localOrder.value = null
                }
                _events.tryEmit(ReorderEvent.ShowMessage(R.string.reorder_save_error))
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
            if (result.isFailure) {
                _events.tryEmit(ReorderEvent.ShowMessage(R.string.editor_add_pages_error))
            }
        }
    }

    fun onScanLaunchError(@StringRes messageResId: Int) {
        _events.tryEmit(ReorderEvent.ShowMessage(messageResId))
    }
}
