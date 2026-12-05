package ro.denis.scanner.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import ro.denis.scanner.ui.theme.ScannerColors

/**
 * Large floating Liquid Glass action pill with an ambient electric cyan glow.
 */
@Composable
fun GlassFab(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val (interactionSource, scale) = rememberGlassPressInteraction(enabled = true)
    val cornerRadius = 28.dp

    GlassSurface(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .drawBehind {
                val glowSpread = 16.dp.toPx()
                val glowCorner = cornerRadius.toPx() + glowSpread * 0.5f
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.0f to ScannerColors.ElectricCyan.copy(alpha = 0.42f),
                            0.55f to ScannerColors.ElectricCyan.copy(alpha = 0.16f),
                            1.0f to Color.Transparent,
                        ),
                        center = center,
                        radius = maxOf(size.width, size.height) * 0.78f,
                    ),
                    topLeft = Offset(-glowSpread, -glowSpread),
                    size = Size(size.width + glowSpread * 2f, size.height + glowSpread * 2f),
                    cornerRadius = CornerRadius(glowCorner, glowCorner),
                )
            }
            .defaultMinSize(minHeight = 58.dp)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = onClick,
            ),
        cornerRadius = cornerRadius,
        topHighlightAlpha = 0.35f,
    ) {
        Row(
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 32.dp, vertical = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ScannerColors.ElectricCyan,
                modifier = Modifier.size(24.dp),
            )
            Text(
                text = text,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
        }
    }
}
