package ro.denis.scanner.processing.filters

import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Resolution-aware parameter scaling helpers so OpenCV filters behave consistently between
 * ~1200px live previews and full-resolution scanned pages.
 */
object DocumentFilterParams {

    fun adaptiveBlockSize(maxDim: Int): Int {
        val raw = (maxDim.coerceAtLeast(1) / 34).coerceIn(17, 65)
        return if (raw % 2 == 0) raw + 1 else raw
    }

    fun shadowClosingKernelSize(smallMaxDim: Int): Int {
        val raw = (smallMaxDim.coerceAtLeast(1) / 14).coerceIn(9, 25)
        return if (raw % 2 == 0) raw + 1 else raw
    }

    fun unsharpSigma(maxDim: Int): Double =
        (max(1, maxDim).toDouble() / 950.0).coerceIn(0.85, 3.2)

    fun minSpeckleAreaPx(maxDim: Int): Int =
        max(2, (maxDim.toDouble() / 420.0).roundToInt())

    fun thresholdOffsetForIntensity(intensity: Int): Double {
        val t = intensity.coerceIn(0, 100) / 100.0
        // Higher intensity produces stronger/darker ink strokes (smaller offset C).
        return 22.0 - t * 16.0
    }
}
