package ro.denis.scanner.ui.reorder

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dev.chrisbanes.haze.hazeSource
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.ui.capture.DocumentScannerClient
import ro.denis.scanner.ui.capture.ScannerLaunchResult
import ro.denis.scanner.ui.capture.findActivity
import ro.denis.scanner.ui.components.GlassButton
import ro.denis.scanner.ui.components.GlassButtonVariant
import ro.denis.scanner.ui.components.GlassIconButton
import ro.denis.scanner.ui.components.GlassSurface
import ro.denis.scanner.ui.components.GlassTopBar
import ro.denis.scanner.ui.components.LiquidGlassContainer
import ro.denis.scanner.ui.theme.ScannerColors
import ro.denis.scanner.ui.theme.tabularNums
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import java.io.File

private const val ADD_PAGES_TILE_KEY = "add_pages_tile"

/** Route composable connecting [ReorderViewModel] and ML Kit capture to [ReorderScreen]. */
@Composable
fun ReorderRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: ReorderViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current

    val scannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uris = DocumentScannerClient.extractPageUris(result.data)
            if (uris.isNotEmpty()) {
                viewModel.onAdditionalPagesCaptured(uris)
            }
        }
    }

    fun launchAddPagesScanner() {
        if (uiState.isBusy) return
        val remainingSlots = DocumentScannerClient.PAGE_LIMIT - uiState.pages.size
        if (remainingSlots <= 0) {
            viewModel.onScanLaunchError(R.string.editor_page_limit_reached)
            return
        }
        val activity = context.findActivity()
        if (activity == null) {
            viewModel.onScanLaunchError(R.string.scan_module_unavailable)
            return
        }
        DocumentScannerClient.requestScanIntent(
            activity = activity,
            pageLimit = remainingSlots,
        ) { launchResult ->
            when (launchResult) {
                is ScannerLaunchResult.Ready -> {
                    try {
                        scannerLauncher.launch(
                            IntentSenderRequest.Builder(launchResult.intentSender).build(),
                        )
                    } catch (_: Exception) {
                        viewModel.onScanLaunchError(R.string.scan_module_unavailable)
                    }
                }

                ScannerLaunchResult.PlayServicesUnavailable -> {
                    viewModel.onScanLaunchError(R.string.scan_play_services_unavailable)
                }

                ScannerLaunchResult.ScannerModuleUnavailable -> {
                    viewModel.onScanLaunchError(R.string.scan_module_unavailable)
                }
            }
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is ReorderEvent.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(resources.getString(event.messageResId))
                }
            }
        }
    }

    ReorderScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onDragStarted = viewModel::onDragStarted,
        onMove = viewModel::onMove,
        onDragStopped = viewModel::onDragStopped,
        onAddPagesClick = ::launchAddPagesScanner,
        modifier = modifier,
    )
}

/**
 * Liquid Glass grid screen allowing users to drag-and-drop reorder pages and append additional
 * scanned pages at the end.
 */
@Composable
fun ReorderScreen(
    uiState: ReorderUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onDragStarted: () -> Unit,
    onMove: (fromIndex: Int, toIndex: Int) -> Unit,
    onDragStopped: () -> Unit,
    onAddPagesClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val lazyGridState = rememberLazyGridState()
    val reorderableGridState = rememberReorderableLazyGridState(lazyGridState) { from, to ->
        if (from.key == ADD_PAGES_TILE_KEY || to.key == ADD_PAGES_TILE_KEY) {
            return@rememberReorderableLazyGridState
        }
        onMove(from.index, to.index)
    }

    LiquidGlassContainer(modifier = modifier.fillMaxSize()) { hazeState ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
            ) {
                GlassTopBar(
                    title = stringResource(R.string.reorder_title),
                    navigationIcon = {
                        GlassIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.reorder_close),
                            onClick = onBack,
                            size = 40.dp,
                        )
                    },
                    actions = {
                        GlassButton(
                            text = stringResource(R.string.reorder_done),
                            onClick = onBack,
                            variant = GlassButtonVariant.Primary,
                        )
                    },
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .hazeSource(state = hazeState, zIndex = 1f),
                ) {
                    if (uiState.isLoading) {
                        CircularProgressIndicator(
                            color = ScannerColors.ElectricCyan,
                            modifier = Modifier
                                .size(32.dp)
                                .align(Alignment.Center),
                        )
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            state = lazyGridState,
                            contentPadding = PaddingValues(
                                start = 20.dp,
                                end = 20.dp,
                                top = 8.dp,
                                bottom = 32.dp,
                            ),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.fillMaxSize(),
                        ) {
                            itemsIndexed(
                                items = uiState.pages,
                                key = { _, page -> page.id },
                            ) { index, page ->
                                ReorderableItem(
                                    state = reorderableGridState,
                                    key = page.id,
                                ) { isDragging ->
                                    ReorderPageTile(
                                        page = page,
                                        pageNumber = index + 1,
                                        totalPages = uiState.pages.size,
                                        isDragging = isDragging,
                                        onDragStarted = onDragStarted,
                                        onDragStopped = onDragStopped,
                                    )
                                }
                            }

                            item(key = ADD_PAGES_TILE_KEY) {
                                AddPagesGridTile(onClick = onAddPagesClick)
                            }
                        }
                    }
                }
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
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 14.dp),
                    )
                }
            }

            if (uiState.isBusy) {
                val blockInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(ScannerColors.Scrim.copy(alpha = 0.55f))
                        .clickable(
                            interactionSource = blockInteraction,
                            indication = null,
                            onClick = {},
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    GlassSurface(
                        cornerRadius = 24.dp,
                        modifier = Modifier.padding(horizontal = 32.dp),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 20.dp),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                color = ScannerColors.ElectricCyan,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(24.dp),
                            )
                            Text(
                                text = stringResource(R.string.editor_processing_pages),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ReorderableCollectionItemScope.ReorderPageTile(
    page: Page,
    pageNumber: Int,
    totalPages: Int,
    isDragging: Boolean,
    onDragStarted: () -> Unit,
    onDragStopped: () -> Unit,
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    val scale by animateFloatAsState(
        targetValue = if (isDragging) 1.06f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "reorder_tile_scale",
    )
    val tilt by animateFloatAsState(
        targetValue = if (isDragging) -1.5f else 0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "reorder_tile_tilt",
    )
    val elevation by animateDpAsState(
        targetValue = if (isDragging) 24.dp else 4.dp,
        label = "reorder_tile_elevation",
    )

    val cardShape = RoundedCornerShape(20.dp)
    val request = remember(page.id, page.displayPath, page.filter) {
        val file = File(page.displayPath)
        val cacheKey = "${file.absolutePath}:${file.lastModified()}:${page.filter.name}"
        ImageRequest.Builder(context)
            .data(file)
            .memoryCacheKey(cacheKey)
            .diskCacheKey(cacheKey)
            .build()
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationZ = tilt
            }
            .shadow(
                elevation = elevation,
                shape = cardShape,
                clip = false,
                ambientColor = if (isDragging) {
                    ScannerColors.ElectricCyan.copy(alpha = 0.40f)
                } else {
                    Color.Black.copy(alpha = 0.45f)
                },
                spotColor = if (isDragging) {
                    ScannerColors.ElectricCyan.copy(alpha = 0.60f)
                } else {
                    Color.Black.copy(alpha = 0.65f)
                },
            )
            .longPressDraggableHandle(
                onDragStarted = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onDragStarted()
                },
                onDragStopped = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onDragStopped()
                },
            ),
    ) {
        GlassSurface(
            cornerRadius = 20.dp,
            borderColor = if (isDragging) ScannerColors.ElectricCyan else ScannerColors.GlassBorder,
            borderWidth = if (isDragging) 2.dp else 1.dp,
            tintColor = if (isDragging) ScannerColors.GlassTintElevated else ScannerColors.GlassTint,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(3f / 4f)
                    .padding(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    AsyncImage(
                        model = request,
                        contentDescription = stringResource(
                            R.string.reorder_page_cd,
                            pageNumber,
                            totalPages,
                        ),
                        contentScale = if (page.rotation % 180 == 0) {
                            ContentScale.Crop
                        } else {
                            ContentScale.Fit
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                rotationZ = page.rotation.toFloat()
                            },
                    )
                }

                // Bottom-left position badge
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (isDragging) {
                                ScannerColors.ElectricCyan
                            } else {
                                ScannerColors.NavyDeep.copy(alpha = 0.84f)
                            },
                        )
                        .then(
                            if (!isDragging) {
                                Modifier.border(
                                    width = 1.dp,
                                    color = ScannerColors.GlassBorder,
                                    shape = RoundedCornerShape(50),
                                )
                            } else {
                                Modifier
                            },
                        )
                        .padding(horizontal = 10.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = pageNumber.toString(),
                        style = MaterialTheme.typography.labelMedium.tabularNums.copy(
                            fontWeight = FontWeight.Bold,
                        ),
                        color = if (isDragging) ScannerColors.OnElectricCyan else Color.White,
                    )
                }

                // Top-right subtle drag indicator
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(ScannerColors.NavyDeep.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DragIndicator,
                        contentDescription = null,
                        tint = if (isDragging) {
                            ScannerColors.ElectricCyan
                        } else {
                            Color.White.copy(alpha = 0.85f)
                        },
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun AddPagesGridTile(
    onClick: () -> Unit,
) {
    val haptic = LocalHapticFeedback.current
    val dashColor = ScannerColors.GlassBorder

    GlassSurface(
        cornerRadius = 20.dp,
        borderColor = Color.Transparent,
        topHighlightAlpha = 0.16f,
        tintColor = ScannerColors.GlassTint.copy(alpha = 0.06f),
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(3f / 4f)
            .drawBehind {
                val strokePx = 1.5.dp.toPx()
                val cornerPx = 20.dp.toPx()
                drawRoundRect(
                    color = dashColor,
                    cornerRadius = CornerRadius(cornerPx, cornerPx),
                    style = Stroke(
                        width = strokePx,
                        pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 14f), 0f),
                    ),
                )
            }
            .clickable(
                role = Role.Button,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onClick()
                },
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically),
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(ScannerColors.ElectricCyan.copy(alpha = 0.14f))
                    .border(
                        width = 1.dp,
                        color = ScannerColors.ElectricCyan.copy(alpha = 0.45f),
                        shape = CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = ScannerColors.ElectricCyan,
                    modifier = Modifier.size(26.dp),
                )
            }
            Text(
                text = stringResource(R.string.reorder_add_pages),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
        }
    }
}
