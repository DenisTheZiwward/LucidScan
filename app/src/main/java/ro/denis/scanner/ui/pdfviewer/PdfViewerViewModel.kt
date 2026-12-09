package ro.denis.scanner.ui.pdfviewer

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.processing.pdf.PdfPageThumbnailLoader
import ro.denis.scanner.ui.navigation.ScannerRoute
import javax.inject.Inject

/** UI state for the read-only in-app [PdfViewerScreen]. */
@Immutable
data class PdfViewerUiState(
    val title: String = "",
    val pdfUri: String? = null,
    val pageCount: Int = 0,
    val isLoading: Boolean = true,
    val isMissingPdf: Boolean = false,
)

/** ViewModel backing the read-only `PdfRenderer` in-app PDF viewer. */
@HiltViewModel
class PdfViewerViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: DocumentRepository,
    private val thumbnailLoader: PdfPageThumbnailLoader,
) : ViewModel() {

    private val documentId: Long = checkNotNull(
        savedStateHandle.get<Long>(ScannerRoute.PDF_VIEWER_ARG_ID),
    )

    private val _uiState = MutableStateFlow(PdfViewerUiState())
    val uiState: StateFlow<PdfViewerUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            val doc = repository.getDocumentById(documentId)
            val uri = doc?.pdfUri
            if (doc == null || uri.isNullOrBlank()) {
                _uiState.update {
                    it.copy(
                        title = doc?.name.orEmpty(),
                        isLoading = false,
                        isMissingPdf = true,
                    )
                }
                return@launch
            }

            val count = runCatching { thumbnailLoader.getPageCount(uri) }.getOrDefault(0)
            _uiState.update {
                it.copy(
                    title = doc.name,
                    pdfUri = uri,
                    pageCount = count,
                    isLoading = false,
                    isMissingPdf = count <= 0,
                )
            }
        }
    }

    suspend fun loadPageBitmap(pageIndex: Int): Bitmap? {
        val uri = _uiState.value.pdfUri ?: return null
        return thumbnailLoader.loadThumbnail(
            pdfUri = uri,
            pageIndex = pageIndex,
            targetWidthPx = VIEWER_RENDER_WIDTH_PX,
        )
    }

    override fun onCleared() {
        thumbnailLoader.release()
        super.onCleared()
    }

    private companion object {
        const val VIEWER_RENDER_WIDTH_PX = 1280
    }
}
