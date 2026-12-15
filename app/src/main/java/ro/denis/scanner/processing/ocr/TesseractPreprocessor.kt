package ro.denis.scanner.processing.ocr

import android.graphics.Bitmap
import android.graphics.Matrix
import org.opencv.android.Utils
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.geometry.Geometry
import org.opencv.imgproc.Imgproc
import ro.denis.scanner.processing.filters.OpenCvInitializer
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Result of OpenCV OCR preprocessing containing the prepared bitmap and inverse mapper. */
data class PreprocessedOcrBitmap(
    val bitmap: Bitmap,
    val transform: OcrCoordinateTransform,
)

/**
 * Prepares scanned page bitmaps for Tesseract LSTM recognition using OpenCV:
 * 1. Grayscale conversion.
 * 2. Upscaling small images to roughly 300 DPI equivalent.
 * 3. Text-line skew estimation (`minAreaRect`) and expanded-canvas deskewing.
 * 4. Adaptive thresholding only when contrast measurements show improvement.
 */
@Singleton
class TesseractPreprocessor @Inject constructor(
    private val openCvInitializer: OpenCvInitializer,
) {

    fun preprocess(sourceBitmap: Bitmap): PreprocessedOcrBitmap {
        require(sourceBitmap.width > 0 && sourceBitmap.height > 0) {
            "Cannot preprocess empty bitmap"
        }
        if (!openCvInitializer.ensureInitialized()) {
            val copy = sourceBitmap.copy(Bitmap.Config.ARGB_8888, false)
            return PreprocessedOcrBitmap(
                bitmap = copy,
                transform = OcrCoordinateTransform(
                    origWidth = sourceBitmap.width,
                    origHeight = sourceBitmap.height,
                ),
            )
        }

        val rgba = Mat()
        val gray = Mat()
        val scaledGray = Mat()
        val deskewedGray = Mat()
        val outRgba = Mat()

        try {
            Utils.bitmapToMat(sourceBitmap, rgba)
            Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)

            val scaleFactor = computeUpscaleFactor(sourceBitmap.width, sourceBitmap.height)
            if (scaleFactor > 1.001f) {
                val targetW = max(1, (sourceBitmap.width * scaleFactor).roundToInt())
                val targetH = max(1, (sourceBitmap.height * scaleFactor).roundToInt())
                Imgproc.resize(
                    gray,
                    scaledGray,
                    Size(targetW.toDouble(), targetH.toDouble()),
                    0.0,
                    0.0,
                    Imgproc.INTER_CUBIC,
                )
            } else {
                gray.copyTo(scaledGray)
            }

            val scaledW = scaledGray.cols()
            val scaledH = scaledGray.rows()
            val estimatedSkewDeg = estimateSkewAngleDegrees(scaledGray)
            val canvasParams: DeskewCanvasParams
            val appliedSkewDeg: Double
            if (abs(estimatedSkewDeg) >= MIN_DESKEW_ANGLE_DEG) {
                canvasParams = OcrCoordinateTransform.computeExpandedCanvas(
                    width = scaledW,
                    height = scaledH,
                    angleDeg = estimatedSkewDeg,
                )
                val rotationMatrix = Geometry.getRotationMatrix2D(
                    Point(scaledW / 2.0, scaledH / 2.0),
                    estimatedSkewDeg,
                    1.0,
                )
                try {
                    val tx = rotationMatrix.get(0, 2)?.firstOrNull() ?: 0.0
                    val ty = rotationMatrix.get(1, 2)?.firstOrNull() ?: 0.0
                    rotationMatrix.put(0, 2, tx + canvasParams.offsetX)
                    rotationMatrix.put(1, 2, ty + canvasParams.offsetY)
                    Imgproc.warpAffine(
                        scaledGray,
                        deskewedGray,
                        rotationMatrix,
                        Size(canvasParams.width.toDouble(), canvasParams.height.toDouble()),
                        Imgproc.INTER_CUBIC,
                        Core.BORDER_CONSTANT,
                        Scalar(WHITE_PIXEL),
                    )
                } finally {
                    rotationMatrix.release()
                }
                appliedSkewDeg = estimatedSkewDeg
            } else {
                scaledGray.copyTo(deskewedGray)
                canvasParams = DeskewCanvasParams(
                    width = scaledW,
                    height = scaledH,
                    offsetX = 0.0,
                    offsetY = 0.0,
                )
                appliedSkewDeg = 0.0
            }

            val finalGray = applyAdaptiveThresholdIfHelpful(deskewedGray)
            try {
                Imgproc.cvtColor(finalGray, outRgba, Imgproc.COLOR_GRAY2RGBA)
                val outputBitmap = Bitmap.createBitmap(
                    outRgba.cols(),
                    outRgba.rows(),
                    Bitmap.Config.ARGB_8888,
                )
                Utils.matToBitmap(outRgba, outputBitmap)
                val transform = OcrCoordinateTransform(
                    origWidth = sourceBitmap.width,
                    origHeight = sourceBitmap.height,
                    scaleFactor = scaleFactor,
                    scaledWidth = scaledW,
                    scaledHeight = scaledH,
                    deskewAngleDeg = appliedSkewDeg,
                    deskewOffsetX = canvasParams.offsetX,
                    deskewOffsetY = canvasParams.offsetY,
                    deskewedWidth = canvasParams.width,
                    deskewedHeight = canvasParams.height,
                )
                return PreprocessedOcrBitmap(outputBitmap, transform)
            } finally {
                if (finalGray !== deskewedGray) {
                    finalGray.release()
                }
            }
        } finally {
            rgba.release()
            gray.release()
            scaledGray.release()
            deskewedGray.release()
            outRgba.release()
        }
    }

    fun rotateBitmapClockwise(bitmap: Bitmap, degrees: Int): Bitmap {
        val normalized = ((degrees % 360) + 360) % 360
        if (normalized == 0) return bitmap
        val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    private fun computeUpscaleFactor(width: Int, height: Int): Float {
        val longEdge = max(width, height).coerceAtLeast(1)
        if (longEdge >= TARGET_LONG_EDGE_PX) return 1f
        val desired = TARGET_LONG_EDGE_PX.toFloat() / longEdge.toFloat()
        val maxByCap = MAX_LONG_EDGE_PX.toFloat() / longEdge.toFloat()
        return min(min(desired, MAX_UPSCALE_FACTOR), maxByCap).coerceAtLeast(1f)
    }

    private fun estimateSkewAngleDegrees(gray: Mat): Double {
        val work = Mat()
        val binary = Mat()
        val dilated = Mat()
        val hierarchy = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_RECT, Size(18.0, 3.0))
        val contours = mutableListOf<MatOfPoint>()
        val weightedAngles = mutableListOf<Pair<Double, Double>>()

        try {
            val longEdge = max(gray.cols(), gray.rows()).coerceAtLeast(1)
            if (longEdge > SKEW_ESTIMATE_MAX_EDGE_PX) {
                val ratio = SKEW_ESTIMATE_MAX_EDGE_PX.toDouble() / longEdge.toDouble()
                Imgproc.resize(
                    gray,
                    work,
                    Size(
                        max(1.0, gray.cols() * ratio),
                        max(1.0, gray.rows() * ratio),
                    ),
                    0.0,
                    0.0,
                    Imgproc.INTER_AREA,
                )
            } else {
                gray.copyTo(work)
            }

            Imgproc.adaptiveThreshold(
                work,
                binary,
                WHITE_PIXEL,
                Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                Imgproc.THRESH_BINARY_INV,
                ADAPTIVE_BLOCK_SIZE,
                12.0,
            )
            Imgproc.dilate(binary, dilated, kernel)
            Imgproc.findContours(
                dilated,
                contours,
                hierarchy,
                Imgproc.RETR_EXTERNAL,
                Imgproc.CHAIN_APPROX_SIMPLE,
            )

            for (contour in contours) {
                val points = contour.toArray()
                if (points.size < 4) continue
                val c2f = MatOfPoint2f(*points)
                val boxPts = Mat()
                try {
                    val rect = Geometry.minAreaRect(c2f)
                    val w = rect.size.width
                    val h = rect.size.height
                    val longSide = max(w, h)
                    val shortSide = min(w, h)
                    if (longSide < MIN_LINE_LENGTH_PX || shortSide <= 0.5) continue
                    val aspect = longSide / shortSide
                    if (aspect < MIN_LINE_ASPECT_RATIO) continue

                    Geometry.boxPoints(rect, boxPts)
                    val angle = extractLongEdgeAngleDegrees(boxPts) ?: continue
                    if (abs(angle) <= MAX_DESKEW_ANGLE_DEG) {
                        weightedAngles += angle to (longSide * shortSide)
                    }
                } finally {
                    c2f.release()
                    boxPts.release()
                    contour.release()
                }
            }

            if (weightedAngles.size < MIN_SKEW_SAMPLES) return 0.0
            return computeWeightedMedian(weightedAngles)
        } finally {
            work.release()
            binary.release()
            dilated.release()
            hierarchy.release()
            kernel.release()
        }
    }

    private fun extractLongEdgeAngleDegrees(boxPts: Mat): Double? {
        if (boxPts.rows() < 4 || boxPts.cols() < 2) return null
        val p0x = boxPts.get(0, 0)?.firstOrNull() ?: return null
        val p0y = boxPts.get(0, 1)?.firstOrNull() ?: return null
        val p1x = boxPts.get(1, 0)?.firstOrNull() ?: return null
        val p1y = boxPts.get(1, 1)?.firstOrNull() ?: return null
        val p2x = boxPts.get(2, 0)?.firstOrNull() ?: return null
        val p2y = boxPts.get(2, 1)?.firstOrNull() ?: return null

        val e1x = p1x - p0x
        val e1y = p1y - p0y
        val e2x = p2x - p1x
        val e2y = p2y - p1y
        var (vx, vy) = if (hypot(e1x, e1y) >= hypot(e2x, e2y)) {
            e1x to e1y
        } else {
            e2x to e2y
        }
        if (vx < 0.0) {
            vx = -vx
            vy = -vy
        }
        return Math.toDegrees(atan2(vy, vx))
    }

    private fun computeWeightedMedian(samples: List<Pair<Double, Double>>): Double {
        val sorted = samples.sortedBy { it.first }
        val totalWeight = sorted.sumOf { it.second }
        if (totalWeight <= 0.0) return 0.0
        val half = totalWeight / 2.0
        var acc = 0.0
        for ((angle, weight) in sorted) {
            acc += weight
            if (acc >= half) return angle
        }
        return sorted.last().first
    }

    private fun applyAdaptiveThresholdIfHelpful(gray: Mat): Mat {
        val mean = MatOfDouble()
        val stdDev = MatOfDouble()
        val candidate = Mat()
        val candMean = MatOfDouble()
        val candStd = MatOfDouble()
        try {
            Core.meanStdDev(gray, mean, stdDev)
            val srcMean = mean.toArray().firstOrNull() ?: 255.0
            val srcStd = stdDev.toArray().firstOrNull() ?: 0.0

            val needsContrastBoost =
                srcStd < LOW_CONTRAST_STDDEV || (srcMean < DARK_PAGE_MEAN && srcStd < 68.0)
            if (!needsContrastBoost) {
                return gray
            }

            Imgproc.adaptiveThreshold(
                gray,
                candidate,
                WHITE_PIXEL,
                Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                Imgproc.THRESH_BINARY,
                ADAPTIVE_BLOCK_SIZE,
                ADAPTIVE_C,
            )
            Core.meanStdDev(candidate, candMean, candStd)
            val binMean = candMean.toArray().firstOrNull() ?: 255.0
            val binStd = candStd.toArray().firstOrNull() ?: 0.0
            val inkRatio = 1.0 - (binMean / WHITE_PIXEL)

            val validInkDensity = inkRatio in 0.015..0.48
            val improvedSeparation = binStd > srcStd * 1.15
            return if (validInkDensity && improvedSeparation) {
                candidate
            } else {
                candidate.release()
                gray
            }
        } catch (t: Throwable) {
            candidate.release()
            throw t
        } finally {
            mean.release()
            stdDev.release()
            candMean.release()
            candStd.release()
        }
    }

    private companion object {
        const val WHITE_PIXEL = 255.0
        const val TARGET_LONG_EDGE_PX = 2500
        const val MAX_LONG_EDGE_PX = 3200
        const val MAX_UPSCALE_FACTOR = 2.5f
        const val SKEW_ESTIMATE_MAX_EDGE_PX = 1000
        const val MIN_DESKEW_ANGLE_DEG = 0.4
        const val MAX_DESKEW_ANGLE_DEG = 15.0
        const val MIN_LINE_LENGTH_PX = 24.0
        const val MIN_LINE_ASPECT_RATIO = 2.2
        const val MIN_SKEW_SAMPLES = 3
        const val LOW_CONTRAST_STDDEV = 52.0
        const val DARK_PAGE_MEAN = 150.0
        const val ADAPTIVE_BLOCK_SIZE = 31
        const val ADAPTIVE_C = 10.0
    }
}
