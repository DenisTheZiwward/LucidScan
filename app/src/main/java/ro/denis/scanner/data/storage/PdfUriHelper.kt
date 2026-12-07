package ro.denis.scanner.data.storage

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.roundToInt

/** Contract for checking whether a document's PDF URI can be opened for viewing or merging. */
interface PdfAvailabilityChecker {
    fun isReadablePdf(uriString: String?): Boolean
}

/** Android implementation validating `content://` and `file://` PDF URIs via [PdfUriHelper]. */
@Singleton
class AndroidPdfAvailabilityChecker @Inject constructor(
    @ApplicationContext private val context: Context,
) : PdfAvailabilityChecker {
    override fun isReadablePdf(uriString: String?): Boolean =
        PdfUriHelper.isReadablePdf(context, uriString)
}

/**
 * Helpers for opening, inspecting, sharing, and rendering first-page thumbnails from both
 * `content://` (MediaStore / SAF / FileProvider) and `file://` (app-private imported/merged PDFs).
 */
object PdfUriHelper {

    fun openParcelFileDescriptor(context: Context, uriString: String): ParcelFileDescriptor? {
        val uri = uriString.toUri()
        return if (uri.scheme.equals("file", ignoreCase = true)) {
            val path = uri.path ?: return null
            val file = File(path)
            if (!file.exists()) return null
            ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        } else {
            context.contentResolver.openFileDescriptor(uri, "r")
        }
    }

    fun openInputStream(context: Context, uriString: String): InputStream? {
        val uri = uriString.toUri()
        return if (uri.scheme.equals("file", ignoreCase = true)) {
            val path = uri.path ?: return null
            val file = File(path)
            if (!file.exists()) return null
            FileInputStream(file)
        } else {
            context.contentResolver.openInputStream(uri)
        }
    }

    fun isReadablePdf(context: Context, uriString: String?): Boolean {
        if (uriString.isNullOrBlank()) return false
        return try {
            openParcelFileDescriptor(context, uriString)?.use { pfd ->
                pfd.statSize > 0L || PdfRenderer(pfd).use { it.pageCount > 0 }
            } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    fun toShareableUri(context: Context, uriString: String): Uri {
        val uri = uriString.toUri()
        return if (uri.scheme.equals("file", ignoreCase = true)) {
            val file = File(requireNotNull(uri.path) { "Missing path on file URI: $uriString" })
            FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file,
            )
        } else {
            uri
        }
    }

    fun queryDisplayName(context: Context, uri: Uri): String? {
        val raw = runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null,
            )?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val cleaned = if (trimmed.endsWith(".pdf", ignoreCase = true)) {
            trimmed.dropLast(4).trim()
        } else {
            trimmed
        }
        return cleaned.ifEmpty { null }
    }

    /**
     * Renders page 0 of [pdfUriString] into a white-backed JPEG thumbnail at [targetFile].
     * Returns `(pageCount, thumbnailWritten)`.
     */
    fun renderFirstPageThumbnail(
        context: Context,
        pdfUriString: String,
        targetFile: File,
        maxDimensionPx: Int = 420,
    ): Pair<Int, Boolean> {
        val pfd = openParcelFileDescriptor(context, pdfUriString) ?: return 0 to false
        return pfd.use { descriptor ->
            PdfRenderer(descriptor).use { renderer ->
                val count = renderer.pageCount
                if (count <= 0) return 0 to false
                renderer.openPage(0).use { page ->
                    val pageW = max(1, page.width)
                    val pageH = max(1, page.height)
                    val longEdge = max(pageW, pageH)
                    val scale = maxDimensionPx.toFloat() / longEdge.toFloat()
                    val targetW = max(1, (pageW * scale).roundToInt())
                    val targetH = max(1, (pageH * scale).roundToInt())
                    val bitmap = Bitmap.createBitmap(targetW, targetH, Bitmap.Config.ARGB_8888)
                    try {
                        Canvas(bitmap).drawColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        targetFile.parentFile?.mkdirs()
                        FileOutputStream(targetFile).use { out ->
                            val compressed = bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out)
                            out.flush()
                            count to compressed
                        }
                    } finally {
                        if (!bitmap.isRecycled) bitmap.recycle()
                    }
                }
            }
        }
    }
}
