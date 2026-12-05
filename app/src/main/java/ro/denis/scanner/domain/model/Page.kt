package ro.denis.scanner.domain.model

import androidx.compose.runtime.Immutable

/** Domain model representing a single page inside a [Document]. */
@Immutable
data class Page(
    val id: Long,
    val documentId: Long,
    val position: Int,
    val originalPath: String,
    val processedPath: String?,
    val filter: FilterType,
    val rotation: Int,
    val ocrText: String? = null,
) {
    /** Path used for display/export: processed copy when present, otherwise original. */
    val displayPath: String
        get() = processedPath ?: originalPath
}
