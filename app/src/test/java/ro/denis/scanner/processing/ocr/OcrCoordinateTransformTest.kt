package ro.denis.scanner.processing.ocr

import org.junit.Assert.assertEquals
import org.junit.Test
import kotlin.math.cos
import kotlin.math.sin

class OcrCoordinateTransformTest {

    @Test
    fun `identity transform returns exact bounding box`() {
        val transform = OcrCoordinateTransform(origWidth = 1000, origHeight = 1400)
        val input = OcrBoundingBox(left = 120f, top = 340f, right = 480f, bottom = 390f)
        val mapped = transform.mapBoxToOriginal(input)

        assertEquals(120f, mapped.left, 0.01f)
        assertEquals(340f, mapped.top, 0.01f)
        assertEquals(480f, mapped.right, 0.01f)
        assertEquals(390f, mapped.bottom, 0.01f)
    }

    @Test
    fun `upscaled 2x image maps coordinates back to half size`() {
        val transform = OcrCoordinateTransform(
            origWidth = 1000,
            origHeight = 1200,
            scaleFactor = 2f,
            scaledWidth = 2000,
            scaledHeight = 2400,
        )
        val mapped = transform.mapBoxToOriginal(OcrBoundingBox(200f, 400f, 600f, 460f))

        assertEquals(100f, mapped.left, 0.01f)
        assertEquals(200f, mapped.top, 0.01f)
        assertEquals(300f, mapped.right, 0.01f)
        assertEquals(230f, mapped.bottom, 0.01f)
    }

    @Test
    fun `deskew plus osd clockwise rotation inverse maps box back to original coordinates`() {
        val origW = 1000
        val origH = 1400
        val scale = 1.8f
        val scaledW = (origW * scale).toInt()
        val scaledH = (origH * scale).toInt()
        val skewDeg = 7.5
        val canvas = OcrCoordinateTransform.computeExpandedCanvas(scaledW, scaledH, skewDeg)
        val transform = OcrCoordinateTransform(
            origWidth = origW,
            origHeight = origH,
            scaleFactor = scale,
            scaledWidth = scaledW,
            scaledHeight = scaledH,
            deskewAngleDeg = skewDeg,
            deskewOffsetX = canvas.offsetX,
            deskewOffsetY = canvas.offsetY,
            deskewedWidth = canvas.width,
            deskewedHeight = canvas.height,
        )

        val origBox = OcrBoundingBox(left = 260f, top = 420f, right = 540f, bottom = 460f)

        for (osdDeg in listOf(0, 90, 180, 270)) {
            val active = transform.withOsdRotation(osdDeg)
            val corners = listOf(
                origBox.left to origBox.top,
                origBox.right to origBox.top,
                origBox.right to origBox.bottom,
                origBox.left to origBox.bottom,
            )
            val forwardCorners = corners.map { (ox, oy) ->
                val sx = ox.toDouble() * scale
                val sy = oy.toDouble() * scale
                val cx = scaledW / 2.0
                val cy = scaledH / 2.0
                val rad = Math.toRadians(skewDeg)
                val alpha = cos(rad)
                val beta = sin(rad)
                val dx = alpha * (sx - cx) + beta * (sy - cy) + cx + canvas.offsetX
                val dy = -beta * (sx - cx) + alpha * (sy - cy) + cy + canvas.offsetY
                when (osdDeg) {
                    90 -> (canvas.height - dy) to dx
                    180 -> (canvas.width - dx) to (canvas.height - dy)
                    270 -> dy to (canvas.width - dx)
                    else -> dx to dy
                }
            }
            val prepBox = OcrBoundingBox(
                left = forwardCorners.minOf { it.first }.toFloat(),
                top = forwardCorners.minOf { it.second }.toFloat(),
                right = forwardCorners.maxOf { it.first }.toFloat(),
                bottom = forwardCorners.maxOf { it.second }.toFloat(),
            )

            val inverse = active.mapBoxToOriginal(prepBox)
            // Inverse wraps axis-aligned forward box back to axis-aligned original box (slightly larger due to AABB)
            assertEquals(true, inverse.left <= origBox.left + 1.5f)
            assertEquals(true, inverse.top <= origBox.top + 1.5f)
            assertEquals(true, inverse.right >= origBox.right - 1.5f)
            assertEquals(true, inverse.bottom >= origBox.bottom - 1.5f)

            // Center point round-trips within < 1px
            val centerForward = forwardCorners.fold(0.0 to 0.0) { acc, pt ->
                (acc.first + pt.first / 4.0) to (acc.second + pt.second / 4.0)
            }
            val (centerOrigX, centerOrigY) = active.mapPointToOriginal(
                centerForward.first.toFloat(),
                centerForward.second.toFloat(),
            )
            assertEquals((origBox.left + origBox.right) / 2f, centerOrigX, 1.0f)
            assertEquals((origBox.top + origBox.bottom) / 2f, centerOrigY, 1.0f)
        }
    }
}
