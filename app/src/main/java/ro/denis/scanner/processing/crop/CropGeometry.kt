package ro.denis.scanner.processing.crop

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt

/** Normalized `(x, y)` coordinate in `[0f, 1f]` image space (top-left origin). */
data class NormalizedPoint(
    val x: Float,
    val y: Float,
) {
    fun clamped(): NormalizedPoint = NormalizedPoint(
        x = x.coerceIn(0f, 1f),
        y = y.coerceIn(0f, 1f),
    )

    fun rotateClockwise90(): NormalizedPoint = NormalizedPoint(
        x = (1f - y).coerceIn(0f, 1f),
        y = x.coerceIn(0f, 1f),
    )
}

/** Quadrilateral crop selection in clockwise corner order (`TL -> TR -> BR -> BL`). */
data class CropQuad(
    val topLeft: NormalizedPoint,
    val topRight: NormalizedPoint,
    val bottomRight: NormalizedPoint,
    val bottomLeft: NormalizedPoint,
) {
    val corners: List<NormalizedPoint>
        get() = listOf(topLeft, topRight, bottomRight, bottomLeft)

    val edgeMidpoints: List<NormalizedPoint>
        get() = listOf(
            midpoint(topLeft, topRight),
            midpoint(topRight, bottomRight),
            midpoint(bottomRight, bottomLeft),
            midpoint(bottomLeft, topLeft),
        )

    fun rotateClockwise90(): CropQuad = CropQuad(
        topLeft = bottomLeft.rotateClockwise90(),
        topRight = topLeft.rotateClockwise90(),
        bottomRight = topRight.rotateClockwise90(),
        bottomLeft = bottomRight.rotateClockwise90(),
    )

    companion object {
        val FULL_IMAGE = CropQuad(
            topLeft = NormalizedPoint(0f, 0f),
            topRight = NormalizedPoint(1f, 0f),
            bottomRight = NormalizedPoint(1f, 1f),
            bottomLeft = NormalizedPoint(0f, 1f),
        )

        fun defaultInset(inset: Float = 0.04f): CropQuad {
            val min = inset.coerceIn(0f, 0.25f)
            val max = 1f - min
            return CropQuad(
                topLeft = NormalizedPoint(min, min),
                topRight = NormalizedPoint(max, min),
                bottomRight = NormalizedPoint(max, max),
                bottomLeft = NormalizedPoint(min, max),
            )
        }

        private fun midpoint(a: NormalizedPoint, b: NormalizedPoint): NormalizedPoint =
            NormalizedPoint((a.x + b.x) * 0.5f, (a.y + b.y) * 0.5f)
    }
}

/** Pure geometric operations and constraints for interactive quad cropping & perspective warp. */
object CropGeometry {
    private const val MIN_EDGE_NORMALIZED = 0.08f
    private const val MIN_OUTPUT_PX = 64
    private const val MAX_OUTPUT_PX = 4096

    /** Orders 4 arbitrary normalized points into clockwise `(TL, TR, BR, BL)` order. */
    fun orderCorners(points: List<NormalizedPoint>): CropQuad {
        require(points.size == 4) { "Crop quad requires exactly 4 points" }
        val clamped = points.map { it.clamped() }
        val sumSorted = clamped.sortedBy { it.x + it.y }
        val diffSorted = clamped.sortedBy { it.y - it.x }
        val topLeft = sumSorted.first()
        val bottomRight = sumSorted.last()
        val topRight = diffSorted.first()
        val bottomLeft = diffSorted.last()
        return CropQuad(
            topLeft = topLeft,
            topRight = topRight,
            bottomRight = bottomRight,
            bottomLeft = bottomLeft,
        )
    }

    /** Returns `true` iff the quad is strictly convex and all 4 edges meet minimum length. */
    fun isConvex(quad: CropQuad): Boolean {
        val pts = quad.corners
        var expectedSign = 0
        for (i in 0 until 4) {
            val a = pts[i]
            val b = pts[(i + 1) % 4]
            val c = pts[(i + 2) % 4]
            if (hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble()) < MIN_EDGE_NORMALIZED) {
                return false
            }
            val cross = (b.x - a.x) * (c.y - b.y) - (b.y - a.y) * (c.x - b.x)
            val sign = when {
                cross > 1e-5f -> 1
                cross < -1e-5f -> -1
                else -> return false
            }
            if (expectedSign == 0) {
                expectedSign = sign
            } else if (expectedSign != sign) {
                return false
            }
        }
        return true
    }

    /** Moves corner [cornerIndex] (`0=TL, 1=TR, 2=BR, 3=BL`) if the resulting quad stays convex. */
    fun moveCorner(
        quad: CropQuad,
        cornerIndex: Int,
        target: NormalizedPoint,
    ): CropQuad {
        val pt = target.clamped()
        val candidate = when (cornerIndex) {
            0 -> quad.copy(topLeft = pt)
            1 -> quad.copy(topRight = pt)
            2 -> quad.copy(bottomRight = pt)
            3 -> quad.copy(bottomLeft = pt)
            else -> return quad
        }
        return if (isConvex(candidate)) candidate else quad
    }

    /**
     * Moves both endpoints of edge [edgeIndex] (`0=Top, 1=Right, 2=Bottom, 3=Left`) by
     * `(deltaX, deltaY)` if the resulting quad remains valid and within `[0, 1]`.
     */
    fun moveEdgeMidpoint(
        quad: CropQuad,
        edgeIndex: Int,
        deltaX: Float,
        deltaY: Float,
    ): CropQuad {
        fun shift(p: NormalizedPoint): NormalizedPoint =
            NormalizedPoint(p.x + deltaX, p.y + deltaY).clamped()

        val candidate = when (edgeIndex) {
            0 -> quad.copy(topLeft = shift(quad.topLeft), topRight = shift(quad.topRight))
            1 -> quad.copy(topRight = shift(quad.topRight), bottomRight = shift(quad.bottomRight))
            2 -> quad.copy(bottomRight = shift(quad.bottomRight), bottomLeft = shift(quad.bottomLeft))
            3 -> quad.copy(bottomLeft = shift(quad.bottomLeft), topLeft = shift(quad.topLeft))
            else -> return quad
        }
        return if (isConvex(candidate)) candidate else quad
    }

    /**
     * Computes warped output `(widthPx, heightPx)` directly from the pixel lengths of opposite
     * edges of [quad].
     */
    fun computeOutputDimensions(
        quad: CropQuad,
        imageWidthPx: Int,
        imageHeightPx: Int,
    ): Pair<Int, Int> {
        val w = max(1, imageWidthPx).toDouble()
        val h = max(1, imageHeightPx).toDouble()
        fun toPx(p: NormalizedPoint): Pair<Double, Double> = (p.x * w) to (p.y * h)
        fun dist(a: Pair<Double, Double>, b: Pair<Double, Double>): Double =
            hypot(b.first - a.first, b.second - a.second)

        val tl = toPx(quad.topLeft)
        val tr = toPx(quad.topRight)
        val br = toPx(quad.bottomRight)
        val bl = toPx(quad.bottomLeft)

        val rawW = max(dist(tl, tr), dist(bl, br)).roundToInt()
        val rawH = max(dist(tl, bl), dist(tr, br)).roundToInt()

        val scaleDown = max(rawW, rawH).let { longest ->
            if (longest > MAX_OUTPUT_PX) MAX_OUTPUT_PX.toDouble() / longest.toDouble() else 1.0
        }
        val outW = (rawW * scaleDown).roundToInt().coerceIn(MIN_OUTPUT_PX, MAX_OUTPUT_PX)
        val outH = (rawH * scaleDown).roundToInt().coerceIn(MIN_OUTPUT_PX, MAX_OUTPUT_PX)
        return outW to outH
    }
}
