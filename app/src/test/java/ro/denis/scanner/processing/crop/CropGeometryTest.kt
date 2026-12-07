package ro.denis.scanner.processing.crop

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CropGeometryTest {

    @Test
    fun `orderCorners produces clockwise TL TR BR BL regardless of input order`() {
        val shuffled = listOf(
            NormalizedPoint(0.90f, 0.85f),
            NormalizedPoint(0.10f, 0.12f),
            NormalizedPoint(0.15f, 0.88f),
            NormalizedPoint(0.85f, 0.10f),
        )
        val ordered = CropGeometry.orderCorners(shuffled)
        assertEquals(NormalizedPoint(0.10f, 0.12f), ordered.topLeft)
        assertEquals(NormalizedPoint(0.85f, 0.10f), ordered.topRight)
        assertEquals(NormalizedPoint(0.90f, 0.85f), ordered.bottomRight)
        assertEquals(NormalizedPoint(0.15f, 0.88f), ordered.bottomLeft)
        assertTrue(CropGeometry.isConvex(ordered))
    }

    @Test
    fun `moveCorner prevents self-intersecting non-convex quad`() {
        val quad = CropQuad.defaultInset(0.10f)
        val invalid = CropGeometry.moveCorner(quad, 0, NormalizedPoint(0.95f, 0.95f))
        assertEquals(quad, invalid)

        val valid = CropGeometry.moveCorner(quad, 0, NormalizedPoint(0.20f, 0.25f))
        assertEquals(NormalizedPoint(0.20f, 0.25f), valid.topLeft)
        assertTrue(CropGeometry.isConvex(valid))
    }

    @Test
    fun `moveEdgeMidpoint shifts both endpoints and clamps to bounds`() {
        val quad = CropQuad.defaultInset(0.10f)
        val shifted = CropGeometry.moveEdgeMidpoint(quad, edgeIndex = 0, deltaX = 0f, deltaY = -0.25f)
        assertEquals(0f, shifted.topLeft.y, 0.001f)
        assertEquals(0f, shifted.topRight.y, 0.001f)
        assertEquals(0.90f, shifted.bottomLeft.y, 0.001f)
    }

    @Test
    fun `rotateClockwise90 rotates corners and preserves convexity`() {
        val quad = CropQuad(
            topLeft = NormalizedPoint(0.10f, 0.20f),
            topRight = NormalizedPoint(0.80f, 0.20f),
            bottomRight = NormalizedPoint(0.80f, 0.90f),
            bottomLeft = NormalizedPoint(0.10f, 0.90f),
        )
        val rotated = quad.rotateClockwise90()
        assertEquals(0.10f, rotated.topLeft.x, 0.001f)
        assertEquals(0.10f, rotated.topLeft.y, 0.001f)
        assertEquals(0.80f, rotated.topRight.x, 0.001f)
        assertEquals(0.10f, rotated.topRight.y, 0.001f)
        assertTrue(CropGeometry.isConvex(rotated))
        assertFalse(rotated == quad)
    }

    @Test
    fun `computeOutputDimensions computes pixels from longest opposite edges`() {
        val quad = CropQuad(
            topLeft = NormalizedPoint(0.10f, 0.20f),
            topRight = NormalizedPoint(0.90f, 0.20f),
            bottomRight = NormalizedPoint(0.90f, 0.70f),
            bottomLeft = NormalizedPoint(0.10f, 0.70f),
        )
        val (w, h) = CropGeometry.computeOutputDimensions(quad, imageWidthPx = 2000, imageHeightPx = 3000)
        assertEquals(1600, w)
        assertEquals(1500, h)
    }
}
