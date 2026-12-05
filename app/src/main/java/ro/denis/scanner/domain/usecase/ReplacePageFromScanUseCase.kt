package ro.denis.scanner.domain.usecase

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.domain.repository.DocumentRepository
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Copies a re-scanned/re-cropped JPEG URI into `original/` storage and replaces the target page.
 */
@Singleton
class ReplacePageFromScanUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: DocumentRepository,
    private val fileStore: DocumentFileStore,
) {

    suspend operator fun invoke(
        documentId: Long,
        pageId: Long,
        pageUri: Uri,
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val targetFile = fileStore.createOriginalPageFile(
            docId = documentId,
            fileName = "recrop_${pageId}_${UUID.randomUUID()}.jpg",
        )
        try {
            fileStore.copyUriToFile(context.contentResolver, pageUri, targetFile)
            val replaced = repository.replacePageOriginal(pageId, targetFile.absolutePath)
            if (replaced == null) {
                fileStore.deleteFileIfExists(targetFile.absolutePath)
                return@withContext Result.failure(IllegalStateException("Page not found: $pageId"))
            }
            Result.success(Unit)
        } catch (t: Throwable) {
            fileStore.deleteFileIfExists(targetFile.absolutePath)
            Result.failure(t)
        }
    }
}
