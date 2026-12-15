package ro.denis.scanner.domain.model

/** Supported image enhancement filters for scanned document pages, in display order. */
enum class FilterType {
    ORIGINAL,
    COLOR_ENHANCED,
    BW_ENHANCED,
    GRAYSCALE_ENHANCED,
    CLEAN_DOCUMENT,
    TEXT_HANDWRITING,
    PHOTO_PRINT,
    ;

    companion object {
        /**
         * Parses a persisted filter name while preserving full backward compatibility with both
         * Stage 5 (`ENHANCED`, `SHARP_COLOR`, `NO_SHADOWS`, `BLACK_AND_WHITE`, `SHARP_BW`,
         * `GRAYSCALE`) and Stage 13 (`LUMINA`, `CLAR`, `LUCID`, `CURAT`, `CERNEALA`, `GRI`) names.
         */
        fun fromName(value: String): FilterType = when (value.trim().uppercase()) {
            ORIGINAL.name -> ORIGINAL
            COLOR_ENHANCED.name,
            "LUCID",
            "CLAR",
            "LUMINA",
            "ENHANCED",
            "SHARP_COLOR",
            "NO_SHADOWS",
            -> COLOR_ENHANCED

            BW_ENHANCED.name,
            "CERNEALA",
            "BLACK_AND_WHITE",
            "SHARP_BW",
            -> BW_ENHANCED

            GRAYSCALE_ENHANCED.name,
            "GRI",
            "GRAYSCALE",
            -> GRAYSCALE_ENHANCED

            CLEAN_DOCUMENT.name,
            "CURAT",
            -> CLEAN_DOCUMENT

            TEXT_HANDWRITING.name -> TEXT_HANDWRITING
            PHOTO_PRINT.name -> PHOTO_PRINT
            else -> ORIGINAL
        }
    }
}
