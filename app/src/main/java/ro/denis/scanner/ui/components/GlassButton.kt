package ro.denis.scanner.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import ro.denis.scanner.ui.theme.ScannerColors

/** Visual style for [GlassButton]. */
enum class GlassButtonVariant {
    Secondary,
    Primary,
}

/**
 * Shared spring press scale (`0.96f`) + light haptic feedback interaction state.
 */
@Composable
internal fun rememberGlassPressInteraction(
    enabled: Boolean = true,
): Pair<MutableInteractionSource, Float> {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    LaunchedEffect(isPressed) {
        if (isPressed && enabled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
    }

    val scale by animateFloatAsState(
        targetValue = if (isPressed && enabled) 0.96f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "glass_press_scale",
    )
    return interactionSource to scale
}

/**
 * Tactile Liquid Glass action button with `0.96f` spring press feedback and light haptics.
 */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: GlassButtonVariant = GlassButtonVariant.Secondary,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    cornerRadius: Dp = 24.dp,
) {
    val (interactionSource, scale) = rememberGlassPressInteraction(enabled)
    val contentAlpha = if (enabled) 1f else 0.45f

    val interactiveModifier = modifier
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .alpha(contentAlpha)

    when (variant) {
        GlassButtonVariant.Secondary -> {
            GlassSurface(
                modifier = interactiveModifier
                    .defaultMinSize(minHeight = 48.dp)
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = enabled,
                        role = Role.Button,
                        onClick = onClick,
                    ),
                cornerRadius = cornerRadius,
                level = GlassLevel.Dialog,
                tintColor = Color(0x1AFFFFFF),
                contentColor = MaterialTheme.colorScheme.onSurface,
            ) {
                GlassButtonContent(
                    text = text,
                    icon = icon,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp, vertical = 12.dp),
                )
            }
        }

        GlassButtonVariant.Primary -> {
            val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
            Box(
                modifier = interactiveModifier
                    .defaultMinSize(minHeight = 48.dp)
                    .drawBehind {
                        if (enabled) {
                            val glowSpread = 10.dp.toPx()
                            val cornerPx = cornerRadius.toPx() + glowSpread * 0.5f
                            drawRoundRect(
                                brush = Brush.radialGradient(
                                    colors = listOf(
                                        ScannerColors.ElectricCyan.copy(alpha = 0.36f),
                                        Color.Transparent,
                                    ),
                                    center = center,
                                    radius = maxOf(size.width, size.height) * 0.72f,
                                ),
                                topLeft = Offset(-glowSpread, -glowSpread),
                                size = Size(size.width + glowSpread * 2f, size.height + glowSpread * 2f),
                                cornerRadius = CornerRadius(cornerPx, cornerPx),
                            )
                        }
                    }
                    .clip(shape)
                    .background(ScannerColors.ElectricCyan)
                    .drawWithContent {
                        drawContent()
                        val strokePx = 1.dp.toPx()
                        val cornerPx = (cornerRadius.toPx() - strokePx * 0.5f).coerceAtLeast(0f)
                        drawRoundRect(
                            brush = Brush.verticalGradient(
                                colorStops = arrayOf(
                                    0.0f to Color.White.copy(alpha = 0.45f),
                                    0.35f to Color.Transparent,
                                ),
                            ),
                            topLeft = Offset(strokePx * 0.5f, strokePx * 0.5f),
                            size = Size(
                                (size.width - strokePx).coerceAtLeast(0f),
                                (size.height - strokePx).coerceAtLeast(0f),
                            ),
                            cornerRadius = CornerRadius(cornerPx, cornerPx),
                            style = Stroke(width = strokePx),
                        )
                    }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = null,
                        enabled = enabled,
                        role = Role.Button,
                        onClick = onClick,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                CompositionLocalProvider(LocalContentColor provides ScannerColors.OnElectricCyan) {
                    GlassButtonContent(
                        text = text,
                        icon = icon,
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun GlassButtonContent(
    text: String,
    icon: ImageVector?,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
        )
    }
}

/**
 * Circular Liquid Glass icon button with spring press and haptic feedback.
 */
@Composable
fun GlassIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    tint: Color = MaterialTheme.colorScheme.onSurface,
    size: Dp = 44.dp,
    enabled: Boolean = true,
) {
    val (interactionSource, scale) = rememberGlassPressInteraction(enabled)
    GlassSurface(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                enabled = enabled,
                role = Role.Button,
                onClick = onClick,
            ),
        cornerRadius = size / 2,
        contentColor = tint,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier
                .align(Alignment.Center)
                .size(20.dp),
        )
    }
}
