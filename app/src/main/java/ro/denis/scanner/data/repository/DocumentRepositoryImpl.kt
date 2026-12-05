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
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.repository.DocumentRepository
import javax.inject.Inject
import javax.inject.Singleton

/** Room + app-private file store implementation of [DocumentRepository]. */
@Singleton
class DocumentRepositoryImpl @Inject constructor(
    private val database: ScannerDatabase,
    private val documentDao: DocumentDao,
    private val pageDao: PageDao,
    private val fileStore: DocumentFileStore,
) : DocumentRepository {

    override fun observeDocuments(query: String): Flow<List<Document>> {
        val trimmed = query.trim()
        val source = if (trimmed.isEmpty()) {
            documentDao.observeAll()
        } else {
            documentDao.observeByNameQuery(trimmed)
        }
        return source.map { entities -> entities.map { it.toDomain() } }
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
            ),
        )
        refreshDocumentSummary(documentId, updatedAt)
        pageId
    }

    override suspend fun updatePage(page: Page) {
        database.withTransaction {
            pageDao.update(page.toEntity())
            refreshDocumentSummary(page.documentId)
        }
    }

    override suspend fun deletePage(pageId: Long) {
        val existing = pageDao.getById(pageId) ?: return
        database.withTransaction {
            pageDao.deleteById(pageId)
            val remaining = pageDao.getPagesForDocument(existing.documentId)
            remaining.forEachIndexed { index, entity ->
                if (entity.position != index) {
                    pageDao.updatePosition(entity.id, index)
                }
            }
            refreshDocumentSummary(existing.documentId)
        }
        fileStore.deleteFileIfExists(existing.processedPath)
        fileStore.deleteFileIfExists(existing.originalPath)
    }

    override suspend fun reorderPages(documentId: Long, orderedPageIds: List<Long>) {
        database.withTransaction {
            orderedPageIds.forEachIndexed { index, pageId ->
                pageDao.updatePosition(pageId, index)
            }
            refreshDocumentSummary(documentId)
        }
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
    ) {
        val pages = pageDao.getPagesForDocument(documentId)
        val firstPage = pages.firstOrNull()
        val thumbnailPath = firstPage?.processedPath ?: firstPage?.originalPath
        documentDao.updateMetadata(
            documentId = documentId,
            pageCount = pages.size,
            thumbnailPath = thumbnailPath,
            updatedAt = updatedAt,
        )
    }
}
