package ro.denis.scanner.domain.model

import androidx.compose.runtime.Immutable

/** Domain model representing a scanned document. */
@Immutable
data class Document(
    val id: Long,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val pageCount: Int,
    val pdfUri: String?,
    val thumbnailPath: String?,
)
