package ro.denis.scanner.processing.crop

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc
import ro.denis.scanner.processing.filters.OpenCvInitializer
import java.io.File
import java.io.FileOutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.max
import kotlin.math.roundToInt

/** OpenCV-backed document boundary detector and perspective transform cropper. */
@Singleton
class OpenCvPageCropProcessor @Inject constructor(
    private val openCvInitializer: OpenCvInitializer,
) : PageCropProcessor {

    override suspend fun detectDocumentQuad(
        imageFile: File,
        rotationDegrees: Int,
    ): CropQuad? = withContext(Dispatchers.Default) {
        if (!imageFile.exists() || !openCvInitializer.ensureInitialized()) {
            return@withContext null
        }

        val bitmap = decodeOrientedBitmap(
            sourceFile = imageFile,
            extraRotationDegrees = rotationDegrees,
            maxDimensionPx = DETECT_MAX_DIMENSION_PX,
        ) ?: return@withContext null

        val rgba = Mat()
        val gray = Mat()
        val blurred = Mat()
        val edges = Mat()
        val dilated = Mat()
        val hierarchy = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(3.0, 3.0))
        val contours = mutableListOf<MatOfPoint>()

        try {
            Utils.bitmapToMat(bitmap, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.GaussianBlur(gray, blurred, Size(5.0, 5.0), 0.0)
            Imgproc.Canny(blurred, edges, 50.0, 150.0)
            Imgproc.dilate(edges, dilated, kernel)
            Imgproc.findContours(
                dilated,
                contours,
                hierarchy,
                Imgproc.RETR_EXTERNAL,
                Imgproc.CHAIN_APPROX_SIMPLE,
            )

            val minArea = bitmap.width.toDouble() * bitmap.height.toDouble() * 0.10
            val sortedContours = contours.sortedByDescending { Geometry.contourArea(it) }
            for (contour in sortedContours) {
                val area = Geometry.contourArea(contour)
                if (area < minArea) break

                val c2f = MatOfPoint2f(*contour.toArray())
                val approx = MatOfPoint2f()
                try {
                    val perimeter = Geometry.arcLength(c2f, true)
                    Geometry.approxPolyDP(c2f, approx, 0.02 * perimeter, true)
                    if (approx.total() == 4L) {
                        val normalized = approx.toArray().map { pt ->
                            NormalizedPoint(
                                x = (pt.x / bitmap.width.toDouble()).toFloat(),
                                y = (pt.y / bitmap.height.toDouble()).toFloat(),
                            )
                        }
                        val ordered = CropGeometry.orderCorners(normalized)
                        if (CropGeometry.isConvex(ordered)) {
                            return@withContext ordered
                        }
                    }
                } finally {
                    c2f.release()
                    approx.release()
                }
            }
            null
        } finally {
            contours.forEach { it.release() }
            kernel.release()
            hierarchy.release()
            dilated.release()
            edges.release()
            blurred.release()
            gray.release()
            rgba.release()
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }
    }

    override suspend fun warpPerspective(
        sourceFile: File,
        rotationDegrees: Int,
        quad: CropQuad,
        targetFile: File,
    ): Boolean = withContext(Dispatchers.Default) {
        if (!sourceFile.exists() || !openCvInitializer.ensureInitialized()) {
            return@withContext false
        }

        val sourceBitmap = decodeOrientedBitmap(
            sourceFile = sourceFile,
            extraRotationDegrees = rotationDegrees,
            maxDimensionPx = WARP_MAX_DIMENSION_PX,
        ) ?: return@withContext false

        val srcWidth = sourceBitmap.width
        val srcHeight = sourceBitmap.height
        val (outWidth, outHeight) = CropGeometry.computeOutputDimensions(
            quad = quad,
            imageWidthPx = srcWidth,
            imageHeightPx = srcHeight,
        )

        val srcMat = Mat()
        val dstMat = Mat()
        val srcPts = MatOfPoint2f(
            Point((quad.topLeft.x * srcWidth).toDouble(), (quad.topLeft.y * srcHeight).toDouble()),
            Point((quad.topRight.x * srcWidth).toDouble(), (quad.topRight.y * srcHeight).toDouble()),
            Point((quad.bottomRight.x * srcWidth).toDouble(), (quad.bottomRight.y * srcHeight).toDouble()),
            Point((quad.bottomLeft.x * srcWidth).toDouble(), (quad.bottomLeft.y * srcHeight).toDouble()),
        )
        val dstPts = MatOfPoint2f(
            Point(0.0, 0.0),
            Point((outWidth - 1).toDouble(), 0.0),
            Point((outWidth - 1).toDouble(), (outHeight - 1).toDouble()),
            Point(0.0, (outHeight - 1).toDouble()),
        )
        val transform = Mat()
        var outBitmap: Bitmap? = null
        val tempFile = File(targetFile.parentFile, "${targetFile.name}.tmp")

        try {
            targetFile.parentFile?.mkdirs()
            Utils.bitmapToMat(sourceBitmap, srcMat)
            Geometry.getPerspectiveTransform(srcPts, dstPts).also { matrix ->
                matrix.copyTo(transform)
                matrix.release()
            }
            Imgproc.warpPerspective(
                srcMat,
                dstMat,
                transform,
                Size(outWidth.toDouble(), outHeight.toDouble()),
                Imgproc.INTER_CUBIC,
                Core.BORDER_REPLICATE,
            )

            outBitmap = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888)
            Utils.matToBitmap(dstMat, outBitmap)

            FileOutputStream(tempFile).use { stream ->
                if (!outBitmap.compress(Bitmap.CompressFormat.JPEG, OUTPUT_JPEG_QUALITY, stream)) {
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
            transform.release()
            dstPts.release()
            srcPts.release()
            dstMat.release()
            srcMat.release()
            if (outBitmap != null && !outBitmap.isRecycled) {
                outBitmap.recycle()
            }
            if (!sourceBitmap.isRecycled) {
                sourceBitmap.recycle()
            }
        }
    }

    private fun decodeOrientedBitmap(
        sourceFile: File,
        extraRotationDegrees: Int,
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
        val decoded = BitmapFactory.decodeFile(
            sourceFile.absolutePath,
            BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            },
        ) ?: return null

        var oriented: Bitmap? = null
        try {
            val totalRotation =
                ((readExifRotationDegrees(sourceFile) + extraRotationDegrees) % 360 + 360) % 360
            oriented = if (totalRotation != 0) {
                val matrix = Matrix().apply { postRotate(totalRotation.toFloat()) }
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
        const val DETECT_MAX_DIMENSION_PX = 800
        const val WARP_MAX_DIMENSION_PX = 4096
        const val OUTPUT_JPEG_QUALITY = 94
    }
}
