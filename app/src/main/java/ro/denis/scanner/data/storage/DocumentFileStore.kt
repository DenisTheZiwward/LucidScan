package ro.denis.scanner.data.storage

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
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
) {
    @Inject
    constructor(@ApplicationContext context: Context) : this(context.filesDir)

    fun documentDir(docId: Long): File =
        File(File(rootDir, DOCUMENTS_DIR), docId.toString())

    fun originalDir(docId: Long): File =
        File(documentDir(docId), ORIGINAL_DIR).apply { mkdirs() }

    fun processedDir(docId: Long): File =
        File(documentDir(docId), PROCESSED_DIR).apply { mkdirs() }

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
    ): File {
        val normalizedRotation = ((rotation % 360) + 360) % 360
        val fileName = "page_${pageId}_${filter.name.lowercase()}_r${normalizedRotation}.jpg"
        return File(processedDir(docId), fileName)
    }

    suspend fun deleteDocumentDirectory(docId: Long): Boolean = withContext(Dispatchers.IO) {
        val dir = documentDir(docId)
        if (!dir.exists()) true else dir.deleteRecursively()
    }

    suspend fun deleteFileIfExists(path: String?): Boolean = withContext(Dispatchers.IO) {
        if (path.isNullOrBlank()) return@withContext true
        val file = File(path)
        if (!file.exists()) true else file.delete()
    }

    suspend fun copyUriToFile(
        contentResolver: ContentResolver,
        sourceUri: Uri,
        targetFile: File,
    ) = withContext(Dispatchers.IO) {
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
        const val PROCESSED_DIR = "processed"
        const val THUMBNAIL_FILE = "thumbnail.jpg"
    }
}
