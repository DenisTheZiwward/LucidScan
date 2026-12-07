package ro.denis.scanner.ui.theme

import androidx.compose.ui.graphics.Color

/** Liquid Glass palette tokens for Scanner. */
object ScannerColors {
    // Primary / Electric cyan accent
    val ElectricCyan = Color(0xFF00E5FF)
    val OnElectricCyan = Color(0xFF002026)
    val PrimaryContainer = Color(0xFF004F58)
    val OnPrimaryContainer = Color(0xFF9CF0FF)

    // Secondary
    val Secondary = Color(0xFF98D0DA)
    val OnSecondary = Color(0xFF00363D)
    val SecondaryContainer = Color(0xFF11505A)
    val OnSecondaryContainer = Color(0xFFB3ECF7)

    // Error
    val Error = Color(0xFFFF897D)
    val OnError = Color(0xFF410002)
    val ErrorContainer = Color(0xFF93000A)
    val OnErrorContainer = Color(0xFFFFDAD6)

    // Atmospheric backdrop gradient & blobs (harmonized with Lucid Scan icon palette)
    val NavyDeep = Color(0xFF0A1033)
    val IndigoMid = Color(0xFF151442)
    val VioletDeep = Color(0xFF281252)
    val BlobCyan = Color(0xFF22D3EE)
    val BlobViolet = Color(0xFF5B21B6)
    val BlobIndigo = Color(0xFF1E3A8A)

    // Surfaces & text (high-contrast white/silver over dark glass)
    val Surface = Color(0xFF0B1026)
    val SurfaceContainerLowest = Color(0xFF0A1033)
    val SurfaceContainerLow = Color(0xFF121735)
    val SurfaceContainer = Color(0xFF181E42)
    val SurfaceContainerHigh = Color(0xFF222954)
    val SurfaceContainerHighest = Color(0xFF2C3566)
    val OnSurface = Color(0xF7F8FAFC) // ~97% white
    val OnSurfaceVariant = Color(0xDCE2EAF8) // ~86% cool white (>= 4.5:1 even on 72% glass over white)
    val Outline = Color(0xFF64748B)
    val OutlineVariant = Color(0xFF334155)
    val Scrim = Color(0xFF040612)

    // Liquid glass surface tokens
    val GlassBaseStart = Color(0xFF0A1033)
    val GlassBaseEnd = Color(0xFF1B1450)
    val GlassTextFieldFill = Color(0xD9060920) // Darker recessed inset for inputs inside dark sheets
    val GlassSegmentedTrackFill = Color(0xCC060920)
    val GlassTint = Color(0x14FFFFFF) // ~8% white specular sheen
    val GlassTintElevated = Color(0x1AFFFFFF) // ~10% white sheen
    val GlassBorder = Color(0x38FFFFFF) // ~22% white border
    val GlassBorderSubtle = Color(0x2BFFFFFF) // ~17% white subtle border
    val GlassTopHighlight = Color(0x4DFFFFFF) // 30% white specular top edge
    val GlassDragHandle = Color(0x66FFFFFF)
    val GlassFallbackSurface = Color(0xE60D1138) // Translucent fallback below API 33 / without blur
}
