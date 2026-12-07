package ro.denis.scanner.domain.model

/** OCR recognition backend used when generating searchable PDFs or extracting page text. */
enum class OcrEngine {
    RAPID,
    PRECISE,
}
