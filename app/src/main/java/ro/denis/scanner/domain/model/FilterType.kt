package ro.denis.scanner.domain.model

/** Supported image enhancement filters for scanned document pages, in display order. */
enum class FilterType {
    ORIGINAL,
    LUMINA,
    CLAR,
    LUCID,
    CURAT,
    CERNEALA,
    GRI,
    ;

    companion object {
        /** Parses a persisted filter name (including legacy Stage 5 names). */
        fun fromName(value: String): FilterType = when (value) {
            ORIGINAL.name -> ORIGINAL
            LUMINA.name, "ENHANCED" -> LUMINA
            CLAR.name, "SHARP_COLOR" -> CLAR
            LUCID.name, "NO_SHADOWS" -> LUCID
            CURAT.name -> CURAT
            CERNEALA.name, "BLACK_AND_WHITE", "SHARP_BW" -> CERNEALA
            GRI.name, "GRAYSCALE" -> GRI
            else -> ORIGINAL
        }
    }
}
