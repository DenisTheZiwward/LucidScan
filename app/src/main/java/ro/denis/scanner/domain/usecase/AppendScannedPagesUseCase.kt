package ro.denis.scanner.domain.usecase

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.repository.SettingsRepository
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Copies newly scanned JPEG URIs into app-private `original/` storage, appends them at the end
 * of an existing document, and applies the configured default filter when enabled.
 * Returns the 0-based index of the first appended page.
 */
@Singleton
class AppendScannedPagesUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: DocumentRepository,
    private val fileStore: DocumentFileStore,
    private val settingsRepository: SettingsRepository,
    private val applyPageFilterUseCase: ApplyPageFilterUseCase,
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
        val addedPageIds = mutableListOf<Long>()
        try {
            val defaultFilter = settingsRepository.settings.first().defaultFilter
            val now = System.currentTimeMillis()
            val firstAddedIndex = currentPageCount.coerceAtLeast(0)
            pageUris.forEachIndexed { offset, uri ->
                coroutineContext.ensureActive()
                val targetFile = fileStore.createOriginalPageFile(
                    docId = documentId,
                    fileName = "page_${firstAddedIndex + offset + 1}_${UUID.randomUUID()}.jpg",
                )
                fileStore.copyUriToFile(context.contentResolver, uri, targetFile)
                addedFiles += targetFile.absolutePath
                val pageId = repository.addPage(
                    documentId = documentId,
                    originalPath = targetFile.absolutePath,
                    position = null,
                    filter = FilterType.ORIGINAL,
                    rotation = 0,
                    updatedAt = now,
                )
                addedPageIds += pageId
                if (defaultFilter != FilterType.ORIGINAL) {
                    val createdPage = Page(
                        id = pageId,
                        documentId = documentId,
                        position = firstAddedIndex + offset,
                        originalPath = targetFile.absolutePath,
                        processedPath = null,
                        filter = FilterType.ORIGINAL,
                        rotation = 0,
                    )
                    applyPageFilterUseCase.applyToPage(createdPage, defaultFilter).getOrNull()
                        ?.processedPath
                        ?.let { processed -> addedFiles += processed }
                }
            }
            Result.success(firstAddedIndex)
        } catch (c: CancellationException) {
            addedPageIds.forEach { id -> runCatching { repository.deletePage(id) } }
            addedFiles.forEach { path -> fileStore.deleteFileIfExists(path) }
            throw c
        } catch (t: Throwable) {
            addedPageIds.forEach { id -> runCatching { repository.deletePage(id) } }
            addedFiles.forEach { path -> fileStore.deleteFileIfExists(path) }
            Result.failure(t)
        }
    }
}
