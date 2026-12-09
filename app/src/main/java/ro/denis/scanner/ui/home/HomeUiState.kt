package ro.denis.scanner.ui.home

import androidx.compose.runtime.Immutable
import ro.denis.scanner.domain.model.Document

/** Progress state while converting a PDF document into an editable scanned document. */
@Immutable
data class PdfConversionProgress(
    val completedPages: Int,
    val totalPages: Int,
)

/** UI state for the Home documents grid screen including selection, card menu, and merge prep. */
@Immutable
data class HomeUiState(
    val documents: List<Document> = emptyList(),
    val searchQuery: String = "",
    val isLoading: Boolean = true,
    val isImporting: Boolean = false,
    val selectedDocumentIds: List<Long> = emptyList(),
    val menuDocument: Document? = null,
    val menuDocumentCanConvert: Boolean = false,
    val renameDocument: Document? = null,
    val deleteDocuments: List<Document> = emptyList(),
    val unexportedForMerge: List<Document> = emptyList(),
    val missingPdfDocument: Document? = null,
    val isExportingForMerge: Boolean = false,
    val showImportChoiceDialog: Boolean = false,
    val conversionProgress: PdfConversionProgress? = null,
) {
    val isSelectionMode: Boolean get() = selectedDocumentIds.isNotEmpty()
}
