package ro.denis.scanner.domain.usecase

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.data.storage.PdfUriHelper
import ro.denis.scanner.domain.repository.DocumentRepository
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Copies an external PDF picked via the system file picker into app-private storage, renders a
 * thumbnail of page 1 via `PdfRenderer`, and adds the document to the local history.
 */
@Singleton
class ImportExternalPdfUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: DocumentRepository,
    private val fileStore: DocumentFileStore,
) {

    suspend operator fun invoke(sourceUri: Uri): Result<Long> = withContext(Dispatchers.IO) {
        val tempPdf = File(context.cacheDir, "import_pdf_${UUID.randomUUID()}.pdf")
        val tempThumb = File(context.cacheDir, "import_thumb_${UUID.randomUUID()}.jpg")
        var createdDocId: Long? = null
        try {
            val input = context.contentResolver.openInputStream(sourceUri)
                ?: throw IOException("Unable to open selected PDF URI: $sourceUri")
            input.use { inStream ->
                FileOutputStream(tempPdf).use { outStream ->
                    inStream.copyTo(outStream)
                    outStream.flush()
                }
            }
            if (!tempPdf.exists() || tempPdf.length() <= 0L) {
                throw IOException("Selected PDF file is empty")
            }

            val tempPdfUri = Uri.fromFile(tempPdf).toString()
            val (pageCount, thumbOk) = PdfUriHelper.renderFirstPageThumbnail(
                context = context,
                pdfUriString = tempPdfUri,
                targetFile = tempThumb,
            )
            if (pageCount <= 0) {
                throw IOException("Selected file is not a valid multi-page PDF")
            }

            val docName = PdfUriHelper.queryDisplayName(context, sourceUri)
                ?: DocumentNameFormatter.defaultImportedPdfName()
            val now = System.currentTimeMillis()
            val docId = repository.createPdfDocument(
                name = docName,
                pageCount = pageCount,
                pdfUri = tempPdfUri,
                thumbnailPath = null,
                createdAt = now,
            )
            createdDocId = docId

            val destPdf = fileStore.pdfFile(docId, "document.pdf")
            if (!tempPdf.renameTo(destPdf)) {
                tempPdf.copyTo(destPdf, overwrite = true)
                tempPdf.delete()
            }
            val finalThumbPath = if (thumbOk && tempThumb.exists()) {
                val destThumb = fileStore.thumbnailFile(docId)
                if (!tempThumb.renameTo(destThumb)) {
                    tempThumb.copyTo(destThumb, overwrite = true)
                    tempThumb.delete()
                }
                destThumb.absolutePath
            } else {
                null
            }

            repository.updateDocumentPdfUri(docId, Uri.fromFile(destPdf).toString())
            repository.updateThumbnailPath(docId, finalThumbPath)
            Result.success(docId)
        } catch (cancel: CancellationException) {
            createdDocId?.let { runCatching { repository.deleteDocument(it) } }
            throw cancel
        } catch (t: Throwable) {
            createdDocId?.let { runCatching { repository.deleteDocument(it) } }
            Result.failure(t)
        } finally {
            if (tempPdf.exists()) tempPdf.delete()
            if (tempThumb.exists()) tempThumb.delete()
        }
    }
}
