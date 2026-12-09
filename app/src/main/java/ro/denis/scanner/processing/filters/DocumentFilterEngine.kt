package ro.denis.scanner.processing.filters

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.Mat
import ro.denis.scanner.domain.model.FilterType
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * OpenCV implementation of [PageFilterProcessor] with cached ~1200px live previews keyed by
 * `page+filter+intensity`. All decoding, OpenCV math, and encoding run on [Dispatchers.Default].
 */
@Singleton
class DocumentFilterEngine @Inject constructor(
    private val openCvInitializer: OpenCvInitializer,
) : PageFilterProcessor {

    private val previewCache = object : LruCache<String, Bitmap>(PREVIEW_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            max(1, value.byteCount / 1024)
    }

    override suspend fun generatePreviews(
        sourceFile: File,
        maxDimensionPx: Int,
    ): Map<FilterType, Bitmap> = withContext(Dispatchers.Default) {
        if (!sourceFile.exists() || !openCvInitializer.ensureInitialized()) {
            return@withContext emptyMap()
        }

        val baseBitmap = decodeOrientedBitmap(sourceFile, maxDimensionPx)
            ?: return@withContext emptyMap()
        val srcMat = Mat()
        try {
            Utils.bitmapToMat(baseBitmap, srcMat)
            val previews = LinkedHashMap<FilterType, Bitmap>(FilterType.entries.size)
            for (filter in FilterType.entries) {
                if (filter == FilterType.ORIGINAL) {
                    previews[filter] = baseBitmap.copy(Bitmap.Config.ARGB_8888, false)
                    continue
                }
                val outMat = DocumentFilters.apply(srcMat, filter)
                try {
                    val previewBitmap = Bitmap.createBitmap(
                        outMat.cols(),
                        outMat.rows(),
                        Bitmap.Config.ARGB_8888,
                    )
                    Utils.matToBitmap(outMat, previewBitmap)
                    previews[filter] = previewBitmap
                } finally {
                    outMat.release()
                }
            }
            previews
        } finally {
            srcMat.release()
            if (!baseBitmap.isRecycled) {
                baseBitmap.recycle()
            }
        }
    }

    override suspend fun generateSinglePreview(
        sourceFile: File,
        filter: FilterType,
        intensity: Int,
        maxDimensionPx: Int,
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (!sourceFile.exists() || !openCvInitializer.ensureInitialized()) {
            return@withContext null
        }

        val safeIntensity = intensity.coerceIn(0, 100)
        val effectiveIntensityKey = if (filter == FilterType.ORIGINAL) 0 else safeIntensity
        val cacheKey =
            "${sourceFile.absolutePath}:${sourceFile.lastModified()}:$filter:$effectiveIntensityKey:$maxDimensionPx"
        previewCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        val baseBitmap = decodeOrientedBitmap(sourceFile, maxDimensionPx) ?: return@withContext null
        if (filter == FilterType.ORIGINAL) {
            previewCache.put(cacheKey, baseBitmap)
            return@withContext baseBitmap
        }

        val srcMat = Mat()
        var outMat: Mat? = null
        try {
            Utils.bitmapToMat(baseBitmap, srcMat)
            outMat = DocumentFilters.apply(srcMat, filter, safeIntensity)
            val resultBitmap = Bitmap.createBitmap(
                outMat.cols(),
                outMat.rows(),
                Bitmap.Config.ARGB_8888,
            )
            Utils.matToBitmap(outMat, resultBitmap)
            previewCache.put(cacheKey, resultBitmap)
            resultBitmap
        } finally {
            outMat?.release()
            srcMat.release()
            if (!baseBitmap.isRecycled) {
                baseBitmap.recycle()
            }
        }
    }

    override suspend fun processFullResolution(
        sourceFile: File,
        targetFile: File,
        filter: FilterType,
        intensity: Int,
    ): Boolean = withContext(Dispatchers.Default) {
        if (!sourceFile.exists() || !openCvInitializer.ensureInitialized()) {
            return@withContext false
        }

        val sourceBitmap = decodeOrientedBitmap(sourceFile, MAX_PROCESSING_DIMENSION_PX)
            ?: return@withContext false
        val srcMat = Mat()
        var outMat: Mat? = null
        var resultBitmap: Bitmap? = null
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        try {
            targetFile.parentFile?.mkdirs()
            Utils.bitmapToMat(sourceBitmap, srcMat)
            outMat = DocumentFilters.apply(srcMat, filter, intensity.coerceIn(0, 100))

            resultBitmap = Bitmap.createBitmap(
                outMat.cols(),
                outMat.rows(),
                Bitmap.Config.ARGB_8888,
            )
            Utils.matToBitmap(outMat, resultBitmap)

            FileOutputStream(tempFile).use { stream ->
                if (!resultBitmap.compress(Bitmap.CompressFormat.JPEG, OUTPUT_JPEG_QUALITY, stream)) {
                    return@withContext false
                }
            }
            if (targetFile.exists()) {
                targetFile.delete()
            }
            tempFile.renameTo(targetFile)
        } catch (_: Throwable) {
            tempFile.delete()
            false
        } finally {
            outMat?.release()
            srcMat.release()
            if (resultBitmap != null && !resultBitmap.isRecycled) {
                resultBitmap.recycle()
            }
            if (!sourceBitmap.isRecycled) {
                sourceBitmap.recycle()
            }
        }
    }

    private fun decodeOrientedBitmap(
        sourceFile: File,
        maxDimensionPx: Int,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val sampleSize = computeInSampleSize(
            width = bounds.outWidth,
            height = bounds.outHeight,
            maxDimension = maxDimensionPx,
        )
        val decodeOptions = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOptions) ?: return null

        var oriented: Bitmap? = null
        try {
            val rotation = readExifRotationDegrees(sourceFile)
            oriented = if (rotation != 0) {
                val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
            } else {
                decoded
            }

            val maxSide = max(oriented.width, oriented.height)
            val finalBitmap = if (maxSide > maxDimensionPx) {
                val scale = maxDimensionPx.toFloat() / maxSide.toFloat()
                val w = max(1, (oriented.width * scale).roundToInt())
                val h = max(1, (oriented.height * scale).roundToInt())
                Bitmap.createScaledBitmap(oriented, w, h, true)
            } else if (oriented.config != Bitmap.Config.ARGB_8888) {
                oriented.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                oriented
            }

            if (oriented !== decoded && finalBitmap !== oriented && !oriented.isRecycled) {
                oriented.recycle()
            }
            if (finalBitmap !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }
            return finalBitmap
        } catch (t: Throwable) {
            if (oriented != null && oriented !== decoded && !oriented.isRecycled) {
                oriented.recycle()
            }
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
            throw t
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
        const val PREVIEW_CACHE_KB = 48 * 1024
        const val MAX_PROCESSING_DIMENSION_PX = 4096
        const val OUTPUT_JPEG_QUALITY = 92
    }
}
