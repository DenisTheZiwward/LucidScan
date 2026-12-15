package ro.denis.scanner.processing.filters

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.Mat
import ro.denis.scanner.domain.model.FilterType
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * OpenCV implementation of [PageFilterProcessor] with cached live previews keyed by
 * source identity, algorithm version, filter, intensity, rotation, and target dimension.
 * All decoding, OpenCV math, and encoding run off the main thread on [Dispatchers.Default].
 */
@Singleton
class DocumentFilterEngine @Inject constructor(
    private val openCvInitializer: OpenCvInitializer,
) : PageFilterProcessor {

    private val previewCache = object : LruCache<String, Bitmap>(computeCacheSizeKb()) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            max(1, value.byteCount / 1024)
    }

    override suspend fun generatePreviews(
        sourceFile: File,
        maxDimensionPx: Int,
        intensity: Int,
        rotationDegrees: Int,
    ): Map<FilterType, Bitmap> = withContext(Dispatchers.Default) {
        if (!sourceFile.exists() || !openCvInitializer.ensureInitialized()) {
            return@withContext emptyMap()
        }

        val lastMod = sourceFile.lastModified()
        val safeIntensity = intensity.coerceIn(0, 100)
        val previews = LinkedHashMap<FilterType, Bitmap>(FilterType.entries.size)
        val missingFilters = mutableListOf<FilterType>()

        for (filter in FilterType.entries) {
            coroutineContext.ensureActive()
            val key = DocumentFilterParams.buildPreviewCacheKey(
                sourcePath = sourceFile.absolutePath,
                lastModifiedMillis = lastMod,
                filter = filter,
                intensity = safeIntensity,
                rotationDegrees = rotationDegrees,
                maxDimensionPx = maxDimensionPx,
            )
            val cached = previewCache.get(key)
            if (cached != null && !cached.isRecycled) {
                previews[filter] = cached
            } else {
                missingFilters += filter
            }
        }

        if (missingFilters.isEmpty()) {
            return@withContext previews
        }

        val baseBitmap = decodeOrientedBitmap(sourceFile, maxDimensionPx, rotationDegrees)
            ?: return@withContext previews

        val nonOriginalMissing = missingFilters.filter { it != FilterType.ORIGINAL }
        if (FilterType.ORIGINAL in missingFilters) {
            val origKey = DocumentFilterParams.buildPreviewCacheKey(
                sourcePath = sourceFile.absolutePath,
                lastModifiedMillis = lastMod,
                filter = FilterType.ORIGINAL,
                intensity = 0,
                rotationDegrees = rotationDegrees,
                maxDimensionPx = maxDimensionPx,
            )
            val origCopy = if (nonOriginalMissing.isNotEmpty()) {
                baseBitmap.copy(Bitmap.Config.ARGB_8888, false)
            } else {
                baseBitmap
            }
            previewCache.put(origKey, origCopy)
            previews[FilterType.ORIGINAL] = origCopy
        }

        if (nonOriginalMissing.isEmpty()) {
            if (baseBitmap !== previews[FilterType.ORIGINAL] && !baseBitmap.isRecycled) {
                baseBitmap.recycle()
            }
            return@withContext previews
        }

        val srcMat = Mat()
        try {
            Utils.bitmapToMat(baseBitmap, srcMat)
            if (!baseBitmap.isRecycled && baseBitmap !== previews[FilterType.ORIGINAL]) {
                baseBitmap.recycle()
            }
            for (filter in nonOriginalMissing) {
                coroutineContext.ensureActive()
                val key = DocumentFilterParams.buildPreviewCacheKey(
                    sourcePath = sourceFile.absolutePath,
                    lastModifiedMillis = lastMod,
                    filter = filter,
                    intensity = safeIntensity,
                    rotationDegrees = rotationDegrees,
                    maxDimensionPx = maxDimensionPx,
                )
                val outMat = DocumentFilters.apply(srcMat, filter, safeIntensity)
                try {
                    val previewBitmap = Bitmap.createBitmap(
                        outMat.cols(),
                        outMat.rows(),
                        Bitmap.Config.ARGB_8888,
                    )
                    Utils.matToBitmap(outMat, previewBitmap)
                    previewCache.put(key, previewBitmap)
                    previews[filter] = previewBitmap
                } finally {
                    outMat.release()
                }
            }
            previews
        } finally {
            srcMat.release()
        }
    }

    override suspend fun generateSinglePreview(
        sourceFile: File,
        filter: FilterType,
        intensity: Int,
        maxDimensionPx: Int,
        rotationDegrees: Int,
    ): Bitmap? = withContext(Dispatchers.Default) {
        if (!sourceFile.exists() || !openCvInitializer.ensureInitialized()) {
            return@withContext null
        }

        val safeIntensity = intensity.coerceIn(0, 100)
        val cacheKey = DocumentFilterParams.buildPreviewCacheKey(
            sourcePath = sourceFile.absolutePath,
            lastModifiedMillis = sourceFile.lastModified(),
            filter = filter,
            intensity = safeIntensity,
            rotationDegrees = rotationDegrees,
            maxDimensionPx = maxDimensionPx,
        )
        previewCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        coroutineContext.ensureActive()
        val baseBitmap = decodeOrientedBitmap(sourceFile, maxDimensionPx, rotationDegrees)
            ?: return@withContext null
        if (filter == FilterType.ORIGINAL || safeIntensity == 0) {
            previewCache.put(cacheKey, baseBitmap)
            return@withContext baseBitmap
        }

        val srcMat = Mat()
        var outMat: Mat? = null
        try {
            Utils.bitmapToMat(baseBitmap, srcMat)
            if (!baseBitmap.isRecycled) {
                baseBitmap.recycle()
            }
            coroutineContext.ensureActive()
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

        coroutineContext.ensureActive()
        var sourceBitmap: Bitmap? = decodeOrientedBitmap(sourceFile, MAX_PROCESSING_DIMENSION_PX, extraRotationDegrees = 0)
            ?: return@withContext false
        val srcMat = Mat()
        var outMat: Mat? = null
        var resultBitmap: Bitmap? = null
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")
        try {
            targetFile.parentFile?.mkdirs()
            val decodedBmp = sourceBitmap!!
            Utils.bitmapToMat(decodedBmp, srcMat)
            if (!decodedBmp.isRecycled) {
                decodedBmp.recycle()
            }
            sourceBitmap = null

            coroutineContext.ensureActive()
            outMat = DocumentFilters.apply(srcMat, filter, intensity.coerceIn(0, 100))
            srcMat.release()

            val matOut = outMat!!
            resultBitmap = Bitmap.createBitmap(
                matOut.cols(),
                matOut.rows(),
                Bitmap.Config.ARGB_8888,
            )
            Utils.matToBitmap(matOut, resultBitmap)
            matOut.release()
            outMat = null

            coroutineContext.ensureActive()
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
            val remainingSrc = sourceBitmap
            if (remainingSrc != null && !remainingSrc.isRecycled) {
                remainingSrc.recycle()
            }
        }
    }

    fun clearPreviewCache() {
        previewCache.evictAll()
    }

    private fun decodeOrientedBitmap(
        sourceFile: File,
        maxDimensionPx: Int,
        extraRotationDegrees: Int,
    ): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        val sampleSize = DocumentFilterParams.computeInSampleSize(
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
            val rotation = ((readExifRotationDegrees(sourceFile) + extraRotationDegrees) % 360 + 360) % 360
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
        const val MIN_CACHE_KB = 16 * 1024
        const val MAX_CACHE_KB = 32 * 1024
        const val MAX_PROCESSING_DIMENSION_PX = 4096
        const val OUTPUT_JPEG_QUALITY = 92

        fun computeCacheSizeKb(): Int {
            val eighthHeapKb = (Runtime.getRuntime().maxMemory() / 8L / 1024L).toInt()
            return eighthHeapKb.coerceIn(MIN_CACHE_KB, MAX_CACHE_KB)
        }
    }
}
