package ro.denis.scanner.ui.editor

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.ui.navigation.ScannerRoute
import javax.inject.Inject

/** ViewModel exposing the scanned document and ordered pages to the Page Editor stub screen. */
@HiltViewModel
class PageEditorViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    repository: DocumentRepository,
) : ViewModel() {

    private val documentId: Long = checkNotNull(
        savedStateHandle.get<Long>(ScannerRoute.PAGE_EDITOR_ARG_ID),
    )

    val uiState: StateFlow<PageEditorUiState> = combine(
        repository.observeDocument(documentId),
        repository.observePages(documentId),
    ) { document, pages ->
        PageEditorUiState(
            document = document,
            pages = pages,
            isLoading = false,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = PageEditorUiState(),
    )
}
