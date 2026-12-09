package ro.denis.scanner.ui.home

import android.net.Uri
import androidx.annotation.StringRes
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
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
import ro.denis.scanner.data.storage.PdfAvailabilityChecker
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.PdfExportOptions
import ro.denis.scanner.domain.model.PdfImportMode
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.repository.SettingsRepository
import ro.denis.scanner.domain.usecase.ConvertPdfToEditableUseCase
import ro.denis.scanner.domain.usecase.ExportDocumentPdfUseCase
import ro.denis.scanner.domain.usecase.ImportExternalPdfUseCase
import ro.denis.scanner.domain.usecase.ImportScannedPagesUseCase
import ro.denis.scanner.domain.usecase.PdfConversionException
import javax.inject.Inject

/** One-shot events emitted by [HomeViewModel]. */
sealed interface HomeEvent {
    data class NavigateToEditor(val documentId: Long) : HomeEvent
    data class NavigateToMerge(val documentIds: List<Long>) : HomeEvent
    data class NavigateToPdfViewer(val documentId: Long) : HomeEvent
    data class OpenPdfWith(val uriString: String, val title: String) : HomeEvent
    data class SharePdf(val uriString: String, val title: String) : HomeEvent
    data class ShowMessage(@param:StringRes val messageResId: Int) : HomeEvent
}

private enum class PendingPdfAction {
    PREVIEW,
    OPEN_WITH,
    SHARE,
}

/**
 * ViewModel backing the Home document list, search, ordered multi-select, card actions
 * (`Previzualizare`, `Deschide cu...`, `Trimite`, rename, delete), external PDF import, and
 * pre-merge export check.
 */
@HiltViewModel
class HomeViewModel @Inject constructor(
    private val repository: DocumentRepository,
    private val importScannedPagesUseCase: ImportScannedPagesUseCase,
    private val importExternalPdfUseCase: ImportExternalPdfUseCase,
    private val convertPdfToEditableUseCase: ConvertPdfToEditableUseCase,
    private val exportDocumentPdfUseCase: ExportDocumentPdfUseCase,
    private val settingsRepository: SettingsRepository,
    private val pdfAvailabilityChecker: PdfAvailabilityChecker,
) : ViewModel() {

    private val searchQuery = MutableStateFlow("")
    private val isImporting = MutableStateFlow(false)
    private val selectedDocumentIds = MutableStateFlow<List<Long>>(emptyList())
    private val menuDocument = MutableStateFlow<Document?>(null)
    private val menuDocumentCanConvert = MutableStateFlow(false)
    private val renameDocument = MutableStateFlow<Document?>(null)
    private val deleteDocuments = MutableStateFlow<List<Document>>(emptyList())
    private val unexportedForMerge = MutableStateFlow<List<Document>>(emptyList())
    private val missingPdfDocument = MutableStateFlow<Document?>(null)
    private val isExportingForMerge = MutableStateFlow(false)
    private val showImportChoiceDialog = MutableStateFlow(false)
    private val conversionProgress = MutableStateFlow<PdfConversionProgress?>(null)

    private var pendingMergeOrderedIds: List<Long> = emptyList()
    private var pendingImportPdfUri: Uri? = null
    private var conversionJob: Job? = null

    private val _events = MutableSharedFlow<HomeEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<HomeEvent> = _events.asSharedFlow()

    @OptIn(ExperimentalCoroutinesApi::class)
    private val documentsFlow = searchQuery.flatMapLatest { query ->
        repository.observeDocuments(query)
    }

    val uiState: StateFlow<HomeUiState> = combine(
        documentsFlow,
        searchQuery,
        isImporting,
        selectedDocumentIds,
        menuDocument,
        menuDocumentCanConvert,
        renameDocument,
        deleteDocuments,
        unexportedForMerge,
        missingPdfDocument,
        isExportingForMerge,
        showImportChoiceDialog,
        conversionProgress,
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val docs = values[0] as List<Document>
        val query = values[1] as String
        val importing = values[2] as Boolean
        @Suppress("UNCHECKED_CAST")
        val selectedIds = values[3] as List<Long>
        val menuDoc = values[4] as Document?
        val canConvertMenu = values[5] as Boolean
        val renameDoc = values[6] as Document?
        @Suppress("UNCHECKED_CAST")
        val deleteDocs = values[7] as List<Document>
        @Suppress("UNCHECKED_CAST")
        val unexportedDocs = values[8] as List<Document>
        val missingDoc = values[9] as Document?
        val exportingMerge = values[10] as Boolean
        val showImportChoice = values[11] as Boolean
        val convertProgress = values[12] as PdfConversionProgress?

        val existingIds = docs.map { it.id }.toSet()
        val validSelection = if (query.isBlank()) {
            selectedIds.filter { it in existingIds }
        } else {
            selectedIds
        }

        HomeUiState(
            documents = docs,
            searchQuery = query,
            isLoading = false,
            isImporting = importing,
            selectedDocumentIds = validSelection,
            menuDocument = menuDoc,
            menuDocumentCanConvert = canConvertMenu,
            renameDocument = renameDoc,
            deleteDocuments = deleteDocs,
            unexportedForMerge = unexportedDocs,
            missingPdfDocument = missingDoc,
            isExportingForMerge = exportingMerge,
            showImportChoiceDialog = showImportChoice,
            conversionProgress = convertProgress,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState(),
    )

    fun onSearchQueryChange(query: String) {
        searchQuery.value = query
    }

    fun onDocumentLongPress(document: Document) {
        menuDocument.value = null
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
            } else if (pdfAvailabilityChecker.isReadablePdf(document.pdfUri)) {
                // Imported or merged PDFs open directly in the in-app PDF page editor (MergeScreen).
                _events.tryEmit(HomeEvent.NavigateToMerge(listOf(document.id)))
            } else {
                missingPdfDocument.value = document
            }
        }
    }

    fun onOpenCardMenu(document: Document) {
        if (selectedDocumentIds.value.isNotEmpty()) return
        menuDocument.value = document
        menuDocumentCanConvert.value = false
        viewModelScope.launch {
            val isPdfOnly = !document.pdfUri.isNullOrBlank() &&
                repository.getStoredPageCount(document.id) == 0
            if (menuDocument.value?.id == document.id) {
                menuDocumentCanConvert.value = isPdfOnly
            }
        }
    }

    fun onDismissCardMenu() {
        menuDocument.value = null
        menuDocumentCanConvert.value = false
    }

    fun onPreviewDocument(document: Document) {
        menuDocument.value = null
        runPdfActionWithAutoExport(document, PendingPdfAction.PREVIEW)
    }

    fun onOpenWithDocument(document: Document) {
        menuDocument.value = null
        runPdfActionWithAutoExport(document, PendingPdfAction.OPEN_WITH)
    }

    fun onShareDocument(document: Document) {
        menuDocument.value = null
        runPdfActionWithAutoExport(document, PendingPdfAction.SHARE)
    }

    fun onRequestRenameFromMenu(document: Document) {
        menuDocument.value = null
        renameDocument.value = document
    }

    fun onRequestDeleteFromMenu(document: Document) {
        menuDocument.value = null
        deleteDocuments.value = listOf(document)
    }

    fun onDismissMissingPdfDialog() {
        missingPdfDocument.value = null
    }

    fun onReexportMissingDocument(document: Document) {
        missingPdfDocument.value = null
        viewModelScope.launch {
            val storedPages = repository.getStoredPageCount(document.id)
            if (storedPages > 0) {
                exportDocumentWithDefaults(document, forShare = false)?.let {
                    _events.tryEmit(HomeEvent.NavigateToPdfViewer(document.id))
                }
            } else {
                _events.tryEmit(HomeEvent.ShowMessage(R.string.pdf_missing_error))
            }
        }
    }

    private fun runPdfActionWithAutoExport(document: Document, action: PendingPdfAction) {
        viewModelScope.launch {
            val readableExisting = pdfAvailabilityChecker.isReadablePdf(document.pdfUri)
            val targetUri = if (readableExisting && !document.pdfUri.isNullOrBlank()) {
                document.pdfUri
            } else {
                val storedPages = repository.getStoredPageCount(document.id)
                if (storedPages <= 0) {
                    missingPdfDocument.value = document
                    return@launch
                }
                exportDocumentWithDefaults(
                    document = document,
                    forShare = action == PendingPdfAction.SHARE,
                ) ?: return@launch
            }

            when (action) {
                PendingPdfAction.PREVIEW -> {
                    _events.tryEmit(HomeEvent.NavigateToPdfViewer(document.id))
                }

                PendingPdfAction.OPEN_WITH -> {
                    _events.tryEmit(HomeEvent.OpenPdfWith(targetUri, document.name))
                }

                PendingPdfAction.SHARE -> {
                    _events.tryEmit(HomeEvent.SharePdf(targetUri, document.name))
                }
            }
        }
    }

    private suspend fun exportDocumentWithDefaults(
        document: Document,
        forShare: Boolean,
    ): String? {
        val pages = repository.observePages(document.id).first()
        if (pages.isEmpty()) {
            _events.tryEmit(HomeEvent.ShowMessage(R.string.home_merge_export_error))
            return null
        }
        isExportingForMerge.value = true
        val settings = settingsRepository.settings.first()
        val options = PdfExportOptions(
            pageSize = settings.defaultPageSize,
            quality = settings.defaultQuality,
            enableOcr = false,
        )
        val result = if (forShare) {
            exportDocumentPdfUseCase.sharePdf(document.id, pages, document.name, options)
        } else {
            exportDocumentPdfUseCase.savePdf(document.id, pages, document.name, options)
        }
        isExportingForMerge.value = false
        return result.fold(
            onSuccess = { it.uri },
            onFailure = {
                _events.tryEmit(HomeEvent.ShowMessage(R.string.home_merge_export_error))
                null
            },
        )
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
        if (isImporting.value || conversionProgress.value != null) return
        viewModelScope.launch {
            val mode = settingsRepository.settings.first().pdfImportMode
            when (mode) {
                PdfImportMode.ASK -> {
                    pendingImportPdfUri = uri
                    showImportChoiceDialog.value = true
                }

                PdfImportMode.EDITABLE -> startEditablePdfImport(uri)
                PdfImportMode.ORIGINAL_PDF -> startOriginalPdfImport(uri)
            }
        }
    }

    fun onConfirmImportChoice(mode: PdfImportMode, dontAskAgain: Boolean) {
        val uri = pendingImportPdfUri ?: return
        pendingImportPdfUri = null
        showImportChoiceDialog.value = false
        if (dontAskAgain) {
            viewModelScope.launch {
                settingsRepository.updatePdfImportMode(mode)
            }
        }
        when (mode) {
            PdfImportMode.EDITABLE, PdfImportMode.ASK -> startEditablePdfImport(uri)
            PdfImportMode.ORIGINAL_PDF -> startOriginalPdfImport(uri)
        }
    }

    fun onDismissImportChoice() {
        pendingImportPdfUri = null
        showImportChoiceDialog.value = false
    }

    fun onConvertDocumentToEditable(document: Document) {
        menuDocument.value = null
        menuDocumentCanConvert.value = false
        if (conversionJob?.isActive == true) return
        conversionJob = viewModelScope.launch {
            conversionProgress.value = PdfConversionProgress(0, 0)
            try {
                val result = convertPdfToEditableUseCase.convertExistingDocument(
                    sourceDocumentId = document.id,
                ) { done, total ->
                    conversionProgress.value = PdfConversionProgress(done, total)
                }
                result.fold(
                    onSuccess = { newDocId ->
                        _events.tryEmit(HomeEvent.NavigateToEditor(newDocId))
                    },
                    onFailure = { error ->
                        val msgRes = if (error is PdfConversionException.EncryptedPdf) {
                            R.string.pdf_convert_encrypted_error
                        } else {
                            R.string.pdf_convert_error
                        }
                        _events.tryEmit(HomeEvent.ShowMessage(msgRes))
                    },
                )
            } finally {
                conversionProgress.value = null
                conversionJob = null
            }
        }
    }

    fun onCancelPdfConversion() {
        conversionJob?.cancel()
        conversionJob = null
        conversionProgress.value = null
    }

    private fun startOriginalPdfImport(uri: Uri) {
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

    private fun startEditablePdfImport(uri: Uri) {
        if (conversionJob?.isActive == true) return
        conversionJob = viewModelScope.launch {
            conversionProgress.value = PdfConversionProgress(0, 0)
            try {
                val result = convertPdfToEditableUseCase.importAsEditable(uri) { done, total ->
                    conversionProgress.value = PdfConversionProgress(done, total)
                }
                result.fold(
                    onSuccess = { docId ->
                        _events.tryEmit(HomeEvent.NavigateToEditor(docId))
                    },
                    onFailure = { error ->
                        val msgRes = if (error is PdfConversionException.EncryptedPdf) {
                            R.string.pdf_convert_encrypted_error
                        } else {
                            R.string.pdf_convert_error
                        }
                        _events.tryEmit(HomeEvent.ShowMessage(msgRes))
                    },
                )
            } finally {
                conversionProgress.value = null
                conversionJob = null
            }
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
