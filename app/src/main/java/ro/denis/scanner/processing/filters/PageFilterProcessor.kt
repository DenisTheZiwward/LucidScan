package ro.denis.scanner.processing.filters

import android.graphics.Bitmap
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.Page
import java.io.File

/** Processes document page images into cached previews, thumbnails, and full-resolution filtered copies. */
interface PageFilterProcessor {
    suspend fun generatePreviews(
        sourceFile: File,
        maxDimensionPx: Int = 220,
        intensity: Int = Page.DEFAULT_FILTER_INTENSITY,
        rotationDegrees: Int = 0,
    ): Map<FilterType, Bitmap>

    suspend fun generateSinglePreview(
        sourceFile: File,
        filter: FilterType,
        intensity: Int = Page.DEFAULT_FILTER_INTENSITY,
        maxDimensionPx: Int = 1200,
        rotationDegrees: Int = 0,
    ): Bitmap?

    suspend fun processFullResolution(
        sourceFile: File,
        targetFile: File,
        filter: FilterType,
        intensity: Int = Page.DEFAULT_FILTER_INTENSITY,
    ): Boolean
}
