package ro.denis.scanner.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import ro.denis.scanner.data.local.entity.DocumentEntity

/** Data access object for scanned document metadata. */
@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<DocumentEntity>>

    @Query(
        "SELECT * FROM documents " +
            "WHERE name LIKE '%' || :query || '%' COLLATE NOCASE " +
            "ORDER BY updatedAt DESC",
    )
    fun observeByNameQuery(query: String): Flow<List<DocumentEntity>>

    @Query("SELECT * FROM documents WHERE id = :documentId")
    fun observeById(documentId: Long): Flow<DocumentEntity?>

    @Query("SELECT * FROM documents WHERE id = :documentId")
    suspend fun getById(documentId: Long): DocumentEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: DocumentEntity): Long

    @Query("UPDATE documents SET name = :name, updatedAt = :updatedAt WHERE id = :documentId")
    suspend fun updateName(documentId: Long, name: String, updatedAt: Long)

    @Query(
        "UPDATE documents SET pageCount = :pageCount, thumbnailPath = :thumbnailPath, " +
            "updatedAt = :updatedAt WHERE id = :documentId",
    )
    suspend fun updateMetadata(
        documentId: Long,
        pageCount: Int,
        thumbnailPath: String?,
        updatedAt: Long,
    )

    @Query("UPDATE documents SET pdfUri = :pdfUri, updatedAt = :updatedAt WHERE id = :documentId")
    suspend fun updatePdfUri(documentId: Long, pdfUri: String?, updatedAt: Long)

    @Query("UPDATE documents SET thumbnailPath = :thumbnailPath WHERE id = :documentId")
    suspend fun updateThumbnailPath(documentId: Long, thumbnailPath: String?)

    @Query("DELETE FROM documents WHERE id = :documentId")
    suspend fun deleteById(documentId: Long)

    @Query("SELECT COUNT(*) FROM documents")
    suspend fun count(): Int
}
