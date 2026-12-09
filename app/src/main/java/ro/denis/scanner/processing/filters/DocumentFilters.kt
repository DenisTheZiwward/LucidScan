package ro.denis.scanner.processing.filters

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.Page
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Pure OpenCV `Mat -> Mat` document enhancement filters:
 * Original, Lumină, Clar, Lucid, Curat, Cerneală, Gri.
 *
 * All filters leave [srcRgba] untouched, release all intermediate native [Mat] allocations in
 * `finally`, and return a newly allocated 4-channel `CV_8UC4` RGBA [Mat] owned by the caller.
 */
object DocumentFilters {

    fun apply(
        srcRgba: Mat,
        filter: FilterType,
        intensity: Int = Page.DEFAULT_FILTER_INTENSITY,
    ): Mat {
        val clamped = intensity.coerceIn(0, 100)
        return when (filter) {
            FilterType.ORIGINAL -> applyOriginal(srcRgba)
            FilterType.LUMINA -> applyLumina(srcRgba, clamped)
            FilterType.CLAR -> applyClar(srcRgba, clamped)
            FilterType.LUCID -> applyLucid(srcRgba, clamped)
            FilterType.CURAT -> applyCurat(srcRgba, clamped)
            FilterType.CERNEALA -> applyCerneala(srcRgba, clamped)
            FilterType.GRI -> applyGri(srcRgba, clamped)
        }
    }

    /** Original: unmodified clone. */
    fun applyOriginal(srcRgba: Mat): Mat = srcRgba.clone()

    /** Lumină: automatic white balance on paper + natural gamma/brightness lift. */
    fun applyLumina(srcRgba: Mat, intensity: Int = Page.DEFAULT_FILTER_INTENSITY): Mat {
        val rgb = Mat()
        val balanced = Mat()
        val lifted = Mat()
        val dstRgba = Mat()
        return try {
            Imgproc.cvtColor(srcRgba, rgb, Imgproc.COLOR_RGBA2RGB)
            val balancedMat = applyWhitePatchBalance(rgb)
            balancedMat.copyTo(balanced)
            balancedMat.release()

            val gamma = 0.78 - 0.14 * ((intensity - 60) / 100.0)
            applyGammaLut(balanced, lifted, gamma.coerceIn(0.62, 0.94))
            Imgproc.cvtColor(lifted, dstRgba, Imgproc.COLOR_RGB2RGBA)
            blendWithIntensity(srcRgba, dstRgba, intensity)
        } finally {
            rgb.release()
            balanced.release()
            lifted.release()
            dstRgba.release()
        }
    }

    /** Clar: Lumină + CLAHE local contrast on L (8x8, clipLimit ~2.0) + mild unsharp mask. */
    fun applyClar(srcRgba: Mat, intensity: Int = Page.DEFAULT_FILTER_INTENSITY): Mat {
        val luminaRgba = applyLumina(srcRgba, intensity = 75)
        val rgb = Mat()
        val lab = Mat()
        val labChannels = mutableListOf<Mat>()
        val lClahe = Mat()
        val mergedLab = Mat()
        val contrastedRgb = Mat()
        val blurred = Mat()
        val sharpened = Mat()
        val dstRgba = Mat()
        val clahe = Imgproc.createCLAHE(2.0, Size(8.0, 8.0))
        return try {
            Imgproc.cvtColor(luminaRgba, rgb, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)
            Core.split(lab, labChannels)

            clahe.apply(labChannels[0], lClahe)
            labChannels[0].release()
            labChannels[0] = lClahe

            Core.merge(labChannels, mergedLab)
            Imgproc.cvtColor(mergedLab, contrastedRgb, Imgproc.COLOR_Lab2RGB)

            val sigma = DocumentFilterParams.unsharpSigma(max(contrastedRgb.cols(), contrastedRgb.rows()))
            Imgproc.GaussianBlur(contrastedRgb, blurred, Size(0.0, 0.0), sigma)
            val amount = 0.60
            Core.addWeighted(contrastedRgb, 1.0 + amount, blurred, -amount, 0.0, sharpened)

            Imgproc.cvtColor(sharpened, dstRgba, Imgproc.COLOR_RGB2RGBA)
            blendWithIntensity(srcRgba, dstRgba, intensity)
        } finally {
            luminaRgba.release()
            rgb.release()
            lab.release()
            labChannels.forEach { it.release() }
            mergedLab.release()
            contrastedRgb.release()
            blurred.release()
            sharpened.release()
            dstRgba.release()
        }
    }

    /**
     * Lucid (hero filter): flat-field illumination correction on L in LAB + percentile white point
     * + S-curve contrast + mild unsharp mask + soft paper whitening keeping colors preserved.
     */
    fun applyLucid(srcRgba: Mat, intensity: Int = Page.DEFAULT_FILTER_INTENSITY): Mat =
        applyLabFlatFieldDocument(
            srcRgba = srcRgba,
            intensity = intensity,
            cleanBleedThrough = false,
        )

    /**
     * Curat: Lucid followed by stronger bleed-through & faint-mark suppression via higher
     * white-point knee and local-contrast gating so faint reverse-side text becomes white while
     * real text and colored logos stay intact.
     */
    fun applyCurat(srcRgba: Mat, intensity: Int = Page.DEFAULT_FILTER_INTENSITY): Mat =
        applyLabFlatFieldDocument(
            srcRgba = srcRgba,
            intensity = intensity,
            cleanBleedThrough = true,
        )

    /**
     * Cerneală: flat-field on grayscale, adaptive Gaussian threshold (offset controlled by
     * intensity), and connected-component speckle removal keeping thin text strokes crisp.
     */
    fun applyCerneala(srcRgba: Mat, intensity: Int = Page.DEFAULT_FILTER_INTENSITY): Mat {
        val gray = Mat()
        val flat = Mat()
        val stretched = Mat()
        val binary = Mat()
        val cleaned = Mat()
        val dstRgba = Mat()
        return try {
            Imgproc.cvtColor(srcRgba, gray, Imgproc.COLOR_RGBA2GRAY)
            flatFieldSingleChannel(gray, flat)
            stretchPercentileWhitePoint(
                srcGray = flat,
                dstGray = stretched,
                percentile = 0.92,
                kneeStart = 222,
                gamma = 1.0,
            )

            val maxDim = max(stretched.cols(), stretched.rows())
            val blockSize = DocumentFilterParams.adaptiveBlockSize(maxDim)
            val offsetC = DocumentFilterParams.thresholdOffsetForIntensity(intensity)
            Imgproc.adaptiveThreshold(
                stretched,
                binary,
                255.0,
                Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                Imgproc.THRESH_BINARY,
                blockSize,
                offsetC,
            )

            removeSmallBlackSpeckles(
                binaryWhiteBg = binary,
                dstWhiteBg = cleaned,
                minAreaPx = DocumentFilterParams.minSpeckleAreaPx(maxDim),
            )
            Imgproc.cvtColor(cleaned, dstRgba, Imgproc.COLOR_GRAY2RGBA)
            dstRgba.clone()
        } finally {
            gray.release()
            flat.release()
            stretched.release()
            binary.release()
            cleaned.release()
            dstRgba.release()
        }
    }

    /** Gri: Lucid document enhancement rendered in crisp grayscale without thresholding. */
    fun applyGri(srcRgba: Mat, intensity: Int = Page.DEFAULT_FILTER_INTENSITY): Mat {
        val lucid = applyLucid(srcRgba, intensity)
        val gray = Mat()
        val dstRgba = Mat()
        return try {
            Imgproc.cvtColor(lucid, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.cvtColor(gray, dstRgba, Imgproc.COLOR_GRAY2RGBA)
            dstRgba.clone()
        } finally {
            lucid.release()
            gray.release()
            dstRgba.release()
        }
    }

    private fun applyLabFlatFieldDocument(
        srcRgba: Mat,
        intensity: Int,
        cleanBleedThrough: Boolean,
    ): Mat {
        val rgb = Mat()
        val lab = Mat()
        val labChannels = mutableListOf<Mat>()
        val lFlat = Mat()
        val lStretched = Mat()
        val lGated = Mat()
        val blurredL = Mat()
        val sharpL = Mat()
        val mergedLab = Mat()
        val outRgb = Mat()
        val dstRgba = Mat()

        return try {
            Imgproc.cvtColor(srcRgba, rgb, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)
            Core.split(lab, labChannels)
            val lChan = labChannels[0]
            val aChan = labChannels[1]
            val bChan = labChannels[2]

            flatFieldSingleChannel(lChan, lFlat)

            val strength = (intensity.coerceIn(0, 100) / 100.0)
            val percentile = if (cleanBleedThrough) 0.87 else 0.93
            val kneeStart = if (cleanBleedThrough) {
                (196.0 - strength * 16.0).roundToInt().coerceIn(168, 215)
            } else {
                (224.0 - strength * 12.0).roundToInt().coerceIn(202, 232)
            }

            stretchPercentileWhitePoint(
                srcGray = lFlat,
                dstGray = lStretched,
                percentile = percentile,
                kneeStart = kneeStart,
                gamma = if (cleanBleedThrough) 1.08 else 1.02,
            )

            // Suppress ghost bleed-through on low-chroma paper pixels & sharpen text luminance.
            if (cleanBleedThrough) {
                suppressBleedThroughWithLocalContrast(
                    lFlat = lStretched,
                    aChan = aChan,
                    bChan = bChan,
                    dstL = lGated,
                    thresholdDrop = (28.0 + strength * 22.0),
                )
            } else {
                suppressBleedThroughWithLocalContrast(
                    lFlat = lStretched,
                    aChan = aChan,
                    bChan = bChan,
                    dstL = lGated,
                    thresholdDrop = 14.0,
                )
            }

            applySCurveLut(
                srcGray = lGated,
                dstGray = lGated,
                contrastAmount = if (cleanBleedThrough) 0.28 + strength * 0.16 else 0.18 + strength * 0.14,
            )

            val sigma = DocumentFilterParams.unsharpSigma(max(lGated.cols(), lGated.rows()))
            Imgproc.GaussianBlur(lGated, blurredL, Size(0.0, 0.0), sigma)
            val unsharpAmount = if (cleanBleedThrough) 0.50 else 0.45
            Core.addWeighted(lGated, 1.0 + unsharpAmount, blurredL, -unsharpAmount, 0.0, sharpL)

            // Gently desaturate near-white paper pixels so paper stays neutral white without tinting.
            whitenPaperChroma(sharpL, aChan, bChan, paperLumaThreshold = if (cleanBleedThrough) 222 else 235)

            lChan.release()
            labChannels[0] = sharpL
            Core.merge(labChannels, mergedLab)
            Imgproc.cvtColor(mergedLab, outRgb, Imgproc.COLOR_Lab2RGB)
            Imgproc.cvtColor(outRgb, dstRgba, Imgproc.COLOR_RGB2RGBA)

            // Keep full shadow removal active from intensity ~40+ while still responding smoothly 0..100.
            val blendAlpha = when {
                intensity <= 0 -> 0.0
                intensity < 35 -> (intensity / 35.0) * 0.85
                else -> 0.85 + 0.15 * ((intensity - 35) / 65.0)
            }
            val blended = Mat()
            try {
                Core.addWeighted(srcRgba, 1.0 - blendAlpha, dstRgba, blendAlpha, 0.0, blended)
                blended.clone()
            } finally {
                blended.release()
            }
        } finally {
            rgb.release()
            lab.release()
            labChannels.forEach { it.release() }
            lFlat.release()
            lStretched.release()
            lGated.release()
            blurredL.release()
            mergedLab.release()
            outRgb.release()
            dstRgba.release()
        }
    }

    /**
     * Estimates uneven paper illumination on a ~1/8 downscaled copy using morphological closing +
     * median blur + Gaussian blur, upscales bilinearly, and flat-field divides [srcGray].
     */
    private fun flatFieldSingleChannel(srcGray: Mat, dstGray: Mat) {
        val cols = srcGray.cols().coerceAtLeast(1)
        val rows = srcGray.rows().coerceAtLeast(1)
        val maxDim = max(cols, rows)
        val targetSmallMax = (maxDim / 8.0).coerceIn(96.0, 320.0)
        val scale = min(1.0, targetSmallMax / maxDim.toDouble())
        val smallW = max(1, (cols * scale).roundToInt())
        val smallH = max(1, (rows * scale).roundToInt())

        val small = Mat()
        val closed = Mat()
        val median = Mat()
        val blurred = Mat()
        val bg = Mat()
        val srcFloat = Mat()
        val bgFloat = Mat()
        val dividedFloat = Mat()
        val kernelSize = DocumentFilterParams.shadowClosingKernelSize(max(smallW, smallH))
        val closeKernel = Imgproc.getStructuringElement(
            Imgproc.MORPH_ELLIPSE,
            Size(kernelSize.toDouble(), kernelSize.toDouble()),
        )

        try {
            Imgproc.resize(
                srcGray,
                small,
                Size(smallW.toDouble(), smallH.toDouble()),
                0.0,
                0.0,
                Imgproc.INTER_AREA,
            )
            Imgproc.morphologyEx(small, closed, Imgproc.MORPH_CLOSE, closeKernel)
            val medianK = (kernelSize or 1).coerceIn(9, 21)
            Imgproc.medianBlur(closed, median, medianK)
            Imgproc.GaussianBlur(median, blurred, Size(0.0, 0.0), 6.0)
            Imgproc.resize(
                blurred,
                bg,
                Size(cols.toDouble(), rows.toDouble()),
                0.0,
                0.0,
                Imgproc.INTER_LINEAR,
            )

            srcGray.convertTo(srcFloat, CvType.CV_32F)
            bg.convertTo(bgFloat, CvType.CV_32F)
            Core.max(bgFloat, Scalar(8.0), bgFloat)
            Core.divide(srcFloat, bgFloat, dividedFloat, 255.0)
            dividedFloat.convertTo(dstGray, CvType.CV_8UC1)
        } finally {
            small.release()
            closed.release()
            median.release()
            blurred.release()
            bg.release()
            srcFloat.release()
            bgFloat.release()
            dividedFloat.release()
            closeKernel.release()
        }
    }

    /**
     * Stretches levels using percentile black floor (~2%) and percentile paper white point (~92-93%),
     * then applies a smooth soft-knee lift above [kneeStart] so near-white pixels become pure 255.
     */
    private fun stretchPercentileWhitePoint(
        srcGray: Mat,
        dstGray: Mat,
        percentile: Double,
        kneeStart: Int,
        gamma: Double,
    ) {
        val totalPixels = (srcGray.rows() * srcGray.cols()).coerceAtLeast(1)
        val bytes = ByteArray(totalPixels)
        srcGray.get(0, 0, bytes)
        val hist = IntArray(256)
        for (b in bytes) {
            hist[b.toInt() and 0xFF]++
        }

        val lowTarget = (totalPixels * 0.015).toInt()
        val highTarget = (totalPixels * percentile).toInt()
        var acc = 0
        var blackFloor = 0
        var whitePoint = 255
        var foundLow = false
        for (v in 0..255) {
            acc += hist[v]
            if (!foundLow && acc >= lowTarget) {
                blackFloor = v
                foundLow = true
            }
            if (acc >= highTarget) {
                whitePoint = v
                break
            }
        }
        blackFloor = blackFloor.coerceIn(0, 48)
        whitePoint = whitePoint.coerceIn(max(blackFloor + 40, 155), 252)

        val lut = Mat(1, 256, CvType.CV_8UC1)
        val lutBytes = ByteArray(256)
        val range = (whitePoint - blackFloor).coerceAtLeast(1).toDouble()
        for (i in 0..255) {
            var norm = ((i - blackFloor) / range).coerceIn(0.0, 1.0)
            if (gamma != 1.0) {
                norm = norm.pow(gamma)
            }
            var val255 = norm * 255.0
            if (val255 >= kneeStart) {
                val t = ((val255 - kneeStart) / (255.0 - kneeStart).coerceAtLeast(1.0)).coerceIn(0.0, 1.0)
                val eased = t * t * (3.0 - 2.0 * t)
                val255 = kneeStart + (255.0 - kneeStart) * max(t, eased * 1.12).coerceIn(0.0, 1.0)
                if (val255 > 246.0) val255 = 255.0
            }
            lutBytes[i] = val255.roundToInt().coerceIn(0, 255).toByte()
        }
        lut.put(0, 0, lutBytes)
        try {
            Core.LUT(srcGray, lut, dstGray)
        } finally {
            lut.release()
        }
    }

    /**
     * Suppresses reverse-side bleed-through and faint smudges using local contrast against a
     * local paper dilation/blur while preserving colored logos (`|a-128| + |b-128|`) and dark text.
     */
    private fun suppressBleedThroughWithLocalContrast(
        lFlat: Mat,
        aChan: Mat,
        bChan: Mat,
        dstL: Mat,
        thresholdDrop: Double,
    ) {
        val localPaper = Mat()
        val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(15.0, 15.0))
        try {
            Imgproc.dilate(lFlat, localPaper, kernel)
            val total = lFlat.rows() * lFlat.cols()
            val lBytes = ByteArray(total)
            val pBytes = ByteArray(total)
            val aBytes = ByteArray(total)
            val bBytes = ByteArray(total)
            lFlat.get(0, 0, lBytes)
            localPaper.get(0, 0, pBytes)
            aChan.get(0, 0, aBytes)
            bChan.get(0, 0, bBytes)

            val outBytes = ByteArray(total)
            for (i in 0 until total) {
                val lVal = lBytes[i].toInt() and 0xFF
                val pVal = pBytes[i].toInt() and 0xFF
                val chroma = kotlin.math.abs((aBytes[i].toInt() and 0xFF) - 128) +
                    kotlin.math.abs((bBytes[i].toInt() and 0xFF) - 128)
                val drop = pVal - lVal
                val result = if (chroma < 18 && lVal > 135 && drop in 0..thresholdDrop.toInt()) {
                    // Faint neutral smudge or reverse-side text: push smoothly to white.
                    val lift = 1.0 - (drop.toDouble() / thresholdDrop.coerceAtLeast(1.0))
                    (lVal + (255 - lVal) * lift).roundToInt().coerceIn(0, 255)
                } else {
                    lVal
                }
                outBytes[i] = result.toByte()
            }
            if (dstL.rows() != lFlat.rows() || dstL.cols() != lFlat.cols() || dstL.type() != CvType.CV_8UC1) {
                dstL.create(lFlat.rows(), lFlat.cols(), CvType.CV_8UC1)
            }
            dstL.put(0, 0, outBytes)
        } finally {
            localPaper.release()
            kernel.release()
        }
    }

    private fun whitenPaperChroma(
        lChan: Mat,
        aChan: Mat,
        bChan: Mat,
        paperLumaThreshold: Int,
    ) {
        val total = lChan.rows() * lChan.cols()
        val lBytes = ByteArray(total)
        val aBytes = ByteArray(total)
        val bBytes = ByteArray(total)
        lChan.get(0, 0, lBytes)
        aChan.get(0, 0, aBytes)
        bChan.get(0, 0, bBytes)

        for (i in 0 until total) {
            val lVal = lBytes[i].toInt() and 0xFF
            if (lVal >= paperLumaThreshold) {
                val aVal = aBytes[i].toInt() and 0xFF
                val bVal = bBytes[i].toInt() and 0xFF
                val chroma = kotlin.math.abs(aVal - 128) + kotlin.math.abs(bVal - 128)
                if (chroma < 20) {
                    aBytes[i] = 128.toByte()
                    bBytes[i] = 128.toByte()
                }
            }
        }
        aChan.put(0, 0, aBytes)
        bChan.put(0, 0, bBytes)
    }

    private fun applySCurveLut(srcGray: Mat, dstGray: Mat, contrastAmount: Double) {
        val lut = Mat(1, 256, CvType.CV_8UC1)
        val lutBytes = ByteArray(256)
        val k = (contrastAmount * 6.0).coerceIn(0.1, 4.5)
        for (i in 0..255) {
            val x = i / 255.0
            val s = if (x < 0.5) {
                0.5 * (2.0 * x).pow(1.0 + k * 0.35)
            } else {
                1.0 - 0.5 * (2.0 * (1.0 - x)).pow(1.0 + k * 0.35)
            }
            lutBytes[i] = (s * 255.0).roundToInt().coerceIn(0, 255).toByte()
        }
        lut.put(0, 0, lutBytes)
        try {
            Core.LUT(srcGray, lut, dstGray)
        } finally {
            lut.release()
        }
    }

    private fun removeSmallBlackSpeckles(
        binaryWhiteBg: Mat,
        dstWhiteBg: Mat,
        minAreaPx: Int,
    ) {
        if (minAreaPx <= 1) {
            binaryWhiteBg.copyTo(dstWhiteBg)
            return
        }
        val inverted = Mat()
        val labels = Mat()
        val stats = Mat()
        val centroids = Mat()
        try {
            Core.bitwise_not(binaryWhiteBg, inverted)
            val count = Imgproc.connectedComponentsWithStats(inverted, labels, stats, centroids)
            val removeLabel = BooleanArray(count)
            for (label in 1 until count) {
                val area = stats.get(label, Imgproc.CC_STAT_AREA)?.firstOrNull()?.toInt() ?: 0
                if (area <= minAreaPx) {
                    removeLabel[label] = true
                }
            }
            val total = binaryWhiteBg.rows() * binaryWhiteBg.cols()
            val labelInts = IntArray(total)
            labels.get(0, 0, labelInts)
            val outBytes = ByteArray(total)
            binaryWhiteBg.get(0, 0, outBytes)
            for (i in 0 until total) {
                val lbl = labelInts[i]
                if (lbl in 1 until count && removeLabel[lbl]) {
                    outBytes[i] = 255.toByte()
                }
            }
            if (dstWhiteBg.rows() != binaryWhiteBg.rows() || dstWhiteBg.cols() != binaryWhiteBg.cols()) {
                dstWhiteBg.create(binaryWhiteBg.rows(), binaryWhiteBg.cols(), CvType.CV_8UC1)
            }
            dstWhiteBg.put(0, 0, outBytes)
        } finally {
            inverted.release()
            labels.release()
            stats.release()
            centroids.release()
        }
    }

    private fun applyWhitePatchBalance(rgb: Mat): Mat {
        val channels = mutableListOf<Mat>()
        val balanced = mutableListOf<Mat>()
        val out = Mat()
        try {
            Core.split(rgb, channels)
            val means = channels.map { Core.mean(it).`val`[0].coerceAtLeast(1.0) }
            val avgGray = means.average()
            channels.forEachIndexed { idx, chan ->
                val gain = (avgGray / means[idx]).coerceIn(0.85, 1.20)
                val scaled = Mat()
                Core.multiply(chan, Scalar(gain), scaled)
                balanced += scaled
            }
            Core.merge(balanced, out)
            return out
        } finally {
            channels.forEach { it.release() }
            balanced.forEach { it.release() }
        }
    }

    private fun applyGammaLut(srcRgb: Mat, dstRgb: Mat, gamma: Double) {
        val lut = Mat(1, 256, CvType.CV_8UC1)
        val bytes = ByteArray(256)
        for (i in 0..255) {
            val norm = i / 255.0
            bytes[i] = (norm.pow(gamma) * 255.0).roundToInt().coerceIn(0, 255).toByte()
        }
        lut.put(0, 0, bytes)
        try {
            Core.LUT(srcRgb, lut, dstRgb)
        } finally {
            lut.release()
        }
    }

    private fun blendWithIntensity(srcRgba: Mat, filteredRgba: Mat, intensity: Int): Mat {
        val alpha = (intensity.coerceIn(0, 100) / 100.0)
        val out = Mat()
        Core.addWeighted(srcRgba, 1.0 - alpha, filteredRgba, alpha, 0.0, out)
        return out
    }
}
