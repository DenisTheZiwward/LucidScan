package ro.denis.scanner.processing.ocr

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Bundled ML Kit Text Recognition v2 (Latin) implementation of [PageOcrEngine].
 */
@Singleton
class MlKitPageOcrEngine @Inject constructor() : PageOcrEngine {

    private val recognizer by lazy {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    }

    override suspend fun recognizeBitmap(bitmap: Bitmap): PageOcrResult {
        val inputImage = InputImage.fromBitmap(bitmap, 0)
        val resultText = suspendCancellableCoroutine { continuation ->
            recognizer.process(inputImage)
                .addOnSuccessListener { text ->
                    if (continuation.isActive) {
                        continuation.resume(text)
                    }
                }
                .addOnFailureListener { exception ->
                    if (continuation.isActive) {
                        continuation.resumeWithException(exception)
                    }
                }
        }

        val lines = mutableListOf<OcrTextLine>()
        resultText.textBlocks.forEach { block ->
            block.lines.forEach { line ->
                val trimmed = line.text.trim()
                val rect = line.boundingBox
                if (trimmed.isNotEmpty() && rect != null && rect.width() > 0 && rect.height() > 0) {
                    lines += OcrTextLine(
                        text = trimmed,
                        boundingBox = OcrBoundingBox(
                            left = rect.left.toFloat(),
                            top = rect.top.toFloat(),
                            right = rect.right.toFloat(),
                            bottom = rect.bottom.toFloat(),
                        ),
                    )
                }
            }
        }

        val fullText = lines.joinToString(separator = "\n") { it.text }.trim()
        return PageOcrResult(
            fullText = fullText,
            lines = lines,
            imageWidthPx = bitmap.width,
            imageHeightPx = bitmap.height,
        )
    }

    override suspend fun recognizePage(
        imageFile: File,
        extraRotationDegrees: Int,
    ): PageOcrResult = withContext(Dispatchers.Default) {
        if (!imageFile.exists()) {
            throw IOException("Missing page image for OCR: ${imageFile.absolutePath}")
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(imageFile.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("Invalid page bounds for OCR: ${imageFile.name}")
        }

        val sampleSize = computeInSampleSize(
            width = bounds.outWidth,
            height = bounds.outHeight,
            maxDimension = MAX_OCR_DIMENSION_PX,
        )
        val decoded = BitmapFactory.decodeFile(
            imageFile.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sampleSize },
        ) ?: throw IOException("Failed to decode image for OCR: ${imageFile.name}")

        var oriented: Bitmap? = null
        try {
            val totalRotation =
                ((readExifRotationDegrees(imageFile) + extraRotationDegrees) % 360 + 360) % 360
            oriented = if (totalRotation != 0) {
                val matrix = Matrix().apply { postRotate(totalRotation.toFloat()) }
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
            recognizeBitmap(oriented)
        } finally {
            if (oriented != null && oriented !== decoded) {
                oriented.recycle()
            }
            if (!decoded.isRecycled) {
                decoded.recycle()
            }
        }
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

    private companion object {
        const val MAX_OCR_DIMENSION_PX = 1800
    }
}
