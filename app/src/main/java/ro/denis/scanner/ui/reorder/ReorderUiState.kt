package ro.denis.scanner.ui.reorder

import ro.denis.scanner.domain.model.Page

/** Immutable UI state for the page reordering grid screen. */
data class ReorderUiState(
    val pages: List<Page> = emptyList(),
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
)
