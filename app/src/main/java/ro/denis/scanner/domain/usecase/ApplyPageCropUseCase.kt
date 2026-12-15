package ro.denis.scanner.domain.usecase

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.processing.crop.CropQuad
import ro.denis.scanner.processing.crop.PageCropProcessor
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Applies perspective-corrected manual crops to a page without altering `original/`, and restores
 * the first capture on Reset while keeping active filter choices coherent.
 */
@Singleton
class ApplyPageCropUseCase internal constructor(
    private val repository: DocumentRepository,
    private val fileStore: DocumentFileStore,
    private val cropProcessor: PageCropProcessor,
    private val applyPageFilterUseCase: ApplyPageFilterUseCase,
    private val ioDispatcher: CoroutineDispatcher,
) {

    @Inject
    constructor(
        repository: DocumentRepository,
        fileStore: DocumentFileStore,
        cropProcessor: PageCropProcessor,
        applyPageFilterUseCase: ApplyPageFilterUseCase,
    ) : this(repository, fileStore, cropProcessor, applyPageFilterUseCase, Dispatchers.IO)

    suspend fun applyCrop(
        page: Page,
        sourceFile: File,
        rotationDegrees: Int,
        quad: CropQuad,
        isFromOriginal: Boolean,
    ): Result<Page> = withContext(ioDispatcher) {
        val normalizedRotation = ((rotationDegrees % 360) + 360) % 360
        if (isFromOriginal && quad == CropQuad.FULL_IMAGE && normalizedRotation == 0) {
            return@withContext resetToOriginal(page)
        }

        val targetFile = fileStore.createCroppedPageFile(page.documentId, page.id)
        val ok = cropProcessor.warpPerspective(
            sourceFile = sourceFile,
            rotationDegrees = normalizedRotation,
            quad = quad,
            targetFile = targetFile,
        )
        if (!ok) {
            targetFile.delete()
            return@withContext Result.failure(IllegalStateException("Perspective crop failed"))
        }

        val oldCroppedPath = page.croppedPath
        val oldProcessedPath = page.processedPath
        val croppedPage = page.copy(
            croppedPath = targetFile.absolutePath,
            rotation = 0,
            ocrText = null,
        )

        val resultPage = if (page.filter != FilterType.ORIGINAL) {
            val filtered = applyPageFilterUseCase.applyToPage(
                page = croppedPage,
                filter = page.filter,
                intensity = page.filterIntensity,
            )
            if (filtered.isFailure) {
                targetFile.delete()
                return@withContext filtered
            }
            filtered.getOrThrow()
        } else {
            val cleanPage = croppedPage.copy(processedPath = null)
            repository.updatePage(cleanPage)
            if (oldProcessedPath != null) {
                fileStore.deleteFileIfExists(oldProcessedPath)
            }
            cleanPage
        }

        if (oldCroppedPath != null && oldCroppedPath != targetFile.absolutePath) {
            fileStore.deleteFileIfExists(oldCroppedPath)
        }
        Result.success(resultPage)
    }

    suspend fun resetToOriginal(page: Page): Result<Page> = withContext(ioDispatcher) {
        val oldCroppedPath = page.croppedPath
        val oldProcessedPath = page.processedPath
        val baseOriginalPage = page.copy(
            croppedPath = null,
            rotation = 0,
            ocrText = null,
        )

        val finalPage = if (page.filter != FilterType.ORIGINAL) {
            val filtered = applyPageFilterUseCase.applyToPage(
                page = baseOriginalPage,
                filter = page.filter,
                intensity = page.filterIntensity,
            )
            if (filtered.isFailure) {
                return@withContext filtered
            }
            filtered.getOrThrow()
        } else {
            val plainOriginal = baseOriginalPage.copy(processedPath = null)
            repository.updatePage(plainOriginal)
            if (oldProcessedPath != null) {
                fileStore.deleteFileIfExists(oldProcessedPath)
            }
            plainOriginal
        }

        if (oldCroppedPath != null) {
            fileStore.deleteFileIfExists(oldCroppedPath)
        }
        Result.success(finalPage)
    }
}
