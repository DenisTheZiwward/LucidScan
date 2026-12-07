package ro.denis.scanner.ui.gallery

import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState
import ro.denis.scanner.R
import ro.denis.scanner.ui.components.GlassBottomDock
import ro.denis.scanner.ui.components.GlassBottomSheet
import ro.denis.scanner.ui.components.GlassButton
import ro.denis.scanner.ui.components.GlassButtonVariant
import ro.denis.scanner.ui.components.GlassDockAction
import ro.denis.scanner.ui.components.GlassFab
import ro.denis.scanner.ui.components.GlassIconButton
import ro.denis.scanner.ui.components.GlassSegmentedControl
import ro.denis.scanner.ui.components.GlassSurface
import ro.denis.scanner.ui.components.GlassTextField
import ro.denis.scanner.ui.components.GlassToggleRow
import ro.denis.scanner.ui.components.GlassTopBar
import ro.denis.scanner.ui.components.LiquidGlassContainer
import ro.denis.scanner.ui.theme.ScannerColors
import ro.denis.scanner.ui.theme.tabularNums

/**
 * Debug-only showcase of every Liquid Glass design system component over the animated backdrop.
 */
@Composable
fun ComponentGalleryScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var searchQuery by remember { mutableStateOf("") }
    val defaultFileName = stringResource(R.string.gallery_filename_default)
    var fileName by remember(defaultFileName) { mutableStateOf(defaultFileName) }
    var pageSizeIndex by remember { mutableIntStateOf(0) }
    var qualityIndex by remember { mutableIntStateOf(1) }
    var applyAllPages by remember { mutableStateOf(true) }
    var searchableOcr by remember { mutableStateOf(true) }
    var selectedDockIndex by remember { mutableIntStateOf(0) }
    var sheetVisible by remember { mutableStateOf(false) }

    val backLabel = stringResource(R.string.gallery_back)
    val exportLabel = stringResource(R.string.gallery_export)
    val scanLabel = stringResource(R.string.gallery_scan_fab)
    val shareLabel = stringResource(R.string.gallery_btn_secondary)
    val renameLabel = stringResource(R.string.gallery_icon_edit)
    val saveLabel = stringResource(R.string.gallery_sheet_save)
    val dockLabels = listOf(
        stringResource(R.string.gallery_dock_filters),
        stringResource(R.string.gallery_dock_rotate),
        stringResource(R.string.gallery_dock_crop),
        stringResource(R.string.gallery_dock_delete),
        stringResource(R.string.gallery_dock_reorder),
    )
    var lastAction by remember { mutableStateOf(dockLabels.first()) }

    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LiquidGlassContainer(modifier = modifier.fillMaxSize()) { hazeState ->
        Box(modifier = Modifier.fillMaxSize()) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(state = hazeState, zIndex = 1f),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = statusBarTop + 96.dp,
                    bottom = navBarBottom + 196.dp,
                ),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                // Active rendering mode pill + feedback status
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val modeLabel = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            stringResource(R.string.gallery_renderer_agsl)
                        } else {
                            stringResource(R.string.gallery_renderer_fallback)
                        }
                        GlassSurface(cornerRadius = 24.dp) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = modeLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ScannerColors.ElectricCyan,
                                )
                                Text(
                                    text = stringResource(R.string.gallery_last_action, lastAction),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }

                // Live blur & edge refraction demo card
                item {
                    GallerySection(title = stringResource(R.string.gallery_section_blur)) {
                        BlurRefractionDemoCard(
                            title = stringResource(R.string.gallery_blur_demo_title),
                            meta = stringResource(R.string.gallery_blur_demo_meta),
                            badge = stringResource(R.string.gallery_blur_badge),
                        )
                    }
                }

                // Typography scale
                item {
                    GallerySection(title = stringResource(R.string.gallery_section_typography)) {
                        GlassSurface(cornerRadius = 24.dp) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.gallery_typo_display),
                                    style = MaterialTheme.typography.displayMedium,
                                )
                                Text(
                                    text = stringResource(R.string.gallery_typo_headline),
                                    style = MaterialTheme.typography.headlineLarge,
                                )
                                Text(
                                    text = stringResource(R.string.gallery_typo_title),
                                    style = MaterialTheme.typography.titleLarge,
                                )
                                Text(
                                    text = stringResource(R.string.gallery_typo_body),
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                Text(
                                    text = stringResource(R.string.gallery_typo_tabular),
                                    style = MaterialTheme.typography.labelLarge.tabularNums,
                                    color = ScannerColors.ElectricCyan,
                                )
                            }
                        }
                    }
                }

                // GlassSurface variants (24dp and 28dp)
                item {
                    GallerySection(title = stringResource(R.string.gallery_section_surfaces)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            GlassSurface(
                                modifier = Modifier.weight(1f),
                                cornerRadius = 24.dp,
                            ) {
                                Text(
                                    text = stringResource(R.string.gallery_surface_24),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                            GlassSurface(
                                modifier = Modifier.weight(1f),
                                cornerRadius = 28.dp,
                                tintColor = ScannerColors.GlassTintElevated,
                            ) {
                                Text(
                                    text = stringResource(R.string.gallery_surface_28),
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(16.dp),
                                )
                            }
                        }
                    }
                }

                // GlassButton + GlassIconButton
                item {
                    GallerySection(title = stringResource(R.string.gallery_section_buttons)) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                GlassButton(
                                    text = stringResource(R.string.gallery_btn_primary),
                                    onClick = { sheetVisible = true },
                                    variant = GlassButtonVariant.Primary,
                                    modifier = Modifier.weight(1f),
                                )
                                GlassButton(
                                    text = shareLabel,
                                    onClick = { lastAction = shareLabel },
                                    variant = GlassButtonVariant.Secondary,
                                    icon = Icons.Rounded.Share,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                GlassButton(
                                    text = stringResource(R.string.gallery_btn_icon_text),
                                    onClick = { sheetVisible = true },
                                    icon = Icons.Rounded.Layers,
                                    modifier = Modifier.weight(1f),
                                )
                                GlassButton(
                                    text = stringResource(R.string.gallery_btn_disabled),
                                    onClick = {},
                                    enabled = false,
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                GlassIconButton(
                                    icon = Icons.AutoMirrored.Rounded.RotateRight,
                                    contentDescription = stringResource(R.string.gallery_icon_rotate),
                                    onClick = { lastAction = dockLabels[1] },
                                )
                                GlassIconButton(
                                    icon = Icons.Rounded.Crop,
                                    contentDescription = stringResource(R.string.gallery_icon_crop),
                                    onClick = { lastAction = dockLabels[2] },
                                )
                                GlassIconButton(
                                    icon = Icons.Rounded.Edit,
                                    contentDescription = renameLabel,
                                    onClick = { lastAction = renameLabel },
                                )
                                GlassIconButton(
                                    icon = Icons.Rounded.DeleteOutline,
                                    contentDescription = stringResource(R.string.gallery_icon_delete),
                                    tint = MaterialTheme.colorScheme.error,
                                    onClick = { lastAction = dockLabels[3] },
                                )
                            }
                        }
                    }
                }

                // GlassTextField
                item {
                    GallerySection(title = stringResource(R.string.gallery_section_inputs)) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            GlassTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = stringResource(R.string.gallery_search_placeholder),
                                leadingIcon = Icons.Rounded.Search,
                            )
                            GlassTextField(
                                value = fileName,
                                onValueChange = { fileName = it },
                                label = stringResource(R.string.gallery_filename_label),
                                trailingText = stringResource(R.string.gallery_filename_suffix),
                            )
                        }
                    }
                }

                // GlassSegmentedControl
                item {
                    val pageSizes = listOf(
                        stringResource(R.string.gallery_seg_original),
                        stringResource(R.string.gallery_seg_a4),
                        stringResource(R.string.gallery_seg_letter),
                    )
                    val qualities = listOf(
                        stringResource(R.string.gallery_quality_small),
                        stringResource(R.string.gallery_quality_medium),
                        stringResource(R.string.gallery_quality_large),
                    )
                    val sizeEstimates = listOf(
                        stringResource(R.string.gallery_quality_size_small),
                        stringResource(R.string.gallery_quality_size_medium),
                        stringResource(R.string.gallery_quality_size_large),
                    )
                    GallerySection(title = stringResource(R.string.gallery_section_segments)) {
                        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            GlassSegmentedControl(
                                options = pageSizes,
                                selectedIndex = pageSizeIndex,
                                onOptionSelected = {
                                    pageSizeIndex = it
                                    lastAction = pageSizes[it]
                                },
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                Text(
                                    text = sizeEstimates[qualityIndex],
                                    style = MaterialTheme.typography.labelMedium.tabularNums,
                                    color = ScannerColors.ElectricCyan,
                                )
                            }
                            GlassSegmentedControl(
                                options = qualities,
                                selectedIndex = qualityIndex,
                                onOptionSelected = {
                                    qualityIndex = it
                                    lastAction = qualities[it]
                                },
                            )
                        }
                    }
                }

                // GlassToggleRow
                item {
                    GallerySection(title = stringResource(R.string.gallery_section_toggles)) {
                        GlassSurface(cornerRadius = 24.dp) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 20.dp, vertical = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                GlassToggleRow(
                                    label = stringResource(R.string.gallery_toggle_apply_all),
                                    description = stringResource(R.string.gallery_toggle_apply_all_desc),
                                    checked = applyAllPages,
                                    onCheckedChange = { applyAllPages = it },
                                )
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(1.dp)
                                        .background(ScannerColors.GlassBorderSubtle),
                                )
                                GlassToggleRow(
                                    label = stringResource(R.string.gallery_toggle_ocr),
                                    description = stringResource(R.string.gallery_toggle_ocr_desc),
                                    checked = searchableOcr,
                                    onCheckedChange = { searchableOcr = it },
                                )
                            }
                        }
                    }
                }
            }

            // Floating GlassTopBar
            GlassTopBar(
                title = stringResource(R.string.gallery_title),
                modifier = Modifier.align(Alignment.TopCenter),
                navigationIcon = {
                    GlassIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = backLabel,
                        onClick = onBack,
                        size = 40.dp,
                    )
                },
                actions = {
                    GlassButton(
                        text = exportLabel,
                        onClick = { sheetVisible = true },
                        variant = GlassButtonVariant.Primary,
                    )
                },
            )

            // Floating GlassFab + GlassBottomDock stacked cleanly at the bottom
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                GlassFab(
                    text = scanLabel,
                    icon = Icons.Rounded.DocumentScanner,
                    onClick = { lastAction = scanLabel },
                    modifier = Modifier.padding(bottom = 12.dp),
                )

                GlassBottomDock(
                    actions = listOf(
                        GlassDockAction(
                            label = dockLabels[0],
                            icon = Icons.Rounded.Tune,
                            selected = selectedDockIndex == 0,
                            onClick = {
                                selectedDockIndex = 0
                                lastAction = dockLabels[0]
                            },
                        ),
                        GlassDockAction(
                            label = dockLabels[1],
                            icon = Icons.AutoMirrored.Rounded.RotateRight,
                            selected = selectedDockIndex == 1,
                            onClick = {
                                selectedDockIndex = 1
                                lastAction = dockLabels[1]
                            },
                        ),
                        GlassDockAction(
                            label = dockLabels[2],
                            icon = Icons.Rounded.Crop,
                            selected = selectedDockIndex == 2,
                            onClick = {
                                selectedDockIndex = 2
                                lastAction = dockLabels[2]
                            },
                        ),
                        GlassDockAction(
                            label = dockLabels[3],
                            icon = Icons.Rounded.DeleteOutline,
                            selected = selectedDockIndex == 3,
                            onClick = {
                                selectedDockIndex = 3
                                lastAction = dockLabels[3]
                            },
                        ),
                        GlassDockAction(
                            label = dockLabels[4],
                            icon = Icons.Rounded.GridView,
                            selected = selectedDockIndex == 4,
                            onClick = {
                                selectedDockIndex = 4
                                lastAction = dockLabels[4]
                            },
                        ),
                    ),
                    applyNavigationBarPadding = false,
                    modifier = Modifier.navigationBarsPadding(),
                )
            }

            // In-window GlassBottomSheet overlay blurring the gallery behind it
            val sheetPageSizes = listOf(
                stringResource(R.string.gallery_seg_original),
                stringResource(R.string.gallery_seg_a4),
                stringResource(R.string.gallery_seg_letter),
            )
            GlassBottomSheet(
                visible = sheetVisible,
                onDismissRequest = { sheetVisible = false },
                title = stringResource(R.string.gallery_sheet_title),
                headerAction = {
                    GlassButton(
                        text = stringResource(R.string.gallery_sheet_done),
                        onClick = { sheetVisible = false },
                        variant = GlassButtonVariant.Primary,
                    )
                },
            ) {
                GlassTextField(
                    value = fileName,
                    onValueChange = { fileName = it },
                    label = stringResource(R.string.gallery_filename_label),
                    trailingText = stringResource(R.string.gallery_filename_suffix),
                )
                GlassSegmentedControl(
                    options = sheetPageSizes,
                    selectedIndex = pageSizeIndex,
                    onOptionSelected = { pageSizeIndex = it },
                )
                GlassToggleRow(
                    label = stringResource(R.string.gallery_toggle_ocr),
                    checked = searchableOcr,
                    onCheckedChange = { searchableOcr = it },
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassButton(
                        text = saveLabel,
                        onClick = {
                            lastAction = saveLabel
                            sheetVisible = false
                        },
                        variant = GlassButtonVariant.Primary,
                        modifier = Modifier.weight(1f),
                    )
                    GlassButton(
                        text = stringResource(R.string.gallery_sheet_share),
                        onClick = {
                            lastAction = shareLabel
                            sheetVisible = false
                        },
                        variant = GlassButtonVariant.Secondary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}

@Composable
private fun GallerySection(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        content()
    }
}

/**
 * High-contrast synthetic document preview card with an overlapping [GlassSurface] pill so
 * backdrop blur and API 33+ edge refraction are immediately visible even before scrolling.
 */
@Composable
private fun BlurRefractionDemoCard(
    title: String,
    meta: String,
    badge: String,
) {
    val cardHazeState = rememberHazeState()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(176.dp)
            .clip(RoundedCornerShape(24.dp)),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = cardHazeState),
        ) {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF00E5FF),
                        Color(0xFF6D28D9),
                        Color(0xFF1D4ED8),
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height),
                ),
            )
            // Crisp mock document sheet in the center-left
            val docW = size.width * 0.44f
            val docH = size.height * 0.80f
            val docX = size.width * 0.06f
            val docY = size.height * 0.10f
            drawRoundRect(
                color = Color(0xFFF8FAFC),
                topLeft = Offset(docX, docY),
                size = Size(docW, docH),
                cornerRadius = CornerRadius(18f, 18f),
            )
            // Mock document text lines
            for (i in 0..4) {
                val lineW = if (i == 4) docW * 0.45f else docW * 0.72f
                drawRoundRect(
                    color = if (i == 0) Color(0xFF0F4C81) else Color(0xFF94A3B8),
                    topLeft = Offset(docX + 18f, docY + 24f + i * 24f),
                    size = Size(lineW, 10f),
                    cornerRadius = CornerRadius(5f, 5f),
                )
            }
        }

        GlassSurface(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(16.dp)
                .fillMaxWidth(0.62f),
            cornerRadius = 24.dp,
            hazeState = cardHazeState,
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = badge,
                    style = MaterialTheme.typography.labelMedium,
                    color = ScannerColors.ElectricCyan,
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = meta,
                    style = MaterialTheme.typography.labelMedium.tabularNums,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
