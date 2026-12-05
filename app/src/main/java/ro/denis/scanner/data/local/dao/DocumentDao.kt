package ro.denis.scanner.data.local.dao

import androidx.room.Dao
import androidx.room.Query
import kotlinx.coroutines.flow.Flow
import ro.denis.scanner.data.local.entity.DocumentEntity

/** Data access object for scanned document metadata. */
@Dao
interface DocumentDao {
    @Query("SELECT * FROM documents ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<DocumentEntity>>
}
