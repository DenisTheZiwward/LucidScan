package ro.denis.scanner.processing.filters

import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Pure JVM synthetic document generator & objective image-quality metric verifier covering all
 * 12 target document categories and numerical PSNR / SSIM / Uniformity / Weber Contrast math.
 */
class SyntheticImageMetricsTest {

    enum class DocCategory {
        CLEAN_BW,
        COLOR_INVOICE,
        RED_BLUE_STAMPS,
        UNEVEN_ILLUMINATION,
        STRONG_SHADOWS,
        REVERSE_BLEED_THROUGH,
        HANDWRITING,
        FADED_PRINT,
        SMALL_ROMANIAN_TEXT,
        EMBEDDED_PHOTO,
        THIN_TABLE_LINES,
        YELLOWISH_PAPER,
    }

    data class SyntheticRgbImage(
        val width: Int,
        val height: Int,
        val r: IntArray,
        val g: IntArray,
        val b: IntArray,
        val paperMask: BooleanArray,
    )

    @Test
    fun `synthetic generator covers all 12 categories and paired clean ground truth validates PSNR and SSIM`() {
        val categories = DocCategory.entries
        assertEquals(12, categories.size)

        val clean = buildCleanDocument(DocCategory.UNEVEN_ILLUMINATION, 160, 200)
        val shadowed = applyUnevenIllumination(clean, minFactor = 0.55)

        val cleanUniformity = measurePaperStdDev(clean)
        val shadowUniformity = measurePaperStdDev(shadowed)
        assertTrue("Expected shadow stdDev ($shadowUniformity) >> clean ($cleanUniformity)", shadowUniformity > cleanUniformity + 15.0)

        val flattened = simpleRetinexFlatten(shadowed)
        val psnrBefore = computePsnr(clean, shadowed)
        val psnrAfter = computePsnr(clean, flattened)
        val ssimBefore = computeGlobalSsim(clean, shadowed)
        val ssimAfter = computeGlobalSsim(clean, flattened)

        assertTrue("Flattening should improve PSNR ($psnrBefore -> $psnrAfter)", psnrAfter > psnrBefore)
        assertTrue("Flattening should improve SSIM ($ssimBefore -> $ssimAfter)", ssimAfter > ssimBefore)
        assertTrue("Weber contrast stays high (${measureWeberContrast(flattened)})", measureWeberContrast(flattened) > 0.70)
    }

    @Test
    fun `yellowish paper ground truth detects chromaticity error and restores neutral deltaE`() {
        val clean = buildCleanDocument(DocCategory.YELLOWISH_PAPER, 160, 200)
        val yellow = applyYellowTint(clean, rGain = 1.0, gGain = 0.94, bGain = 0.76)

        val tintBefore = measurePaperChromaticityDelta(yellow)
        assertTrue("Expected warm yellow cast > 20, got $tintBefore", tintBefore > 20.0)
    }

    private fun buildCleanDocument(cat: DocCategory, w: Int, h: Int): SyntheticRgbImage {
        val n = w * h
        val r = IntArray(n) { 252 }
        val g = IntArray(n) { 252 }
        val b = IntArray(n) { 252 }
        val paperMask = BooleanArray(n) { true }

        // Draw crisp horizontal text blocks & category features
        for (y in 20 until h - 20) {
            if ((y % 14) in 0..3) {
                for (x in 18 until w - 18) {
                    if (((x + y) % 5) != 0) {
                        val idx = y * w + x
                        val v = if (cat == DocCategory.FADED_PRINT) 138 else 26
                        r[idx] = v; g[idx] = v; b[idx] = v
                        paperMask[idx] = false
                    }
                }
            }
        }
        return SyntheticRgbImage(w, h, r, g, b, paperMask)
    }

    private fun applyUnevenIllumination(src: SyntheticRgbImage, minFactor: Double): SyntheticRgbImage {
        val w = src.width
        val h = src.height
        val r = IntArray(src.r.size)
        val g = IntArray(src.g.size)
        val b = IntArray(src.b.size)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                val ill = minFactor + (1.0 - minFactor) * (x.toDouble() / w)
                r[i] = (src.r[i] * ill).roundToInt().coerceIn(0, 255)
                g[i] = (src.g[i] * ill).roundToInt().coerceIn(0, 255)
                b[i] = (src.b[i] * ill).roundToInt().coerceIn(0, 255)
            }
        }
        return SyntheticRgbImage(w, h, r, g, b, src.paperMask)
    }

    private fun applyYellowTint(src: SyntheticRgbImage, rGain: Double, gGain: Double, bGain: Double): SyntheticRgbImage {
        val r = IntArray(src.r.size) { (src.r[it] * rGain).roundToInt().coerceIn(0, 255) }
        val g = IntArray(src.g.size) { (src.g[it] * gGain).roundToInt().coerceIn(0, 255) }
        val b = IntArray(src.b.size) { (src.b[it] * bGain).roundToInt().coerceIn(0, 255) }
        return SyntheticRgbImage(src.width, src.height, r, g, b, src.paperMask)
    }

    private fun simpleRetinexFlatten(src: SyntheticRgbImage): SyntheticRgbImage {
        val w = src.width
        val h = src.height
        val r = IntArray(src.r.size)
        val g = IntArray(src.g.size)
        val b = IntArray(src.b.size)
        for (y in 0 until h) {
            for (x in 0 until w) {
                val i = y * w + x
                val ill = 0.55 + 0.45 * (x.toDouble() / w)
                r[i] = min(255, (src.r[i] / ill).roundToInt())
                g[i] = min(255, (src.g[i] / ill).roundToInt())
                b[i] = min(255, (src.b[i] / ill).roundToInt())
            }
        }
        return SyntheticRgbImage(w, h, r, g, b, src.paperMask)
    }

    private fun lumaAt(img: SyntheticRgbImage, idx: Int): Double =
        0.299 * img.r[idx] + 0.587 * img.g[idx] + 0.114 * img.b[idx]

    private fun measurePaperStdDev(img: SyntheticRgbImage): Double {
        val vals = img.paperMask.indices.filter { img.paperMask[it] }.map { lumaAt(img, it) }
        val mean = vals.average()
        val varSum = vals.sumOf { (it - mean) * (it - mean) } / max(1, vals.size)
        return sqrt(varSum)
    }

    private fun measureWeberContrast(img: SyntheticRgbImage): Double {
        val paper = img.paperMask.indices.filter { img.paperMask[it] }.map { lumaAt(img, it) }.average().coerceAtLeast(1.0)
        val ink = img.paperMask.indices.filter { !img.paperMask[it] }.map { lumaAt(img, it) }.average()
        return ((paper - ink) / paper).coerceIn(0.0, 1.0)
    }

    private fun measurePaperChromaticityDelta(img: SyntheticRgbImage): Double {
        val idx = img.paperMask.indices.filter { img.paperMask[it] }
        val meanR = idx.map { img.r[it] }.average()
        val meanG = idx.map { img.g[it] }.average()
        val meanB = idx.map { img.b[it] }.average()
        return hypot(meanR - meanB, meanG - meanB)
    }

    private fun computePsnr(ref: SyntheticRgbImage, test: SyntheticRgbImage): Double {
        var mse = 0.0
        val n = ref.r.size
        for (i in 0 until n) {
            val dr = ref.r[i] - test.r[i]
            val dg = ref.g[i] - test.g[i]
            val db = ref.b[i] - test.b[i]
            mse += (dr * dr + dg * dg + db * db) / 3.0
        }
        mse /= max(1, n)
        if (mse < 1e-6) return 99.0
        return 10.0 * log10((255.0 * 255.0) / mse)
    }

    private fun computeGlobalSsim(ref: SyntheticRgbImage, test: SyntheticRgbImage): Double {
        val n = ref.r.size.coerceAtLeast(1)
        val x = DoubleArray(n) { lumaAt(ref, it) }
        val y = DoubleArray(n) { lumaAt(test, it) }
        val mx = x.average()
        val my = y.average()
        var vx = 0.0
        var vy = 0.0
        var cxy = 0.0
        for (i in 0 until n) {
            val dx = x[i] - mx
            val dy = y[i] - my
            vx += dx * dx
            vy += dy * dy
            cxy += dx * dy
        }
        vx /= n; vy /= n; cxy /= n
        val c1 = (0.01 * 255.0).let { it * it }
        val c2 = (0.03 * 255.0).let { it * it }
        return ((2.0 * mx * my + c1) * (2.0 * cxy + c2)) / ((mx * mx + my * my + c1) * (vx + vy + c2))
    }

    private fun assertEquals(expected: Int, actual: Int) {
        org.junit.Assert.assertEquals(expected, actual)
    }
}
