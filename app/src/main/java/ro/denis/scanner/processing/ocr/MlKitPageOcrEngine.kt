package ro.denis.scanner.processing.ocr

import android.graphics.Bitmap
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import ro.denis.scanner.domain.model.OcrEngine
import java.io.File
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

    override suspend fun recognizeBitmap(
        bitmap: Bitmap,
        engine: OcrEngine,
        languageCodes: List<String>,
    ): PageOcrResult {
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

        val blocks = mutableListOf<OcrTextBlock>()
        val flatLines = mutableListOf<OcrTextLine>()

        resultText.textBlocks.forEach { block ->
            val linesInBlock = mutableListOf<OcrTextLine>()
            block.lines.forEach { line ->
                val trimmed = line.text.trim()
                val rect = line.boundingBox
                if (trimmed.isNotEmpty() && rect != null && rect.width() > 0 && rect.height() > 0) {
                    val lineBox = OcrBoundingBox(
                        left = rect.left.toFloat(),
                        top = rect.top.toFloat(),
                        right = rect.right.toFloat(),
                        bottom = rect.bottom.toFloat(),
                    )
                    val words = line.elements.mapNotNull { element ->
                        val wText = element.text.trim()
                        val wRect = element.boundingBox
                        if (wText.isNotEmpty() && wRect != null &&
                            wRect.width() > 0 && wRect.height() > 0
                        ) {
                            OcrWord(
                                text = wText,
                                boundingBox = OcrBoundingBox(
                                    left = wRect.left.toFloat(),
                                    top = wRect.top.toFloat(),
                                    right = wRect.right.toFloat(),
                                    bottom = wRect.bottom.toFloat(),
                                ),
                            )
                        } else {
                            null
                        }
                    }.ifEmpty {
                        listOf(OcrWord(trimmed, lineBox))
                    }
                    val textLine = OcrTextLine(
                        text = trimmed,
                        boundingBox = lineBox,
                        words = words,
                    )
                    linesInBlock += textLine
                    flatLines += textLine
                }
            }
            if (linesInBlock.isNotEmpty()) {
                blocks += OcrTextBlock(lines = linesInBlock)
            }
        }

        val fullText = blocks
            .joinToString(separator = "\n\n") { block ->
                block.lines.joinToString(separator = "\n") { it.text }
            }
            .trim()

        return PageOcrResult(
            fullText = fullText,
            lines = flatLines,
            imageWidthPx = bitmap.width,
            imageHeightPx = bitmap.height,
            blocks = blocks,
        )
    }

    override suspend fun recognizePage(
        imageFile: File,
        extraRotationDegrees: Int,
        engine: OcrEngine,
        languageCodes: List<String>,
    ): PageOcrResult = withContext(Dispatchers.Default) {
        val oriented = OcrBitmapLoader.loadOrientedBitmap(
            imageFile = imageFile,
            extraRotationDegrees = extraRotationDegrees,
            maxDimensionPx = MAX_OCR_DIMENSION_PX,
        )
        try {
            recognizeBitmap(oriented, engine, languageCodes)
        } finally {
            if (!oriented.isRecycled) oriented.recycle()
        }
    }

    private companion object {
        const val MAX_OCR_DIMENSION_PX = 1800
    }
}
