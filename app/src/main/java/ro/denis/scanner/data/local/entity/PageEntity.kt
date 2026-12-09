package ro.denis.scanner.data.local.entity

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import ro.denis.scanner.domain.model.FilterType

/** Room entity representing a single scanned page belonging to a [DocumentEntity]. */
@Entity(
    tableName = "pages",
    foreignKeys = [
        ForeignKey(
            entity = DocumentEntity::class,
            parentColumns = ["id"],
            childColumns = ["documentId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [
        Index(value = ["documentId"]),
        Index(value = ["documentId", "position"]),
    ],
)
data class PageEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    val documentId: Long,
    val position: Int,
    val originalPath: String,
    val processedPath: String? = null,
    val filter: String = FilterType.ORIGINAL.name,
    val filterIntensity: Int = 60,
    val rotation: Int = 0,
    val ocrText: String? = null,
    val croppedPath: String? = null,
    val sourceDpi: Float? = null,
)
