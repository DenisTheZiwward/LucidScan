package ro.denis.scanner.domain.model

/** Supported image enhancement filters for scanned document pages. */
enum class FilterType {
    ORIGINAL,
    ENHANCED,
    SHARP_COLOR,
    GRAYSCALE,
    BLACK_AND_WHITE,
    SHARP_BW,
    NO_SHADOWS,
    ;

    companion object {
        /** Parses a persisted filter name, defaulting to [ORIGINAL] when unknown. */
        fun fromName(value: String): FilterType =
            entries.firstOrNull { it.name == value } ?: ORIGINAL
    }
}
