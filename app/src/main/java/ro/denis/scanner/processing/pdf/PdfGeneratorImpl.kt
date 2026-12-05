package ro.denis.scanner.processing.pdf

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.model.PdfExportOptions
import ro.denis.scanner.domain.model.PdfQuality
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Generates offline PDF files on [Dispatchers.Default] by downscaling and JPEG-recompressing
 * each page image (processed copy if present, otherwise original) and applying saved rotation.
 */
@Singleton
class PdfGeneratorImpl internal constructor(
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : PdfGenerator {

    @Inject
    constructor() : this(Dispatchers.Default)

    override suspend fun estimateSizeBytes(
        pages: List<Page>,
        quality: PdfQuality,
    ): Long = withContext(defaultDispatcher) {
        if (pages.isEmpty()) return@withContext 0L
        val inputs = pages.mapNotNull { page ->
            val file = resolveSourceFile(page) ?: return@mapNotNull null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0) return@mapNotNull null

            val rotation = readExifRotationDegrees(file)
            val isQuarterTurn = ((rotation + page.rotation) % 180) != 0
            val orientedW = if (isQuarterTurn) height else width
            val orientedH = if (isQuarterTurn) width else height
            PageEstimateInput(
                widthPx = orientedW,
                heightPx = orientedH,
                fileSizeBytes = file.length(),
                filter = page.filter,
            )
        }
        PdfSizeEstimator.estimateBytes(inputs, quality)
    }

    override suspend fun generatePdf(
        pages: List<Page>,
        options: PdfExportOptions,
        outputStream: OutputStream,
        onProgress: (completedPages: Int, totalPages: Int) -> Unit,
    ): Long = withContext(defaultDispatcher) {
        require(pages.isNotEmpty()) { "Cannot generate PDF for a document with zero pages" }

        val writer = JpegPdfWriter(outputStream)
        val maxLongEdge = options.quality.maxLongEdgePx
        val jpegQuality = options.quality.jpegQuality

        pages.forEachIndexed { index, page ->
            coroutineContext.ensureActive()
            val file = resolveSourceFile(page)
                ?: throw IOException("Missing image file for page ${page.id}")

            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                throw IOException("Invalid image bounds for ${file.name}")
            }

            val sampleSize = computeInSampleSize(
                width = bounds.outWidth,
                height = bounds.outHeight,
                maxDimension = maxLongEdge,
            )
            val decodeOptions = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            val decoded = BitmapFactory.decodeFile(file.absolutePath, decodeOptions)
                ?: throw IOException("Failed to decode ${file.name}")

            var oriented: Bitmap? = null
            var scaled: Bitmap? = null
            try {
                val rotationDegrees =
                    ((readExifRotationDegrees(file) + page.rotation) % 360 + 360) % 360
                oriented = if (rotationDegrees != 0) {
                    val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
                    Bitmap.createBitmap(
                        decoded,
                        0,
                        0,
                        decoded.width,
                        decoded.height,
                        matrix,
                        true,
                    )
                } else {
                    decoded
                }

                val longSide = max(oriented.width, oriented.height)
                scaled = if (longSide > maxLongEdge) {
                    val ratio = maxLongEdge.toFloat() / longSide.toFloat()
                    val targetW = max(1, (oriented.width * ratio).roundToInt())
                    val targetH = max(1, (oriented.height * ratio).roundToInt())
                    Bitmap.createScaledBitmap(oriented, targetW, targetH, true)
                } else {
                    oriented
                }

                val jpegOut = ByteArrayOutputStream()
                if (!scaled.compress(Bitmap.CompressFormat.JPEG, jpegQuality, jpegOut)) {
                    throw IOException("Failed to compress page ${page.id} as JPEG")
                }
                val jpegBytes = jpegOut.toByteArray()
                val layout = PdfLayoutCalculator.calculate(
                    pageSize = options.pageSize,
                    imageWidthPx = scaled.width,
                    imageHeightPx = scaled.height,
                )
                writer.addJpegPage(
                    jpegBytes = jpegBytes,
                    imageWidthPx = scaled.width,
                    imageHeightPx = scaled.height,
                    layout = layout,
                )
                onProgress(index + 1, pages.size)
            } finally {
                if (scaled != null && scaled !== oriented && scaled !== decoded) {
                    scaled.recycle()
                }
                if (oriented != null && oriented !== decoded) {
                    oriented.recycle()
                }
                if (!decoded.isRecycled) {
                    decoded.recycle()
                }
            }
        }

        writer.finish()
    }

    private fun resolveSourceFile(page: Page): File? {
        val processed = page.processedPath?.let(::File)
        if (processed != null && processed.exists()) return processed
        val original = File(page.originalPath)
        return if (original.exists()) original else null
    }

    private fun computeInSampleSize(
        width: Int,
        height: Int,
        maxDimension: Int,
    ): Int {
        var inSampleSize = 1
        while ((width / (inSampleSize * 2)) >= maxDimension &&
            (height / (inSampleSize * 2)) >= maxDimension
        ) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun readExifRotationDegrees(file: File): Int = try {
        val orientation = ExifInterface(file.absolutePath).getAttributeInt(
            ExifInterface.TAG_ORIENTATION,
            ExifInterface.ORIENTATION_NORMAL,
        )
        when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90
            ExifInterface.ORIENTATION_ROTATE_180 -> 180
            ExifInterface.ORIENTATION_ROTATE_270 -> 270
            else -> 0
        }
    } catch (_: Throwable) {
        0
    }
}
