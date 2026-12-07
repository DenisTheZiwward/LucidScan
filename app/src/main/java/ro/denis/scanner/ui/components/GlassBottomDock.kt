package ro.denis.scanner.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ro.denis.scanner.ui.theme.ScannerColors

/** Action item displayed inside [GlassBottomDock]. */
@Immutable
data class GlassDockAction(
    val label: String,
    val icon: ImageVector,
    val selected: Boolean = false,
    val onClick: () -> Unit,
)

/**
 * Floating Liquid Glass bottom dock displaying tool actions evenly (<= 5 items) or horizontally
 * scrollable (> 5 items) so labels remain readable without truncation.
 */
@Composable
fun GlassBottomDock(
    actions: List<GlassDockAction>,
    modifier: Modifier = Modifier,
    applyNavigationBarPadding: Boolean = true,
) {
    val outerModifier = modifier
        .fillMaxWidth()
        .then(if (applyNavigationBarPadding) Modifier.navigationBarsPadding() else Modifier)
        .padding(horizontal = 20.dp, vertical = 14.dp)

    GlassSurface(
        modifier = outerModifier,
        level = GlassLevel.Floating,
        cornerRadius = 28.dp,
    ) {
        val useScrollableRow = actions.size > 5
        val rowModifier = Modifier
            .fillMaxWidth()
            .then(
                if (useScrollableRow) {
                    Modifier.horizontalScroll(rememberScrollState())
                } else {
                    Modifier
                },
            )
            .padding(horizontal = 8.dp, vertical = 10.dp)

        Row(
            modifier = rowModifier,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            actions.forEach { action ->
                DockActionItem(
                    action = action,
                    modifier = if (useScrollableRow) {
                        Modifier.widthIn(min = 66.dp)
                    } else {
                        Modifier.weight(1f)
                    },
                )
            }
        }
    }
}

@Composable
private fun DockActionItem(
    action: GlassDockAction,
    modifier: Modifier = Modifier,
) {
    val (interactionSource, scale) = rememberGlassPressInteraction(enabled = true)
    val tint = if (action.selected) ScannerColors.ElectricCyan else MaterialTheme.colorScheme.onSurface

    Column(
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(18.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Button,
                onClick = action.onClick,
            )
            .padding(vertical = 6.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = action.icon,
            contentDescription = action.label,
            tint = tint,
            modifier = Modifier.size(22.dp),
        )
        Text(
            text = action.label,
            style = MaterialTheme.typography.labelMedium,
            color = tint,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
