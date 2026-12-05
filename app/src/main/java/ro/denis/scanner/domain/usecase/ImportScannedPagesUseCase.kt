package ro.denis.scanner.domain.usecase

import android.content.Context
import android.net.Uri
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.data.storage.ThumbnailGenerator
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.repository.SettingsRepository
import java.io.File
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Copies ML Kit scanned JPEG URIs into app-private `original/` storage, persists ordered
 * document and page rows in Room, and generates the document thumbnail.
 */
@Singleton
class ImportScannedPagesUseCase @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: DocumentRepository,
    private val fileStore: DocumentFileStore,
    private val thumbnailGenerator: ThumbnailGenerator,
    private val settingsRepository: SettingsRepository,
    private val applyPageFilterUseCase: ApplyPageFilterUseCase,
) {

    suspend operator fun invoke(
        pageUris: List<Uri>,
        timestampMillis: Long = System.currentTimeMillis(),
    ): Result<Long> = withContext(Dispatchers.IO) {
        if (pageUris.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("No scanned pages provided"))
        }

        val currentSettings = settingsRepository.settings.first()
        val defaultFilter = currentSettings.defaultFilter
        val docId = repository.createDocument(
            name = DocumentNameFormatter.formatFromTemplate(
                template = currentSettings.nameTemplate,
                timestampMillis = timestampMillis,
            ),
            createdAt = timestampMillis,
        )

        try {
            var firstPageFile: File? = null
            pageUris.forEachIndexed { index, uri ->
                val targetFile = fileStore.createOriginalPageFile(
                    docId = docId,
                    fileName = "page_${index + 1}_${UUID.randomUUID()}.jpg",
                )
                fileStore.copyUriToFile(context.contentResolver, uri, targetFile)
                val pageId = repository.addPage(
                    documentId = docId,
                    originalPath = targetFile.absolutePath,
                    position = index,
                    filter = FilterType.ORIGINAL,
                    rotation = 0,
                    updatedAt = timestampMillis,
                )
                var coverCandidate = targetFile
                if (defaultFilter != FilterType.ORIGINAL) {
                    val createdPage = Page(
                        id = pageId,
                        documentId = docId,
                        position = index,
                        originalPath = targetFile.absolutePath,
                        processedPath = null,
                        filter = FilterType.ORIGINAL,
                        rotation = 0,
                    )
                    applyPageFilterUseCase.applyToPage(createdPage, defaultFilter).getOrNull()?.let { filtered ->
                        filtered.processedPath?.let { path ->
                            val file = File(path)
                            if (file.exists()) {
                                coverCandidate = file
                            }
                        }
                    }
                }
                if (index == 0) {
                    firstPageFile = coverCandidate
                }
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
}
