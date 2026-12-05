package ro.denis.scanner.domain.usecase

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.data.storage.ThumbnailGenerator
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.repository.DocumentRepository
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Copies ML Kit scanned JPEG URIs into app-private `original/` storage, persists ordered [Document]
 * and [Page] rows in Room, and generates the document thumbnail.
 */
@Singleton
class ImportScannedPagesUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: DocumentRepository,
    private val fileStore: DocumentFileStore,
    private val thumbnailGenerator: ThumbnailGenerator,
) {

    suspend operator fun invoke(
        pageUris: List<Uri>,
        timestampMillis: Long = System.currentTimeMillis(),
    ): Result<Long> = withContext(Dispatchers.IO) {
        if (pageUris.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No scanned pages provided"))
        }

        val docId = repository.createDocument(
            name = DocumentNameFormatter.defaultScanName(timestampMillis),
            createdAt = timestampMillis,
        )

        try {
            var firstPageFile: File? = null
            pageUris.forEachIndexed { index, uri ->
                val targetFile = fileStore.createOriginalPageFile(
                    docId = docId,
                    fileName = "page_${index + 1}_${UUID.randomUUID()}.jpg",
                )
                copyUriToFile(uri, targetFile)
                if (index == 0) {
                    firstPageFile = targetFile
                }
                repository.addPage(
                    documentId = docId,
                    originalPath = targetFile.absolutePath,
                    position = index,
                    filter = FilterType.ORIGINAL,
                    rotation = 0,
                    updatedAt = timestampMillis,
                )
            }

            val coverSource = firstPageFile
            if (coverSource != null) {
                val thumbFile = fileStore.thumbnailFile(docId)
                if (thumbnailGenerator.generateThumbnail(coverSource, thumbFile)) {
                    repository.updateThumbnailPath(docId, thumbFile.absolutePath)
                }
            }
            Result.success(docId)
        } catch (t: Throwable) {
            try {
                repository.deleteDocument(docId)
            } catch (_: Throwable) {
                // Best-effort cleanup after failed import
            }
            Result.failure(t)
        }
    }

    private fun copyUriToFile(sourceUri: Uri, targetFile: File) {
        targetFile.parentFile?.mkdirs()
        val input = context.contentResolver.openInputStream(sourceUri)
            ?: throw IOException("Unable to open scanned image URI: $sourceUri")
        input.use { inStream ->
            FileOutputStream(targetFile).use { outStream ->
                inStream.copyTo(outStream)
            }
        }
    }
}
