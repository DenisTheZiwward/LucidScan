package ro.denis.scanner.ui.components

import androidx.annotation.StringRes
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.FilterType

/** Shared UI label resource mapping for OpenCV [FilterType] options. */
@StringRes
fun FilterType.labelResId(): Int = when (this) {
    FilterType.ORIGINAL -> R.string.filter_original
    FilterType.COLOR_ENHANCED -> R.string.filter_color_enhanced
    FilterType.BW_ENHANCED -> R.string.filter_bw_enhanced
    FilterType.GRAYSCALE_ENHANCED -> R.string.filter_grayscale_enhanced
    FilterType.CLEAN_DOCUMENT -> R.string.filter_clean_document
    FilterType.TEXT_HANDWRITING -> R.string.filter_text_handwriting
    FilterType.PHOTO_PRINT -> R.string.filter_photo_print
}
