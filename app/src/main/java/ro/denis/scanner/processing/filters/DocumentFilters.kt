package ro.denis.scanner.processing.filters

import org.opencv.core.Core
import org.opencv.core.CvType
import org.opencv.core.Mat
import org.opencv.core.Scalar
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import ro.denis.scanner.domain.model.FilterType
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Pure OpenCV `Mat -> Mat` document enhancement filters.
 *
 * Every function leaves [srcRgba] untouched, releases all intermediate native [Mat] allocations in
 * `finally`, and returns a newly allocated 4-channel `CV_8UC4` RGBA [Mat] owned by the caller.
 */
object DocumentFilters {

    fun apply(srcRgba: Mat, filter: FilterType): Mat = when (filter) {
        FilterType.ORIGINAL -> applyOriginal(srcRgba)
        FilterType.ENHANCED -> applyEnhancedColor(srcRgba)
        FilterType.SHARP_COLOR -> applySharpColor(srcRgba)
        FilterType.GRAYSCALE -> applyGrayscale(srcRgba)
        FilterType.NO_SHADOWS -> applyNoShadows(srcRgba)
        FilterType.BLACK_AND_WHITE -> applyBlackAndWhite(srcRgba)
        FilterType.SHARP_BW -> applySharpBlackAndWhite(srcRgba)
    }

    /** Original: returns an unmodified clone. */
    fun applyOriginal(srcRgba: Mat): Mat = srcRgba.clone()

    /** Enhanced color: CLAHE on the L channel in LAB plus a slight saturation boost in HSV. */
    fun applyEnhancedColor(srcRgba: Mat): Mat {
        val rgb = Mat()
        val lab = Mat()
        val labChannels = mutableListOf<Mat>()
        val lEnhanced = Mat()
        val mergedLab = Mat()
        val enhancedRgb = Mat()
        val hsv = Mat()
        val hsvChannels = mutableListOf<Mat>()
        val sBoosted = Mat()
        val mergedHsv = Mat()
        val finalRgb = Mat()
        val dstRgba = Mat()

        val clahe = Imgproc.createCLAHE(2.4, Size(8.0, 8.0))
        return try {
            Imgproc.cvtColor(srcRgba, rgb, Imgproc.COLOR_RGBA2RGB)
            Imgproc.cvtColor(rgb, lab, Imgproc.COLOR_RGB2Lab)
            Core.split(lab, labChannels)

            clahe.apply(labChannels[0], lEnhanced)
            labChannels[0].release()
            labChannels[0] = lEnhanced

            Core.merge(labChannels, mergedLab)
            Imgproc.cvtColor(mergedLab, enhancedRgb, Imgproc.COLOR_Lab2RGB)

            Imgproc.cvtColor(enhancedRgb, hsv, Imgproc.COLOR_RGB2HSV)
            Core.split(hsv, hsvChannels)

            Core.multiply(hsvChannels[1], Scalar(1.22), sBoosted)
            hsvChannels[1].release()
            hsvChannels[1] = sBoosted

            Core.merge(hsvChannels, mergedHsv)
            Imgproc.cvtColor(mergedHsv, finalRgb, Imgproc.COLOR_HSV2RGB)
            Imgproc.cvtColor(finalRgb, dstRgba, Imgproc.COLOR_RGB2RGBA)
            dstRgba
        } finally {
            rgb.release()
            lab.release()
            labChannels.forEach { it.release() }
            mergedLab.release()
            enhancedRgb.release()
            hsv.release()
            hsvChannels.forEach { it.release() }
            mergedHsv.release()
            finalRgb.release()
        }
    }

    /** Sharp color: Enhanced color followed by an unsharp mask (Gaussian blur, amount ~1.2). */
    fun applySharpColor(srcRgba: Mat): Mat {
        val enhanced = applyEnhancedColor(srcRgba)
        val rgb = Mat()
        val blurred = Mat()
        val sharpened = Mat()
        val dstRgba = Mat()
        return try {
            Imgproc.cvtColor(enhanced, rgb, Imgproc.COLOR_RGBA2RGB)
            val maxDim = max(rgb.cols(), rgb.rows())
            val sigma = DocumentFilterParams.unsharpSigma(maxDim, forBinary = false)
            Imgproc.GaussianBlur(rgb, blurred, Size(0.0, 0.0), sigma)
            Core.addWeighted(rgb, 2.2, blurred, -1.2, 0.0, sharpened)
            Imgproc.cvtColor(sharpened, dstRgba, Imgproc.COLOR_RGB2RGBA)
            dstRgba
        } finally {
            enhanced.release()
            rgb.release()
            blurred.release()
            sharpened.release()
        }
    }

    /** Grayscale: luminance conversion returned as RGBA for consistent display/encoding. */
    fun applyGrayscale(srcRgba: Mat): Mat {
        val gray = Mat()
        val dstRgba = Mat()
        return try {
            Imgproc.cvtColor(srcRgba, gray, Imgproc.COLOR_RGBA2GRAY)
            Imgproc.cvtColor(gray, dstRgba, Imgproc.COLOR_GRAY2RGBA)
            dstRgba
        } finally {
            gray.release()
        }
    }

    /**
     * No shadows: estimates background illumination per color channel via dilate + median blur,
     * divides by the estimated background, and normalizes to crisp white paper.
     */
    fun applyNoShadows(srcRgba: Mat): Mat {
        val rgb = Mat()
        val channels = mutableListOf<Mat>()
        val cleanedChannels = mutableListOf<Mat>()
        val merged = Mat()
        val dstRgba = Mat()
        return try {
            Imgproc.cvtColor(srcRgba, rgb, Imgproc.COLOR_RGBA2RGB)
            Core.split(rgb, channels)
            for (channel in channels) {
                cleanedChannels += removeShadowsSingleChannel(channel)
            }
            Core.merge(cleanedChannels, merged)
            Imgproc.cvtColor(merged, dstRgba, Imgproc.COLOR_RGB2RGBA)
            dstRgba
        } finally {
            rgb.release()
            channels.forEach { it.release() }
            cleanedChannels.forEach { it.release() }
            merged.release()
        }
    }

    /**
     * B&W: removes shadows on grayscale, then applies adaptive Gaussian thresholding tuned for
     * crisp printed text on clean white paper.
     */
    fun applyBlackAndWhite(srcRgba: Mat): Mat {
        val gray = Mat()
        val noShadow = Mat()
        val binary = Mat()
        val dstRgba = Mat()
        return try {
            Imgproc.cvtColor(srcRgba, gray, Imgproc.COLOR_RGBA2GRAY)
            val cleaned = removeShadowsSingleChannel(gray)
            try {
                cleaned.copyTo(noShadow)
            } finally {
                cleaned.release()
            }
            val blockSize = DocumentFilterParams.adaptiveBlockSize(max(noShadow.cols(), noShadow.rows()))
            Imgproc.adaptiveThreshold(
                noShadow,
                binary,
                255.0,
                Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                Imgproc.THRESH_BINARY,
                blockSize,
                12.0,
            )
            Imgproc.cvtColor(binary, dstRgba, Imgproc.COLOR_GRAY2RGBA)
            dstRgba
        } finally {
            gray.release()
            noShadow.release()
            binary.release()
        }
    }

    /**
     * Sharp B&W: shadow removal + unsharp mask before adaptive thresholding, followed by a small
     * morphological open on inverted ink pixels to remove isolated background speckles.
     */
    fun applySharpBlackAndWhite(srcRgba: Mat): Mat {
        val gray = Mat()
        val noShadow = Mat()
        val blurred = Mat()
        val sharpened = Mat()
        val binary = Mat()
        val inverted = Mat()
        val opened = Mat()
        val cleanedBinary = Mat()
        val dstRgba = Mat()
        return try {
            Imgproc.cvtColor(srcRgba, gray, Imgproc.COLOR_RGBA2GRAY)
            val cleaned = removeShadowsSingleChannel(gray)
            try {
                cleaned.copyTo(noShadow)
            } finally {
                cleaned.release()
            }

            val maxDim = max(noShadow.cols(), noShadow.rows())
            val sigma = DocumentFilterParams.unsharpSigma(maxDim, forBinary = true)
            Imgproc.GaussianBlur(noShadow, blurred, Size(0.0, 0.0), sigma)
            Core.addWeighted(noShadow, 2.3, blurred, -1.3, 0.0, sharpened)

            val blockSize = DocumentFilterParams.adaptiveBlockSize(maxDim)
            Imgproc.adaptiveThreshold(
                sharpened,
                binary,
                255.0,
                Imgproc.ADAPTIVE_THRESH_GAUSSIAN_C,
                Imgproc.THRESH_BINARY,
                blockSize,
                15.0,
            )

            val morphSize = DocumentFilterParams.morphOpenKernelSize(maxDim)
            if (morphSize > 0) {
                Core.bitwise_not(binary, inverted)
                val morphKernel = Imgproc.getStructuringElement(
                    Imgproc.MORPH_CROSS,
                    Size(morphSize.toDouble(), morphSize.toDouble()),
                )
                try {
                    Imgproc.morphologyEx(inverted, opened, Imgproc.MORPH_OPEN, morphKernel)
                } finally {
                    morphKernel.release()
                }
                Core.bitwise_not(opened, cleanedBinary)
                Imgproc.cvtColor(cleanedBinary, dstRgba, Imgproc.COLOR_GRAY2RGBA)
            } else {
                Imgproc.cvtColor(binary, dstRgba, Imgproc.COLOR_GRAY2RGBA)
            }
            dstRgba
        } finally {
            gray.release()
            noShadow.release()
            blurred.release()
            sharpened.release()
            binary.release()
            inverted.release()
            opened.release()
            cleanedBinary.release()
        }
    }

    private fun removeShadowsSingleChannel(singleChannel: Mat): Mat {
        val maxDim = max(singleChannel.cols(), singleChannel.rows())
        val scale = DocumentFilterParams.shadowEstimationScale(maxDim)

        val small = Mat()
        val dilated = Mat()
        val median = Mat()
        val background = Mat()
        val safeBackground = Mat()
        val divided = Mat()
        val normalized = Mat()
        val dilateKernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(7.0, 7.0))

        return try {
            if (scale < 0.999) {
                val targetW = max(1, (singleChannel.cols() * scale).roundToInt())
                val targetH = max(1, (singleChannel.rows() * scale).roundToInt())
                Imgproc.resize(
                    singleChannel,
                    small,
                    Size(targetW.toDouble(), targetH.toDouble()),
                    0.0,
                    0.0,
                    Imgproc.INTER_AREA,
                )
            } else {
                singleChannel.copyTo(small)
            }

            Imgproc.dilate(small, dilated, dilateKernel)
            Imgproc.medianBlur(dilated, median, 21)

            if (median.cols() != singleChannel.cols() || median.rows() != singleChannel.rows()) {
                Imgproc.resize(
                    median,
                    background,
                    singleChannel.size(),
                    0.0,
                    0.0,
                    Imgproc.INTER_LINEAR,
                )
            } else {
                median.copyTo(background)
            }

            Core.max(background, Scalar(1.0), safeBackground)
            Core.divide(singleChannel, safeBackground, divided, 255.0, CvType.CV_8UC1)
            Core.normalize(divided, normalized, 0.0, 255.0, Core.NORM_MINMAX, CvType.CV_8UC1)
            normalized.clone()
        } finally {
            small.release()
            dilated.release()
            median.release()
            background.release()
            safeBackground.release()
            divided.release()
            normalized.release()
            dilateKernel.release()
        }
    }
}
