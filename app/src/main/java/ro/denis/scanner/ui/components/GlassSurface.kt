package ro.denis.scanner.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.blur.HazeBlurStyle
import dev.chrisbanes.haze.blur.HazeColorEffect
import dev.chrisbanes.haze.blur.hazeBlur
import ro.denis.scanner.ui.theme.ScannerColors

/**
 * Core Liquid Glass container surface.
 *
 * Uses Haze backdrop blur behind the surface, an AGSL [RuntimeShader] edge refraction pass on
 * API 33+, Haze blur or translucent fallback below API 33, a ~10% white tint, a 1dp 20% white
 * border, and a crisp top-edge specular highlight.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    blurRadius: Dp = 24.dp,
    tintColor: Color = ScannerColors.GlassTint,
    borderColor: Color = ScannerColors.GlassBorder,
    borderWidth: Dp = 1.dp,
    topHighlightAlpha: Float = 0.30f,
    hazeState: HazeState? = LocalGlassHazeState.current,
    refractionEnabled: Boolean = true,
    contentColor: Color = MaterialTheme.colorScheme.onSurface,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val blurStyle = remember(blurRadius) {
        HazeBlurStyle {
            blurRadius(blurRadius)
            noiseFactor(0f)
            backgroundColor(ScannerColors.NavyDeep)
            fallbackColorEffect(HazeColorEffect.tint(ScannerColors.GlassFallbackSurface))
        }
    }

    Box(
        modifier = modifier
            .clip(shape)
            .drawWithContent {
                drawContent()

                val strokePx = borderWidth.toPx()
                val halfStroke = strokePx * 0.5f
                val maxCorner = minOf(size.width, size.height) * 0.5f
                val cornerPx = cornerRadius.toPx().coerceAtMost(maxCorner)
                val insetCorner = (cornerPx - halfStroke).coerceAtLeast(0f)
                val topLeft = Offset(halfStroke, halfStroke)
                val strokeSize = Size(
                    width = (size.width - strokePx).coerceAtLeast(0f),
                    height = (size.height - strokePx).coerceAtLeast(0f),
                )

                // 1dp perimeter border (default white 20%)
                if (borderColor.alpha > 0f && strokePx > 0f) {
                    drawRoundRect(
                        color = borderColor,
                        topLeft = topLeft,
                        size = strokeSize,
                        cornerRadius = CornerRadius(insetCorner, insetCorner),
                        style = Stroke(width = strokePx),
                    )
                }

                // Specular top-edge highlight fading cleanly down the upper edge
                if (topHighlightAlpha > 0f && size.height > 2f) {
                    val highlightStroke = 1.25.dp.toPx()
                    val halfHighlight = highlightStroke * 0.5f
                    val highlightCorner = (cornerPx - halfHighlight).coerceAtLeast(0f)
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to Color.White.copy(alpha = topHighlightAlpha),
                                0.28f to Color.White.copy(alpha = topHighlightAlpha * 0.20f),
                                0.45f to Color.Transparent,
                            ),
                            startY = 0f,
                            endY = size.height,
                        ),
                        topLeft = Offset(halfHighlight, halfHighlight),
                        size = Size(
                            width = (size.width - highlightStroke).coerceAtLeast(0f),
                            height = (size.height - highlightStroke).coerceAtLeast(0f),
                        ),
                        cornerRadius = CornerRadius(highlightCorner, highlightCorner),
                        style = Stroke(width = highlightStroke),
                    )
                }
            },
    ) {
        // Backdrop blur + optional API 33+ edge refraction confined to the backdrop layer
        val backdropModifier = if (hazeState != null) {
            Modifier
                .matchParentSize()
                .liquidGlassRefraction(
                    cornerRadius = cornerRadius,
                    enabled = refractionEnabled,
                )
                .hazeBlur(
                    input = HazeInput.Sources(hazeState),
                    style = blurStyle,
                )
        } else {
            Modifier
                .matchParentSize()
                .background(ScannerColors.GlassFallbackSurface)
        }

        Box(modifier = backdropModifier)
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(tintColor),
        )

        CompositionLocalProvider(LocalContentColor provides contentColor) {
            content()
        }
    }
}
