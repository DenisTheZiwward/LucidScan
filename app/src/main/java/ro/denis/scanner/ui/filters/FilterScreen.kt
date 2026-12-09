package ro.denis.scanner.ui.filters

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compare
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.hazeSource
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.ui.components.GlassBottomSheet
import ro.denis.scanner.ui.components.GlassButton
import ro.denis.scanner.ui.components.GlassButtonVariant
import ro.denis.scanner.ui.components.GlassIconButton
import ro.denis.scanner.ui.components.GlassLevel
import ro.denis.scanner.ui.components.GlassSegmentedControl
import ro.denis.scanner.ui.components.GlassSurface
import ro.denis.scanner.ui.components.LiquidGlassContainer
import ro.denis.scanner.ui.components.labelResId
import ro.denis.scanner.ui.theme.ScannerColors
import ro.denis.scanner.ui.theme.tabularNums
import kotlin.math.roundToInt

/** Route composable connecting [FilterViewModel] to the full-height [FilterScreen]. */
@Composable
fun FilterRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: FilterViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is FilterEvent.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(resources.getString(event.messageResId))
                }

                FilterEvent.NavigateBack -> onBack()
            }
        }
    }

    FilterScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onCancel = onBack,
        onPreviousPage = viewModel::onPreviousPage,
        onNextPage = viewModel::onNextPage,
        onSelectFilter = viewModel::onSelectFilter,
        onIntensityChanged = viewModel::onIntensityChanged,
        onSelectScope = viewModel::onSelectScope,
        onToggleCustomPage = viewModel::onToggleCustomPage,
        onDismissPagePicker = viewModel::onDismissPagePicker,
        onApply = viewModel::onApplyFilter,
        modifier = modifier,
    )
}

/**
 * Full-height Liquid Glass filter studio featuring a 1200px live page preview, press-and-hold
 * original comparison, page navigator, apply scope selector (`Pagină / Toate / Pagini…`),
 * horizontal thumbnail strip, and intensity slider.
 */
@Composable
fun FilterScreen(
    uiState: FilterUiState,
    snackbarHostState: SnackbarHostState,
    onCancel: () -> Unit,
    onPreviousPage: () -> Unit,
    onNextPage: () -> Unit,
    onSelectFilter: (FilterType) -> Unit,
    onIntensityChanged: (Int) -> Unit,
    onSelectScope: (FilterApplyScope) -> Unit,
    onToggleCustomPage: (Long) -> Unit,
    onDismissPagePicker: () -> Unit,
    onApply: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var isComparingOriginal by remember { mutableStateOf(false) }
    val filterRowState = rememberLazyListState()
    val scopeOptions = listOf(
        FilterApplyScope.PAGE to stringResource(R.string.filters_scope_page),
        FilterApplyScope.ALL to stringResource(R.string.filters_scope_all),
        FilterApplyScope.CUSTOM to stringResource(R.string.filters_scope_custom),
    )

    LiquidGlassContainer(modifier = modifier.fillMaxSize()) { hazeState ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                // Top bar: X cancel, page navigator 1/N, press-and-hold Compară, check Apply
                GlassSurface(
                    level = GlassLevel.Floating,
                    cornerRadius = 24.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        GlassIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_cancel),
                            onClick = { if (!uiState.isApplying) onCancel() },
                            size = 38.dp,
                        )

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            GlassIconButton(
                                icon = Icons.AutoMirrored.Rounded.KeyboardArrowLeft,
                                contentDescription = "",
                                onClick = onPreviousPage,
                                enabled = uiState.currentPageIndex > 0 && !uiState.isApplying,
                                size = 34.dp,
                            )
                            Text(
                                text = if (uiState.pages.isEmpty()) {
                                    "0 / 0"
                                } else {
                                    "${uiState.currentPageIndex + 1} / ${uiState.pages.size}"
                                },
                                style = MaterialTheme.typography.titleMedium.tabularNums,
                                color = MaterialTheme.colorScheme.onSurface,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.weight(1f),
                            )
                            GlassIconButton(
                                icon = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = "",
                                onClick = onNextPage,
                                enabled = uiState.currentPageIndex < uiState.pages.lastIndex && !uiState.isApplying,
                                size = 34.dp,
                            )
                        }

                        // Press-and-hold Compară pill
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(
                                    if (isComparingOriginal) {
                                        ScannerColors.ElectricCyan.copy(alpha = 0.28f)
                                    } else {
                                        ScannerColors.GlassTint
                                    },
                                )
                                .border(
                                    width = 1.dp,
                                    color = if (isComparingOriginal) {
                                        ScannerColors.ElectricCyan
                                    } else {
                                        ScannerColors.GlassBorderSubtle
                                    },
                                    shape = RoundedCornerShape(16.dp),
                                )
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            isComparingOriginal = true
                                            tryAwaitRelease()
                                            isComparingOriginal = false
                                        },
                                    )
                                }
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Compare,
                                contentDescription = null,
                                tint = if (isComparingOriginal) {
                                    ScannerColors.ElectricCyan
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = stringResource(R.string.filters_compare),
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isComparingOriginal) {
                                    ScannerColors.ElectricCyan
                                } else {
                                    MaterialTheme.colorScheme.onSurface
                                },
                            )
                        }

                        GlassIconButton(
                            icon = Icons.Rounded.Check,
                            contentDescription = stringResource(R.string.filters_apply),
                            onClick = onApply,
                            enabled = !uiState.isApplying && uiState.pages.isNotEmpty(),
                            size = 38.dp,
                            tint = ScannerColors.ElectricCyan,
                        )
                    }
                }

                // Large centered preview
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .hazeSource(state = hazeState, zIndex = 1f)
                        .padding(horizontal = 20.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    val displayedBitmap = if (isComparingOriginal) {
                        uiState.originalPreview
                    } else {
                        uiState.filteredPreview ?: uiState.originalPreview
                    }
                    val pageRotation = uiState.currentPage?.rotation?.toFloat() ?: 0f

                    if (uiState.isLoading || displayedBitmap == null) {
                        CircularProgressIndicator(
                            color = ScannerColors.ElectricCyan,
                            modifier = Modifier.size(34.dp),
                        )
                    } else {
                        Image(
                            bitmap = displayedBitmap,
                            contentDescription = stringResource(R.string.filters_screen_title),
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(14.dp))
                                .graphicsLayer {
                                    rotationZ = pageRotation
                                },
                        )

                        if (uiState.isGeneratingPreview && !isComparingOriginal) {
                            CircularProgressIndicator(
                                color = ScannerColors.ElectricCyan,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(12.dp)
                                    .size(22.dp),
                            )
                        }
                    }
                }

                // Bottom dark glass control dock
                GlassSurface(
                    level = GlassLevel.Sheet,
                    cornerRadius = 26.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        // Scope selector: Pagină / Toate / Pagini…
                        GlassSegmentedControl(
                            options = scopeOptions.map { it.second },
                            selectedIndex = scopeOptions.indexOfFirst { it.first == uiState.scope }
                                .coerceAtLeast(0),
                            onOptionSelected = { index ->
                                onSelectScope(scopeOptions[index].first)
                            },
                        )

                        // Filter thumbnails horizontal strip
                        LazyRow(
                            state = filterRowState,
                            contentPadding = PaddingValues(start = 2.dp, end = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                .drawWithContent {
                                    drawContent()
                                    if (filterRowState.canScrollForward && size.width > 0f) {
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
                                FilterThumbTile(
                                    filter = filter,
                                    preview = uiState.thumbnails[filter],
                                    isLoading = uiState.isGeneratingThumbnails && uiState.thumbnails[filter] == null,
                                    selected = filter == uiState.selectedFilter,
                                    onClick = { onSelectFilter(filter) },
                                )
                            }
                        }

                        // Intensity slider (0-100, shown for non-Original filters)
                        AnimatedVisibility(visible = uiState.selectedFilter != FilterType.ORIGINAL) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.filters_intensity),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Text(
                                        text = "${uiState.intensity}%",
                                        style = MaterialTheme.typography.labelMedium.tabularNums,
                                        color = ScannerColors.ElectricCyan,
                                    )
                                }
                                Slider(
                                    value = uiState.intensity.toFloat(),
                                    onValueChange = { value ->
                                        onIntensityChanged(value.roundToInt())
                                    },
                                    valueRange = 0f..100f,
                                    enabled = !uiState.isApplying,
                                    colors = SliderDefaults.colors(
                                        thumbColor = ScannerColors.ElectricCyan,
                                        activeTrackColor = ScannerColors.ElectricCyan,
                                        inactiveTrackColor = ScannerColors.GlassTintElevated,
                                    ),
                                )
                            }
                        }

                        // Background progress bar when applying
                        AnimatedVisibility(visible = uiState.isApplying) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                val safeTotal = uiState.progressTotal.coerceAtLeast(1)
                                Text(
                                    text = if (safeTotal > 1) {
                                        stringResource(
                                            R.string.filters_applying_progress,
                                            uiState.progressDone,
                                            safeTotal,
                                        )
                                    } else {
                                        stringResource(R.string.filters_applying_single)
                                    },
                                    style = MaterialTheme.typography.labelMedium.tabularNums,
                                    color = ScannerColors.ElectricCyan,
                                )
                                LinearProgressIndicator(
                                    progress = {
                                        (uiState.progressDone.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
                                    },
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
                }
            }

            // Multi-page picker dialog for "Pagini…" scope
            GlassBottomSheet(
                visible = uiState.showPagePickerDialog,
                onDismissRequest = onDismissPagePicker,
                level = GlassLevel.Dialog,
                title = stringResource(R.string.filters_pick_pages_title),
            ) {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(260.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    itemsIndexed(
                        items = uiState.pages,
                        key = { _, page -> page.id },
                    ) { index, page ->
                        val checked = page.id in uiState.customSelectedPageIds
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .background(
                                    if (checked) {
                                        ScannerColors.ElectricCyan.copy(alpha = 0.16f)
                                    } else {
                                        ScannerColors.GlassTint
                                    },
                                )
                                .clickable { onToggleCustomPage(page.id) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.editor_page_cd,
                                    index + 1,
                                    uiState.pages.size,
                                ),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Checkbox(
                                checked = checked,
                                onCheckedChange = { onToggleCustomPage(page.id) },
                                colors = CheckboxDefaults.colors(
                                    checkedColor = ScannerColors.ElectricCyan,
                                    checkmarkColor = ScannerColors.OnElectricCyan,
                                ),
                            )
                        }
                    }
                }
                GlassButton(
                    text = stringResource(R.string.filters_done),
                    onClick = onDismissPagePicker,
                    variant = GlassButtonVariant.Primary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
            ) { data ->
                GlassSurface(cornerRadius = 20.dp) {
                    Text(
                        text = data.visuals.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FilterThumbTile(
    filter: FilterType,
    preview: ImageBitmap?,
    isLoading: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val interactionSource = remember { MutableInteractionSource() }
    val label = stringResource(filter.labelResId())
    val tileShape = remember { RoundedCornerShape(10.dp) }

    Column(
        modifier = Modifier
            .width(78.dp)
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
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(width = 60.dp, height = 78.dp)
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
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }

        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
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
