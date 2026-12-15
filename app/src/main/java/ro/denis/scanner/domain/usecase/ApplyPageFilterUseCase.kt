package ro.denis.scanner.domain.usecase

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.processing.filters.DocumentFilterParams
import ro.denis.scanner.processing.filters.PageFilterProcessor
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * Applies enhancement filters from `original/` into `processed/` without ever modifying original
 * captured page images.
 */
@Singleton
class ApplyPageFilterUseCase internal constructor(
    private val repository: DocumentRepository,
    private val fileStore: DocumentFileStore,
    private val filterProcessor: PageFilterProcessor,
    private val ioDispatcher: CoroutineDispatcher,
) {

    @Inject
    constructor(
        repository: DocumentRepository,
        fileStore: DocumentFileStore,
        filterProcessor: PageFilterProcessor,
    ) : this(repository, fileStore, filterProcessor, Dispatchers.IO)

    suspend fun applyToPage(
        page: Page,
        filter: FilterType,
        intensity: Int = Page.DEFAULT_FILTER_INTENSITY,
    ): Result<Page> = withContext(ioDispatcher) {
        val oldProcessedPath = page.processedPath
        val safeIntensity = intensity.coerceIn(0, 100)
        if (filter == FilterType.ORIGINAL) {
            val updated = page.copy(
                filter = FilterType.ORIGINAL,
                filterIntensity = Page.DEFAULT_FILTER_INTENSITY,
                processedPath = null,
                ocrText = null,
            )
            repository.updatePage(updated)
            fileStore.deleteFileIfExists(oldProcessedPath)
            return@withContext Result.success(updated)
        }

        val targetFile = fileStore.createProcessedPageFile(
            docId = page.documentId,
            pageId = page.id,
            filter = filter,
            rotation = 0,
            intensity = safeIntensity,
            algorithmVersion = DocumentFilterParams.ALGORITHM_VERSION,
        )
        val ok = filterProcessor.processFullResolution(
            sourceFile = File(page.editableSourcePath),
            targetFile = targetFile,
            filter = filter,
            intensity = safeIntensity,
        )
        if (!ok) {
            targetFile.delete()
            return@withContext Result.failure(IllegalStateException("Filter processing failed"))
        }

        val updated = page.copy(
            filter = filter,
            filterIntensity = safeIntensity,
            processedPath = targetFile.absolutePath,
            ocrText = null,
        )
        repository.updatePage(updated)
        if (oldProcessedPath != null && oldProcessedPath != targetFile.absolutePath) {
            fileStore.deleteFileIfExists(oldProcessedPath)
        }
        Result.success(updated)
    }

    suspend fun applyToAllPages(
        pages: List<Page>,
        filter: FilterType,
        intensity: Int = Page.DEFAULT_FILTER_INTENSITY,
        onProgress: (completed: Int, total: Int) -> Unit = { _, _ -> },
    ): Result<Unit> {
        val total = pages.size
        pages.forEachIndexed { index, page ->
            coroutineContext.ensureActive()
            val result = applyToPage(page, filter, intensity)
            if (result.isFailure) {
                return Result.failure(
                    result.exceptionOrNull() ?: IllegalStateException("Batch filter failed"),
                )
            }
            onProgress(index + 1, total)
        }
        return Result.success(Unit)
    }
}
