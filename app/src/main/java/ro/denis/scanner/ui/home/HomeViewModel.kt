package ro.denis.scanner.ui.home

import android.net.Uri
import androidx.annotation.StringRes
import androidx.core.net.toUri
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ro.denis.scanner.R
import ro.denis.scanner.data.seed.DebugSeeder
import ro.denis.scanner.data.storage.PdfAvailabilityChecker
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.PdfExportOptions
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.repository.SettingsRepository
import ro.denis.scanner.domain.usecase.ExportDocumentPdfUseCase
import ro.denis.scanner.domain.usecase.ImportExternalPdfUseCase
import ro.denis.scanner.domain.usecase.ImportScannedPagesUseCase
import javax.inject.Inject

/** One-shot events emitted by [HomeViewModel]. */
sealed interface HomeEvent {
    data class NavigateToEditor(val documentId: Long) : HomeEvent
    data class NavigateToMerge(val documentIds: List<Long>) : HomeEvent
    data class OpenExternalPdf(val uri: Uri, val title: String) : HomeEvent
    data class ShowMessage(@param:StringRes val messageResId: Int) : HomeEvent
}

/**
 * ViewModel backing the Home document list, search, ordered multi-select, external PDF import,
 * rename, batch delete, and pre-merge export check.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: DocumentRepository,
    private val debugSeeder: DebugSeeder,
    private val importScannedPagesUseCase: ImportScannedPagesUseCase,
    private val importExternalPdfUseCase: ImportExternalPdfUseCase,
    private val exportDocumentPdfUseCase: ExportDocumentPdfUseCase,
    private val settingsRepository: SettingsRepository,
    private val pdfAvailabilityChecker: PdfAvailabilityChecker,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val seededReady = MutableStateFlow(false)
    private val isImporting = MutableStateFlow(false)
    private val selectedDocumentIds = MutableStateFlow<List<Long>>(emptyList())
    private val renameDocument = MutableStateFlow<Document?>(null)
    private val deleteDocuments = MutableStateFlow<List<Document>>(emptyList())
    private val unexportedForMerge = MutableStateFlow<List<Document>>(emptyList())
    private val isExportingForMerge = MutableStateFlow(false)

    private var pendingMergeOrderedIds: List<Long> = emptyList()

    private val _events = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 8)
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
        selectedDocumentIds,
        renameDocument,
        deleteDocuments,
        unexportedForMerge,
        isExportingForMerge,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val docs = values[0] as List<Document>
        val query = values[1] as String
        val ready = values[2] as Boolean
        val importing = values[3] as Boolean
        @Suppress("UNCHECKED_CAST")
        val selectedIds = values[4] as List<Long>
        val renameDoc = values[5] as Document?
        @Suppress("UNCHECKED_CAST")
        val deleteDocs = values[6] as List<Document>
        @Suppress("UNCHECKED_CAST")
        val unexportedDocs = values[7] as List<Document>
        val exportingMerge = values[8] as Boolean

        val existingIds = docs.map { it.id }.toSet()
        val validSelection = if (query.isBlank()) {
            selectedIds.filter { it in existingIds }
        } else {
            selectedIds
        }

        HomeUiState(
            documents = docs,
            searchQuery = query,
            isLoading = !ready,
            isImporting = importing,
            selectedDocumentIds = validSelection,
            renameDocument = renameDoc,
            deleteDocuments = deleteDocs,
            unexportedForMerge = unexportedDocs,
            isExportingForMerge = exportingMerge,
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
        val current = selectedDocumentIds.value
        selectedDocumentIds.value = if (current.isEmpty()) {
            listOf(document.id)
        } else if (document.id in current) {
            current.filterNot { it == document.id }
        } else {
            current + document.id
        }
    }

    fun onDocumentClick(document: Document) {
        val current = selectedDocumentIds.value
        if (current.isNotEmpty()) {
            selectedDocumentIds.value = if (document.id in current) {
                current.filterNot { it == document.id }
            } else {
                current + document.id
            }
            return
        }

        viewModelScope.launch {
            val storedPages = repository.getStoredPageCount(document.id)
            if (storedPages > 0 || document.pdfUri.isNullOrBlank()) {
                _events.tryEmit(HomeEvent.NavigateToEditor(document.id))
            } else {
                _events.tryEmit(HomeEvent.OpenExternalPdf(document.pdfUri.toUri(), document.name))
            }
        }
    }

    fun onClearSelection() {
        selectedDocumentIds.value = emptyList()
    }

    fun onRequestRenameSelected() {
        val current = selectedDocumentIds.value
        if (current.size != 1) return
        val targetId = current.single()
        val doc = uiState.value.documents.firstOrNull { it.id == targetId } ?: return
        renameDocument.value = doc
    }

    fun onDismissRename() {
        renameDocument.value = null
    }

    fun onConfirmRename(newName: String) {
        val target = renameDocument.value ?: return
        renameDocument.value = null
        selectedDocumentIds.value = emptyList()
        val trimmed = newName.trim()
        if (trimmed.isEmpty() || trimmed == target.name) return
        viewModelScope.launch {
            repository.renameDocument(target.id, trimmed)
        }
    }

    fun onRequestDeleteSelected() {
        val current = selectedDocumentIds.value
        if (current.isEmpty()) return
        val byId = uiState.value.documents.associateBy { it.id }
        val targets = current.mapNotNull { byId[it] }
        if (targets.isNotEmpty()) {
            deleteDocuments.value = targets
        }
    }

    fun onDismissDelete() {
        deleteDocuments.value = emptyList()
    }

    fun onConfirmDelete() {
        val targets = deleteDocuments.value
        if (targets.isEmpty()) return
        deleteDocuments.value = emptyList()
        selectedDocumentIds.value = emptyList()
        viewModelScope.launch {
            targets.forEach { doc ->
                repository.deleteDocument(doc.id)
            }
        }
    }

    fun onRequestMergeSelected() {
        val orderedIds = selectedDocumentIds.value
        if (orderedIds.size < 2) return
        val byId = uiState.value.documents.associateBy { it.id }
        val selectedDocs = orderedIds.mapNotNull { byId[it] }
        if (selectedDocs.size < 2) return

        val missingPdfDocs = selectedDocs.filterNot { doc ->
            pdfAvailabilityChecker.isReadablePdf(doc.pdfUri)
        }
        if (missingPdfDocs.isEmpty()) {
            selectedDocumentIds.value = emptyList()
            _events.tryEmit(HomeEvent.NavigateToMerge(orderedIds))
        } else {
            pendingMergeOrderedIds = orderedIds
            unexportedForMerge.value = missingPdfDocs
        }
    }

    fun onDismissUnexportedDialog() {
        if (isExportingForMerge.value) return
        unexportedForMerge.value = emptyList()
        pendingMergeOrderedIds = emptyList()
    }

    fun onOpenUnexportedInEditor() {
        val first = unexportedForMerge.value.firstOrNull() ?: return
        unexportedForMerge.value = emptyList()
        pendingMergeOrderedIds = emptyList()
        selectedDocumentIds.value = emptyList()
        _events.tryEmit(HomeEvent.NavigateToEditor(first.id))
    }

    fun onConfirmExportAndMerge() {
        val docsToExport = unexportedForMerge.value
        val targetOrder = pendingMergeOrderedIds
        if (docsToExport.isEmpty() || targetOrder.size < 2 || isExportingForMerge.value) return

        viewModelScope.launch {
            isExportingForMerge.value = true
            val settings = settingsRepository.settings.first()
            val options = PdfExportOptions(
                pageSize = settings.defaultPageSize,
                quality = settings.defaultQuality,
                enableOcr = false,
            )

            var allSucceeded = true
            for (doc in docsToExport) {
                val pages = repository.observePages(doc.id).first()
                if (pages.isEmpty()) {
                    allSucceeded = false
                    break
                }
                val result = exportDocumentPdfUseCase.savePdf(
                    documentId = doc.id,
                    pages = pages,
                    rawName = doc.name,
                    options = options,
                )
                if (result.isFailure) {
                    allSucceeded = false
                    break
                }
            }

            isExportingForMerge.value = false
            unexportedForMerge.value = emptyList()
            pendingMergeOrderedIds = emptyList()
            if (allSucceeded) {
                selectedDocumentIds.value = emptyList()
                _events.tryEmit(HomeEvent.NavigateToMerge(targetOrder))
            } else {
                _events.tryEmit(HomeEvent.ShowMessage(R.string.home_merge_export_error))
            }
        }
    }

    fun onImportExternalPdf(uri: Uri) {
        if (isImporting.value) return
        viewModelScope.launch {
            isImporting.value = true
            val result = importExternalPdfUseCase(uri)
            isImporting.value = false
            result.fold(
                onSuccess = {
                    _events.tryEmit(HomeEvent.ShowMessage(R.string.home_import_pdf_success))
                },
                onFailure = {
                    _events.tryEmit(HomeEvent.ShowMessage(R.string.home_import_pdf_error))
                },
            )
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

    fun onOpenPdfFailed() {
        _events.tryEmit(HomeEvent.ShowMessage(R.string.home_open_pdf_unavailable))
    }
}
