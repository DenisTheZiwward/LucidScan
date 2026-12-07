package ro.denis.scanner.ui.editor

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.ui.components.GlassBottomSheet
import ro.denis.scanner.ui.components.GlassButton
import ro.denis.scanner.ui.components.GlassButtonVariant
import ro.denis.scanner.ui.components.GlassToggleRow
import ro.denis.scanner.ui.components.labelResId
import ro.denis.scanner.ui.components.rememberGlassPressInteraction
import ro.denis.scanner.ui.theme.ScannerColors
import ro.denis.scanner.ui.theme.tabularNums

/**
 * Liquid Glass bottom sheet displaying live ~400px OpenCV previews for every filter plus the
 * "Aplică la toate paginile" toggle and subtle background processing progress.
 */
@Composable
fun FiltersBottomSheet(
    visible: Boolean,
    selectedFilter: FilterType,
    previews: Map<FilterType, ImageBitmap>,
    isGeneratingPreviews: Boolean,
    isApplyingFilter: Boolean,
    progressDone: Int,
    progressTotal: Int,
    applyToAllPages: Boolean,
    onSelectFilter: (FilterType) -> Unit,
    onToggleApplyToAll: (Boolean) -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val filterListState = rememberLazyListState()
    GlassBottomSheet(
        visible = visible,
        onDismissRequest = onDismissRequest,
        title = stringResource(R.string.filters_sheet_title),
        headerAction = {
            GlassButton(
                text = stringResource(R.string.filters_done),
                onClick = onDismissRequest,
                variant = GlassButtonVariant.Primary,
            )
        },
        modifier = modifier,
    ) {
        LazyRow(
            state = filterListState,
            contentPadding = PaddingValues(start = 2.dp, end = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    if (filterListState.canScrollForward && size.width > 0f) {
                        val fadeWidth = 28.dp.toPx().coerceAtMost(size.width * 0.25f)
                        drawRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(Color.Transparent, Color.Black),
                                startX = size.width - fadeWidth,
                                endX = size.width,
                            ),
                            topLeft = Offset(size.width - fadeWidth, 0f),
                            size = Size(fadeWidth, size.height),
                            blendMode = BlendMode.DstOut,
                        )
                    }
                },
        ) {
            items(
                items = FilterType.entries,
                key = { it.name },
            ) { filter ->
                FilterPreviewTile(
                    filter = filter,
                    preview = previews[filter],
                    isLoading = isGeneratingPreviews && previews[filter] == null,
                    selected = filter == selectedFilter,
                    onClick = { onSelectFilter(filter) },
                )
            }
        }

        AnimatedVisibility(visible = isApplyingFilter) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val progressText = if (progressTotal > 1) {
                    stringResource(
                        R.string.filters_applying_progress,
                        progressDone,
                        progressTotal,
                    )
                } else {
                    stringResource(R.string.filters_applying_single)
                }
                Text(
                    text = progressText,
                    style = MaterialTheme.typography.labelMedium.tabularNums,
                    color = ScannerColors.ElectricCyan,
                )
                if (progressTotal > 1) {
                    LinearProgressIndicator(
                        progress = {
                            (progressDone.toFloat() / progressTotal.toFloat()).coerceIn(0f, 1f)
                        },
                        color = ScannerColors.ElectricCyan,
                        trackColor = ScannerColors.GlassTint,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                    )
                } else {
                    LinearProgressIndicator(
                        color = ScannerColors.ElectricCyan,
                        trackColor = ScannerColors.GlassTint,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                    )
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(ScannerColors.GlassBorderSubtle),
        )

        GlassToggleRow(
            label = stringResource(R.string.filters_apply_all),
            checked = applyToAllPages,
            onCheckedChange = onToggleApplyToAll,
        )
    }
}

@Composable
private fun FilterPreviewTile(
    filter: FilterType,
    preview: ImageBitmap?,
    isLoading: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val (interactionSource, scale) = rememberGlassPressInteraction(enabled = true)
    val label = stringResource(filter.labelResId())
    val tileShape = remember { RoundedCornerShape(10.dp) }

    Column(
        modifier = Modifier
            .width(92.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.RadioButton,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 68.dp, height = 88.dp)
                .drawBehind {
                    if (selected) {
                        val spread = 8.dp.toPx()
                        val corner = 10.dp.toPx() + spread * 0.4f
                        drawRoundRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    ScannerColors.ElectricCyan.copy(alpha = 0.45f),
                                    Color.Transparent,
                                ),
                                center = center,
                                radius = maxOf(size.width, size.height) * 0.72f,
                            ),
                            topLeft = Offset(-spread, -spread),
                            size = Size(size.width + spread * 2f, size.height + spread * 2f),
                            cornerRadius = CornerRadius(corner, corner),
                        )
                    }
                }
                .clip(tileShape)
                .background(Color(0xFF181E42))
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) ScannerColors.ElectricCyan else ScannerColors.GlassBorder,
                    shape = tileShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            when {
                preview != null -> {
                    Image(
                        bitmap = preview,
                        contentDescription = label,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                }

                isLoading -> {
                    CircularProgressIndicator(
                        color = ScannerColors.ElectricCyan,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }

        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) {
                ScannerColors.ElectricCyan
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center,
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
