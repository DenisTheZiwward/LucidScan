package ro.denis.scanner.processing.filters

import android.graphics.Bitmap
import ro.denis.scanner.domain.model.FilterType
import java.io.File

/** Processes document page images into filter previews and full-resolution filtered copies. */
interface PageFilterProcessor {
    suspend fun generatePreviews(
        sourceFile: File,
        maxDimensionPx: Int = 400,
    ): Map<FilterType, Bitmap>

    suspend fun processFullResolution(
        sourceFile: File,
        targetFile: File,
        filter: FilterType,
    ): Boolean
}
