package ro.denis.scanner.data.storage

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import androidx.core.content.FileProvider
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ro.denis.scanner.domain.model.PdfExportResult
import ro.denis.scanner.domain.repository.PdfExportDestination
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Writes exported PDFs either to public `Documents/Scanner` (via `MediaStore` on API 29+ or direct
 * public file + MediaScanner on API 26–28) or into app cache wrapped with `FileProvider` for
 * `ACTION_SEND` sharing.
 */
@Singleton
class PdfExportStorage internal constructor(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PdfExportDestination {

    @Inject
    constructor(@ApplicationContext context: Context) : this(context, Dispatchers.IO)

    override suspend fun writeToPublicDocuments(
        pdfFileName: String,
        writer: suspend (OutputStream) -> Long,
    ): PdfExportResult = withContext(ioDispatcher) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            writeViaMediaStore(pdfFileName, writer)
        } else {
            writeViaLegacyDocuments(pdfFileName, writer)
        }
    }

    override suspend fun writeToShareCache(
        pdfFileName: String,
        writer: suspend (OutputStream) -> Long,
    ): PdfExportResult = withContext(ioDispatcher) {
        val exportsDir = File(context.cacheDir, EXPORTS_CACHE_DIR).apply { mkdirs() }
        exportsDir.listFiles()?.forEach { file ->
            if (file.isFile) file.delete()
        }
        val targetFile = File(exportsDir, pdfFileName)
        val tempFile = File(exportsDir, ".tmp_${UUID.randomUUID()}.pdf")
        try {
            val sizeBytes = BufferedOutputStream(FileOutputStream(tempFile)).use { stream ->
                writer(stream)
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}$FILE_PROVIDER_SUFFIX",
                targetFile,
            )
            PdfExportResult(
                uri = uri.toString(),
                displayFileName = targetFile.name,
                sizeBytes = sizeBytes,
            )
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun writeViaMediaStore(
        pdfFileName: String,
        writer: suspend (OutputStream) -> Long,
    ): PdfExportResult {
        val resolver = context.contentResolver
        val relativePath = "${Environment.DIRECTORY_DOCUMENTS}/$SCANNER_PUBLIC_SUBDIR"
        val collection = MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, pdfFileName)
            put(MediaStore.MediaColumns.MIME_TYPE, PDF_MIME_TYPE)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }

        val itemUri = resolver.insert(collection, values)
            ?: throw IOException("Unable to create MediaStore entry for $pdfFileName")

        try {
            val out = resolver.openOutputStream(itemUri)
                ?: throw IOException("Unable to open OutputStream for $itemUri")
            val sizeBytes = BufferedOutputStream(out).use { stream ->
                writer(stream)
            }
            val publishValues = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(itemUri, publishValues, null, null)

            val actualDisplayName = queryDisplayName(itemUri) ?: pdfFileName
            return PdfExportResult(
                uri = itemUri.toString(),
                displayFileName = actualDisplayName,
                sizeBytes = sizeBytes,
            )
        } catch (t: Throwable) {
            resolver.delete(itemUri, null, null)
            throw t
        }
    }

    private suspend fun writeViaLegacyDocuments(
        pdfFileName: String,
        writer: suspend (OutputStream) -> Long,
    ): PdfExportResult {
        @Suppress("DEPRECATION")
        val documentsDir = Environment.getExternalStoragePublicDirectory(
            Environment.DIRECTORY_DOCUMENTS,
        )
        val scannerDir = File(documentsDir, SCANNER_PUBLIC_SUBDIR).apply {
            if (!exists() && !mkdirs()) {
                throw IOException("Unable to create $absolutePath")
            }
        }
        val targetFile = resolveUniqueFile(scannerDir, pdfFileName)
        val tempFile = File(scannerDir, ".tmp_${UUID.randomUUID()}.pdf")
        try {
            val sizeBytes = BufferedOutputStream(FileOutputStream(tempFile)).use { stream ->
                writer(stream)
            }
            if (!tempFile.renameTo(targetFile)) {
                tempFile.copyTo(targetFile, overwrite = true)
                tempFile.delete()
            }
            MediaScannerConnection.scanFile(
                context,
                arrayOf(targetFile.absolutePath),
                arrayOf(PDF_MIME_TYPE),
                null,
            )
            return PdfExportResult(
                uri = Uri.fromFile(targetFile).toString(),
                displayFileName = targetFile.name,
                sizeBytes = sizeBytes,
            )
        } catch (t: Throwable) {
            tempFile.delete()
            throw t
        }
    }

    private fun resolveUniqueFile(dir: File, desiredName: String): File {
        val candidate = File(dir, desiredName)
        if (!candidate.exists()) return candidate
        val dotIndex = desiredName.lastIndexOf('.')
        val stem = if (dotIndex > 0) desiredName.substring(0, dotIndex) else desiredName
        val ext = if (dotIndex > 0) desiredName.substring(dotIndex) else ""
        var counter = 1
        while (true) {
            val next = File(dir, "$stem ($counter)$ext")
            if (!next.exists()) return next
            counter++
        }
    }

    private fun queryDisplayName(uri: Uri): String? = try {
        context.contentResolver.query(
            uri,
            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME),
            null,
            null,
            null,
        )?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    } catch (_: Throwable) {
        null
    }

    private companion object {
        const val SCANNER_PUBLIC_SUBDIR = "Scanner"
        const val EXPORTS_CACHE_DIR = "exports"
        const val FILE_PROVIDER_SUFFIX = ".fileprovider"
        const val PDF_MIME_TYPE = "application/pdf"
    }
}
