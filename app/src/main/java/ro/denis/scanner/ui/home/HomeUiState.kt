package ro.denis.scanner.ui.home

import androidx.compose.runtime.Immutable
import ro.denis.scanner.domain.model.Document

/** UI state for the Home documents grid screen. */
@Immutable
data class HomeUiState(
    val documents: List<Document> = emptyList(),
    val searchQuery: String = "",
    val isLoading: Boolean = true,
    val isImporting: Boolean = false,
    val menuDocument: Document? = null,
    val renameDocument: Document? = null,
    val deleteDocument: Document? = null,
)
