package ro.denis.scanner.domain.usecase

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.data.storage.PdfUriHelper
import ro.denis.scanner.domain.model.PdfExportResult
import ro.denis.scanner.domain.model.PdfMergePageSpec
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.repository.PdfExportDestination
import ro.denis.scanner.processing.pdf.PdfFileNameValidator
import ro.denis.scanner.processing.pdf.PdfMerger
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton

/** Outcome returned after saving or sharing a merged PDF and recording it in history. */
data class MergeExportOutcome(
    val documentId: Long,
    val exportResult: PdfExportResult,
)

/**
 * Merges selected PDF pages via non-rasterizing [PdfMerger], writes to public `Documents/Scanner`
 * or `FileProvider` share cache, and creates a new [ro.denis.scanner.domain.model.Document] entry
 * in history with page 1's rendered thumbnail while leaving source documents untouched.
 */
@Singleton
class MergeDocumentsPdfUseCase internal constructor(
    private val context: Context,
    private val repository: DocumentRepository,
    private val fileStore: DocumentFileStore,
    private val pdfMerger: PdfMerger,
    private val exportDestination: PdfExportDestination,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        repository: DocumentRepository,
        fileStore: DocumentFileStore,
        pdfMerger: PdfMerger,
        exportDestination: PdfExportDestination,
    ) : this(context, repository, fileStore, pdfMerger, exportDestination, Dispatchers.IO)

    suspend fun saveMergedPdf(
        pages: List<PdfMergePageSpec>,
        rawName: String,
        onProgress: (completedPages: Int, totalPages: Int) -> Unit = { _, _ -> },
    ): Result<MergeExportOutcome> = executeMerge(
        pages = pages,
        rawName = rawName,
        isShare = false,
        onProgress = onProgress,
    ) { pdfFileName, writer ->
        exportDestination.writeToPublicDocuments(pdfFileName, writer)
    }

    suspend fun shareMergedPdf(
        pages: List<PdfMergePageSpec>,
        rawName: String,
        onProgress: (completedPages: Int, totalPages: Int) -> Unit = { _, _ -> },
    ): Result<MergeExportOutcome> = executeMerge(
        pages = pages,
        rawName = rawName,
        isShare = true,
        onProgress = onProgress,
    ) { pdfFileName, writer ->
        exportDestination.writeToShareCache(pdfFileName, writer)
    }

    private suspend inline fun executeMerge(
        pages: List<PdfMergePageSpec>,
        rawName: String,
        isShare: Boolean,
        noinline onProgress: (completedPages: Int, totalPages: Int) -> Unit,
        crossinline writeTarget: suspend (
            pdfFileName: String,
            writer: suspend (java.io.OutputStream) -> Long,
        ) -> PdfExportResult,
    ): Result<MergeExportOutcome> {
        if (pages.isEmpty()) {
            return Result.failure(IllegalArgumentException("Cannot merge zero PDF pages"))
        }
        val validationError = PdfFileNameValidator.validate(rawName)
        if (validationError != null) {
            return Result.failure(IllegalArgumentException("Invalid PDF file name: $validationError"))
        }

        val pdfFileName = PdfFileNameValidator.toPdfFileName(rawName)
        val documentTitle = pdfFileName.removeSuffix(".pdf")
        return try {
            val exportResult = writeTarget(pdfFileName) { out ->
                pdfMerger.mergePages(
                    pages = pages,
                    outputStream = out,
                    onProgress = onProgress,
                )
            }
            val newDocId = recordMergedDocumentInHistory(
                documentTitle = documentTitle,
                pageCount = pages.size,
                exportedUri = exportResult.uri,
                copyIntoPrivateStorage = isShare,
            )
            Result.success(
                MergeExportOutcome(
                    documentId = newDocId,
                    exportResult = exportResult,
                ),
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private suspend fun recordMergedDocumentInHistory(
        documentTitle: String,
        pageCount: Int,
        exportedUri: String,
        copyIntoPrivateStorage: Boolean,
    ): Long = withContext(ioDispatcher) {
        val docId = repository.createPdfDocument(
            name = documentTitle,
            pageCount = pageCount,
            pdfUri = exportedUri,
            thumbnailPath = null,
        )

        val historyPdfUri = if (copyIntoPrivateStorage) {
            val archivedFile = fileStore.pdfFile(docId, "merged.pdf")
            val copied = runCatching {
                PdfUriHelper.openInputStream(context, exportedUri)?.use { inStream ->
                    FileOutputStream(archivedFile).use { outStream ->
                        inStream.copyTo(outStream)
                        outStream.flush()
                    }
                    true
                } ?: false
            }.getOrDefault(false)
            if (copied && archivedFile.exists() && archivedFile.length() > 0L) {
                val archivedUri = Uri.fromFile(archivedFile).toString()
                repository.updateDocumentPdfUri(docId, archivedUri)
                archivedUri
            } else {
                exportedUri
            }
        } else {
            exportedUri
        }

        val thumbFile = fileStore.thumbnailFile(docId)
        val thumbWritten = runCatching {
            PdfUriHelper.renderFirstPageThumbnail(
                context = context,
                pdfUriString = historyPdfUri,
                targetFile = thumbFile,
            ).second
        }.getOrDefault(false)
        if (thumbWritten && thumbFile.exists()) {
            repository.updateThumbnailPath(docId, thumbFile.absolutePath)
        }
        docId
    }
}
