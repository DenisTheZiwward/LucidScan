package ro.denis.scanner.processing.filters

import kotlin.math.max
import kotlin.math.min

/**
 * Resolution-aware parameter scaling helpers so filter behavior stays visually consistent
 * between ~400px live previews and full-resolution scanned pages.
 */
object DocumentFilterParams {

    fun adaptiveBlockSize(maxDim: Int): Int {
        val raw = (maxDim.coerceAtLeast(1) / 38).coerceIn(15, 51)
        return if (raw % 2 == 0) raw + 1 else raw
    }

    fun shadowEstimationScale(maxDim: Int): Double =
        min(1.0, 600.0 / max(1, maxDim).toDouble())

    fun unsharpSigma(maxDim: Int, forBinary: Boolean = false): Double {
        val divisor = if (forBinary) 900.0 else 800.0
        val maxSigma = if (forBinary) 2.5 else 3.5
        return (max(1, maxDim).toDouble() / divisor).coerceIn(1.0, maxSigma)
    }

    fun morphOpenKernelSize(maxDim: Int): Int = when {
        maxDim >= 1400 -> 3
        maxDim >= 700 -> 2
        else -> 0
    }
}
