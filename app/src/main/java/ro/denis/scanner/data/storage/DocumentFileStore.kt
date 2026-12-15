package ro.denis.scanner.data.storage

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ro.denis.scanner.domain.model.FilterType
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Manages app-private storage for scanned document images under:
 * `filesDir/documents/{docId}/original/` and `filesDir/documents/{docId}/processed/`.
 *
 * Original captured images are never modified; filter outputs are written separately to
 * `processed/`.
 */
@Singleton
class DocumentFileStore internal constructor(
    private val rootDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(context.filesDir, Dispatchers.IO)

    fun documentDir(docId: Long): File =
        File(File(rootDir, DOCUMENTS_DIR), docId.toString())

    fun originalDir(docId: Long): File =
        File(documentDir(docId), ORIGINAL_DIR).apply { mkdirs() }

    fun processedDir(docId: Long): File =
        File(documentDir(docId), PROCESSED_DIR).apply { mkdirs() }

    fun croppedDir(docId: Long): File =
        File(documentDir(docId), CROPPED_DIR).apply { mkdirs() }

    fun pdfFile(docId: Long, fileName: String = "document.pdf"): File =
        File(documentDir(docId).apply { mkdirs() }, fileName)

    fun thumbnailFile(docId: Long): File =
        File(documentDir(docId).apply { mkdirs() }, THUMBNAIL_FILE)

    fun createOriginalPageFile(
        docId: Long,
        fileName: String = "page_${UUID.randomUUID()}.jpg",
    ): File = File(originalDir(docId), fileName)

    fun createProcessedPageFile(
        docId: Long,
        pageId: Long,
        filter: FilterType,
        rotation: Int,
        intensity: Int = 60,
        algorithmVersion: Int? = null,
    ): File {
        val normalizedRotation = ((rotation % 360) + 360) % 360
        val safeIntensity = intensity.coerceIn(0, 100)
        val versionSuffix = algorithmVersion?.let { "_v$it" }.orEmpty()
        val fileName = "page_${pageId}_${filter.name.lowercase()}${versionSuffix}_i${safeIntensity}_r${normalizedRotation}.jpg"
        return File(processedDir(docId), fileName)
    }

    fun createCroppedPageFile(
        docId: Long,
        pageId: Long,
    ): File = File(croppedDir(docId), "page_${pageId}_crop_${System.currentTimeMillis()}.jpg")

    suspend fun deleteDocumentDirectory(docId: Long): Boolean = withContext(ioDispatcher) {
        val dir = documentDir(docId)
        if (!dir.exists()) true else dir.deleteRecursively()
    }

    suspend fun deleteFileIfExists(path: String?): Boolean = withContext(ioDispatcher) {
        if (path.isNullOrBlank()) return@withContext true
        val file = File(path)
        if (!file.exists()) true else file.delete()
    }

    suspend fun copyUriToFile(
        contentResolver: ContentResolver,
        sourceUri: Uri,
        targetFile: File,
    ) = withContext(ioDispatcher) {
        targetFile.parentFile?.mkdirs()
        val input = contentResolver.openInputStream(sourceUri)
            ?: throw IOException("Unable to open scanned image URI: $sourceUri")
        input.use { inStream ->
            FileOutputStream(targetFile).use { outStream ->
                inStream.copyTo(outStream)
            }
        }
    }

    private companion object {
        const val DOCUMENTS_DIR = "documents"
        const val ORIGINAL_DIR = "original"
        const val CROPPED_DIR = "cropped"
        const val PROCESSED_DIR = "processed"
        const val THUMBNAIL_FILE = "thumbnail.jpg"
    }
}
