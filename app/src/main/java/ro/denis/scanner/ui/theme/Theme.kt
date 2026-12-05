package ro.denis.scanner.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val ScannerDarkColorScheme = darkColorScheme(
    primary = ScannerColors.ElectricCyan,
    onPrimary = ScannerColors.OnElectricCyan,
    primaryContainer = ScannerColors.PrimaryContainer,
    onPrimaryContainer = ScannerColors.OnPrimaryContainer,
    secondary = ScannerColors.Secondary,
    onSecondary = ScannerColors.OnSecondary,
    secondaryContainer = ScannerColors.SecondaryContainer,
    onSecondaryContainer = ScannerColors.OnSecondaryContainer,
    error = ScannerColors.Error,
    onError = ScannerColors.OnError,
    errorContainer = ScannerColors.ErrorContainer,
    onErrorContainer = ScannerColors.OnErrorContainer,
    background = ScannerColors.NavyDeep,
    onBackground = ScannerColors.OnSurface,
    surface = ScannerColors.Surface,
    onSurface = ScannerColors.OnSurface,
    surfaceVariant = ScannerColors.SurfaceContainer,
    onSurfaceVariant = ScannerColors.OnSurfaceVariant,
    surfaceContainerLowest = ScannerColors.SurfaceContainerLowest,
    surfaceContainerLow = ScannerColors.SurfaceContainerLow,
    surfaceContainer = ScannerColors.SurfaceContainer,
    surfaceContainerHigh = ScannerColors.SurfaceContainerHigh,
    surfaceContainerHighest = ScannerColors.SurfaceContainerHighest,
    outline = ScannerColors.Outline,
    outlineVariant = ScannerColors.OutlineVariant,
    scrim = ScannerColors.Scrim,
)

/** Dark Liquid Glass Material 3 theme for Scanner. */
@Composable
fun ScannerTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = ScannerDarkColorScheme,
        typography = ScannerTypography,
        shapes = ScannerShapes,
        content = content,
    )
}
