package ro.denis.scanner.processing.ocr

import android.graphics.Bitmap
import ro.denis.scanner.domain.model.OcrEngine
import java.io.File

/** Performs offline OCR on an oriented page bitmap or image file using the selected engine. */
interface PageOcrEngine {
    suspend fun recognizeBitmap(
        bitmap: Bitmap,
        engine: OcrEngine = OcrEngine.RAPID,
        languageCodes: List<String> = emptyList(),
    ): PageOcrResult

    suspend fun recognizePage(
        imageFile: File,
        extraRotationDegrees: Int = 0,
        engine: OcrEngine = OcrEngine.RAPID,
        languageCodes: List<String> = emptyList(),
    ): PageOcrResult
}
