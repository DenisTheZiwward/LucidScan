package ro.denis.scanner.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Room entity representing a scanned document in local storage. */
@Entity(tableName = "documents")
data class DocumentEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val title: String,
    val createdAt: Long,
    val updatedAt: Long,
)
