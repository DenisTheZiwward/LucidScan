package ro.denis.scanner.domain.usecase

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.data.storage.PdfUriHelper
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.repository.DocumentRepository
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

/** Render dimensions and resulting effective DPI for one PDF page rasterized to JPEG. */
data class PdfRenderSpec(
    val widthPx: Int,
    val heightPx: Int,
    val effectiveDpi: Float,
)

/** Typed failures thrown while converting a PDF into an editable scanned document. */
sealed class PdfConversionException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause) {
    class EncryptedPdf(cause: Throwable? = null) :
        PdfConversionException("PDF is encrypted or password-protected", cause)

    class InvalidOrCorruptPdf(message: String, cause: Throwable? = null) :
        PdfConversionException(message, cause)
}

/**
 * Converts a PDF file (either freshly picked via SAF or an existing imported/merged document) into
 * an editable scanned-type [Document] with per-page JPEGs in `original/` and accurate `sourceDpi`.
 */
@Singleton
class ConvertPdfToEditableUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: DocumentRepository,
    private val fileStore: DocumentFileStore,
) {

    suspend fun importAsEditable(
        sourceUri: Uri,
        onProgress: (completedPages: Int, totalPages: Int) -> Unit = { _, _ -> },
    ): Result<Long> = withContext(Dispatchers.IO) {
        val tempPdf = File(context.cacheDir, "convert_pdf_${UUID.randomUUID()}.pdf")
        try {
            val input = context.contentResolver.openInputStream(sourceUri)
                ?: throw PdfConversionException.InvalidOrCorruptPdf("Unable to open PDF: $sourceUri")
            input.use { inStream ->
                FileOutputStream(tempPdf).use { outStream ->
                    inStream.copyTo(outStream)
                    outStream.flush()
                }
            }
            if (!tempPdf.exists() || tempPdf.length() <= 0L) {
                throw PdfConversionException.InvalidOrCorruptPdf("Selected PDF file is empty")
            }

            val docName = PdfUriHelper.queryDisplayName(context, sourceUri)
                ?: DocumentNameFormatter.defaultImportedPdfName()
            val pfd = ParcelFileDescriptor.open(tempPdf, ParcelFileDescriptor.MODE_READ_ONLY)
            val docId = pfd.use {
                convertPfdToNewDocument(
                    pfd = it,
                    documentName = docName,
                    onProgress = onProgress,
                )
            }
            Result.success(docId)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (t: Throwable) {
            Result.failure(mapConversionThrowable(t))
        } finally {
            if (tempPdf.exists()) tempPdf.delete()
        }
    }

    suspend fun convertExistingDocument(
        sourceDocumentId: Long,
        onProgress: (completedPages: Int, totalPages: Int) -> Unit = { _, _ -> },
    ): Result<Long> = withContext(Dispatchers.IO) {
        try {
            val sourceDoc = repository.getDocumentById(sourceDocumentId)
                ?: throw PdfConversionException.InvalidOrCorruptPdf("Document not found")
            val pdfUri = sourceDoc.pdfUri?.takeIf { it.isNotBlank() }
                ?: throw PdfConversionException.InvalidOrCorruptPdf("Document has no PDF file")
            val pfd = PdfUriHelper.openParcelFileDescriptor(context, pdfUri)
                ?: throw PdfConversionException.InvalidOrCorruptPdf("PDF file is missing or unreadable")

            val editableName = "${sourceDoc.name} (editabil)"
            val docId = pfd.use {
                convertPfdToNewDocument(
                    pfd = it,
                    documentName = editableName,
                    onProgress = onProgress,
                )
            }
            Result.success(docId)
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (t: Throwable) {
            Result.failure(mapConversionThrowable(t))
        }
    }

    private suspend fun convertPfdToNewDocument(
        pfd: ParcelFileDescriptor,
        documentName: String,
        onProgress: (completedPages: Int, totalPages: Int) -> Unit,
    ): Long {
        var createdDocId: Long? = null
        val renderer = try {
            PdfRenderer(pfd)
        } catch (sec: SecurityException) {
            throw PdfConversionException.EncryptedPdf(sec)
        } catch (t: Throwable) {
            throw PdfConversionException.InvalidOrCorruptPdf("Invalid or corrupt PDF", t)
        }

        try {
            val pageCount = renderer.pageCount
            if (pageCount <= 0) {
                throw PdfConversionException.InvalidOrCorruptPdf("PDF has no pages")
            }

            createdDocId = repository.createDocument(
                name = documentName,
                createdAt = System.currentTimeMillis(),
            )
            val docId = createdDocId
            onProgress(0, pageCount)

            for (index in 0 until pageCount) {
                coroutineContext.ensureActive()
                renderer.openPage(index).use { pdfPage ->
                    val spec = computeRenderSpec(
                        pageWidthPt = pdfPage.width.toFloat(),
                        pageHeightPt = pdfPage.height.toFloat(),
                    )
                    val bitmap = Bitmap.createBitmap(
                        spec.widthPx,
                        spec.heightPx,
                        Bitmap.Config.ARGB_8888,
                    )
                    try {
                        Canvas(bitmap).drawColor(Color.WHITE)
                        pdfPage.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        coroutineContext.ensureActive()

                        val outFile = fileStore.createOriginalPageFile(
                            docId = docId,
                            fileName = "page_${index + 1}_${UUID.randomUUID()}.jpg",
                        )
                        FileOutputStream(outFile).use { out ->
                            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, out)) {
                                throw IOException("Failed to encode page ${index + 1} JPEG")
                            }
                            out.flush()
                        }

                        repository.addPage(
                            documentId = docId,
                            originalPath = outFile.absolutePath,
                            position = index,
                            filter = FilterType.ORIGINAL,
                            rotation = 0,
                            sourceDpi = spec.effectiveDpi,
                        )
                    } finally {
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                }
                onProgress(index + 1, pageCount)
            }
            return docId
        } catch (cancel: CancellationException) {
            createdDocId?.let { runCatching { repository.deleteDocument(it) } }
            throw cancel
        } catch (t: Throwable) {
            createdDocId?.let { runCatching { repository.deleteDocument(it) } }
            throw mapConversionThrowable(t)
        } finally {
            runCatching { renderer.close() }
        }
    }

    private fun mapConversionThrowable(t: Throwable): Throwable = when (t) {
        is PdfConversionException -> t
        is SecurityException -> PdfConversionException.EncryptedPdf(t)
        else -> PdfConversionException.InvalidOrCorruptPdf(t.message ?: "PDF conversion failed", t)
    }

    companion object {
        const val TARGET_DPI = 200f
        const val PDF_POINTS_PER_INCH = 72f
        const val MAX_LONG_EDGE_PX = 3500
        const val JPEG_QUALITY = 92

        fun computeRenderSpec(
            pageWidthPt: Float,
            pageHeightPt: Float,
            targetDpi: Float = TARGET_DPI,
            maxLongEdgePx: Int = MAX_LONG_EDGE_PX,
        ): PdfRenderSpec {
            val safeWidthPt = max(1f, pageWidthPt)
            val safeHeightPt = max(1f, pageHeightPt)
            val scale = targetDpi / PDF_POINTS_PER_INCH
            val desiredW = safeWidthPt * scale
            val desiredH = safeHeightPt * scale
            val desiredLongEdge = max(desiredW, desiredH)
            val capScale = if (desiredLongEdge > maxLongEdgePx.toFloat()) {
                maxLongEdgePx.toFloat() / desiredLongEdge
            } else {
                1f
            }
            val widthPx = max(1, (desiredW * capScale).roundToInt())
            val heightPx = max(1, (desiredH * capScale).roundToInt())
            val effectiveDpi = targetDpi * capScale
            return PdfRenderSpec(
                widthPx = widthPx,
                heightPx = heightPx,
                effectiveDpi = effectiveDpi,
            )
        }
    }
}
