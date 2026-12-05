package ro.denis.scanner.data.storage

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Generates downscaled JPEG thumbnails from original or processed page images without mutating
 * source files.
 */
@Singleton
class ThumbnailGenerator @Inject constructor() {

    suspend fun generateThumbnail(
        sourceFile: File,
        targetFile: File,
        maxDimensionPx: Int = DEFAULT_MAX_DIMENSION_PX,
        extraRotationDegrees: Int = 0,
    ): Boolean = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || maxDimensionPx <= 0) return@withContext false

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext false

        val sampleSize = computeInSampleSize(
            width = bounds.outWidth,
            height = bounds.outHeight,
            maxDimension = maxDimensionPx,
        )
        val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOptions)
            ?: return@withContext false

        var oriented: Bitmap? = null
        var scaled: Bitmap? = null
        try {
            val rotationDegrees = ((readExifRotationDegrees(sourceFile) + extraRotationDegrees) % 360 + 360) % 360
            oriented = if (rotationDegrees != 0) {
                val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            } else {
                decoded
            }

            val maxSide = max(oriented.width, oriented.height)
            scaled = if (maxSide > maxDimensionPx) {
                val scale = maxDimensionPx.toFloat() / maxSide.toFloat()
                val targetW = max(1, (oriented.width * scale).roundToInt())
                val targetH = max(1, (oriented.height * scale).roundToInt())
                Bitmap.createScaledBitmap(oriented, targetW, targetH, true)
            } else {
                oriented
            }

            targetFile.parentFile?.mkdirs()
            FileOutputStream(targetFile).use { stream ->
                scaled.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, stream)
            }
            true
        } catch (_: Throwable) {
            false
        } finally {
            if (scaled != null && scaled !== oriented && scaled !== decoded) {
                scaled.recycle()
            }
            if (oriented != null && oriented !== decoded) {
                oriented.recycle()
            }
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }
    }

    private fun computeInSampleSize(
        width: Int,
        height: Int,
        maxDimension: Int,
    ): Int {
        var inSampleSize = 1
        while ((width / (inSampleSize * 2)) >= maxDimension ||
            (height / (inSampleSize * 2)) >= maxDimension
        ) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun readExifRotationDegrees(file: File): Int = try {
        val orientation = ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        )
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (_: Throwable) {
        0
    }

    private companion object {
        const val DEFAULT_MAX_DIMENSION_PX = 600
        const val JPEG_QUALITY = 85
    }
}
