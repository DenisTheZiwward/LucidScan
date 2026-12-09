package ro.denis.scanner.ui.merge

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DragIndicator
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.MergePageItem
import ro.denis.scanner.domain.model.MergePdfSource
import ro.denis.scanner.ui.components.GlassBottomSheet
import ro.denis.scanner.ui.components.GlassButton
import ro.denis.scanner.ui.components.GlassButtonVariant
import ro.denis.scanner.ui.components.GlassIconButton
import ro.denis.scanner.ui.components.GlassLevel
import ro.denis.scanner.ui.components.GlassSurface
import ro.denis.scanner.ui.components.GlassTopBar
import ro.denis.scanner.ui.components.LiquidGlassContainer
import ro.denis.scanner.ui.theme.ScannerColors
import ro.denis.scanner.ui.theme.tabularNums
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyGridState
import sh.calvin.reorderable.rememberReorderableLazyListState

private val SOURCE_TAG_COLORS = listOf(
    Color(0xFF00E5FF),
    Color(0xFFA78BFA),
    Color(0xFF34D399),
    Color(0xFFFBBF24),
    Color(0xFFF472B6),
    Color(0xFF60A5FA),
)

private fun sourceAccentColor(colorIndex: Int): Color =
    SOURCE_TAG_COLORS[((colorIndex % SOURCE_TAG_COLORS.size) + SOURCE_TAG_COLORS.size) % SOURCE_TAG_COLORS.size]

/** Route composable connecting [MergeViewModel] and [PdfPageThumbnailLoader] to [MergeScreen]. */
@Composable
fun MergeRoute(
    onBack: () -> Unit,
    onMergeCompleted: () -> Unit,
    onOpenEditableDocument: (Long) -> Unit = {},
    modifier: Modifier = Modifier,
    viewModel: MergeViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.onSaveMergedPdf()
        } else {
            viewModel.onStoragePermissionDenied()
        }
    }

    fun requestSaveMergedPdf() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                return
            }
        }
        viewModel.onSaveMergedPdf()
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is MergeEvent.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(resources.getString(event.messageResId))
                }

                is MergeEvent.ShowFormattedMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        resources.getString(event.messageResId, event.formatArg),
                    )
                }

                MergeEvent.ShowUndoDeletePage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    scope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = resources.getString(R.string.merge_page_deleted),
                            actionLabel = resources.getString(R.string.editor_undo),
                            duration = SnackbarDuration.Indefinite,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.onUndoDeletePage()
                        }
                    }
                }

                MergeEvent.DismissUndoSnackbar -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                }

                is MergeEvent.ShareMergedPdf -> {
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/pdf"
                        putExtra(Intent.EXTRA_STREAM, event.uri)
                        clipData = ClipData.newRawUri(event.displayFileName, event.uri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    val chooser = Intent.createChooser(
                        shareIntent,
                        resources.getString(R.string.export_share_chooser_title),
                    )
                    try {
                        context.startActivity(chooser)
                    } catch (_: ActivityNotFoundException) {
                        snackbarHostState.currentSnackbarData?.dismiss()
                        snackbarHostState.showSnackbar(
                            resources.getString(R.string.export_share_unavailable),
                        )
                    }
                }

                is MergeEvent.OpenEditableDocument -> onOpenEditableDocument(event.documentId)
                MergeEvent.NavigateDone -> onMergeCompleted()
            }
        }
    }

    MergeScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        loadThumbnail = viewModel::loadThumbnail,
        loadHighResPage = viewModel::loadHighResPage,
        onBack = onBack,
        onMoveSource = viewModel::onMoveSource,
        onMovePage = viewModel::onMovePage,
        onRotatePage = viewModel::onRotatePage,
        onDeletePage = viewModel::onDeletePage,
        onOpenExport = viewModel::onOpenExport,
        onDismissExport = viewModel::onDismissExport,
        onExportFileNameChange = viewModel::onExportFileNameChanged,
        onSaveMergedClick = ::requestSaveMergedPdf,
        onShareMergedClick = viewModel::onShareMergedPdf,
        onCancelMergeClick = viewModel::onCancelMerge,
        onConvertToEditableClick = viewModel::onConvertToEditableClick,
        onCancelConversionClick = viewModel::onCancelConversion,
        modifier = modifier,
    )
}

/**
 * Interactive Liquid Glass screen displaying reorderable source PDFs, a 2-column grid of
 * lazy-rendered page thumbnails supporting drag reorder, 90° rotation, and deletion with Undo.
 */
@Composable
fun MergeScreen(
    uiState: MergeUiState,
    snackbarHostState: SnackbarHostState,
    loadThumbnail: suspend (sourceUri: String, pageIndex: Int) -> android.graphics.Bitmap?,
    loadHighResPage: suspend (sourceUri: String, pageIndex: Int) -> android.graphics.Bitmap?,
    onBack: () -> Unit,
    onMoveSource: (fromIndex: Int, toIndex: Int) -> Unit,
    onMovePage: (fromIndex: Int, toIndex: Int) -> Unit,
    onRotatePage: (String) -> Unit,
    onDeletePage: (String) -> Unit,
    onOpenExport: () -> Unit,
    onDismissExport: () -> Unit,
    onExportFileNameChange: (String) -> Unit,
    onSaveMergedClick: () -> Unit,
    onShareMergedClick: () -> Unit,
    onCancelMergeClick: () -> Unit,
    onConvertToEditableClick: () -> Unit,
    onCancelConversionClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sourceListState = rememberLazyListState()
    val reorderableSourceState = rememberReorderableLazyListState(sourceListState) { from, to ->
        onMoveSource(from.index, to.index)
    }

    val pageGridState = rememberLazyGridState()
    val reorderablePageGridState = rememberReorderableLazyGridState(pageGridState) { from, to ->
        onMovePage(from.index, to.index)
    }

    val haptic = LocalHapticFeedback.current
    var zoomedPage by remember { mutableStateOf<MergePageItem?>(null) }
    var showOverflowMenu by remember { mutableStateOf(false) }

    LiquidGlassContainer(modifier = modifier.fillMaxSize()) { hazeState ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
            ) {
                GlassTopBar(
                    title = if (uiState.sources.size <= 1) {
                        stringResource(R.string.pdf_editor_title)
                    } else {
                        stringResource(R.string.merge_title)
                    },
                    navigationIcon = {
                        GlassIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.editor_back),
                            onClick = onBack,
                            size = 40.dp,
                        )
                    },
                    actions = {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassButton(
                                text = stringResource(R.string.merge_export),
                                onClick = onOpenExport,
                                variant = GlassButtonVariant.Primary,
                                enabled = !uiState.isLoading && uiState.pages.isNotEmpty(),
                            )
                            if (uiState.sources.size == 1 && !uiState.isLoading) {
                                Box {
                                    GlassIconButton(
                                        icon = Icons.Rounded.MoreVert,
                                        contentDescription = stringResource(R.string.menu_more_options),
                                        onClick = { showOverflowMenu = true },
                                        size = 40.dp,
                                    )
                                    DropdownMenu(
                                        expanded = showOverflowMenu,
                                        onDismissRequest = { showOverflowMenu = false },
                                        containerColor = ScannerColors.SurfaceContainer,
                                    ) {
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    text = stringResource(R.string.action_convert_for_editing),
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                )
                                            },
                                            leadingIcon = {
                                                Icon(
                                                    imageVector = Icons.Rounded.AutoFixHigh,
                                                    contentDescription = null,
                                                    tint = ScannerColors.ElectricCyan,
                                                )
                                            },
                                            onClick = {
                                                showOverflowMenu = false
                                                onConvertToEditableClick()
                                            },
                                        )
                                    }
                                }
                            }
                        }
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
                                .size(34.dp)
                                .align(Alignment.Center),
                        )
                    } else {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            if (uiState.sources.size > 1) {
                                // Reorderable source PDFs strip
                                GlassSurface(
                                    cornerRadius = 20.dp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 20.dp),
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Text(
                                            text = stringResource(R.string.merge_sources_header),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 14.dp),
                                        )
                                        LazyRow(
                                            state = sourceListState,
                                            contentPadding = PaddingValues(horizontal = 14.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            items(
                                                items = uiState.sources,
                                                key = { it.documentId },
                                            ) { source ->
                                                val activeCount = uiState.pages.count {
                                                    it.sourceDocumentId == source.documentId
                                                }
                                                ReorderableItem(
                                                    state = reorderableSourceState,
                                                    key = source.documentId,
                                                ) { isDragging ->
                                                    SourceOrderChip(
                                                        source = source,
                                                        activePageCount = activeCount,
                                                        isDragging = isDragging,
                                                        modifier = Modifier.longPressDraggableHandle(
                                                            onDragStarted = {
                                                                haptic.performHapticFeedback(
                                                                    HapticFeedbackType.LongPress,
                                                                )
                                                            },
                                                            onDragStopped = {
                                                                haptic.performHapticFeedback(
                                                                    HapticFeedbackType.TextHandleMove,
                                                                )
                                                            },
                                                        ),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            // Summary + drag hint row
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = pluralStringResource(
                                        id = R.plurals.merge_total_pages,
                                        count = uiState.pages.size,
                                        uiState.pages.size,
                                    ),
                                    style = MaterialTheme.typography.labelLarge.tabularNums,
                                    color = ScannerColors.ElectricCyan,
                                )
                                Text(
                                    text = stringResource(R.string.merge_pages_hint),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }

                            // 2-column reorderable page grid
                            LazyVerticalGrid(
                                columns = GridCells.Fixed(2),
                                state = pageGridState,
                                contentPadding = PaddingValues(
                                    start = 20.dp,
                                    end = 20.dp,
                                    top = 4.dp,
                                    bottom = 32.dp,
                                ),
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxWidth(),
                            ) {
                                itemsIndexed(
                                    items = uiState.pages,
                                    key = { _, item -> item.id },
                                ) { index, item ->
                                    ReorderableItem(
                                        state = reorderablePageGridState,
                                        key = item.id,
                                    ) { isDragging ->
                                        MergePageTile(
                                            item = item,
                                            positionNumber = index + 1,
                                            isDragging = isDragging,
                                            loadThumbnail = loadThumbnail,
                                            onTapPage = { zoomedPage = item },
                                            onRotateClick = {
                                                haptic.performHapticFeedback(
                                                    HapticFeedbackType.TextHandleMove,
                                                )
                                                onRotatePage(item.id)
                                            },
                                            onDeleteClick = {
                                                haptic.performHapticFeedback(
                                                    HapticFeedbackType.TextHandleMove,
                                                )
                                                onDeletePage(item.id)
                                            },
                                            dragModifier = Modifier.longPressDraggableHandle(
                                                onDragStarted = {
                                                    haptic.performHapticFeedback(
                                                        HapticFeedbackType.LongPress,
                                                    )
                                                },
                                                onDragStopped = {
                                                    haptic.performHapticFeedback(
                                                        HapticFeedbackType.TextHandleMove,
                                                    )
                                                },
                                            ),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Floating dark glass snackbar with Undo support
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 20.dp),
            ) { data ->
                GlassSurface(cornerRadius = 20.dp) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 18.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = data.visuals.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier
                                .weight(1f)
                                .padding(vertical = 6.dp),
                        )
                        val actionLabel = data.visuals.actionLabel
                        if (actionLabel != null) {
                            TextButton(onClick = { data.performAction() }) {
                                Text(
                                    text = actionLabel,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ScannerColors.ElectricCyan,
                                )
                            }
                        }
                    }
                }
            }

            MergeExportBottomSheet(
                visible = uiState.showExportSheet,
                fileName = uiState.exportFileName,
                fileNameError = uiState.exportFileNameError,
                totalPages = uiState.pages.size,
                sourceCount = uiState.sources.size,
                isMerging = uiState.isMerging,
                progressDone = uiState.progressDone,
                progressTotal = uiState.progressTotal,
                onFileNameChange = onExportFileNameChange,
                onSaveClick = onSaveMergedClick,
                onShareClick = onShareMergedClick,
                onCancelClick = onCancelMergeClick,
                onDismissRequest = onDismissExport,
            )

            // PDF-to-editable conversion progress dialog
            val convProgress = uiState.conversionProgress
            GlassBottomSheet(
                visible = convProgress != null,
                onDismissRequest = {},
                level = GlassLevel.Dialog,
                title = stringResource(R.string.pdf_converting_title),
            ) {
                if (convProgress != null) {
                    val statusText = if (convProgress.totalPages > 0) {
                        stringResource(
                            R.string.pdf_converting_progress,
                            convProgress.completedPages.coerceAtLeast(1).coerceAtMost(convProgress.totalPages),
                            convProgress.totalPages,
                        )
                    } else {
                        stringResource(R.string.pdf_converting_preparing)
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    if (convProgress.totalPages > 0) {
                        LinearProgressIndicator(
                            progress = {
                                (convProgress.completedPages.toFloat() / convProgress.totalPages.toFloat())
                                    .coerceIn(0f, 1f)
                            },
                            modifier = Modifier.fillMaxWidth(),
                            color = ScannerColors.ElectricCyan,
                            trackColor = ScannerColors.GlassTint,
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxWidth(),
                            color = ScannerColors.ElectricCyan,
                            trackColor = ScannerColors.GlassTint,
                        )
                    }
                    GlassButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onCancelConversionClick,
                        variant = GlassButtonVariant.Secondary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            val activeZoomItem = zoomedPage
            if (activeZoomItem != null) {
                MergePageZoomOverlay(
                    item = activeZoomItem,
                    loadHighResPage = loadHighResPage,
                    onDismiss = { zoomedPage = null },
                )
            }
        }
    }
}

@Composable
private fun SourceOrderChip(
    source: MergePdfSource,
    activePageCount: Int,
    isDragging: Boolean,
    modifier: Modifier = Modifier,
) {
    val accent = sourceAccentColor(source.colorIndex)
    val shape = RoundedCornerShape(14.dp)

    Row(
        modifier = modifier
            .widthIn(max = 200.dp)
            .clip(shape)
            .background(
                if (isDragging) {
                    ScannerColors.NavyDeep.copy(alpha = 0.94f)
                } else {
                    ScannerColors.NavyDeep.copy(alpha = 0.72f)
                },
            )
            .border(
                width = if (isDragging) 1.5.dp else 1.dp,
                color = if (isDragging) accent else accent.copy(alpha = 0.45f),
                shape = shape,
            )
            .padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .clip(CircleShape)
                .background(accent),
        )
        Text(
            text = source.name,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text(
            text = stringResource(R.string.merge_sources_pages_count, activePageCount),
            style = MaterialTheme.typography.labelSmall.tabularNums,
            color = accent,
        )
        Icon(
            imageVector = Icons.Rounded.DragIndicator,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(15.dp),
        )
    }
}

@Composable
private fun MergePageTile(
    item: MergePageItem,
    positionNumber: Int,
    isDragging: Boolean,
    loadThumbnail: suspend (sourceUri: String, pageIndex: Int) -> android.graphics.Bitmap?,
    onTapPage: () -> Unit,
    onRotateClick: () -> Unit,
    onDeleteClick: () -> Unit,
    dragModifier: Modifier = Modifier,
) {
    val accent = sourceAccentColor(item.colorIndex)
    val scale by animateFloatAsState(
        targetValue = if (isDragging) 1.05f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMediumLow,
        ),
        label = "merge_tile_scale",
    )
    val elevation by animateDpAsState(
        targetValue = if (isDragging) 22.dp else 4.dp,
        label = "merge_tile_elevation",
    )

    val thumbnailBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = item.sourceUri,
        key2 = item.sourcePageIndex,
    ) {
        value = loadThumbnail(item.sourceUri, item.sourcePageIndex)?.asImageBitmap()
    }

    val cardShape = RoundedCornerShape(20.dp)

    Box(
        modifier = dragModifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .shadow(
                elevation = elevation,
                shape = cardShape,
                clip = false,
                ambientColor = if (isDragging) accent.copy(alpha = 0.45f) else Color.Black.copy(alpha = 0.45f),
                spotColor = if (isDragging) accent.copy(alpha = 0.65f) else Color.Black.copy(alpha = 0.65f),
            ),
    ) {
        GlassSurface(
            cornerRadius = 20.dp,
            borderColor = if (isDragging) accent else ScannerColors.GlassBorder,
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
                        .background(Color.White)
                        .clickable(role = Role.Button, onClick = onTapPage),
                    contentAlignment = Alignment.Center,
                ) {
                    val bmp = thumbnailBitmap
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = "${item.sourceName} #${item.sourcePageIndex + 1}",
                            contentScale = if (item.rotationDegrees % 180 == 0) {
                                ContentScale.Crop
                            } else {
                                ContentScale.Fit
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    rotationZ = item.rotationDegrees.toFloat()
                                },
                        )
                    } else {
                        CircularProgressIndicator(
                            color = accent,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                }

                // Top-left colored source PDF tag
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(6.dp)
                        .widthIn(max = 120.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(ScannerColors.NavyDeep.copy(alpha = 0.88f))
                        .border(
                            width = 1.dp,
                            color = accent.copy(alpha = 0.70f),
                            shape = RoundedCornerShape(10.dp),
                        )
                        .padding(horizontal = 7.dp, vertical = 3.dp),
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(accent),
                    )
                    Text(
                        text = item.sourceName,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Bottom-left position badge
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(50))
                        .background(ScannerColors.NavyDeep.copy(alpha = 0.88f))
                        .border(
                            width = 1.dp,
                            color = ScannerColors.GlassBorder,
                            shape = RoundedCornerShape(50),
                        )
                        .padding(horizontal = 9.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = positionNumber.toString(),
                        style = MaterialTheme.typography.labelMedium.tabularNums.copy(
                            fontWeight = FontWeight.Bold,
                        ),
                        color = Color.White,
                    )
                }

                // Bottom-right Rotate & Delete buttons
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    PageTileActionIcon(
                        icon = Icons.AutoMirrored.Rounded.RotateRight,
                        contentDescription = stringResource(R.string.merge_rotate_page_cd),
                        onClick = onRotateClick,
                    )
                    PageTileActionIcon(
                        icon = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.merge_delete_page_cd),
                        onClick = onDeleteClick,
                    )
                }
            }
        }
    }
}

@Composable
private fun PageTileActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(ScannerColors.NavyDeep.copy(alpha = 0.88f))
            .border(
                width = 1.dp,
                color = ScannerColors.GlassBorder,
                shape = CircleShape,
            )
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(16.dp),
        )
    }
}

@Composable
private fun MergePageZoomOverlay(
    item: MergePageItem,
    loadHighResPage: suspend (sourceUri: String, pageIndex: Int) -> android.graphics.Bitmap?,
    onDismiss: () -> Unit,
) {
    var zoomScale by remember(item.id) { mutableFloatStateOf(1f) }
    var panOffset by remember(item.id) { mutableStateOf(Offset.Zero) }
    val blockBg = remember { MutableInteractionSource() }

    val highResBitmap by produceState<ImageBitmap?>(
        initialValue = null,
        key1 = item.sourceUri,
        key2 = item.sourcePageIndex,
    ) {
        value = loadHighResPage(item.sourceUri, item.sourcePageIndex)?.asImageBitmap()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.88f))
            .clickable(interactionSource = blockBg, indication = null, onClick = {})
            .pointerInput(item.id) {
                detectTransformGestures { _, pan, zoom, _ ->
                    val nextScale = (zoomScale * zoom).coerceIn(1f, 5f)
                    zoomScale = nextScale
                    panOffset = if (nextScale <= 1.02f) {
                        Offset.Zero
                    } else {
                        val maxOffset = 900f * (nextScale - 1f)
                        Offset(
                            x = (panOffset.x + pan.x).coerceIn(-maxOffset, maxOffset),
                            y = (panOffset.y + pan.y).coerceIn(-maxOffset, maxOffset),
                        )
                    }
                }
            }
            .pointerInput(item.id) {
                detectTapGestures(
                    onDoubleTap = {
                        if (zoomScale > 1.2f) {
                            zoomScale = 1f
                            panOffset = Offset.Zero
                        } else {
                            zoomScale = 2.4f
                        }
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        val bmp = highResBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = "${item.sourceName} #${item.sourcePageIndex + 1}",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp)
                    .graphicsLayer {
                        scaleX = zoomScale
                        scaleY = zoomScale
                        translationX = panOffset.x
                        translationY = panOffset.y
                        rotationZ = item.rotationDegrees.toFloat()
                    },
            )
        } else {
            CircularProgressIndicator(
                color = ScannerColors.ElectricCyan,
                modifier = Modifier.size(36.dp),
            )
        }

        GlassIconButton(
            icon = Icons.Rounded.Close,
            contentDescription = stringResource(R.string.reorder_close),
            onClick = onDismiss,
            size = 44.dp,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(16.dp),
        )
    }
}
