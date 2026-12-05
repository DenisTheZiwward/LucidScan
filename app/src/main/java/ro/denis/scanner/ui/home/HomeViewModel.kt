package ro.denis.scanner.ui.home

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ro.denis.scanner.R
import ro.denis.scanner.data.seed.DebugSeeder
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.usecase.ImportScannedPagesUseCase
import javax.inject.Inject

/** One-shot events emitted by [HomeViewModel]. */
sealed interface HomeEvent {
    data class NavigateToEditor(val documentId: Long) : HomeEvent
    data class ShowMessage(@param:StringRes val messageResId: Int) : HomeEvent
}

/** ViewModel backing the Home document list, search, rename, delete, and scan import flows. */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: DocumentRepository,
    private val debugSeeder: DebugSeeder,
    private val importScannedPagesUseCase: ImportScannedPagesUseCase,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val seededReady = MutableStateFlow(false)
    private val isImporting = MutableStateFlow(false)
    private val menuDocument = MutableStateFlow<Document?>(null)
    private val renameDocument = MutableStateFlow<Document?>(null)
    private val deleteDocument = MutableStateFlow<Document?>(null)

    private val _events = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<HomeEvent> = _events.asSharedFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val documentsFlow = searchQuery.flatMapLatest { query ->
        repository.observeDocuments(query)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        documentsFlow,
        searchQuery,
        seededReady,
        isImporting,
        menuDocument,
        renameDocument,
        deleteDocument,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val docs = values[0] as List<Document>
        val query = values[1] as String
        val ready = values[2] as Boolean
        val importing = values[3] as Boolean
        val menuDoc = values[4] as Document?
        val renameDoc = values[5] as Document?
        val deleteDoc = values[6] as Document?

        HomeUiState(
            documents = docs,
            searchQuery = query,
            isLoading = !ready,
            isImporting = importing,
            menuDocument = menuDoc,
            renameDocument = renameDoc,
            deleteDocument = deleteDoc,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(),
    )

    init {
        viewModelScope.launch {
            debugSeeder.seedIfNeeded()
            seededReady.value = true
        }
    }

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onDocumentLongPress(document: Document) {
        menuDocument.value = document
    }

    fun onDismissMenu() {
        menuDocument.value = null
    }

    fun onRequestRename(document: Document) {
        menuDocument.value = null
        renameDocument.value = document
    }

    fun onDismissRename() {
        renameDocument.value = null
    }

    fun onConfirmRename(newName: String) {
        val target = renameDocument.value ?: return
        renameDocument.value = null
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed == target.name) return
        viewModelScope.launch {
            repository.renameDocument(target.id, trimmed)
        }
    }

    fun onRequestDelete(document: Document) {
        menuDocument.value = null
        deleteDocument.value = document
    }

    fun onDismissDelete() {
        deleteDocument.value = null
    }

    fun onConfirmDelete() {
        val target = deleteDocument.value ?: return
        deleteDocument.value = null
        viewModelScope.launch {
            repository.deleteDocument(target.id)
        }
    }

    fun onScanPagesCaptured(pageUris: List<Uri>) {
        if (pageUris.isEmpty() || isImporting.value) return
        viewModelScope.launch {
            isImporting.value = true
            val result = importScannedPagesUseCase(pageUris)
            isImporting.value = false
            result.fold(
                onSuccess = { documentId ->
                    _events.tryEmit(HomeEvent.NavigateToEditor(documentId))
                },
                onFailure = {
                    _events.tryEmit(HomeEvent.ShowMessage(R.string.scan_import_error))
                },
            )
        }
    }

    fun onScanLaunchError(@StringRes messageResId: Int) {
        _events.tryEmit(HomeEvent.ShowMessage(messageResId))
    }
}
