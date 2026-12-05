package ro.denis.scanner.domain.repository

import ro.denis.scanner.domain.model.PdfExportResult
import java.io.OutputStream

/** Output sink abstraction for saving public PDFs or staging shareable PDF files. */
interface PdfExportDestination {
    suspend fun writeToPublicDocuments(
        pdfFileName: String,
        writer: suspend (OutputStream) -> Long,
    ): PdfExportResult

    suspend fun writeToShareCache(
        pdfFileName: String,
        writer: suspend (OutputStream) -> Long,
    ): PdfExportResult
}
