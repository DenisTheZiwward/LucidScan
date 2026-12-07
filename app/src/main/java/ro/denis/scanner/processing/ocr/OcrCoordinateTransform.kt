package ro.denis.scanner.processing.ocr

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Expanded integer canvas geometry after rotating an image by an arbitrary deskew angle. */
data class DeskewCanvasParams(
    val width: Int,
    val height: Int,
    val offsetX: Double,
    val offsetY: Double,
)

/**
 * Tracks the exact forward geometric pipeline from the original oriented page bitmap
 * (`origWidth x origHeight`) to the preprocessed bitmap passed to Tesseract
 * (`finalWidth x finalHeight`), and inverse-maps bounding boxes back to original pixel space.
 */
data class OcrCoordinateTransform(
    val origWidth: Int,
    val origHeight: Int,
    val scaleFactor: Float = 1f,
    val scaledWidth: Int = origWidth,
    val scaledHeight: Int = origHeight,
    val deskewAngleDeg: Double = 0.0,
    val deskewOffsetX: Double = 0.0,
    val deskewOffsetY: Double = 0.0,
    val deskewedWidth: Int = scaledWidth,
    val deskewedHeight: Int = scaledHeight,
    val osdRotationClockwiseDeg: Int = 0,
) {
    val finalWidth: Int
        get() = if (normalizeQuarterTurn(osdRotationClockwiseDeg) % 180 != 0) {
            deskewedHeight
        } else {
            deskewedWidth
        }

    val finalHeight: Int
        get() = if (normalizeQuarterTurn(osdRotationClockwiseDeg) % 180 != 0) {
            deskewedWidth
        } else {
            deskewedHeight
        }

    fun withOsdRotation(clockwiseDegrees: Int): OcrCoordinateTransform {
        val normalized = normalizeQuarterTurn(clockwiseDegrees)
        return copy(osdRotationClockwiseDeg = normalized)
    }

    /** Maps a point `(fx, fy)` in final preprocessed bitmap space back to original pixel space. */
    fun mapPointToOriginal(fx: Float, fy: Float): Pair<Float, Float> {
        val (dx, dy) = inverseOsdRotate(fx.toDouble(), fy.toDouble())
        val (sx, sy) = inverseDeskew(dx, dy)
        val safeScale = scaleFactor.coerceAtLeast(1e-4f).toDouble()
        val ox = (sx / safeScale).toFloat().coerceIn(0f, origWidth.toFloat())
        val oy = (sy / safeScale).toFloat().coerceIn(0f, origHeight.toFloat())
        return ox to oy
    }

    /** Maps an axis-aligned box in preprocessed OCR space back to original page bitmap pixels. */
    fun mapBoxToOriginal(box: OcrBoundingBox): OcrBoundingBox {
        val p1 = mapPointToOriginal(box.left, box.top)
        val p2 = mapPointToOriginal(box.right, box.top)
        val p3 = mapPointToOriginal(box.right, box.bottom)
        val p4 = mapPointToOriginal(box.left, box.bottom)

        val minX = min(min(p1.first, p2.first), min(p3.first, p4.first))
        val maxX = max(max(p1.first, p2.first), max(p3.first, p4.first))
        val minY = min(min(p1.second, p2.second), min(p3.second, p4.second))
        val maxY = max(max(p1.second, p2.second), max(p3.second, p4.second))
        return OcrBoundingBox(
            left = minX,
            top = minY,
            right = maxX,
            bottom = maxY,
        )
    }

    private fun inverseOsdRotate(fx: Double, fy: Double): Pair<Double, Double> {
        val dw = deskewedWidth.toDouble()
        val dh = deskewedHeight.toDouble()
        return when (normalizeQuarterTurn(osdRotationClockwiseDeg)) {
            90 -> fy to (dh - fx)
            180 -> (dw - fx) to (dh - fy)
            270 -> (dw - fy) to fx
            else -> fx to fy
        }
    }

    private fun inverseDeskew(dx: Double, dy: Double): Pair<Double, Double> {
        if (deskewAngleDeg == 0.0 && deskewOffsetX == 0.0 && deskewOffsetY == 0.0) {
            return dx to dy
        }
        val cx = scaledWidth / 2.0
        val cy = scaledHeight / 2.0
        val rad = Math.toRadians(deskewAngleDeg)
        val alpha = cos(rad)
        val beta = sin(rad)
        val shiftedX = dx - cx - deskewOffsetX
        val shiftedY = dy - cy - deskewOffsetY
        val sx = alpha * shiftedX - beta * shiftedY + cx
        val sy = beta * shiftedX + alpha * shiftedY + cy
        return sx to sy
    }

    companion object {
        fun computeExpandedCanvas(
            width: Int,
            height: Int,
            angleDeg: Double,
        ): DeskewCanvasParams {
            val rad = Math.toRadians(angleDeg)
            val cosA = abs(cos(rad))
            val sinA = abs(sin(rad))
            val newW = max(width, ceil(width * cosA + height * sinA).toInt())
            val newH = max(height, ceil(width * sinA + height * cosA).toInt())
            val offsetX = (newW - width) / 2.0
            val offsetY = (newH - height) / 2.0
            return DeskewCanvasParams(
                width = newW,
                height = newH,
                offsetX = offsetX,
                offsetY = offsetY,
            )
        }

        private fun normalizeQuarterTurn(degrees: Int): Int =
            ((degrees % 360) + 360) % 360
    }
}
