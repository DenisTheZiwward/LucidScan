package ro.denis.scanner.domain.usecase

import kotlinx.coroutines.CancellationException
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.model.PdfExportOptions
import ro.denis.scanner.domain.model.PdfExportResult
import ro.denis.scanner.domain.model.PdfQuality
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.repository.PdfExportDestination
import ro.denis.scanner.processing.pdf.PdfFileNameValidator
import ro.denis.scanner.processing.pdf.PdfGenerator
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Estimates PDF output size, generates compressed multi-page PDFs off the main thread, writes
 * them to either `Documents/Scanner` or `FileProvider` share cache, and stores `pdfUri` on the
 * owning document.
 */
@Singleton
class ExportDocumentPdfUseCase @Inject constructor(
    private val repository: DocumentRepository,
    private val pdfGenerator: PdfGenerator,
    private val exportDestination: PdfExportDestination,
) {

    suspend fun estimateSizeBytes(
        pages: List<Page>,
        quality: PdfQuality,
        enableOcr: Boolean = false,
    ): Long = pdfGenerator.estimateSizeBytes(pages, quality, enableOcr)

    suspend fun savePdf(
        documentId: Long,
        pages: List<Page>,
        rawName: String,
        options: PdfExportOptions,
        onProgress: (completedPages: Int, totalPages: Int) -> Unit = { _, _ -> },
    ): Result<PdfExportResult> = export(
        documentId = documentId,
        pages = pages,
        rawName = rawName,
        options = options,
        onProgress = onProgress,
    ) { pdfFileName, writer ->
        exportDestination.writeToPublicDocuments(pdfFileName, writer)
    }

    suspend fun sharePdf(
        documentId: Long,
        pages: List<Page>,
        rawName: String,
        options: PdfExportOptions,
        onProgress: (completedPages: Int, totalPages: Int) -> Unit = { _, _ -> },
    ): Result<PdfExportResult> = export(
        documentId = documentId,
        pages = pages,
        rawName = rawName,
        options = options,
        onProgress = onProgress,
    ) { pdfFileName, writer ->
        exportDestination.writeToShareCache(pdfFileName, writer)
    }

    private suspend inline fun export(
        documentId: Long,
        pages: List<Page>,
        rawName: String,
        options: PdfExportOptions,
        noinline onProgress: (completedPages: Int, totalPages: Int) -> Unit,
        crossinline writeTarget: suspend (
            pdfFileName: String,
            writer: suspend (java.io.OutputStream) -> Long,
        ) -> PdfExportResult,
    ): Result<PdfExportResult> {
        if (pages.isEmpty()) {
            return Result.failure(IllegalArgumentException("Cannot export a document without pages"))
        }
        val validationError = PdfFileNameValidator.validate(rawName)
        if (validationError != null) {
            return Result.failure(IllegalArgumentException("Invalid PDF file name: $validationError"))
        }

        val pdfFileName = PdfFileNameValidator.toPdfFileName(rawName)
        return try {
            val result = writeTarget(pdfFileName) { outputStream ->
                pdfGenerator.generatePdf(
                    pages = pages,
                    options = options,
                    outputStream = outputStream,
                    onPageOcrText = { pageId, ocrText ->
                        repository.updatePageOcrText(pageId, ocrText)
                    },
                    onProgress = onProgress,
                )
            }
            repository.updateDocumentPdfUri(documentId, result.uri)
            Result.success(result)
        } catch (c: CancellationException) {
            throw c
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }
}
