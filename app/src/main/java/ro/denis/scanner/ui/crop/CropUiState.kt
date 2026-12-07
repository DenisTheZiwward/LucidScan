package ro.denis.scanner.ui.crop

import android.graphics.Bitmap
import androidx.compose.runtime.Immutable
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.processing.crop.CropQuad

/** Immutable UI state for the interactive OpenCV perspective crop editor. */
@Immutable
data class CropUiState(
    val page: Page? = null,
    val previewBitmap: Bitmap? = null,
    val quad: CropQuad = CropQuad.defaultInset(),
    val rotationDegrees: Int = 0,
    val isFromOriginal: Boolean = false,
    val isLoading: Boolean = true,
    val isBusy: Boolean = false,
)
