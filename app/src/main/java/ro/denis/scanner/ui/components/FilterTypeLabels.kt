package ro.denis.scanner.ui.components

import androidx.annotation.StringRes
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.FilterType

/** Shared UI label resource mapping for OpenCV [FilterType] options. */
@StringRes
fun FilterType.labelResId(): Int = when (this) {
    FilterType.ORIGINAL -> R.string.filter_original
    FilterType.ENHANCED -> R.string.filter_enhanced
    FilterType.SHARP_COLOR -> R.string.filter_sharp_color
    FilterType.GRAYSCALE -> R.string.filter_grayscale
    FilterType.BLACK_AND_WHITE -> R.string.filter_bw
    FilterType.SHARP_BW -> R.string.filter_sharp_bw
    FilterType.NO_SHADOWS -> R.string.filter_no_shadows
}
