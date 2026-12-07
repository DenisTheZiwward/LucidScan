package ro.denis.scanner.ui.home

import androidx.compose.runtime.Immutable
import ro.denis.scanner.domain.model.Document

/** UI state for the Home documents grid screen including selection and merge preparation. */
@Immutable
data class HomeUiState(
    val documents: List<Document> = emptyList(),
    val searchQuery: String = "",
    val isLoading: Boolean = true,
    val isImporting: Boolean = false,
    val selectedDocumentIds: List<Long> = emptyList(),
    val renameDocument: Document? = null,
    val deleteDocuments: List<Document> = emptyList(),
    val unexportedForMerge: List<Document> = emptyList(),
    val isExportingForMerge: Boolean = false,
) {
    val isSelectionMode: Boolean get() = selectedDocumentIds.isNotEmpty()
}
