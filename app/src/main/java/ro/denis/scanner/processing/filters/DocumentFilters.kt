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

/**
 * Professional pure OpenCV 5.1.0 (`core` + `imgproc`) `Mat -> Mat` document enhancement filters:
 * 1. [FilterType.ORIGINAL]
 * 2. [FilterType.COLOR_ENHANCED]
 * 3. [FilterType.BW_ENHANCED]
 * 4. [FilterType.GRAYSCALE_ENHANCED]
 * 5. [FilterType.CLEAN_DOCUMENT]
 * 6. [FilterType.TEXT_HANDWRITING]
 * 7. [FilterType.PHOTO_PRINT]
 *
 * Every function leaves [srcRgba] untouched, handles empty/unexpected-channel Mats safely,
 * allocates zero full-page JVM pixel arrays, releases all native intermediate [Mat] objects in
 * `finally`, and returns a newly allocated `CV_8UC4` RGBA [Mat] owned by the caller.
 */
object DocumentFilters {

    fun apply(
        srcRgba: Mat,
        filter: FilterType,
        intensity: Int = Page.DEFAULT_FILTER_INTENSITY,
    ): Mat {
        if (srcRgba.empty() || srcRgba.cols() <= 0 || srcRgba.rows() <= 0) {
            return srcRgba.clone()
        }
        val clamped = intensity.coerceIn(0, 100)
        val normalizedRgba = ensureRgba(srcRgba)
        val ownsNormalized = normalizedRgba !== srcRgba
        return try {
            when (filter) {
                FilterType.ORIGINAL -> applyOriginal(normalizedRgba)
                FilterType.COLOR_ENHANCED -> applyColorEnhanced(normalizedRgba, clamped)
                FilterType.BW_ENHANCED -> applyBwEnhanced(normalizedRgba, clamped)
                FilterType.GRAYSCALE_ENHANCED -> applyGrayscaleEnhanced(normalizedRgba, clamped)
                FilterType.CLEAN_DOCUMENT -> applyCleanDocument(normalizedRgba, clamped)
                FilterType.TEXT_HANDWRITING -> applyTextAndHandwriting(normalizedRgba, clamped)
                FilterType.PHOTO_PRINT -> applyPhotoAndPrint(normalizedRgba, clamped)
            }
        } finally {
            if (ownsNormalized) {
                normalizedRgba.release()
            }
        }
    }

    /** 1. Original: unmodified clone. */
    fun applyOriginal(srcRgba: Mat): Mat = srcRgba.clone()

    /**
     * 2. Color Enhanced (hero filter): paper-mask LAB white balance, edge-preserving denoise,
     * photo-protected flat-field illumination correction, smooth tone/knee curve, luminance-only
     * edge-masked sharpening, and smoothstep paper chroma neutralization.
     */
    fun applyColorEnhanced(srcRgba: Mat, intensity: Int = Page.DEFAULT_FILTER_INTENSITY): Mat =
        applyLabDocumentPipeline(
            srcRgba = srcRgba,
            intensity = intensity,
            cleanBleedThrough = false,
        )

    /**
     * 3. B&W Enhanced: ink-aware luminance, Fast Guided denoising, flat-field illumination
     * correction, histogram-adaptive Hybrid Sauvola-Wolf binarization with fallback, and quadratic
     * punctuation-protected speckle cleanup.
     */
    fun applyBwEnhanced(srcRgba: Mat, intensity: Int = Page.DEFAULT_FILTER_INTENSITY): Mat {
        val clamped = intensity.coerceIn(0, 100)
        if (clamped == 0) return srcRgba.clone()

        val t = clamped / 100.0
        val fadeIn = (clamped / 16.0).coerceIn(0.0, 1.0)
        val maxDim = max(srcRgba.cols(), srcRgba.rows())

        val gray = Mat()
        val lFloat = Mat()
        val denoised = Mat()
        val bgFloat = Mat()
        val lFlat = Mat()
        val lNorm = Mat()
        val binary = Mat()
        val cleaned = Mat()
        val dstRgba = Mat()

        return try {
            OpenCvImagingPrimitives.extractInkAwareLuminance(srcRgba, gray)
            gray.convertTo(lFloat, CvType.CV_32F)

            val guidedR = DocumentFilterParams.guidedRadius(maxDim, 0.0015)
            OpenCvImagingPrimitives.fastGuidedFilter(
                guideFloat = lFloat,
                srcFloat = lFloat,
                radius = guidedR,
                eps = 110.0 + 70.0 * t,
                subsample = 2,
                dstFloat = denoised,
            )

            OpenCvImagingPrimitives.estimateSafeIlluminationFullRes(
                lFloat = denoised,
                masks = null,
                dstBgFloat = bgFloat,
            )
            OpenCvImagingPrimitives.divideFlatFieldFloat(
                lFloat = denoised,
                bgFloat = bgFloat,
                strength = fadeIn,
                dstFloat = lFlat,
            )
            OpenCvImagingPrimitives.applySmoothToneAndSCurve(
                lFloat = lFlat,
                lowPct = 0.005,
                highPct = 0.94,
                blackFloorMax = 20,
                kneeStart = 224.0,
                sContrast = 0.08,
                dstFloat = lNorm,
            )

            OpenCvImagingPrimitives.binarizeAdaptiveHybrid(
                lFlatFloat = lNorm,
                intensity = clamped,
                dstBinary8u = binary,
            )

            val speckleArea = DocumentFilterParams.minSpeckleAreaPx(maxDim)
            val protectRadius = DocumentFilterParams.punctuationProtectRadiusPx(maxDim)
            OpenCvImagingPrimitives.removeIsolatedSpecklesProtectingPunctuation(
                binaryWhiteBg = binary,
                maxAreaPx = speckleArea,
                protectRadiusPx = protectRadius,
                dstWhiteBg = cleaned,
            )

            Imgproc.cvtColor(cleaned, dstRgba, Imgproc.COLOR_GRAY2RGBA)
            dstRgba.clone()
        } finally {
            gray.release()
            lFloat.release()
            denoised.release()
            bgFloat.release()
            lFlat.release()
            lNorm.release()
            binary.release()
            cleaned.release()
            dstRgba.release()
        }
    }

    /**
     * 4. Grayscale Enhanced: single-channel luminance pipeline (ink-aware gray -> Guided denoise ->
     * scale-invariant flat-field -> smooth tone + knee -> edge-masked sharpen) without RGB/LAB overhead.
     */
    fun applyGrayscaleEnhanced(srcRgba: Mat, intensity: Int = Page.DEFAULT_FILTER_INTENSITY): Mat {
        val clamped = intensity.coerceIn(0, 100)
        if (clamped == 0) return srcRgba.clone()

        val t = clamped / 100.0
        val fadeIn = (clamped / 20.0).coerceIn(0.0, 1.0)
        val maxDim = max(srcRgba.cols(), srcRgba.rows())

        val gray = Mat()
        val lFloat = Mat()
        val denoised = Mat()
        val bgFloat = Mat()
        val lFlat = Mat()
        val lToned = Mat()
        val lSharp = Mat()
        val outGray = Mat()
        val dstRgba = Mat()

        return try {
            OpenCvImagingPrimitives.extractInkAwareLuminance(srcRgba, gray)
            gray.convertTo(lFloat, CvType.CV_32F)

            OpenCvImagingPrimitives.fastGuidedFilter(
                guideFloat = lFloat,
                srcFloat = lFloat,
                radius = DocumentFilterParams.guidedRadius(maxDim, 0.002),
                eps = 160.0,
                subsample = 4,
                dstFloat = denoised,
            )
            OpenCvImagingPrimitives.estimateSafeIlluminationFullRes(
                lFloat = denoised,
                masks = null,
                dstBgFloat = bgFloat,
            )
            OpenCvImagingPrimitives.divideFlatFieldFloat(
                lFloat = denoised,
                bgFloat = bgFloat,
                strength = fadeIn,
                dstFloat = lFlat,
            )
            OpenCvImagingPrimitives.applySmoothToneAndSCurve(
                lFloat = lFlat,
                lowPct = 0.01 * fadeIn,
                highPct = 0.995 - 0.035 * fadeIn - 0.060 * t,
                blackFloorMax = 24,
                kneeStart = 250.0 - 24.0 * fadeIn - 16.0 * t,
                sContrast = fadeIn * (0.08 + 0.16 * t),
                dstFloat = lToned,
            )
            OpenCvImagingPrimitives.adaptiveEdgeMaskedUnsharp(
                lFloat = lToned,
                sigma = DocumentFilterParams.unsharpSigma(maxDim),
                amount = fadeIn * (0.20 + 0.35 * t),
                noiseFloor = 14.0,
                dstFloat = lSharp,
            )

            lSharp.convertTo(outGray, CvType.CV_8UC1)
            Imgproc.cvtColor(outGray, dstRgba, Imgproc.COLOR_GRAY2RGBA)
            dstRgba.clone()
        } finally {
            gray.release()
            lFloat.release()
            denoised.release()
            bgFloat.release()
            lFlat.release()
            lToned.release()
            lSharp.release()
            outGray.release()
            dstRgba.release()
        }
    }

    /**
     * 5. Clean Document: Color Enhanced + vectorized native C++ bleed-through & stain suppression
     * guarded by dilated Sobel stroke-edge protection and chromaticity weighting so thin lines and
     * colored stamps stay sharp.
     */
    fun applyCleanDocument(srcRgba: Mat, intensity: Int = Page.DEFAULT_FILTER_INTENSITY): Mat =
        applyLabDocumentPipeline(
            srcRgba = srcRgba,
            intensity = intensity,
            cleanBleedThrough = true,
        )

    /**
     * 6. Text & Handwriting: preserves faint pencil, ballpoint ink, signatures, and fine small
     * printed letters via paper-mask AWB, low-clip CLAHE, faint-stroke pull-down, and fine
     * edge-masked sharpening.
     */
    fun applyTextAndHandwriting(srcRgba: Mat, intensity: Int = Page.DEFAULT_FILTER_INTENSITY): Mat {
        val clamped = intensity.coerceIn(0, 100)
        if (clamped == 0) return srcRgba.clone()

        val t = clamped / 100.0
        val fadeIn = (clamped / 20.0).coerceIn(0.0, 1.0)
        val maxDim = max(srcRgba.cols(), srcRgba.rows())

        val rgb = Mat()
        val lab = Mat()
        val labChannels = mutableListOf<Mat>()
        val lFloat = Mat()
        val denoised = Mat()
        val bgFloat = Mat()
        val lFlat = Mat()
        val lFlatU8 = Mat()
        val lClaheU8 = Mat()
        val lClaheFloat = Mat()
        val localPaper = Mat()
        val strokeDiff = Mat()
        val inkBoostMask = Mat()
        val inkHighKeep = Mat()
        val inkPull = Mat()
        val lBoosted = Mat()
        val lToned = Mat()
        val lSharp = Mat()
        val lOutU8 = Mat()
        val mergedLab = Mat()
        val outRgb = Mat()
        val dstRgba = Mat()

        val dilateK = DocumentFilterParams.bleedDilationKernel(maxDim)
        val dilateKernel = Imgproc.getStructuringElement(
            Imgproc.MORPH_ELLIPSE,
            Size(dilateK.toDouble(), dilateK.toDouble()),
        )
        val clahe = Imgproc.createCLAHE(1.25 + 0.55 * t, Size(8.0, 8.0))
        var masks: DocumentAnalysisMasks256? = null

        return try {
            Imgproc.cvtColor(srcRgba, rgb, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)
            Core.split(lab, labChannels)
            val lChan = labChannels[0]
            val aChan = labChannels[1]
            val bChan = labChannels[2]

            masks = OpenCvImagingPrimitives.buildDocumentMasks256(lChan, aChan, bChan)
            OpenCvImagingPrimitives.applyPaperMaskWhiteBalance(
                lChan = lChan,
                aChan = aChan,
                bChan = bChan,
                masks = masks,
                strength = fadeIn * 0.80,
            )

            lChan.convertTo(lFloat, CvType.CV_32F)
            OpenCvImagingPrimitives.fastGuidedFilter(
                guideFloat = lFloat,
                srcFloat = lFloat,
                radius = DocumentFilterParams.guidedRadius(maxDim, 0.0014),
                eps = 90.0,
                subsample = 2,
                dstFloat = denoised,
            )
            OpenCvImagingPrimitives.estimateSafeIlluminationFullRes(
                lFloat = denoised,
                masks = masks,
                dstBgFloat = bgFloat,
            )
            // Keep gentle ~72% illumination leveling so pencil/ink pressure gradations stay natural
            OpenCvImagingPrimitives.divideFlatFieldFloat(
                lFloat = denoised,
                bgFloat = bgFloat,
                strength = fadeIn * 0.72,
                dstFloat = lFlat,
            )

            lFlat.convertTo(lFlatU8, CvType.CV_8UC1)
            clahe.apply(lFlatU8, lClaheU8)
            lClaheU8.convertTo(lClaheFloat, CvType.CV_32F)

            // Darken faint handwritten / pencil strokes relative to local paper background
            Imgproc.dilate(lClaheFloat, localPaper, dilateKernel)
            Core.subtract(localPaper, lClaheFloat, strokeDiff)
            OpenCvImagingPrimitives.smoothstepFloat(strokeDiff, 5.0, 18.0, inkBoostMask)
            OpenCvImagingPrimitives.smoothstepFloat(lClaheFloat, 200.0, 236.0, inkHighKeep)
            Core.multiply(inkHighKeep, Scalar(-1.0), inkHighKeep)
            Core.add(inkHighKeep, Scalar(1.0), inkHighKeep)
            Core.multiply(inkBoostMask, inkHighKeep, inkBoostMask)

            val pullStrength = fadeIn * (18.0 + 28.0 * t)
            Core.multiply(inkBoostMask, Scalar(pullStrength), inkPull)
            Core.subtract(lClaheFloat, inkPull, lBoosted)
            Core.max(lBoosted, Scalar(0.0), lBoosted)

            OpenCvImagingPrimitives.applySmoothToneAndSCurve(
                lFloat = lBoosted,
                lowPct = 0.004 * fadeIn,
                highPct = 0.995 - 0.045 * fadeIn,
                blackFloorMax = 14,
                kneeStart = 250.0 - 20.0 * fadeIn - 10.0 * t,
                sContrast = fadeIn * (0.12 + 0.14 * t),
                dstFloat = lToned,
            )
            OpenCvImagingPrimitives.adaptiveEdgeMaskedUnsharp(
                lFloat = lToned,
                sigma = DocumentFilterParams.unsharpSigma(maxDim, ratio = 0.0009),
                amount = fadeIn * (0.30 + 0.35 * t),
                noiseFloor = 10.0,
                dstFloat = lSharp,
            )

            OpenCvImagingPrimitives.neutralizePaperChromaSmooth(
                lFloat = lSharp,
                aChan = aChan,
                bChan = bChan,
                masks = masks,
                lLow = 226.0,
                lHigh = 248.0,
                chromaLow = 12.0,
                chromaHigh = 26.0,
                satBoost = 1.0 + 0.08 * fadeIn,
                neutralizeStrength = fadeIn,
            )

            lSharp.convertTo(lOutU8, CvType.CV_8UC1)
            lChan.release()
            labChannels[0] = lOutU8
            Core.merge(labChannels, mergedLab)
            Imgproc.cvtColor(mergedLab, outRgb, Imgproc.COLOR_Lab2RGB)
            Imgproc.cvtColor(outRgb, dstRgba, Imgproc.COLOR_RGB2RGBA)
            dstRgba.clone()
        } finally {
            masks?.close()
            dilateKernel.release()
            rgb.release()
            lab.release()
            labChannels.forEach { it.release() }
            lFloat.release()
            denoised.release()
            bgFloat.release()
            lFlat.release()
            lFlatU8.release()
            lClaheU8.release()
            lClaheFloat.release()
            localPaper.release()
            strokeDiff.release()
            inkBoostMask.release()
            inkHighKeep.release()
            inkPull.release()
            lBoosted.release()
            lToned.release()
            lSharp.release()
            mergedLab.release()
            outRgb.release()
            dstRgba.release()
        }
    }

    /**
     * 7. Photo & Print: preserves continuous-tone photographs and printed brochures without highlight
     * clipping, suppressing rainbow moire via Guided chroma smoothing and halftone dot clutter via
     * edge-aware luminance descreening.
     */
    fun applyPhotoAndPrint(srcRgba: Mat, intensity: Int = Page.DEFAULT_FILTER_INTENSITY): Mat {
        val clamped = intensity.coerceIn(0, 100)
        if (clamped == 0) return srcRgba.clone()

        val t = clamped / 100.0
        val fadeIn = (clamped / 20.0).coerceIn(0.0, 1.0)
        val maxDim = max(srcRgba.cols(), srcRgba.rows())

        val rgb = Mat()
        val lab = Mat()
        val labChannels = mutableListOf<Mat>()
        val lFloat = Mat()
        val aFloat = Mat()
        val bFloat = Mat()
        val aSmoothF = Mat()
        val bSmoothF = Mat()
        val aSmoothU8 = Mat()
        val bSmoothU8 = Mat()
        val lDescreened = Mat()
        val bgLarge = Mat()
        val lLeveled = Mat()
        val lToned = Mat()
        val lPolished = Mat()
        val lOutU8 = Mat()
        val mergedLab = Mat()
        val outRgb = Mat()
        val dstRgba = Mat()
        var masks: DocumentAnalysisMasks256? = null

        return try {
            Imgproc.cvtColor(srcRgba, rgb, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)
            Core.split(lab, labChannels)
            val lChan = labChannels[0]
            val aChan = labChannels[1]
            val bChan = labChannels[2]

            masks = OpenCvImagingPrimitives.buildDocumentMasks256(lChan, aChan, bChan)
            OpenCvImagingPrimitives.applyPaperMaskWhiteBalance(
                lChan = lChan,
                aChan = aChan,
                bChan = bChan,
                masks = masks,
                strength = fadeIn * (0.35 + 0.25 * t),
            )

            lChan.convertTo(lFloat, CvType.CV_32F)
            aChan.convertTo(aFloat, CvType.CV_32F)
            bChan.convertTo(bFloat, CvType.CV_32F)

            // 1. Chroma moire suppression guided by luminance structure
            val chromaRadius = DocumentFilterParams.guidedRadius(maxDim, 0.0035)
            val chromaEps = 350.0 + 450.0 * t
            OpenCvImagingPrimitives.fastGuidedFilter(
                guideFloat = lFloat,
                srcFloat = aFloat,
                radius = chromaRadius,
                eps = chromaEps,
                subsample = 4,
                dstFloat = aSmoothF,
            )
            OpenCvImagingPrimitives.fastGuidedFilter(
                guideFloat = lFloat,
                srcFloat = bFloat,
                radius = chromaRadius,
                eps = chromaEps,
                subsample = 4,
                dstFloat = bSmoothF,
            )

            // 2. Halftone luminance descreening keeping real edges sharp
            OpenCvImagingPrimitives.fastGuidedFilter(
                guideFloat = lFloat,
                srcFloat = lFloat,
                radius = DocumentFilterParams.guidedRadius(maxDim, 0.0018),
                eps = 220.0 + 320.0 * t,
                subsample = 2,
                dstFloat = lDescreened,
            )

            // 3. Conservative vignette leveling only (no aggressive highlight/photo clipping)
            OpenCvImagingPrimitives.estimateSafeIlluminationFullRes(
                lFloat = lDescreened,
                masks = masks,
                dstBgFloat = bgLarge,
                blurSigma256 = 10.0,
                useClosing = false,
            )
            Core.max(bgLarge, Scalar(48.0), bgLarge)
            OpenCvImagingPrimitives.divideFlatFieldFloat(
                lFloat = lDescreened,
                bgFloat = bgLarge,
                strength = fadeIn * (0.18 + 0.16 * t),
                dstFloat = lLeveled,
            )

            OpenCvImagingPrimitives.applySmoothToneAndSCurve(
                lFloat = lLeveled,
                lowPct = 0.003 * fadeIn,
                highPct = 0.996 - 0.008 * t,
                blackFloorMax = 10,
                kneeStart = 252.0,
                sContrast = fadeIn * (0.05 + 0.09 * t),
                dstFloat = lToned,
            )
            OpenCvImagingPrimitives.adaptiveEdgeMaskedUnsharp(
                lFloat = lToned,
                sigma = DocumentFilterParams.unsharpSigma(maxDim, ratio = 0.0010),
                amount = fadeIn * (0.14 + 0.10 * t),
                noiseFloor = 16.0,
                dstFloat = lPolished,
            )

            lPolished.convertTo(lOutU8, CvType.CV_8UC1)
            aSmoothF.convertTo(aSmoothU8, CvType.CV_8UC1)
            bSmoothF.convertTo(bSmoothU8, CvType.CV_8UC1)
            labChannels[0].release()
            labChannels[1].release()
            labChannels[2].release()
            labChannels[0] = lOutU8
            labChannels[1] = aSmoothU8
            labChannels[2] = bSmoothU8

            Core.merge(labChannels, mergedLab)
            Imgproc.cvtColor(mergedLab, outRgb, Imgproc.COLOR_Lab2RGB)
            Imgproc.cvtColor(outRgb, dstRgba, Imgproc.COLOR_RGB2RGBA)
            dstRgba.clone()
        } finally {
            masks?.close()
            rgb.release()
            lab.release()
            labChannels.forEach { it.release() }
            lFloat.release()
            aFloat.release()
            bFloat.release()
            aSmoothF.release()
            bSmoothF.release()
            lDescreened.release()
            bgLarge.release()
            lLeveled.release()
            lToned.release()
            lPolished.release()
            mergedLab.release()
            outRgb.release()
            dstRgba.release()
        }
    }

    private fun applyLabDocumentPipeline(
        srcRgba: Mat,
        intensity: Int,
        cleanBleedThrough: Boolean,
    ): Mat {
        val clamped = intensity.coerceIn(0, 100)
        if (clamped == 0) return srcRgba.clone()

        val t = clamped / 100.0
        val fadeIn = (clamped / 20.0).coerceIn(0.0, 1.0)
        val maxDim = max(srcRgba.cols(), srcRgba.rows())

        val rgb = Mat()
        val lab = Mat()
        val labChannels = mutableListOf<Mat>()
        val lFloat = Mat()
        val denoised = Mat()
        val bgFloat = Mat()
        val lFlat = Mat()
        val lToned = Mat()
        val lCleaned = Mat()
        val lSharp = Mat()
        val lOutU8 = Mat()
        val mergedLab = Mat()
        val outRgb = Mat()
        val dstRgba = Mat()
        var masks: DocumentAnalysisMasks256? = null

        return try {
            Imgproc.cvtColor(srcRgba, rgb, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)
            Core.split(lab, labChannels)
            val lChan = labChannels[0]
            val aChan = labChannels[1]
            val bChan = labChannels[2]

            masks = OpenCvImagingPrimitives.buildDocumentMasks256(lChan, aChan, bChan)
            OpenCvImagingPrimitives.applyPaperMaskWhiteBalance(
                lChan = lChan,
                aChan = aChan,
                bChan = bChan,
                masks = masks,
                strength = fadeIn * (0.65 + 0.35 * t),
            )

            lChan.convertTo(lFloat, CvType.CV_32F)
            OpenCvImagingPrimitives.fastGuidedFilter(
                guideFloat = lFloat,
                srcFloat = lFloat,
                radius = DocumentFilterParams.guidedRadius(maxDim, 0.002),
                eps = 180.0,
                subsample = 4,
                dstFloat = denoised,
            )
            OpenCvImagingPrimitives.estimateSafeIlluminationFullRes(
                lFloat = denoised,
                masks = masks,
                dstBgFloat = bgFloat,
            )
            // Keep shadow removal 100% active from intensity >= 20 (zero raw shadow ghosting)
            val fullBleedProtection = if (masks.paperCoverage < 0.05) 0.35 else 1.0
            OpenCvImagingPrimitives.divideFlatFieldFloat(
                lFloat = denoised,
                bgFloat = bgFloat,
                strength = fadeIn * fullBleedProtection,
                dstFloat = lFlat,
            )

            val blackMax = if (masks.isSparsePage) 14 else 26
            val highPct = if (cleanBleedThrough) {
                0.995 - 0.055 * fadeIn - 0.075 * t
            } else {
                0.995 - 0.035 * fadeIn - 0.060 * t
            }
            val kneeStart = if (cleanBleedThrough) {
                250.0 - 38.0 * fadeIn - 24.0 * t
            } else {
                250.0 - 24.0 * fadeIn - 16.0 * t
            }
            OpenCvImagingPrimitives.applySmoothToneAndSCurve(
                lFloat = lFlat,
                lowPct = 0.01 * fadeIn,
                highPct = highPct.coerceIn(0.84, 0.995),
                blackFloorMax = blackMax,
                kneeStart = kneeStart.coerceIn(174.0, 250.0),
                sContrast = fadeIn * (if (cleanBleedThrough) 0.14 + 0.18 * t else 0.08 + 0.16 * t),
                dstFloat = lToned,
                gamma = if (cleanBleedThrough) 1.06 else 1.0,
            )

            if (cleanBleedThrough) {
                suppressBleedThroughNative(
                    lFloat = lToned,
                    aChan = aChan,
                    bChan = bChan,
                    masks = masks,
                    maxDim = maxDim,
                    dropMax = 18.0 + 26.0 * t,
                    strength = fadeIn,
                    dstFloat = lCleaned,
                )
            } else {
                lToned.copyTo(lCleaned)
            }

            OpenCvImagingPrimitives.adaptiveEdgeMaskedUnsharp(
                lFloat = lCleaned,
                sigma = DocumentFilterParams.unsharpSigma(maxDim),
                amount = fadeIn * (0.24 + 0.30 * t),
                noiseFloor = 14.0,
                dstFloat = lSharp,
            )

            OpenCvImagingPrimitives.neutralizePaperChromaSmooth(
                lFloat = lSharp,
                aChan = aChan,
                bChan = bChan,
                masks = masks,
                lLow = if (cleanBleedThrough) 204.0 else 214.0,
                lHigh = 240.0,
                chromaLow = 14.0,
                chromaHigh = 34.0,
                satBoost = 1.0 + 0.04 * fadeIn,
                neutralizeStrength = fadeIn,
            )

            lSharp.convertTo(lOutU8, CvType.CV_8UC1)
            lChan.release()
            labChannels[0] = lOutU8
            Core.merge(labChannels, mergedLab)
            Imgproc.cvtColor(mergedLab, outRgb, Imgproc.COLOR_Lab2RGB)
            Imgproc.cvtColor(outRgb, dstRgba, Imgproc.COLOR_RGB2RGBA)
            dstRgba.clone()
        } finally {
            masks?.close()
            rgb.release()
            lab.release()
            labChannels.forEach { it.release() }
            lFloat.release()
            denoised.release()
            bgFloat.release()
            lFlat.release()
            lToned.release()
            lCleaned.release()
            lSharp.release()
            mergedLab.release()
            outRgb.release()
            dstRgba.release()
        }
    }

    /**
     * Vectorized native C++ bleed-through suppression using scale-invariant local dilation,
     * dilated Sobel stroke-edge protection, chromatic stamp protection, and photo masking so
     * faint reverse-side ink is lifted without breaking handwriting, thin table lines, or stamps.
     */
    private fun suppressBleedThroughNative(
        lFloat: Mat,
        aChan: Mat,
        bChan: Mat,
        masks: DocumentAnalysisMasks256,
        maxDim: Int,
        dropMax: Double,
        strength: Double,
        dstFloat: Mat,
    ) {
        val bleedK = DocumentFilterParams.bleedDilationKernel(maxDim)
        val strokeK = DocumentFilterParams.strokeProtectDilationKernel(maxDim)
        val bleedKernel = Imgproc.getStructuringElement(
            Imgproc.MORPH_ELLIPSE,
            Size(bleedK.toDouble(), bleedK.toDouble()),
        )
        val strokeKernel = Imgproc.getStructuringElement(
            Imgproc.MORPH_RECT,
            Size(strokeK.toDouble(), strokeK.toDouble()),
        )

        val localPaper = Mat()
        val drop = Mat()
        val gx = Mat()
        val gy = Mat()
        val absGx = Mat()
        val absGy = Mat()
        val grad = Mat()
        val gradDilated = Mat()
        val strokeProtect = Mat()
        val aFloat = Mat()
        val bFloat = Mat()
        val absA = Mat()
        val absB = Mat()
        val chroma = Mat()
        val colorProtect = Mat()
        val photoFull = Mat()
        val candDrop = Mat()
        val lumaElig = Mat()
        val keepFactor = Mat()
        val cleanWeight = Mat()
        val whiteConst = Mat()

        try {
            Imgproc.dilate(lFloat, localPaper, bleedKernel)
            Core.subtract(localPaper, lFloat, drop)

            Imgproc.Sobel(lFloat, gx, CvType.CV_32F, 1, 0)
            Imgproc.Sobel(lFloat, gy, CvType.CV_32F, 0, 1)
            Core.absdiff(gx, Scalar(0.0), absGx)
            Core.absdiff(gy, Scalar(0.0), absGy)
            Core.addWeighted(absGx, 0.5, absGy, 0.5, 0.0, grad)
            Imgproc.dilate(grad, gradDilated, strokeKernel)
            OpenCvImagingPrimitives.smoothstepFloat(gradDilated, 18.0, 48.0, strokeProtect)

            aChan.convertTo(aFloat, CvType.CV_32F)
            bChan.convertTo(bFloat, CvType.CV_32F)
            Core.absdiff(aFloat, Scalar(128.0), absA)
            Core.absdiff(bFloat, Scalar(128.0), absB)
            Core.add(absA, absB, chroma)
            OpenCvImagingPrimitives.smoothstepFloat(chroma, 14.0, 28.0, colorProtect)

            // 1 - smoothstep(drop, dropMax * 0.35, dropMax)
            OpenCvImagingPrimitives.smoothstepFloat(drop, dropMax * 0.35, dropMax, candDrop)
            Core.multiply(candDrop, Scalar(-1.0), candDrop)
            Core.add(candDrop, Scalar(1.0), candDrop)

            OpenCvImagingPrimitives.smoothstepFloat(lFloat, 130.0, 165.0, lumaElig)
            Core.multiply(candDrop, lumaElig, cleanWeight)

            // Apply (1 - strokeProtect), (1 - colorProtect), (1 - photoMask)
            Core.multiply(strokeProtect, Scalar(-1.0), keepFactor)
            Core.add(keepFactor, Scalar(1.0), keepFactor)
            Core.multiply(cleanWeight, keepFactor, cleanWeight)

            Core.multiply(colorProtect, Scalar(-1.0), keepFactor)
            Core.add(keepFactor, Scalar(1.0), keepFactor)
            Core.multiply(cleanWeight, keepFactor, cleanWeight)

            if (!masks.photoMask256.empty()) {
                Imgproc.resize(masks.photoMask256, photoFull, lFloat.size(), 0.0, 0.0, Imgproc.INTER_LINEAR)
                Core.multiply(photoFull, Scalar(-1.0), keepFactor)
                Core.add(keepFactor, Scalar(1.0), keepFactor)
                Core.multiply(cleanWeight, keepFactor, cleanWeight)
            }
            if (strength < 0.999) {
                Core.multiply(cleanWeight, Scalar(strength.coerceIn(0.0, 1.0)), cleanWeight)
            }

            whiteConst.create(lFloat.size(), CvType.CV_32FC1)
            whiteConst.setTo(Scalar(255.0))
            OpenCvImagingPrimitives.lerpFloat(lFloat, whiteConst, cleanWeight, dstFloat)
        } finally {
            bleedKernel.release()
            strokeKernel.release()
            localPaper.release()
            drop.release()
            gx.release()
            gy.release()
            absGx.release()
            absGy.release()
            grad.release()
            gradDilated.release()
            strokeProtect.release()
            aFloat.release()
            bFloat.release()
            absA.release()
            absB.release()
            chroma.release()
            colorProtect.release()
            photoFull.release()
            candDrop.release()
            lumaElig.release()
            keepFactor.release()
            cleanWeight.release()
            whiteConst.release()
        }
    }

    private fun ensureRgba(src: Mat): Mat {
        if (src.type() == CvType.CV_8UC4) return src
        val out = Mat()
        when (src.channels()) {
            4 -> src.convertTo(out, CvType.CV_8UC4)
            3 -> Imgproc.cvtColor(src, out, Imgproc.COLOR_RGB2RGBA)
            1 -> Imgproc.cvtColor(src, out, Imgproc.COLOR_GRAY2RGBA)
            else -> return src.clone()
        }
        return out
    }
}
