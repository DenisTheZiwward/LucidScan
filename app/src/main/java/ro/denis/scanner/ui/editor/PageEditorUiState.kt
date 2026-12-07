package ro.denis.scanner.ui.editor

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.OcrEngine
import ro.denis.scanner.domain.model.OcrLanguage
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.model.PdfPageSize
import ro.denis.scanner.domain.model.PdfQuality
import ro.denis.scanner.processing.pdf.FileNameValidationError

/** UI state for the interactive Page Editor screen. */
@Immutable
data class PageEditorUiState(
    val document: Document? = null,
    val pages: List<Page> = emptyList(),
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
    val showRenameSheet: Boolean = false,
    val showDeleteDocumentSheet: Boolean = false,
    val showFiltersSheet: Boolean = false,
    val applyFilterToAllPages: Boolean = false,
    val filterPreviews: Map<FilterType, ImageBitmap> = emptyMap(),
    val isGeneratingPreviews: Boolean = false,
    val isApplyingFilter: Boolean = false,
    val filterProgressDone: Int = 0,
    val filterProgressTotal: Int = 0,
    val showExportSheet: Boolean = false,
    val exportFileName: String = "",
    val exportFileNameError: FileNameValidationError? = null,
    val exportPageSize: PdfPageSize = PdfPageSize.ORIGINAL,
    val exportQuality: PdfQuality = PdfQuality.MEDIUM,
    val exportEnableOcr: Boolean = true,
    val exportOcrEngine: OcrEngine = OcrEngine.RAPID,
    val exportSelectedOcrLanguages: List<String> = emptyList(),
    val downloadedOcrLanguages: List<OcrLanguage> = emptyList(),
    val hasOsdPack: Boolean = false,
    val estimatedPdfSizeBytes: Long? = null,
    val isExporting: Boolean = false,
    val exportProgressDone: Int = 0,
    val exportProgressTotal: Int = 0,
)
