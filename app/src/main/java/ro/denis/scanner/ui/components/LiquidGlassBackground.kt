package ro.denis.scanner.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import ro.denis.scanner.ui.theme.ScannerColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Provides the active [HazeState] so nested [GlassSurface] components blur live content behind them. */
val LocalGlassHazeState = compositionLocalOf<HazeState?> { null }

private const val BLOB_CYCLE_DURATION_MS = 20_000
private const val TWO_PI = (2.0 * PI).toFloat()

/**
 * Animated deep navy-to-violet atmospheric backdrop with three slowly drifting blurred color blobs.
 *
 * The animation phase is read exclusively inside the [Canvas] draw lambda so frames run at 120 Hz
 * without triggering recomposition.
 */
@Composable
fun LiquidGlassBackground(
    modifier: Modifier = Modifier,
) {
    val transition = rememberInfiniteTransition(label = "liquid_glass_backdrop")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = TWO_PI,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = BLOB_CYCLE_DURATION_MS, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "blob_phase",
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val width = size.width
        val height = size.height
        val minDim = minOf(width, height)

        // Deep navy -> indigo -> violet diagonal gradient
        drawRect(
            brush = Brush.linearGradient(
                colors = listOf(
                    ScannerColors.NavyDeep,
                    ScannerColors.IndigoMid,
                    ScannerColors.VioletDeep,
                ),
                start = Offset.Zero,
                end = Offset(width, height),
            ),
        )

        // Blob 1: Top-right electric cyan glow
        val cyanCenter = Offset(
            x = width * 0.84f + cos(phase) * width * 0.10f,
            y = height * 0.14f + sin(phase) * height * 0.08f,
        )
        val cyanRadius = minDim * 0.72f
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to ScannerColors.BlobCyan.copy(alpha = 0.24f),
                    0.5f to ScannerColors.BlobCyan.copy(alpha = 0.09f),
                    1.0f to Color.Transparent,
                ),
                center = cyanCenter,
                radius = cyanRadius,
            ),
            radius = cyanRadius,
            center = cyanCenter,
        )

        // Blob 2: Mid-left twilight violet glow
        val violetCenter = Offset(
            x = width * 0.12f + sin(phase + 1.2f) * width * 0.12f,
            y = height * 0.46f + cos(phase + 0.7f) * height * 0.10f,
        )
        val violetRadius = minDim * 0.86f
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to ScannerColors.BlobViolet.copy(alpha = 0.38f),
                    0.5f to ScannerColors.BlobViolet.copy(alpha = 0.15f),
                    1.0f to Color.Transparent,
                ),
                center = violetCenter,
                radius = violetRadius,
            ),
            radius = violetRadius,
            center = violetCenter,
        )

        // Blob 3: Bottom-right deep indigo glow
        val indigoCenter = Offset(
            x = width * 0.74f + cos(phase + 2.4f) * width * 0.11f,
            y = height * 0.86f - sin(phase + 1.8f) * height * 0.09f,
        )
        val indigoRadius = minDim * 0.78f
        drawCircle(
            brush = Brush.radialGradient(
                colorStops = arrayOf(
                    0.0f to ScannerColors.BlobIndigo.copy(alpha = 0.36f),
                    0.5f to ScannerColors.BlobIndigo.copy(alpha = 0.14f),
                    1.0f to Color.Transparent,
                ),
                center = indigoCenter,
                radius = indigoRadius,
            ),
            radius = indigoRadius,
            center = indigoCenter,
        )
    }
}

/**
 * Full-screen container that hosts [LiquidGlassBackground] as a Haze source and exposes its
 * [HazeState] via [LocalGlassHazeState] and the [content] lambda parameter.
 */
@Composable
fun LiquidGlassContainer(
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.(HazeState) -> Unit,
) {
    val hazeState = rememberHazeState()
    CompositionLocalProvider(LocalGlassHazeState provides hazeState) {
        Box(modifier = modifier.fillMaxSize()) {
            LiquidGlassBackground(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(state = hazeState, zIndex = 0f),
            )
            content(hazeState)
        }
    }
}
