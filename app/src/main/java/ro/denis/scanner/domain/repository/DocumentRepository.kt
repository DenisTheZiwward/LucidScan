package ro.denis.scanner.domain.repository

import kotlinx.coroutines.flow.Flow
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.Page

/** Reactive repository contract for managing documents, pages, and local files. */
interface DocumentRepository {
    fun observeDocuments(query: String = ""): Flow<List<Document>>

    fun observeDocument(documentId: Long): Flow<Document?>

    fun observePages(documentId: Long): Flow<List<Page>>

    suspend fun createDocument(
        name: String,
        createdAt: Long = System.currentTimeMillis(),
    ): Long

    suspend fun createPdfDocument(
        name: String,
        pageCount: Int,
        pdfUri: String,
        thumbnailPath: String?,
        createdAt: Long = System.currentTimeMillis(),
    ): Long

    suspend fun getDocumentById(documentId: Long): Document?

    suspend fun getStoredPageCount(documentId: Long): Int

    suspend fun renameDocument(documentId: Long, newName: String)

    suspend fun deleteDocument(documentId: Long)

    suspend fun addPage(
        documentId: Long,
        originalPath: String,
        position: Int? = null,
        filter: FilterType = FilterType.ORIGINAL,
        rotation: Int = 0,
        updatedAt: Long = System.currentTimeMillis(),
        sourceDpi: Float? = null,
    ): Long

    suspend fun updatePage(page: Page)

    suspend fun rotatePageClockwise(pageId: Long): Page?

    suspend fun replacePageOriginal(pageId: Long, newOriginalPath: String): Page?

    suspend fun deletePage(pageId: Long)

    suspend fun deletePageKeepingFiles(pageId: Long): Page?

    suspend fun restorePage(page: Page): Long

    suspend fun purgePageFiles(page: Page)

    suspend fun reorderPages(documentId: Long, orderedPageIds: List<Long>)

    suspend fun updatePageOcrText(pageId: Long, ocrText: String?)

    suspend fun updateDocumentPdfUri(documentId: Long, pdfUri: String?)

    suspend fun updateThumbnailPath(documentId: Long, thumbnailPath: String?)

    suspend fun countDocuments(): Int
}
