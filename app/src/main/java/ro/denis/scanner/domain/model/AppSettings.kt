package ro.denis.scanner.domain.model

import ro.denis.scanner.domain.usecase.DocumentNameFormatter

/** User-configurable defaults persisted offline via Jetpack DataStore. */
data class AppSettings(
    val nameTemplate: String = DocumentNameFormatter.DEFAULT_TEMPLATE,
    val defaultFilter: FilterType = FilterType.COLOR_ENHANCED,
    val defaultQuality: PdfQuality = PdfQuality.MEDIUM,
    val defaultPageSize: PdfPageSize = PdfPageSize.ORIGINAL,
    val ocrEngine: OcrEngine = OcrEngine.RAPID,
    val selectedOcrLanguages: List<String> = emptyList(),
    val pdfImportMode: PdfImportMode = PdfImportMode.ASK,
)
