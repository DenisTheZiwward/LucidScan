package ro.denis.scanner.processing.filters

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.MatOfDouble
import org.opencv.core.MatOfFloat
import org.opencv.core.MatOfInt
import org.opencv.core.Point
import org.opencv.core.Rect
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import ro.denis.scanner.processing.filters.DocumentFilterParams.ILLUMINATION_CLOSE_KERNEL_256
import ro.denis.scanner.processing.filters.DocumentFilterParams.ILLUMINATION_DIV_FLOOR
import ro.denis.scanner.processing.filters.DocumentFilterParams.ILLUMINATION_GAUSS_SIGMA_256
import ro.denis.scanner.processing.filters.DocumentFilterParams.ILLUMINATION_MEDIAN_KERNEL_256
import ro.denis.scanner.processing.filters.DocumentFilterParams.ILLUMINATION_WORK_LONG_EDGE
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * Coarse 256 px document analysis masks separating paper background, embedded photos/graphics,
 * and estimating paper white-balance chromaticity without scanning pixels on the JVM heap.
 */
internal class DocumentAnalysisMasks256(
    val paperMeanA: Double,
    val paperMeanB: Double,
    val paperRefL: Double,
    val paperCoverage: Double,
    val isSparsePage: Boolean,
    val photoMask256: Mat,
) : AutoCloseable {
    override fun close() {
        photoMask256.release()
    }
}

/**
 * Reusable, memory-safe native OpenCV `core` + `imgproc` primitives using `CV_32F` / `CV_8U`
 * operations with zero full-page JVM pixel-array allocations.
 */
internal object OpenCvImagingPrimitives {

    fun computeHistogram256(srcUint8: Mat, mask: Mat = Mat()): FloatArray {
        val histMat = Mat()
        val bins = FloatArray(256)
        try {
            Imgproc.calcHist(
                listOf(srcUint8),
                MatOfInt(0),
                mask,
                histMat,
                MatOfInt(256),
                MatOfFloat(0f, 256f),
            )
            if (histMat.rows() == 256 && histMat.cols() == 1) {
                histMat.get(0, 0, bins)
            }
        } finally {
            histMat.release()
        }
        return bins
    }

    fun percentileFromHistogram(hist: FloatArray, percentile: Double, fallback: Int = 128): Int {
        var total = 0.0
        for (v in hist) total += v
        if (total <= 0.0) return fallback
        val target = total * percentile.coerceIn(0.0, 1.0)
        var acc = 0.0
        for (i in hist.indices) {
            acc += hist[i]
            if (acc >= target) return i
        }
        return hist.lastIndex
    }

    /** `dst = clamp((src - edge0) / (edge1 - edge0), 0, 1)^2 * (3 - 2*t)` on `CV_32FC1`. */
    fun smoothstepFloat(src: Mat, edge0: Double, edge1: Double, dst: Mat) {
        val span = (edge1 - edge0).takeIf { kotlin.math.abs(it) > 1e-6 } ?: 1e-6
        val t = Mat()
        val threeMinusTwoT = Mat()
        val tSq = Mat()
        try {
            Core.add(src, Scalar(-edge0), t)
            Core.multiply(t, Scalar(1.0 / span), t)
            Core.max(t, Scalar(0.0), t)
            Core.min(t, Scalar(1.0), t)

            Core.multiply(t, t, tSq)
            Core.multiply(t, Scalar(-2.0), threeMinusTwoT)
            Core.add(threeMinusTwoT, Scalar(3.0), threeMinusTwoT)
            Core.multiply(tSq, threeMinusTwoT, dst)
        } finally {
            t.release()
            threeMinusTwoT.release()
            tSq.release()
        }
    }

    /** `dst = a + weight * (b - a)` on `CV_32FC1` (`weight` in `[0, 1]`). */
    fun lerpFloat(a: Mat, b: Mat, weight: Mat, dst: Mat) {
        val diff = Mat()
        val delta = Mat()
        try {
            Core.subtract(b, a, diff)
            Core.multiply(diff, weight, delta)
            Core.add(a, delta, dst)
        } finally {
            diff.release()
            delta.release()
        }
    }

    /**
     * Fast Guided Filter (He & Sun, 2015) using pure core OpenCV `Imgproc.boxFilter` on `CV_32F`
     * with subsampling factor [subsample] ($O(N / s^2)$ independent of radius).
     */
    fun fastGuidedFilter(
        guideFloat: Mat,
        srcFloat: Mat,
        radius: Int,
        eps: Double,
        subsample: Int,
        dstFloat: Mat,
    ) {
        if (guideFloat.empty() || srcFloat.empty()) {
            srcFloat.copyTo(dstFloat)
            return
        }
        val cols = guideFloat.cols()
        val rows = guideFloat.rows()
        val safeSub = subsample.coerceIn(1, 8)
        val canSubsample = safeSub > 1 && min(cols, rows) >= safeSub * 16

        val sCols = if (canSubsample) max(8, cols / safeSub) else cols
        val sRows = if (canSubsample) max(8, rows / safeSub) else rows
        val rSub = max(1, (radius.toDouble() / (if (canSubsample) safeSub.toDouble() else 1.0)).roundToInt())
        val kSize = Size((2 * rSub + 1).toDouble(), (2 * rSub + 1).toDouble())

        val iSub = Mat()
        val pSub = Mat()
        val meanI = Mat()
        val meanP = Mat()
        val iSq = Mat()
        val ip = Mat()
        val corrI = Mat()
        val corrIP = Mat()
        val varI = Mat()
        val covIP = Mat()
        val meanISq = Mat()
        val meanIMeanP = Mat()
        val denom = Mat()
        val aSub = Mat()
        val bSub = Mat()
        val aMean = Mat()
        val bMean = Mat()
        val aFull = Mat()
        val bFull = Mat()
        val tmp = Mat()

        try {
            if (canSubsample) {
                Imgproc.resize(guideFloat, iSub, Size(sCols.toDouble(), sRows.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
                Imgproc.resize(srcFloat, pSub, Size(sCols.toDouble(), sRows.toDouble()), 0.0, 0.0, Imgproc.INTER_AREA)
            } else {
                guideFloat.copyTo(iSub)
                srcFloat.copyTo(pSub)
            }

            Imgproc.boxFilter(iSub, meanI, CvType.CV_32F, kSize, Point(-1.0, -1.0), true, Core.BORDER_REPLICATE)
            Imgproc.boxFilter(pSub, meanP, CvType.CV_32F, kSize, Point(-1.0, -1.0), true, Core.BORDER_REPLICATE)

            Core.multiply(iSub, iSub, iSq)
            Core.multiply(iSub, pSub, ip)
            Imgproc.boxFilter(iSq, corrI, CvType.CV_32F, kSize, Point(-1.0, -1.0), true, Core.BORDER_REPLICATE)
            Imgproc.boxFilter(ip, corrIP, CvType.CV_32F, kSize, Point(-1.0, -1.0), true, Core.BORDER_REPLICATE)

            Core.multiply(meanI, meanI, meanISq)
            Core.subtract(corrI, meanISq, varI)
            Core.max(varI, Scalar(0.0), varI)

            Core.multiply(meanI, meanP, meanIMeanP)
            Core.subtract(corrIP, meanIMeanP, covIP)

            Core.add(varI, Scalar(eps.coerceAtLeast(1e-3)), denom)
            Core.divide(covIP, denom, aSub)

            Core.multiply(aSub, meanI, tmp)
            Core.subtract(meanP, tmp, bSub)

            Imgproc.boxFilter(aSub, aMean, CvType.CV_32F, kSize, Point(-1.0, -1.0), true, Core.BORDER_REPLICATE)
            Imgproc.boxFilter(bSub, bMean, CvType.CV_32F, kSize, Point(-1.0, -1.0), true, Core.BORDER_REPLICATE)

            if (canSubsample) {
                Imgproc.resize(aMean, aFull, Size(cols.toDouble(), rows.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
                Imgproc.resize(bMean, bFull, Size(cols.toDouble(), rows.toDouble()), 0.0, 0.0, Imgproc.INTER_LINEAR)
            } else {
                aMean.copyTo(aFull)
                bMean.copyTo(bFull)
            }

            Core.multiply(aFull, guideFloat, tmp)
            Core.add(tmp, bFull, dstFloat)
            Core.max(dstFloat, Scalar(0.0), dstFloat)
            Core.min(dstFloat, Scalar(255.0), dstFloat)
        } finally {
            iSub.release()
            pSub.release()
            meanI.release()
            meanP.release()
            iSq.release()
            ip.release()
            corrI.release()
            corrIP.release()
            varI.release()
            covIP.release()
            meanISq.release()
            meanIMeanP.release()
            denom.release()
            aSub.release()
            bSub.release()
            aMean.release()
            bMean.release()
            aFull.release()
            bFull.release()
            tmp.release()
        }
    }

    /**
     * Analyzes a canonical ~256 px proxy of the LAB channels to locate true paper substrate
     * (for white balance) and continuous-tone embedded photographs / dark graphics (so flat-field
     * correction does not blow out picture interiors).
     */
    fun buildDocumentMasks256(lChan: Mat, aChan: Mat, bChan: Mat): DocumentAnalysisMasks256 {
        val cols = max(1, lChan.cols())
        val rows = max(1, lChan.rows())
        val maxDim = max(cols, rows)
        val scale = min(1.0, ILLUMINATION_WORK_LONG_EDGE.toDouble() / maxDim.toDouble())
        val w256 = max(16, (cols * scale).roundToInt())
        val h256 = max(16, (rows * scale).roundToInt())
        val size256 = Size(w256.toDouble(), h256.toDouble())

        val lSmall = Mat()
        val aSmall = Mat()
        val bSmall = Mat()
        val gradX = Mat()
        val gradY = Mat()
        val absGradX = Mat()
        val absGradY = Mat()
        val gradMag = Mat()
        val gradMask = Mat()
        val lumaMask = Mat()
        val aDiff = Mat()
        val bDiff = Mat()
        val chroma = Mat()
        val chromaMask = Mat()
        val paperMask = Mat()
        val closed = Mat()
        val closedFloat = Mat()
        val darkDrop = Mat()
        val photoDarkWeight = Mat()
        val chromaSmooth = Mat()
        val gradSmooth = Mat()
        val chromaPhotoW = Mat()
        val gradPhotoW = Mat()
        val colorRichPhotoW = Mat()
        val combinedPhoto = Mat()
        val photoMask256 = Mat()
        val closeKernel = Imgproc.getStructuringElement(
            Imgproc.MORPH_ELLIPSE,
            Size(ILLUMINATION_CLOSE_KERNEL_256.toDouble(), ILLUMINATION_CLOSE_KERNEL_256.toDouble()),
        )

        try {
            Imgproc.resize(lChan, lSmall, size256, 0.0, 0.0, Imgproc.INTER_AREA)
            Imgproc.resize(aChan, aSmall, size256, 0.0, 0.0, Imgproc.INTER_AREA)
            Imgproc.resize(bChan, bSmall, size256, 0.0, 0.0, Imgproc.INTER_AREA)

            // Gradient magnitude on 256px L
            Imgproc.Sobel(lSmall, gradX, CvType.CV_16S, 1, 0)
            Imgproc.Sobel(lSmall, gradY, CvType.CV_16S, 0, 1)
            Core.convertScaleAbs(gradX, absGradX)
            Core.convertScaleAbs(gradY, absGradY)
            Core.addWeighted(absGradX, 0.5, absGradY, 0.5, 0.0, gradMag)

            // L1 chroma distance from neutral gray (128, 128)
            Core.absdiff(aSmall, Scalar(128.0), aDiff)
            Core.absdiff(bSmall, Scalar(128.0), bDiff)
            Core.add(aDiff, bDiff, chroma)

            val histL = computeHistogram256(lSmall)
            val l85 = percentileFromHistogram(histL, 0.85, fallback = 200)
            val l75 = percentileFromHistogram(histL, 0.72, fallback = 180)
            val l10 = percentileFromHistogram(histL, 0.10, fallback = 40)
            val isSparsePage = (l75 - l10) < 35

            Core.compare(lSmall, Scalar(l75.coerceAtLeast(110).toDouble()), lumaMask, Core.CMP_GE)
            Core.compare(gradMag, Scalar(26.0), gradMask, Core.CMP_LE)
            Core.compare(chroma, Scalar(58.0), chromaMask, Core.CMP_LE)
            Core.bitwise_and(lumaMask, gradMask, paperMask)
            Core.bitwise_and(paperMask, chromaMask, paperMask)

            val totalPx = (w256 * h256).toDouble().coerceAtLeast(1.0)
            var coverage = Core.countNonZero(paperMask) / totalPx
            if (coverage < 0.04) {
                Core.compare(lSmall, Scalar(l85.coerceAtLeast(95).toDouble()), paperMask, Core.CMP_GE)
                coverage = Core.countNonZero(paperMask) / totalPx
            }

            val paperMeanA = Core.mean(aSmall, paperMask).`val`[0].coerceIn(80.0, 176.0)
            val paperMeanB = Core.mean(bSmall, paperMask).`val`[0].coerceIn(80.0, 184.0)
            val paperRefL = Core.mean(lSmall, paperMask).`val`[0].coerceIn(100.0, 255.0)

            // Soft photo/graphic protection mask [0..1]:
            // 1) Regions where closing stays much darker than paperRefL (embedded photos, dark banners)
            // 2) Regions with sustained color energy + spatial texture (halftone graphics/illustrations)
            Imgproc.morphologyEx(lSmall, closed, Imgproc.MORPH_CLOSE, closeKernel)
            closed.convertTo(closedFloat, CvType.CV_32F)
            Core.multiply(closedFloat, Scalar(-1.0), darkDrop)
            Core.add(darkDrop, Scalar(paperRefL * 0.78), darkDrop) // positive when dark inside closed region
            smoothstepFloat(darkDrop, 4.0, 34.0, photoDarkWeight)

            val chromaFloat = Mat()
            val gradFloat = Mat()
            try {
                chroma.convertTo(chromaFloat, CvType.CV_32F)
                gradMag.convertTo(gradFloat, CvType.CV_32F)
                Imgproc.boxFilter(chromaFloat, chromaSmooth, CvType.CV_32F, Size(15.0, 15.0))
                Imgproc.boxFilter(gradFloat, gradSmooth, CvType.CV_32F, Size(15.0, 15.0))
            } finally {
                chromaFloat.release()
                gradFloat.release()
            }
            smoothstepFloat(chromaSmooth, 18.0, 38.0, chromaPhotoW)
            smoothstepFloat(gradSmooth, 12.0, 28.0, gradPhotoW)
            Core.multiply(chromaPhotoW, gradPhotoW, colorRichPhotoW)

            Core.max(photoDarkWeight, colorRichPhotoW, combinedPhoto)
            Imgproc.GaussianBlur(combinedPhoto, photoMask256, Size(0.0, 0.0), 5.0)
            Core.max(photoMask256, Scalar(0.0), photoMask256)
            Core.min(photoMask256, Scalar(1.0), photoMask256)

            val resultMask = photoMask256.clone()
            return DocumentAnalysisMasks256(
                paperMeanA = paperMeanA,
                paperMeanB = paperMeanB,
                paperRefL = paperRefL,
                paperCoverage = coverage,
                isSparsePage = isSparsePage,
                photoMask256 = resultMask,
            )
        } finally {
            lSmall.release()
            aSmall.release()
            bSmall.release()
            gradX.release()
            gradY.release()
            absGradX.release()
            absGradY.release()
            gradMag.release()
            gradMask.release()
            lumaMask.release()
            aDiff.release()
            bDiff.release()
            chroma.release()
            chromaMask.release()
            paperMask.release()
            closed.release()
            closedFloat.release()
            darkDrop.release()
            photoDarkWeight.release()
            chromaSmooth.release()
            gradSmooth.release()
            chromaPhotoW.release()
            gradPhotoW.release()
            colorRichPhotoW.release()
            combinedPhoto.release()
            photoMask256.release()
            closeKernel.release()
        }
    }

    /**
     * Shifts `a, b` toward neutral neutral-paper white using exclusively the paper substrate
     * estimate, preserving colored ink/stamps and avoiding Gray-World hue casts.
     */
    fun applyPaperMaskWhiteBalance(
        lChan: Mat,
        aChan: Mat,
        bChan: Mat,
        masks: DocumentAnalysisMasks256,
        strength: Double,
    ) {
        val rawShiftA = (128.0 - masks.paperMeanA).coerceIn(-34.0, 34.0) * strength
        val rawShiftB = (128.0 - masks.paperMeanB).coerceIn(-44.0, 44.0) * strength
        if (kotlin.math.abs(rawShiftA) < 0.5 && kotlin.math.abs(rawShiftB) < 0.5) return

        val lFloat = Mat()
        val weight = Mat()
        val photoFull = Mat()
        val photoAtten = Mat()
        val aFloat = Mat()
        val bFloat = Mat()
        val delta = Mat()
        try {
            lChan.convertTo(lFloat, CvType.CV_32F)
            smoothstepFloat(lFloat, 55.0, 175.0, weight)

            Imgproc.resize(masks.photoMask256, photoFull, lChan.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
            Core.multiply(photoFull, Scalar(-0.60), photoAtten)
            Core.add(photoAtten, Scalar(1.0), photoAtten)
            Core.multiply(weight, photoAtten, weight)

            if (kotlin.math.abs(rawShiftA) >= 0.5) {
                aChan.convertTo(aFloat, CvType.CV_32F)
                Core.multiply(weight, Scalar(rawShiftA), delta)
                Core.add(aFloat, delta, aFloat)
                Core.max(aFloat, Scalar(0.0), aFloat)
                Core.min(aFloat, Scalar(255.0), aFloat)
                aFloat.convertTo(aChan, CvType.CV_8UC1)
            }
            if (kotlin.math.abs(rawShiftB) >= 0.5) {
                bChan.convertTo(bFloat, CvType.CV_32F)
                Core.multiply(weight, Scalar(rawShiftB), delta)
                Core.add(bFloat, delta, bFloat)
                Core.max(bFloat, Scalar(0.0), bFloat)
                Core.min(bFloat, Scalar(255.0), bFloat)
                bFloat.convertTo(bChan, CvType.CV_8UC1)
            }
        } finally {
            lFloat.release()
            weight.release()
            photoFull.release()
            photoAtten.release()
            aFloat.release()
            bFloat.release()
            delta.release()
        }
    }

    /**
     * Estimates smooth spatial illumination using fixed canonical 256 px proxy so behavior
     * is identical between preview and full resolution, protecting embedded photographs from
     * closing collapse.
     */
    fun estimateSafeIlluminationFullRes(
        lFloat: Mat,
        masks: DocumentAnalysisMasks256?,
        dstBgFloat: Mat,
        blurSigma256: Double = ILLUMINATION_GAUSS_SIGMA_256,
        useClosing: Boolean = true,
    ) {
        val cols = max(1, lFloat.cols())
        val rows = max(1, lFloat.rows())
        val maxDim = max(cols, rows)
        val scale = min(1.0, ILLUMINATION_WORK_LONG_EDGE.toDouble() / maxDim.toDouble())
        val w256 = max(16, (cols * scale).roundToInt())
        val h256 = max(16, (rows * scale).roundToInt())
        val size256 = Size(w256.toDouble(), h256.toDouble())

        val smallFloat = Mat()
        val small8u = Mat()
        val closed8u = Mat()
        val median8u = Mat()
        val bgFloat256 = Mat()
        val paperScalarMat = Mat()
        val photoProtWeight = Mat()
        val blurred256 = Mat()
        val closeKernel = Imgproc.getStructuringElement(
            Imgproc.MORPH_ELLIPSE,
            Size(ILLUMINATION_CLOSE_KERNEL_256.toDouble(), ILLUMINATION_CLOSE_KERNEL_256.toDouble()),
        )

        try {
            Imgproc.resize(lFloat, smallFloat, size256, 0.0, 0.0, Imgproc.INTER_AREA)
            smallFloat.convertTo(small8u, CvType.CV_8UC1)
            if (useClosing) {
                Imgproc.morphologyEx(small8u, closed8u, Imgproc.MORPH_CLOSE, closeKernel)
                Imgproc.medianBlur(closed8u, median8u, ILLUMINATION_MEDIAN_KERNEL_256)
                median8u.convertTo(bgFloat256, CvType.CV_32F)
            } else {
                Imgproc.medianBlur(small8u, median8u, ILLUMINATION_MEDIAN_KERNEL_256)
                median8u.convertTo(bgFloat256, CvType.CV_32F)
            }

            if (masks != null && !masks.photoMask256.empty()) {
                val alignedPhoto = if (masks.photoMask256.size() == size256) {
                    masks.photoMask256
                } else {
                    Mat().also { Imgproc.resize(masks.photoMask256, it, size256, 0.0, 0.0, Imgproc.INTER_LINEAR) }
                }
                try {
                    Core.multiply(alignedPhoto, Scalar(0.85), photoProtWeight)
                    paperScalarMat.create(size256, CvType.CV_32FC1)
                    paperScalarMat.setTo(Scalar(masks.paperRefL))
                    // Only pull background *up* to paperRefL inside photo/dark regions so photos keep natural tone
                    Core.max(bgFloat256, paperScalarMat, paperScalarMat)
                    lerpFloat(bgFloat256, paperScalarMat, photoProtWeight, bgFloat256)
                } finally {
                    if (alignedPhoto !== masks.photoMask256) alignedPhoto.release()
                }
            }

            Imgproc.GaussianBlur(bgFloat256, blurred256, Size(0.0, 0.0), blurSigma256)
            Imgproc.resize(blurred256, dstBgFloat, lFloat.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
            Core.max(dstBgFloat, Scalar(ILLUMINATION_DIV_FLOOR), dstBgFloat)
        } finally {
            smallFloat.release()
            small8u.release()
            closed8u.release()
            median8u.release()
            bgFloat256.release()
            paperScalarMat.release()
            photoProtWeight.release()
            blurred256.release()
            closeKernel.release()
        }
    }

    /** Divides `lFloat` by `bgFloat` normalized to 255.0 with float clamping `[0, 255]`. */
    fun divideFlatFieldFloat(
        lFloat: Mat,
        bgFloat: Mat,
        strength: Double,
        dstFloat: Mat,
    ) {
        val ratio = Mat()
        val fullFlat = Mat()
        try {
            Core.divide(lFloat, bgFloat, ratio, 255.0)
            Core.max(ratio, Scalar(0.0), fullFlat)
            Core.min(fullFlat, Scalar(255.0), fullFlat)
            val safeStrength = strength.coerceIn(0.0, 1.0)
            if (safeStrength >= 0.999) {
                fullFlat.copyTo(dstFloat)
            } else if (safeStrength <= 0.001) {
                lFloat.copyTo(dstFloat)
            } else {
                Core.addWeighted(lFloat, 1.0 - safeStrength, fullFlat, safeStrength, 0.0, dstFloat)
            }
        } finally {
            ratio.release()
            fullFlat.release()
        }
    }

    /**
     * Stretches luminance via native histogram quantiles, `C1` continuous smooth-knee paper
     * reconstruction, and power S-curve contrast enhancement in a single native `Core.LUT` pass.
     */
    fun applySmoothToneAndSCurve(
        lFloat: Mat,
        lowPct: Double,
        highPct: Double,
        blackFloorMax: Int,
        kneeStart: Double,
        sContrast: Double,
        dstFloat: Mat,
        gamma: Double = 1.0,
    ) {
        val u8 = Mat()
        val mappedU8 = Mat()
        val lut = Mat(1, 256, CvType.CV_8UC1)
        try {
            lFloat.convertTo(u8, CvType.CV_8UC1)
            val hist = computeHistogram256(u8)
            val blackFloor = percentileFromHistogram(hist, lowPct, fallback = 0)
                .coerceIn(0, blackFloorMax.coerceAtLeast(0))
            val whitePoint = percentileFromHistogram(hist, highPct, fallback = 245)
                .coerceIn(max(blackFloor + 40, 160), 254)

            val range = (whitePoint - blackFloor).coerceAtLeast(1).toDouble()
            val sK = (sContrast * 6.0).coerceIn(0.0, 4.5)
            val lutBytes = ByteArray(256)
            for (i in 0..255) {
                var norm = ((i - blackFloor) / range).coerceIn(0.0, 1.0)
                if (gamma != 1.0) {
                    norm = norm.pow(gamma)
                }
                if (sK > 0.05) {
                    val power = 1.0 + sK * 0.35
                    norm = if (norm < 0.5) {
                        0.5 * (2.0 * norm).pow(power)
                    } else {
                        1.0 - 0.5 * (2.0 * (1.0 - norm)).pow(power)
                    }
                }
                var v = norm * 255.0
                if (v >= kneeStart && kneeStart < 254.0) {
                    val u = ((v - kneeStart) / (255.0 - kneeStart)).coerceIn(0.0, 1.0)
                    val smooth = u * u * (3.0 - 2.0 * u)
                    v = kneeStart + (255.0 - kneeStart) * max(u, smooth)
                }
                lutBytes[i] = v.roundToInt().coerceIn(0, 255).toByte()
            }
            lut.put(0, 0, lutBytes)
            Core.LUT(u8, lut, mappedU8)
            mappedU8.convertTo(dstFloat, CvType.CV_32F)
        } finally {
            u8.release()
            mappedU8.release()
            lut.release()
        }
    }

    /**
     * Smoothstep (`C1`) chroma neutralization suppressing residual yellow/tint on paper regions
     * without hard contour steps, while preserving photo regions and applying gamut-safe mild
     * saturation to stamps/logos.
     */
    fun neutralizePaperChromaSmooth(
        lFloat: Mat,
        aChan: Mat,
        bChan: Mat,
        masks: DocumentAnalysisMasks256?,
        lLow: Double,
        lHigh: Double,
        chromaLow: Double,
        chromaHigh: Double,
        satBoost: Double = 1.04,
        neutralizeStrength: Double = 1.0,
    ) {
        val aFloat = Mat()
        val bFloat = Mat()
        val aDiff = Mat()
        val bDiff = Mat()
        val chroma = Mat()
        val wLuma = Mat()
        val wChroma = Mat()
        val wPaper = Mat()
        val photoFull = Mat()
        val photoKeep = Mat()
        val oneMinusPaper = Mat()
        val gamutTaper = Mat()
        val satMap = Mat()

        try {
            aChan.convertTo(aFloat, CvType.CV_32F)
            bChan.convertTo(bFloat, CvType.CV_32F)
            Core.subtract(aFloat, Scalar(128.0), aDiff)
            Core.subtract(bFloat, Scalar(128.0), bDiff)

            // Approximate L1 chroma magnitude cleanly in C++
            val absA = Mat()
            val absB = Mat()
            try {
                Core.absdiff(aFloat, Scalar(128.0), absA)
                Core.absdiff(bFloat, Scalar(128.0), absB)
                Core.add(absA, absB, chroma)
            } finally {
                absA.release()
                absB.release()
            }

            // Paper weight increases smoothly when L > lLow and chroma < chromaHigh
            smoothstepFloat(lFloat, lLow, lHigh, wLuma)
            smoothstepFloat(chroma, chromaLow, chromaHigh, wChroma)
            Core.multiply(wChroma, Scalar(-1.0), wChroma)
            Core.add(wChroma, Scalar(1.0), wChroma) // 1 - smoothstep(chroma)

            Core.multiply(wLuma, wChroma, wPaper)
            if (neutralizeStrength < 0.999) {
                Core.multiply(wPaper, Scalar(neutralizeStrength.coerceIn(0.0, 1.0)), wPaper)
            }

            if (masks != null && !masks.photoMask256.empty()) {
                Imgproc.resize(masks.photoMask256, photoFull, lFloat.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
                Core.multiply(photoFull, Scalar(-0.90), photoKeep)
                Core.add(photoKeep, Scalar(1.0), photoKeep)
                Core.multiply(wPaper, photoKeep, wPaper)
            }

            // Neutralize paper toward (128, 128) while gently boosting non-paper colored stamps
            Core.multiply(wPaper, Scalar(-1.0), oneMinusPaper)
            Core.add(oneMinusPaper, Scalar(1.0), oneMinusPaper)

            // Taper saturation boost down near bright highlights (L > 225) to avoid Lab2RGB gamut clip
            smoothstepFloat(lFloat, 225.0, 250.0, gamutTaper)
            Core.multiply(gamutTaper, Scalar(-(satBoost - 1.0)), satMap)
            Core.add(satMap, Scalar(satBoost), satMap)
            Core.multiply(oneMinusPaper, satMap, satMap)

            Core.multiply(aDiff, satMap, aDiff)
            Core.multiply(bDiff, satMap, bDiff)
            Core.add(aDiff, Scalar(128.0), aFloat)
            Core.add(bDiff, Scalar(128.0), bFloat)
            Core.max(aFloat, Scalar(0.0), aFloat)
            Core.min(aFloat, Scalar(255.0), aFloat)
            Core.max(bFloat, Scalar(0.0), bFloat)
            Core.min(bFloat, Scalar(255.0), bFloat)

            aFloat.convertTo(aChan, CvType.CV_8UC1)
            bFloat.convertTo(bChan, CvType.CV_8UC1)
        } finally {
            aFloat.release()
            bFloat.release()
            aDiff.release()
            bDiff.release()
            chroma.release()
            wLuma.release()
            wChroma.release()
            wPaper.release()
            photoFull.release()
            photoKeep.release()
            oneMinusPaper.release()
            gamutTaper.release()
            satMap.release()
        }
    }

    /**
     * Gradient-masked luminance unsharp masking: leaves flat paper noise untouched (`0` sharpen)
     * and sharpens character strokes cleanly without introducing color fringes.
     */
    fun adaptiveEdgeMaskedUnsharp(
        lFloat: Mat,
        sigma: Double,
        amount: Double,
        noiseFloor: Double,
        dstFloat: Mat,
    ) {
        if (amount <= 0.01) {
            lFloat.copyTo(dstFloat)
            return
        }
        val blurred = Mat()
        val detail = Mat()
        val gx = Mat()
        val gy = Mat()
        val absGx = Mat()
        val absGy = Mat()
        val grad = Mat()
        val edgeMask = Mat()
        val maskedDetail = Mat()

        try {
            Imgproc.GaussianBlur(lFloat, blurred, Size(0.0, 0.0), sigma.coerceAtLeast(0.5))
            Core.subtract(lFloat, blurred, detail)

            Imgproc.Sobel(lFloat, gx, CvType.CV_32F, 1, 0)
            Imgproc.Sobel(lFloat, gy, CvType.CV_32F, 0, 1)
            Core.absdiff(gx, Scalar(0.0), absGx)
            Core.absdiff(gy, Scalar(0.0), absGy)
            Core.addWeighted(absGx, 0.5, absGy, 0.5, 0.0, grad)

            smoothstepFloat(grad, noiseFloor, noiseFloor + 26.0, edgeMask)
            Core.multiply(detail, edgeMask, maskedDetail)
            Core.multiply(maskedDetail, Scalar(amount), maskedDetail)
            Core.add(lFloat, maskedDetail, dstFloat)
            Core.max(dstFloat, Scalar(0.0), dstFloat)
            Core.min(dstFloat, Scalar(255.0), dstFloat)
        } finally {
            blurred.release()
            detail.release()
            gx.release()
            gy.release()
            absGx.release()
            absGy.release()
            grad.release()
            edgeMask.release()
            maskedDetail.release()
        }
    }

    /**
     * Converts RGBA to single-channel ink-aware grayscale preserving dark red/blue stamps & pen
     * strokes (`0.75 * standardGray + 0.25 * min(R, G, B)`).
     */
    fun extractInkAwareLuminance(srcRgba: Mat, dstGray8u: Mat) {
        val channels = mutableListOf<Mat>()
        val stdGray = Mat()
        val minRg = Mat()
        val minRgb = Mat()
        try {
            Imgproc.cvtColor(srcRgba, stdGray, Imgproc.COLOR_RGBA2GRAY)
            Core.split(srcRgba, channels)
            Core.min(channels[0], channels[1], minRg)
            Core.min(minRg, channels[2], minRgb)
            Core.addWeighted(stdGray, 0.75, minRgb, 0.25, 0.0, dstGray8u)
        } finally {
            channels.forEach { it.release() }
            stdGray.release()
            minRg.release()
            minRgb.release()
        }
    }

    /**
     * Vectorized O(N) hybrid document binarization choosing among Sauvola, Wolf-Jolion, and
     * Otsu-Sauvola based on page contrast statistics, with blank-margin suppression, dark-fill
     * protection, and safe fallback if the mask becomes degenerate.
     */
    fun binarizeAdaptiveHybrid(
        lFlatFloat: Mat,
        intensity: Int,
        dstBinary8u: Mat,
    ) {
        val cols = max(1, lFlatFloat.cols())
        val rows = max(1, lFlatFloat.rows())
        val maxDim = max(cols, rows)
        val u8 = Mat()
        val blankMask = Mat()
        val stdMat = MatOfDouble()
        val meanMat = MatOfDouble()

        try {
            lFlatFloat.convertTo(u8, CvType.CV_8UC1)
            val hist = computeHistogram256(u8)
            val paper90 = percentileFromHistogram(hist, 0.90, fallback = 240).toDouble()
            val darkInk05 = percentileFromHistogram(hist, 0.05, fallback = 40).toDouble()
            val minGlobal = percentileFromHistogram(hist, 0.005, fallback = 15).toDouble()
            val contrastGap = (paper90 - darkInk05).coerceAtLeast(0.0)

            Core.compare(u8, Scalar(185.0), blankMask, Core.CMP_GE)
            val paperStdDev = if (Core.countNonZero(blankMask) > 64) {
                Core.meanStdDev(u8, meanMat, stdMat, blankMask)
                stdMat.toArray().firstOrNull() ?: 10.0
            } else {
                Core.meanStdDev(u8, meanMat, stdMat)
                stdMat.toArray().firstOrNull() ?: 12.0
            }

            val method = DocumentFilterParams.selectBinarizationMethod(
                paperStdDev = paperStdDev,
                contrastGap = contrastGap,
                darkInkMedian = darkInk05,
                intensity = intensity,
            )

            val win = DocumentFilterParams.sauvolaWindowSize(maxDim)
            val kSize = Size(win.toDouble(), win.toDouble())
            val k = DocumentFilterParams.sauvolaKForIntensity(intensity)

            val mean = Mat()
            val sq = Mat()
            val meanSq = Mat()
            val mean2 = Mat()
            val varMat = Mat()
            val std = Mat()
            val tSauvola = Mat()
            val tFinal = Mat()
            val tmp1 = Mat()
            val tmp2 = Mat()
            val blackByLocal = Mat()
            val blackByDark = Mat()
            val isBlank = Mat()
            val blankStdMask = Mat()
            val blankLumaMask = Mat()
            val blackMask = Mat()

            try {
                Imgproc.boxFilter(lFlatFloat, mean, CvType.CV_32F, kSize, Point(-1.0, -1.0), true, Core.BORDER_REPLICATE)
                Core.multiply(lFlatFloat, lFlatFloat, sq)
                Imgproc.boxFilter(sq, meanSq, CvType.CV_32F, kSize, Point(-1.0, -1.0), true, Core.BORDER_REPLICATE)
                Core.multiply(mean, mean, mean2)
                Core.subtract(meanSq, mean2, varMat)
                Core.max(varMat, Scalar(0.0), varMat)
                Core.sqrt(varMat, std)

                // Sauvola: T = mean * (1 + k * (std / 128 - 1))
                Core.multiply(std, Scalar(k / 128.0), tmp1)
                Core.add(tmp1, Scalar(1.0 - k), tmp1)
                Core.multiply(mean, tmp1, tSauvola)

                when (method) {
                    BinarizationMethod.SAUVOLA_STANDARD -> {
                        tSauvola.copyTo(tFinal)
                    }
                    BinarizationMethod.OTSU_SAUVOLA_HYBRID -> {
                        val otsuOut = Mat()
                        val otsuVal = try {
                            Imgproc.threshold(u8, otsuOut, 0.0, 255.0, Imgproc.THRESH_BINARY or Imgproc.THRESH_OTSU)
                        } finally {
                            otsuOut.release()
                        }
                        // Cap Otsu contribution at 0.96 * local mean so shadows remain protected
                        Core.multiply(mean, Scalar(0.96), tmp1)
                        Core.min(tmp1, Scalar(otsuVal), tmp1)
                        Core.addWeighted(tSauvola, 0.75, tmp1, 0.25, 0.0, tFinal)
                    }
                    BinarizationMethod.SAUVOLA_WOLF_HYBRID -> {
                        val maxStd = Core.minMaxLoc(std).maxVal.coerceAtLeast(16.0)
                        // Wolf: T_wolf = mean - k * (1 - std / maxStd) * (mean - minGlobal)
                        Core.multiply(std, Scalar(-k / maxStd), tmp1)
                        Core.add(tmp1, Scalar(k), tmp1) // k * (1 - std/maxStd)
                        Core.add(mean, Scalar(-minGlobal), tmp2)
                        Core.max(tmp2, Scalar(0.0), tmp2)
                        Core.multiply(tmp1, tmp2, tmp1)
                        Core.subtract(mean, tmp1, tmp2)
                        Core.addWeighted(tSauvola, 0.60, tmp2, 0.40, 0.0, tFinal)
                    }
                }

                // Binary decision in native C++: black if I < T_final OR I < 50.0, UNLESS blank margin
                Core.compare(lFlatFloat, tFinal, blackByLocal, Core.CMP_LT)
                Core.compare(lFlatFloat, Scalar(50.0), blackByDark, Core.CMP_LT)
                Core.bitwise_or(blackByLocal, blackByDark, blackMask)

                Core.compare(std, Scalar(3.5), blankStdMask, Core.CMP_LT)
                Core.compare(lFlatFloat, Scalar(165.0), blankLumaMask, Core.CMP_GT)
                Core.bitwise_and(blankStdMask, blankLumaMask, isBlank)
                blackMask.setTo(Scalar(0.0), isBlank)

                dstBinary8u.create(u8.rows(), u8.cols(), CvType.CV_8UC1)
                dstBinary8u.setTo(Scalar(255.0))
                dstBinary8u.setTo(Scalar(0.0), blackMask)

                // Guard against degenerate threshold output (<0.1% or >65% black)
                val blackFraction = 1.0 - (Core.mean(dstBinary8u).`val`[0] / 255.0)
                if (blackFraction > 0.65 || (contrastGap >= 35.0 && blackFraction < 0.0005)) {
                    Imgproc.adaptiveThreshold(
                        u8,
                        dstBinary8u,
                        255.0,
                        Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                        Imgproc.THRESH_BINARY,
                        DocumentFilterParams.oddClamp(win, 17, 65),
                        10.0,
                    )
                }
            } finally {
                mean.release()
                sq.release()
                meanSq.release()
                mean2.release()
                varMat.release()
                std.release()
                tSauvola.release()
                tFinal.release()
                tmp1.release()
                tmp2.release()
                blackByLocal.release()
                blackByDark.release()
                isBlank.release()
                blankStdMask.release()
                blankLumaMask.release()
                blackMask.release()
            }
        } finally {
            u8.release()
            blankMask.release()
            stdMat.release()
            meanMat.release()
        }
    }

    /**
     * Removes isolated small black dust speckles while protecting punctuation dots, periods, and
     * Romanian diacritics (`ă â î ș ț`, `i`, `j`) located within [protectRadiusPx] of strokes.
     * Avoids allocating a full-image JVM `IntArray`.
     */
    fun removeIsolatedSpecklesProtectingPunctuation(
        binaryWhiteBg: Mat,
        maxAreaPx: Int,
        protectRadiusPx: Int,
        dstWhiteBg: Mat,
    ) {
        binaryWhiteBg.copyTo(dstWhiteBg)
        if (maxAreaPx <= 1) return

        val cols = binaryWhiteBg.cols()
        val rows = binaryWhiteBg.rows()
        val inverted = Mat()
        val labels = Mat()
        val stats = Mat()
        val centroids = Mat()
        try {
            Core.bitwise_not(binaryWhiteBg, inverted)
            val count = Imgproc.connectedComponentsWithStats(inverted, labels, stats, centroids)
            for (label in 1 until count) {
                val area = stats.get(label, Imgproc.CC_STAT_AREA)?.firstOrNull()?.toInt() ?: 0
                if (area <= 0 || area > maxAreaPx) continue

                val left = stats.get(label, Imgproc.CC_STAT_LEFT)?.firstOrNull()?.toInt() ?: 0
                val top = stats.get(label, Imgproc.CC_STAT_TOP)?.firstOrNull()?.toInt() ?: 0
                val width = stats.get(label, Imgproc.CC_STAT_WIDTH)?.firstOrNull()?.toInt() ?: 0
                val height = stats.get(label, Imgproc.CC_STAT_HEIGHT)?.firstOrNull()?.toInt() ?: 0
                if (width <= 0 || height <= 0) continue

                val rx0 = (left - protectRadiusPx).coerceAtLeast(0)
                val ry0 = (top - protectRadiusPx).coerceAtLeast(0)
                val rx1 = (left + width + protectRadiusPx).coerceAtMost(cols)
                val ry1 = (top + height + protectRadiusPx).coerceAtMost(rows)
                val neighborRect = Rect(rx0, ry0, (rx1 - rx0).coerceAtLeast(1), (ry1 - ry0).coerceAtLeast(1))

                // If neighboring ROI contains additional foreground ink pixels, it may be diacritic/punctuation!
                val roiInverted = inverted.submat(neighborRect)
                val totalFgNear = try {
                    Core.countNonZero(roiInverted)
                } finally {
                    roiInverted.release()
                }
                if (totalFgNear > area) continue

                val compRect = Rect(
                    left.coerceIn(0, cols - 1),
                    top.coerceIn(0, rows - 1),
                    width.coerceIn(1, cols - left.coerceIn(0, cols - 1)),
                    height.coerceIn(1, rows - top.coerceIn(0, rows - 1)),
                )
                val roiLabels = labels.submat(compRect)
                val roiDst = dstWhiteBg.submat(compRect)
                val compMask = Mat()
                try {
                    Core.compare(roiLabels, Scalar(label.toDouble()), compMask, Core.CMP_EQ)
                    roiDst.setTo(Scalar(255.0), compMask)
                } finally {
                    compMask.release()
                    roiLabels.release()
                    roiDst.release()
                }
            }
        } finally {
            inverted.release()
            labels.release()
            stats.release()
            centroids.release()
        }
    }
}
