package ro.denis.scanner.ui.editor

import androidx.compose.runtime.Immutable
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.Page

/** UI state for the interactive Page Editor screen. */
@Immutable
data class PageEditorUiState(
    val document: Document? = null,
    val pages: List<Page> = emptyList(),
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val showRenameSheet: Boolean = false,
    val showDeleteDocumentSheet: Boolean = false,
)
