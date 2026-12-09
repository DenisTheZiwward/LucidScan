package ro.denis.scanner.ui.components

import androidx.annotation.StringRes
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.FilterType

/** Shared UI label resource mapping for OpenCV [FilterType] options. */
@StringRes
fun FilterType.labelResId(): Int = when (this) {
    FilterType.ORIGINAL -> R.string.filter_original
    FilterType.LUMINA -> R.string.filter_lumina
    FilterType.CLAR -> R.string.filter_clar
    FilterType.LUCID -> R.string.filter_lucid
    FilterType.CURAT -> R.string.filter_curat
    FilterType.CERNEALA -> R.string.filter_cerneala
    FilterType.GRI -> R.string.filter_gri
}
