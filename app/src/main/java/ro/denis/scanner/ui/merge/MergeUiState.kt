package ro.denis.scanner.ui.merge

import androidx.compose.runtime.Immutable
import ro.denis.scanner.domain.model.MergePageItem
import ro.denis.scanner.domain.model.MergePdfSource
import ro.denis.scanner.processing.pdf.FileNameValidationError
import ro.denis.scanner.ui.home.PdfConversionProgress

/** Immutable UI state for the interactive PDF Merge & Reorder screen. */
@Immutable
data class MergeUiState(
    val isLoading: Boolean = true,
    val sources: List<MergePdfSource> = emptyList(),
    val pages: List<MergePageItem> = emptyList(),
    val showExportSheet: Boolean = false,
    val exportFileName: String = "",
    val exportFileNameError: FileNameValidationError? = null,
    val isMerging: Boolean = false,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
    val conversionProgress: PdfConversionProgress? = null,
)
