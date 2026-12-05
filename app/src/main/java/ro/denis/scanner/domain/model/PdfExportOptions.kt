package ro.denis.scanner.domain.model

/** Supported output page dimensions for exported PDF files. */
enum class PdfPageSize {
    A4,
    LETTER,
    AUTO,
}

/** Compression presets mapping to max long-edge resolution and JPEG encoding quality. */
enum class PdfQuality(
    val maxLongEdgePx: Int,
    val jpegQuality: Int,
) {
    SMALL(maxLongEdgePx = 1240, jpegQuality = 60),
    MEDIUM(maxLongEdgePx = 1754, jpegQuality = 75),
    LARGE(maxLongEdgePx = 2480, jpegQuality = 85),
}

/** User-chosen options for exporting a document to PDF. */
data class PdfExportOptions(
    val pageSize: PdfPageSize = PdfPageSize.A4,
    val quality: PdfQuality = PdfQuality.MEDIUM,
    val enableOcr: Boolean = false,
)

/** Metadata returned after a PDF has been written to MediaStore or share cache. */
data class PdfExportResult(
    val uri: String,
    val displayFileName: String,
    val sizeBytes: Long,
)
