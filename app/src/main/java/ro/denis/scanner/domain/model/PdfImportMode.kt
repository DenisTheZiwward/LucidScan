package ro.denis.scanner.domain.model

/** User preference for how imported external PDFs should be opened/converted. */
enum class PdfImportMode {
    ASK,
    EDITABLE,
    ORIGINAL_PDF,
}
