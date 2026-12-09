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
    val croppedPath: String? = null,
    val filterIntensity: Int = DEFAULT_FILTER_INTENSITY,
    val sourceDpi: Float? = null,
) {
    /** Editable base image preserving original capture in [originalPath]: cropped copy if present. */
    val editableSourcePath: String
        get() = croppedPath ?: originalPath

    /** Path used for display/export: processed copy if present, otherwise cropped or original. */
    val displayPath: String
        get() = processedPath ?: croppedPath ?: originalPath

    companion object {
        const val DEFAULT_FILTER_INTENSITY = 60
    }
}
