package ro.denis.scanner.processing.ocr

import android.graphics.Bitmap
import ro.denis.scanner.domain.model.OcrEngine
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Routes OCR requests between [MlKitPageOcrEngine] (`Rapid`) and [TesseractPageOcrEngine] (`Precis`).
 */
@Singleton
class OcrEngineRouter @Inject constructor(
    private val mlKitEngine: MlKitPageOcrEngine,
    private val tesseractEngine: TesseractPageOcrEngine,
) : PageOcrEngine {

    override suspend fun recognizeBitmap(
        bitmap: Bitmap,
        engine: OcrEngine,
        languageCodes: List<String>,
    ): PageOcrResult = when (engine) {
        OcrEngine.PRECISE -> tesseractEngine.recognizeBitmap(bitmap, engine, languageCodes)
        OcrEngine.RAPID -> mlKitEngine.recognizeBitmap(bitmap, engine, languageCodes)
    }

    override suspend fun recognizePage(
        imageFile: File,
        extraRotationDegrees: Int,
        engine: OcrEngine,
        languageCodes: List<String>,
    ): PageOcrResult = when (engine) {
        OcrEngine.PRECISE -> tesseractEngine.recognizePage(
            imageFile = imageFile,
            extraRotationDegrees = extraRotationDegrees,
            engine = engine,
            languageCodes = languageCodes,
        )

        OcrEngine.RAPID -> mlKitEngine.recognizePage(
            imageFile = imageFile,
            extraRotationDegrees = extraRotationDegrees,
            engine = engine,
            languageCodes = languageCodes,
        )
    }
}
