package ro.denis.scanner.ui.crop

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.RestartAlt
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.hazeSource
import ro.denis.scanner.R
import ro.denis.scanner.processing.crop.CropQuad
import ro.denis.scanner.processing.crop.NormalizedPoint
import ro.denis.scanner.ui.components.GlassBottomDock
import ro.denis.scanner.ui.components.GlassButton
import ro.denis.scanner.ui.components.GlassButtonVariant
import ro.denis.scanner.ui.components.GlassDockAction
import ro.denis.scanner.ui.components.GlassIconButton
import ro.denis.scanner.ui.components.GlassLevel
import ro.denis.scanner.ui.components.GlassSurface
import ro.denis.scanner.ui.components.GlassTopBar
import ro.denis.scanner.ui.components.LiquidGlassContainer
import ro.denis.scanner.ui.theme.ScannerColors
import kotlin.math.hypot
import kotlin.math.roundToInt

private sealed interface ActiveHandle {
    data class Corner(val index: Int) : ActiveHandle
    data class Midpoint(val index: Int) : ActiveHandle
}

/** Route composable connecting [CropViewModel] to [CropScreen]. */
@Composable
fun CropRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: CropViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is CropEvent.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(resources.getString(event.messageResId))
                }

                CropEvent.NavigateBack -> onBack()
            }
        }
    }

    CropScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onCancel = onBack,
        onApply = viewModel::onApply,
        onMoveCorner = viewModel::onMoveCorner,
        onMoveEdgeMidpoint = viewModel::onMoveEdgeMidpoint,
        onAutoDetect = viewModel::onAutoDetect,
        onRotateClockwise = viewModel::onRotateClockwise,
        onResetToOriginal = viewModel::onResetToOriginal,
        modifier = modifier,
    )
}

/**
 * Interactive Liquid Glass perspective crop screen with 4 corner handles, 4 edge midpoint handles,
 * a dimmed outside mask, and a zoom magnifier loupe while dragging.
 */
@Composable
fun CropScreen(
    uiState: CropUiState,
    snackbarHostState: SnackbarHostState,
    onCancel: () -> Unit,
    onApply: () -> Unit,
    onMoveCorner: (cornerIndex: Int, target: NormalizedPoint) -> Unit,
    onMoveEdgeMidpoint: (edgeIndex: Int, deltaX: Float, deltaY: Float) -> Unit,
    onAutoDetect: () -> Unit,
    onRotateClockwise: () -> Unit,
    onResetToOriginal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    LiquidGlassContainer(modifier = modifier.fillMaxSize()) { hazeState ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                GlassTopBar(
                    title = stringResource(R.string.crop_title),
                    navigationIcon = {
                        GlassIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_cancel),
                            onClick = onCancel,
                            enabled = !uiState.isBusy,
                            size = 40.dp,
                        )
                    },
                    actions = {
                        GlassButton(
                            text = stringResource(R.string.crop_apply),
                            onClick = onApply,
                            variant = GlassButtonVariant.Primary,
                            enabled = !uiState.isLoading && !uiState.isBusy && uiState.previewBitmap != null,
                        )
                    },
                )

                Text(
                    text = stringResource(R.string.crop_hint),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 2.dp),
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .hazeSource(state = hazeState, zIndex = 1f),
                    contentAlignment = Alignment.Center,
                ) {
                    val bitmap = uiState.previewBitmap
                    when {
                        uiState.isLoading -> {
                            CircularProgressIndicator(
                                color = ScannerColors.ElectricCyan,
                                modifier = Modifier.size(32.dp),
                            )
                        }

                        bitmap != null -> {
                            CropInteractiveCanvas(
                                bitmap = bitmap,
                                quad = uiState.quad,
                                isBusy = uiState.isBusy,
                                onMoveCorner = onMoveCorner,
                                onMoveEdgeMidpoint = onMoveEdgeMidpoint,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }

                GlassBottomDock(
                    applyNavigationBarPadding = false,
                    actions = listOf(
                        GlassDockAction(
                            label = stringResource(R.string.crop_action_auto),
                            icon = Icons.Rounded.AutoFixHigh,
                            onClick = onAutoDetect,
                        ),
                        GlassDockAction(
                            label = stringResource(R.string.crop_action_rotate),
                            icon = Icons.AutoMirrored.Rounded.RotateRight,
                            onClick = onRotateClockwise,
                        ),
                        GlassDockAction(
                            label = stringResource(R.string.crop_action_reset),
                            icon = Icons.Rounded.RestartAlt,
                            onClick = onResetToOriginal,
                        ),
                    ),
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 98.dp),
            ) { data ->
                GlassSurface(
                    level = GlassLevel.Dialog,
                    cornerRadius = 20.dp,
                ) {
                    Text(
                        text = data.visuals.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 18.dp, vertical = 12.dp),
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
                        level = GlassLevel.Dialog,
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
private fun CropInteractiveCanvas(
    bitmap: Bitmap,
    quad: CropQuad,
    isBusy: Boolean,
    onMoveCorner: (cornerIndex: Int, target: NormalizedPoint) -> Unit,
    onMoveEdgeMidpoint: (edgeIndex: Int, deltaX: Float, deltaY: Float) -> Unit,
    modifier: Modifier = Modifier,
) {
    val imageBitmap: ImageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    var activeHandle by remember { mutableStateOf<ActiveHandle?>(null) }
    var activeFingerPos by remember { mutableStateOf<Offset?>(null) }

    val currentQuad by rememberUpdatedState(quad)
    val currentMoveCorner by rememberUpdatedState(onMoveCorner)
    val currentMoveEdge by rememberUpdatedState(onMoveEdgeMidpoint)
    val currentBusy by rememberUpdatedState(isBusy)

    BoxWithConstraints(modifier = modifier) {
        val canvasWidthPx = with(density) { maxWidth.toPx() }
        val canvasHeightPx = with(density) { maxHeight.toPx() }
        val paddingPx = with(density) { 22.dp.toPx() }

        val imageRect = remember(canvasWidthPx, canvasHeightPx, bitmap.width, bitmap.height) {
            val availW = (canvasWidthPx - paddingPx * 2f).coerceAtLeast(1f)
            val availH = (canvasHeightPx - paddingPx * 2f).coerceAtLeast(1f)
            val imgW = bitmap.width.coerceAtLeast(1).toFloat()
            val imgH = bitmap.height.coerceAtLeast(1).toFloat()
            val scale = minOf(availW / imgW, availH / imgH)
            val drawW = imgW * scale
            val drawH = imgH * scale
            val left = (canvasWidthPx - drawW) * 0.5f
            val top = (canvasHeightPx - drawH) * 0.5f
            Rect(left = left, top = top, right = left + drawW, bottom = top + drawH)
        }

        val cornerHitRadiusPx = with(density) { 42.dp.toPx() }
        val midpointHitRadiusPx = with(density) { 38.dp.toPx() }

        fun toScreen(pt: NormalizedPoint): Offset = Offset(
            x = imageRect.left + pt.x * imageRect.width,
            y = imageRect.top + pt.y * imageRect.height,
        )

        fun toNormalized(offset: Offset): NormalizedPoint = NormalizedPoint(
            x = ((offset.x - imageRect.left) / imageRect.width.coerceAtLeast(1f)).coerceIn(0f, 1f),
            y = ((offset.y - imageRect.top) / imageRect.height.coerceAtLeast(1f)).coerceIn(0f, 1f),
        )

        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(imageRect) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        if (currentBusy) return@awaitEachGesture

                        val corners = currentQuad.corners.map(::toScreen)
                        val midpoints = currentQuad.edgeMidpoints.map(::toScreen)

                        val bestCorner = corners
                            .mapIndexed { idx, offset ->
                                idx to hypot(
                                    (down.position.x - offset.x).toDouble(),
                                    (down.position.y - offset.y).toDouble(),
                                ).toFloat()
                            }
                            .minByOrNull { it.second }

                        val pickedHandle: ActiveHandle? = when {
                            bestCorner != null && bestCorner.second <= cornerHitRadiusPx -> {
                                ActiveHandle.Corner(bestCorner.first)
                            }

                            else -> {
                                val bestMid = midpoints
                                    .mapIndexed { idx, offset ->
                                        idx to hypot(
                                            (down.position.x - offset.x).toDouble(),
                                            (down.position.y - offset.y).toDouble(),
                                        ).toFloat()
                                    }
                                    .minByOrNull { it.second }
                                if (bestMid != null && bestMid.second <= midpointHitRadiusPx) {
                                    ActiveHandle.Midpoint(bestMid.first)
                                } else {
                                    null
                                }
                            }
                        }

                        if (pickedHandle == null) return@awaitEachGesture

                        down.consume()
                        activeHandle = pickedHandle
                        activeFingerPos = down.position
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)

                        var lastPos = down.position
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                break
                            }
                            change.consume()
                            val newPos = change.position
                            val deltaPx = newPos - lastPos
                            lastPos = newPos
                            activeFingerPos = newPos

                            when (pickedHandle) {
                                is ActiveHandle.Corner -> {
                                    currentMoveCorner(pickedHandle.index, toNormalized(newPos))
                                }

                                is ActiveHandle.Midpoint -> {
                                    val dx = deltaPx.x / imageRect.width.coerceAtLeast(1f)
                                    val dy = deltaPx.y / imageRect.height.coerceAtLeast(1f)
                                    currentMoveEdge(pickedHandle.index, dx, dy)
                                }
                            }
                        }

                        activeHandle = null
                        activeFingerPos = null
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                },
        ) {
            // Draw page image inside exact fitted bounds
            drawImage(
                image = imageBitmap,
                srcOffset = IntOffset.Zero,
                srcSize = IntSize(imageBitmap.width, imageBitmap.height),
                dstOffset = IntOffset(imageRect.left.roundToInt(), imageRect.top.roundToInt()),
                dstSize = IntSize(imageRect.width.roundToInt(), imageRect.height.roundToInt()),
            )

            val tl = toScreen(quad.topLeft)
            val tr = toScreen(quad.topRight)
            val br = toScreen(quad.bottomRight)
            val bl = toScreen(quad.bottomLeft)

            val quadPath = Path().apply {
                moveTo(tl.x, tl.y)
                lineTo(tr.x, tr.y)
                lineTo(br.x, br.y)
                lineTo(bl.x, bl.y)
                close()
            }

            // Dim outside region of the image rectangle
            val outsidePath = Path().apply {
                op(
                    Path().apply { addRect(imageRect) },
                    quadPath,
                    PathOperation.Difference,
                )
            }
            drawPath(
                path = outsidePath,
                color = ScannerColors.Scrim.copy(alpha = 0.58f),
            )

            // Alignment 3x3 guide grid while actively dragging a handle
            if (activeHandle != null) {
                for (i in 1..2) {
                    val t = i / 3f
                    drawLine(
                        color = ScannerColors.ElectricCyan.copy(alpha = 0.45f),
                        start = lerpOffset(tl, tr, t),
                        end = lerpOffset(bl, br, t),
                        strokeWidth = 1.dp.toPx(),
                    )
                    drawLine(
                        color = ScannerColors.ElectricCyan.copy(alpha = 0.45f),
                        start = lerpOffset(tl, bl, t),
                        end = lerpOffset(tr, br, t),
                        strokeWidth = 1.dp.toPx(),
                    )
                }
            }

            // Crop quad border
            drawPath(
                path = quadPath,
                color = ScannerColors.ElectricCyan,
                style = Stroke(width = 2.25.dp.toPx()),
            )

            // 4 edge midpoint handles
            val midpoints = quad.edgeMidpoints.map(::toScreen)
            midpoints.forEachIndexed { idx, center ->
                val isSelected = (activeHandle as? ActiveHandle.Midpoint)?.index == idx
                val pillW = if (idx == 0 || idx == 2) 22.dp.toPx() else 8.dp.toPx()
                val pillH = if (idx == 0 || idx == 2) 8.dp.toPx() else 22.dp.toPx()
                drawRoundRect(
                    color = if (isSelected) ScannerColors.ElectricCyan else ScannerColors.GlassBaseStart,
                    topLeft = Offset(center.x - pillW * 0.5f, center.y - pillH * 0.5f),
                    size = Size(pillW, pillH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(pillW, pillH),
                )
                drawRoundRect(
                    color = if (isSelected) Color.White else ScannerColors.ElectricCyan,
                    topLeft = Offset(center.x - pillW * 0.5f, center.y - pillH * 0.5f),
                    size = Size(pillW, pillH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(pillW, pillH),
                    style = Stroke(width = 1.75.dp.toPx()),
                )
            }

            // 4 corner handles
            listOf(tl, tr, br, bl).forEachIndexed { idx, center ->
                val isSelected = (activeHandle as? ActiveHandle.Corner)?.index == idx
                val outerR = if (isSelected) 15.dp.toPx() else 12.dp.toPx()
                if (isSelected) {
                    drawCircle(
                        color = ScannerColors.ElectricCyan.copy(alpha = 0.30f),
                        radius = outerR * 1.65f,
                        center = center,
                    )
                }
                drawCircle(
                    color = if (isSelected) ScannerColors.ElectricCyan else ScannerColors.GlassBaseStart,
                    radius = outerR,
                    center = center,
                )
                drawCircle(
                    color = if (isSelected) Color.White else ScannerColors.ElectricCyan,
                    radius = outerR,
                    center = center,
                    style = Stroke(width = 2.5.dp.toPx()),
                )
            }

            // Floating zoom magnifier loupe near finger while dragging
            val currentActive = activeHandle
            if (currentActive != null) {
                val targetNormalized = when (currentActive) {
                    is ActiveHandle.Corner -> quad.corners[currentActive.index]
                    is ActiveHandle.Midpoint -> quad.edgeMidpoints[currentActive.index]
                }
                val loupeRadius = 56.dp.toPx()
                val fingerScreen = activeFingerPos ?: toScreen(targetNormalized)
                val preferredY = fingerScreen.y - loupeRadius - 52.dp.toPx()
                val loupeY = if (preferredY - loupeRadius >= 8.dp.toPx()) {
                    preferredY
                } else {
                    (fingerScreen.y + loupeRadius + 52.dp.toPx())
                        .coerceAtMost(size.height - loupeRadius - 8.dp.toPx())
                }
                val loupeX = fingerScreen.x.coerceIn(
                    loupeRadius + 12.dp.toPx(),
                    (size.width - loupeRadius - 12.dp.toPx()).coerceAtLeast(loupeRadius + 12.dp.toPx()),
                )
                val loupeCenter = Offset(loupeX, loupeY)

                val loupePath = Path().apply {
                    addOval(
                        Rect(
                            left = loupeCenter.x - loupeRadius,
                            top = loupeCenter.y - loupeRadius,
                            right = loupeCenter.x + loupeRadius,
                            bottom = loupeCenter.y + loupeRadius,
                        ),
                    )
                }
                clipPath(loupePath) {
                    drawRect(
                        color = ScannerColors.GlassBaseStart,
                        topLeft = Offset(loupeCenter.x - loupeRadius, loupeCenter.y - loupeRadius),
                        size = Size(loupeRadius * 2f, loupeRadius * 2f),
                    )
                    // Sample a ~16% crop patch around the handle for 2.2x zoom clarity
                    val patchSide = (minOf(imageBitmap.width, imageBitmap.height) * 0.22f)
                        .roundToInt()
                        .coerceAtLeast(24)
                    val cx = (targetNormalized.x * imageBitmap.width).roundToInt()
                    val cy = (targetNormalized.y * imageBitmap.height).roundToInt()
                    val halfPatch = patchSide / 2
                    val srcLeft = (cx - halfPatch).coerceIn(0, (imageBitmap.width - patchSide).coerceAtLeast(0))
                    val srcTop = (cy - halfPatch).coerceIn(0, (imageBitmap.height - patchSide).coerceAtLeast(0))
                    val srcW = patchSide.coerceAtMost(imageBitmap.width - srcLeft).coerceAtLeast(1)
                    val srcH = patchSide.coerceAtMost(imageBitmap.height - srcTop).coerceAtLeast(1)

                    drawImage(
                        image = imageBitmap,
                        srcOffset = IntOffset(srcLeft, srcTop),
                        srcSize = IntSize(srcW, srcH),
                        dstOffset = IntOffset(
                            (loupeCenter.x - loupeRadius).roundToInt(),
                            (loupeCenter.y - loupeRadius).roundToInt(),
                        ),
                        dstSize = IntSize((loupeRadius * 2f).roundToInt(), (loupeRadius * 2f).roundToInt()),
                    )

                    // Precision crosshair inside loupe
                    val crossR = 14.dp.toPx()
                    drawLine(
                        color = ScannerColors.ElectricCyan,
                        start = Offset(loupeCenter.x - crossR, loupeCenter.y),
                        end = Offset(loupeCenter.x + crossR, loupeCenter.y),
                        strokeWidth = 1.5.dp.toPx(),
                    )
                    drawLine(
                        color = ScannerColors.ElectricCyan,
                        start = Offset(loupeCenter.x, loupeCenter.y - crossR),
                        end = Offset(loupeCenter.x, loupeCenter.y + crossR),
                        strokeWidth = 1.5.dp.toPx(),
                    )
                }
                drawCircle(
                    color = ScannerColors.ElectricCyan,
                    radius = loupeRadius,
                    center = loupeCenter,
                    style = Stroke(width = 2.5.dp.toPx()),
                )
            }
        }
    }
}

private fun lerpOffset(a: Offset, b: Offset, t: Float): Offset = Offset(
    x = a.x + (b.x - a.x) * t,
    y = a.y + (b.y - a.y) * t,
)
