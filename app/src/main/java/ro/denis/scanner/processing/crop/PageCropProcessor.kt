package ro.denis.scanner.processing.crop

import java.io.File

/** OpenCV edge detection and perspective warp operations for manual page cropping. */
interface PageCropProcessor {
    suspend fun detectDocumentQuad(
        imageFile: File,
        rotationDegrees: Int = 0,
    ): CropQuad?

    suspend fun warpPerspective(
        sourceFile: File,
        rotationDegrees: Int,
        quad: CropQuad,
        targetFile: File,
    ): Boolean
}
