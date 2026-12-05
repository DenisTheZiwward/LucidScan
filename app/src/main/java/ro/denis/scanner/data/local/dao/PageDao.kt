package ro.denis.scanner.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow
import ro.denis.scanner.data.local.entity.PageEntity

/** Data access object for individual scanned pages. */
@Dao
interface PageDao {
    @Query("SELECT * FROM pages WHERE documentId = :documentId ORDER BY position ASC")
    fun observePagesForDocument(documentId: Long): Flow<List<PageEntity>>

    @Query("SELECT * FROM pages WHERE documentId = :documentId ORDER BY position ASC")
    suspend fun getPagesForDocument(documentId: Long): List<PageEntity>

    @Query("SELECT * FROM pages WHERE id = :pageId")
    suspend fun getById(pageId: Long): PageEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entity: PageEntity): Long

    @Update
    suspend fun update(entity: PageEntity)

    @Query("UPDATE pages SET position = :position WHERE id = :pageId")
    suspend fun updatePosition(pageId: Long, position: Int)

    @Query("UPDATE pages SET ocrText = :ocrText WHERE id = :pageId")
    suspend fun updateOcrText(pageId: Long, ocrText: String?)

    @Query(
        "UPDATE pages SET position = position + 1 " +
            "WHERE documentId = :documentId AND position >= :fromPosition",
    )
    suspend fun shiftPositionsUpFrom(documentId: Long, fromPosition: Int)

    @Query("DELETE FROM pages WHERE id = :pageId")
    suspend fun deleteById(pageId: Long)

    @Query("SELECT MAX(position) FROM pages WHERE documentId = :documentId")
    suspend fun getMaxPosition(documentId: Long): Int?
}
