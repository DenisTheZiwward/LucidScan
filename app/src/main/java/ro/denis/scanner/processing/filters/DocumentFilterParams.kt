package ro.denis.scanner.processing.filters

import ro.denis.scanner.domain.model.FilterType
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToInt

/** Adaptive binarization strategy chosen from document luminance & contrast statistics. */
enum class BinarizationMethod {
    OTSU_SAUVOLA_HYBRID,
    SAUVOLA_STANDARD,
    SAUVOLA_WOLF_HYBRID,
}

/**
 * Resolution-invariant parameter scaling helpers so OpenCV filters behave consistently between
 * 200 px thumbnails, 1200 px live previews, and 3500–4096 px full-resolution exports.
 */
object DocumentFilterParams {

    const val ALGORITHM_VERSION = 2

    const val ILLUMINATION_WORK_LONG_EDGE = 256
    const val ILLUMINATION_CLOSE_KERNEL_256 = 19
    const val ILLUMINATION_MEDIAN_KERNEL_256 = 11
    const val ILLUMINATION_GAUSS_SIGMA_256 = 6.4
    const val ILLUMINATION_DIV_FLOOR = 32.0

    fun ensureOdd(value: Int): Int = if (value % 2 == 0) value + 1 else value

    fun oddClamp(raw: Int, minOdd: Int, maxOdd: Int): Int {
        val coerced = raw.coerceIn(minOdd, maxOdd)
        val odd = if (coerced % 2 == 0) coerced + 1 else coerced
        return if (odd > maxOdd) maxOdd else odd
    }

    /** Subsampled guided-filter radius proportional to image long edge. */
    fun guidedRadius(maxDim: Int, ratio: Double = 0.002): Int =
        (max(1, maxDim) * ratio).roundToInt().coerceIn(2, 10)

    /** Illumination closing kernel on canonical 256 px proxy (~7.4% of page). */
    fun shadowClosingKernelSize(@Suppress("UNUSED_PARAMETER") smallMaxDim: Int): Int =
        ILLUMINATION_CLOSE_KERNEL_256

    /** Unsharp-mask Gaussian sigma scaling linearly with resolution (~1.1 @ 1000 px, ~4.4 @ 4000 px). */
    fun unsharpSigma(maxDim: Int, ratio: Double = 0.0011): Double =
        (max(1, maxDim).toDouble() * ratio).coerceIn(0.8, 4.5)

    /** Scale-invariant dilation kernel (~1.2% of page) for local bleed-through ceiling estimation. */
    fun bleedDilationKernel(maxDim: Int): Int =
        oddClamp((max(1, maxDim) * 0.012).roundToInt(), minOdd = 9, maxOdd = 49)

    /** Scale-invariant dilation kernel (~0.3% of page) for Sobel stroke-edge protection. */
    fun strokeProtectDilationKernel(maxDim: Int): Int =
        oddClamp((max(1, maxDim) * 0.003).roundToInt(), minOdd = 3, maxOdd = 13)

    /** Proportional local binarization window (~2.8% of page long edge) uncapped across standard scans. */
    fun sauvolaWindowSize(maxDim: Int): Int =
        oddClamp((max(1, maxDim) * 0.028).roundToInt(), minOdd = 25, maxOdd = 115)

    /** Backward-compatible alias used in unit tests and general adaptive window sizing. */
    fun adaptiveBlockSize(maxDim: Int): Int = sauvolaWindowSize(maxDim)

    /**
     * Sauvola sensitivity `k` decreases monotonically with intensity: higher intensity yields
     * fuller ink recovery on faint strokes without eroding blank margins.
     */
    fun sauvolaKForIntensity(intensity: Int): Double {
        val t = intensity.coerceIn(0, 100) / 100.0
        return 0.38 - t * 0.24
    }

    /** Quadratic speckle area scaling relative to a 1200 px reference preview. */
    fun minSpeckleAreaPx(maxDim: Int, baseAreaAt1200: Double = 3.0): Int {
        val ratio = max(1, maxDim).toDouble() / 1200.0
        return max(1, (baseAreaAt1200 * ratio * ratio).roundToInt())
    }

    /** Neighborhood radius around character strokes protecting periods, `i`/`î` dots, and accents. */
    fun punctuationProtectRadiusPx(maxDim: Int): Int =
        max(4, (max(1, maxDim) * 0.006).roundToInt())

    /**
     * Chooses the most reliable binarization formulation given normalized document statistics:
     * high-contrast clean paper benefits from hybrid Otsu+Sauvola, while faded or low-contrast
     * documents benefit from Wolf-Jolion contrast normalization.
     */
    fun selectBinarizationMethod(
        paperStdDev: Double,
        contrastGap: Double,
        darkInkMedian: Double,
        intensity: Int,
    ): BinarizationMethod = when {
        contrastGap < 90.0 || darkInkMedian > 115.0 || intensity >= 82 ->
            BinarizationMethod.SAUVOLA_WOLF_HYBRID
        contrastGap >= 115.0 && paperStdDev <= 14.0 ->
            BinarizationMethod.OTSU_SAUVOLA_HYBRID
        else ->
            BinarizationMethod.SAUVOLA_STANDARD
    }

    /** Shared power-of-2 `inSampleSize` solver ensuring neither dimension spikes memory unnecessarily. */
    fun computeInSampleSize(
        width: Int,
        height: Int,
        maxDimension: Int,
    ): Int {
        if (width <= 0 || height <= 0 || maxDimension <= 0) return 1
        var inSampleSize = 1
        while ((width / (inSampleSize * 2)) >= maxDimension ||
            (height / (inSampleSize * 2)) >= maxDimension
        ) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    /** Builds a deterministic cache key incorporating source identity, filter, intensity, rotation, resolution, and engine version. */
    fun buildPreviewCacheKey(
        sourcePath: String,
        lastModifiedMillis: Long,
        filter: FilterType,
        intensity: Int,
        rotationDegrees: Int,
        maxDimensionPx: Int,
        algorithmVersion: Int = ALGORITHM_VERSION,
    ): String {
        val safeIntensity = if (filter == FilterType.ORIGINAL) 0 else intensity.coerceIn(0, 100)
        val normRot = ((rotationDegrees % 360) + 360) % 360
        return "$sourcePath:$lastModifiedMillis:v$algorithmVersion:$filter:$safeIntensity:r$normRot:$maxDimensionPx"
    }
}
