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

    // Surfaces & text
    val Surface = Color(0xFF0B1026)
    val SurfaceContainerLowest = Color(0xFF0A1033)
    val SurfaceContainerLow = Color(0xFF121735)
    val SurfaceContainer = Color(0xFF181E42)
    val SurfaceContainerHigh = Color(0xFF222954)
    val SurfaceContainerHighest = Color(0xFF2C3566)
    val OnSurface = Color(0xFFF1F5F9)
    val OnSurfaceVariant = Color(0xFFA5B4CC)
    val Outline = Color(0xFF64748B)
    val OutlineVariant = Color(0xFF334155)
    val Scrim = Color(0xFF040612)

    // Liquid glass surface tokens
    val GlassTint = Color(0x1AFFFFFF) // ~10% white
    val GlassTintElevated = Color(0x26FFFFFF) // ~15% white
    val GlassBorder = Color(0x33FFFFFF) // 20% white
    val GlassBorderSubtle = Color(0x26FFFFFF) // 15% white
    val GlassTopHighlight = Color(0x4DFFFFFF) // 30% white specular top edge
    val GlassDragHandle = Color(0x4DFFFFFF)
    val GlassFallbackSurface = Color(0xBF161C3B) // Translucent fallback below API 33 / without blur
}
