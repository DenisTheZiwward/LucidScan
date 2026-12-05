package ro.denis.scanner.processing.ocr

import android.graphics.Bitmap
import java.io.File

/** Performs offline Latin OCR on an oriented page bitmap or image file. */
interface PageOcrEngine {
    suspend fun recognizeBitmap(bitmap: Bitmap): PageOcrResult

    suspend fun recognizePage(
        imageFile: File,
        extraRotationDegrees: Int = 0,
    ): PageOcrResult
}
