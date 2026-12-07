package ro.denis.scanner.processing.pdf

import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.model.PdfExportOptions
import ro.denis.scanner.domain.model.PdfQuality
import java.io.OutputStream

/** Generates compressed offline PDF documents and estimates output sizes from document pages. */
interface PdfGenerator {
    suspend fun estimateSizeBytes(
        pages: List<Page>,
        quality: PdfQuality,
        enableOcr: Boolean = false,
    ): Long

    suspend fun generatePdf(
        pages: List<Page>,
        options: PdfExportOptions,
        outputStream: OutputStream,
        onPageOcrText: suspend (pageId: Long, ocrText: String) -> Unit = { _, _ -> },
        onProgress: (completedPages: Int, totalPages: Int) -> Unit = { _, _ -> },
    ): Long
}
