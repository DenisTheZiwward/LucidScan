package ro.denis.scanner.data.repository

import androidx.room.withTransaction
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ro.denis.scanner.data.local.ScannerDatabase
import ro.denis.scanner.data.local.dao.DocumentDao
import ro.denis.scanner.data.local.dao.PageDao
import ro.denis.scanner.data.local.entity.DocumentEntity
import ro.denis.scanner.data.local.entity.PageEntity
import ro.denis.scanner.data.local.mapper.toDomain
import ro.denis.scanner.data.local.mapper.toEntity
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.data.storage.ThumbnailGenerator
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.usecase.SearchTextMatcher
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/** Room + app-private file store implementation of [DocumentRepository]. */
@Singleton
class DocumentRepositoryImpl @Inject constructor(
    private val database: ScannerDatabase,
    private val documentDao: DocumentDao,
    private val pageDao: PageDao,
    private val fileStore: DocumentFileStore,
    private val thumbnailGenerator: ThumbnailGenerator,
) : DocumentRepository {

    override fun observeDocuments(query: String): Flow<List<Document>> {
        val trimmed = query.trim()
        return if (trimmed.isEmpty()) {
            documentDao.observeAll().map { entities -> entities.map { it.toDomain() } }
        } else {
            documentDao.observeAllWithOcrText().map { rows ->
                rows.filter { row ->
                    SearchTextMatcher.matches(
                        query = trimmed,
                        documentName = row.document.name,
                        aggregatedOcrText = row.aggregatedOcrText,
                    )
                }.map { it.document.toDomain() }
            }
        }
    }

    override fun observeDocument(documentId: Long): Flow<Document?> =
        documentDao.observeById(documentId).map { it?.toDomain() }

    override fun observePages(documentId: Long): Flow<List<Page>> =
        pageDao.observePagesForDocument(documentId).map { entities ->
            entities.map { it.toDomain() }
        }

    override suspend fun createDocument(name: String, createdAt: Long): Long {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Document name must not be blank" }
        return documentDao.insert(
            DocumentEntity(
                name = trimmed,
                createdAt = createdAt,
                updatedAt = createdAt,
            ),
        )
    }

    override suspend fun createPdfDocument(
        name: String,
        pageCount: Int,
        pdfUri: String,
        thumbnailPath: String?,
        createdAt: Long,
    ): Long {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Document name must not be blank" }
        return documentDao.insert(
            DocumentEntity(
                name = trimmed,
                createdAt = createdAt,
                updatedAt = createdAt,
                pageCount = pageCount,
                pdfUri = pdfUri,
                thumbnailPath = thumbnailPath,
            ),
        )
    }

    override suspend fun getDocumentById(documentId: Long): Document? =
        documentDao.getById(documentId)?.toDomain()

    override suspend fun getStoredPageCount(documentId: Long): Int =
        pageDao.getPagesForDocument(documentId).size

    override suspend fun renameDocument(documentId: Long, newName: String) {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return
        documentDao.updateName(
            documentId = documentId,
            name = trimmed,
            updatedAt = System.currentTimeMillis(),
        )
    }

    override suspend fun deleteDocument(documentId: Long) {
        documentDao.deleteById(documentId)
        fileStore.deleteDocumentDirectory(documentId)
    }

    override suspend fun addPage(
        documentId: Long,
        originalPath: String,
        position: Int?,
        filter: FilterType,
        rotation: Int,
        updatedAt: Long,
        sourceDpi: Float?,
    ): Long = database.withTransaction {
        val nextPos = position ?: ((pageDao.getMaxPosition(documentId) ?: -1) + 1)
        val pageId = pageDao.insert(
            PageEntity(
                documentId = documentId,
                position = nextPos,
                originalPath = originalPath,
                processedPath = null,
                filter = filter.name,
                rotation = rotation,
                sourceDpi = sourceDpi,
            ),
        )
        refreshDocumentSummary(documentId, updatedAt, regenerateThumb = nextPos == 0)
        pageId
    }

    override suspend fun updatePage(page: Page) {
        database.withTransaction {
            pageDao.update(page.toEntity())
            refreshDocumentSummary(page.documentId, regenerateThumb = page.position == 0)
        }
    }

    override suspend fun rotatePageClockwise(pageId: Long): Page? {
        val existing = pageDao.getById(pageId) ?: return null
        val newRotation = ((existing.rotation + 90) % 360 + 360) % 360
        val updated = existing.copy(rotation = newRotation, ocrText = null)
        database.withTransaction {
            pageDao.update(updated)
            refreshDocumentSummary(
                documentId = existing.documentId,
                regenerateThumb = existing.position == 0,
            )
        }
        return updated.toDomain()
    }

    override suspend fun replacePageOriginal(pageId: Long, newOriginalPath: String): Page? {
        val existing = pageDao.getById(pageId) ?: return null
        val updated = existing.copy(
            originalPath = newOriginalPath,
            processedPath = null,
            croppedPath = null,
            filter = FilterType.ORIGINAL.name,
            rotation = 0,
            ocrText = null,
        )
        database.withTransaction {
            pageDao.update(updated)
            refreshDocumentSummary(
                documentId = existing.documentId,
                regenerateThumb = existing.position == 0,
            )
        }
        if (existing.originalPath != newOriginalPath) {
            fileStore.deleteFileIfExists(existing.originalPath)
        }
        fileStore.deleteFileIfExists(existing.croppedPath)
        fileStore.deleteFileIfExists(existing.processedPath)
        return updated.toDomain()
    }

    override suspend fun deletePage(pageId: Long) {
        val removed = deletePageKeepingFiles(pageId) ?: return
        purgePageFiles(removed)
    }

    override suspend fun deletePageKeepingFiles(pageId: Long): Page? {
        val existing = pageDao.getById(pageId) ?: return null
        database.withTransaction {
            pageDao.deleteById(pageId)
            val remaining = pageDao.getPagesForDocument(existing.documentId)
            remaining.forEachIndexed { index, entity ->
                if (entity.position != index) {
                    pageDao.updatePosition(entity.id, index)
                }
            }
            refreshDocumentSummary(
                documentId = existing.documentId,
                regenerateThumb = existing.position == 0,
            )
        }
        return existing.toDomain()
    }

    override suspend fun restorePage(page: Page): Long = database.withTransaction {
        pageDao.shiftPositionsUpFrom(page.documentId, page.position)
        val restoredId = pageDao.insert(page.copy(id = 0L).toEntity())
        refreshDocumentSummary(
            documentId = page.documentId,
            regenerateThumb = page.position == 0,
        )
        restoredId
    }

    override suspend fun purgePageFiles(page: Page) {
        fileStore.deleteFileIfExists(page.processedPath)
        fileStore.deleteFileIfExists(page.croppedPath)
        fileStore.deleteFileIfExists(page.originalPath)
    }

    override suspend fun reorderPages(documentId: Long, orderedPageIds: List<Long>) {
        database.withTransaction {
            orderedPageIds.forEachIndexed { index, pageId ->
                pageDao.updatePosition(pageId, index)
            }
            refreshDocumentSummary(documentId, regenerateThumb = true)
        }
    }

    override suspend fun updatePageOcrText(pageId: Long, ocrText: String?) {
        pageDao.updateOcrText(pageId, ocrText)
    }

    override suspend fun updateDocumentPdfUri(documentId: Long, pdfUri: String?) {
        documentDao.updatePdfUri(
            documentId = documentId,
            pdfUri = pdfUri,
            updatedAt = System.currentTimeMillis(),
        )
    }

    override suspend fun updateThumbnailPath(documentId: Long, thumbnailPath: String?) {
        documentDao.updateThumbnailPath(
            documentId = documentId,
            thumbnailPath = thumbnailPath,
        )
    }

    override suspend fun countDocuments(): Int = documentDao.count()

    private suspend fun refreshDocumentSummary(
        documentId: Long,
        updatedAt: Long = System.currentTimeMillis(),
        regenerateThumb: Boolean = false,
    ) {
        val pages = pageDao.getPagesForDocument(documentId)
        val firstPage = pages.firstOrNull()
        val currentDoc = documentDao.getById(documentId)
        val existingThumb = currentDoc?.thumbnailPath

        val resolvedThumbPath = when {
            firstPage == null -> {
                fileStore.deleteFileIfExists(existingThumb)
                null
            }
            regenerateThumb -> {
                val sourcePath = firstPage.processedPath ?: firstPage.croppedPath ?: firstPage.originalPath
                val sourceFile = File(sourcePath)
                val targetFile = fileStore.thumbnailFile(documentId)
                if (
                    thumbnailGenerator.generateThumbnail(
                        sourceFile = sourceFile,
                        targetFile = targetFile,
                        extraRotationDegrees = firstPage.rotation,
                    )
                ) {
                    targetFile.absolutePath
                } else {
                    sourcePath
                }
            }
            existingThumb != null && File(existingThumb).exists() -> existingThumb
            else -> firstPage.processedPath ?: firstPage.croppedPath ?: firstPage.originalPath
        }

        documentDao.updateMetadata(
            documentId = documentId,
            pageCount = pages.size,
            thumbnailPath = resolvedThumbPath,
            updatedAt = updatedAt,
        )
    }
}
