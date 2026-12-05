package ro.denis.scanner.domain.usecase

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.repository.DocumentRepository
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Copies newly scanned JPEG URIs into app-private `original/` storage and appends them at the end
 * of an existing document. Returns the 0-based index of the first appended page.
 */
@Singleton
class AppendScannedPagesUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: DocumentRepository,
    private val fileStore: DocumentFileStore,
) {

    suspend operator fun invoke(
        documentId: Long,
        pageUris: List<Uri>,
        currentPageCount: Int,
    ): Result<Int> = withContext(Dispatchers.IO) {
        if (pageUris.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No scanned pages provided"))
        }

        val addedFiles = mutableListOf<String>()
        try {
            val now = System.currentTimeMillis()
            val firstAddedIndex = currentPageCount.coerceAtLeast(0)
            pageUris.forEachIndexed { offset, uri ->
                val targetFile = fileStore.createOriginalPageFile(
                    docId = documentId,
                    fileName = "page_${firstAddedIndex + offset + 1}_${UUID.randomUUID()}.jpg",
                )
                fileStore.copyUriToFile(context.contentResolver, uri, targetFile)
                addedFiles += targetFile.absolutePath
                repository.addPage(
                    documentId = documentId,
                    originalPath = targetFile.absolutePath,
                    position = null,
                    filter = FilterType.ORIGINAL,
                    rotation = 0,
                    updatedAt = now,
                )
            }
            Result.success(firstAddedIndex)
        } catch (t: Throwable) {
            addedFiles.forEach { path ->
                fileStore.deleteFileIfExists(path)
            }
            Result.failure(t)
        }
    }
}
