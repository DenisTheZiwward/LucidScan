package ro.denis.scanner.ui.editor

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.core.content.ContextCompat
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.automirrored.rounded.RotateRight
import androidx.compose.material.icons.rounded.AddPhotoAlternate
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch
import ro.denis.scanner.R
import ro.denis.scanner.data.storage.PdfUriHelper
import ro.denis.scanner.domain.model.OcrEngine
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.model.PdfPageSize
import ro.denis.scanner.domain.model.PdfQuality
import ro.denis.scanner.ui.capture.DocumentScannerClient
import ro.denis.scanner.ui.capture.ScannerLaunchResult
import ro.denis.scanner.ui.capture.findActivity
import ro.denis.scanner.ui.components.GlassBottomDock
import ro.denis.scanner.ui.components.GlassBottomSheet
import ro.denis.scanner.ui.components.GlassButton
import ro.denis.scanner.ui.components.GlassButtonVariant
import ro.denis.scanner.ui.components.GlassDockAction
import ro.denis.scanner.ui.components.GlassIconButton
import ro.denis.scanner.ui.components.GlassLevel
import ro.denis.scanner.ui.components.GlassSurface
import ro.denis.scanner.ui.components.GlassTextField
import ro.denis.scanner.ui.components.GlassTopBar
import ro.denis.scanner.ui.components.LiquidGlassContainer
import ro.denis.scanner.ui.theme.ScannerColors
import ro.denis.scanner.ui.theme.tabularNums
import java.io.File

/** Route composable connecting [PageEditorViewModel] and ML Kit scanner to [PageEditorScreen]. */
@Composable
fun PageEditorRoute(
    onBack: () -> Unit,
    onCrop: (documentId: Long, pageId: Long) -> Unit,
    onReorder: (Long) -> Unit,
    onOpenFilters: (documentId: Long, pageIndex: Int) -> Unit,
    onOpenPdfViewer: (Long) -> Unit,
    onOpenOcrLanguages: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: PageEditorViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current
    val scope = rememberCoroutineScope()

    val pagerState = rememberPagerState(
        initialPage = 0,
        pageCount = { uiState.pages.size },
    )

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

    val storagePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            viewModel.onSavePdf()
        } else {
            viewModel.onStoragePermissionDenied()
        }
    }

    fun requestSavePdf() {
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
        viewModel.onSavePdf()
    }

    fun launchAddPagesScanner(pageLimit: Int) {
        if (uiState.isBusy) return
        val activity = context.findActivity()
        if (activity == null) {
            viewModel.onScanLaunchError(R.string.scan_module_unavailable)
            return
        }
        DocumentScannerClient.requestScanIntent(activity, pageLimit = pageLimit) { launchResult ->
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

    LaunchedEffect(uiState.pages.size) {
        if (uiState.pages.isNotEmpty() && pagerState.currentPage >= uiState.pages.size) {
            pagerState.scrollToPage(uiState.pages.lastIndex)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is PageEditorEvent.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(resources.getString(event.messageResId))
                }

                is PageEditorEvent.ShowFormattedMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        resources.getString(event.messageResId, event.formatArg),
                    )
                }

                is PageEditorEvent.ShowUndoDelete -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    scope.launch {
                        val result = snackbarHostState.showSnackbar(
                            message = resources.getString(R.string.editor_page_deleted),
                            actionLabel = resources.getString(R.string.editor_undo),
                            duration = SnackbarDuration.Indefinite,
                        )
                        if (result == SnackbarResult.ActionPerformed) {
                            viewModel.onUndoDeletePage()
                        }
                    }
                }

                PageEditorEvent.DismissUndoSnackbar -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                }

                is PageEditorEvent.ScrollToPage -> {
                    val count = uiState.pages.size
                    if (count > 0) {
                        pagerState.animateScrollToPage(event.index.coerceIn(0, count - 1))
                    }
                }

                is PageEditorEvent.CopyTextToClipboard -> {
                    val clipboard = context.getSystemService(ClipboardManager::class.java)
                    clipboard?.setPrimaryClip(
                        ClipData.newPlainText(
                            resources.getString(R.string.app_name),
                            event.text,
                        ),
                    )
                }

                is PageEditorEvent.NavigateToPdfViewer -> onOpenPdfViewer(event.documentId)

                is PageEditorEvent.OpenPdfWith -> {
                    val shareableUri = runCatching {
                        PdfUriHelper.toShareableUri(context, event.uriString)
                    }.getOrNull()
                    if (shareableUri == null) {
                        viewModel.onOpenPdfFailed()
                    } else {
                        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(shareableUri, "application/pdf")
                            clipData = ClipData.newRawUri(event.displayFileName, shareableUri)
                            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        val chooser = Intent.createChooser(
                            viewIntent,
                            resources.getString(R.string.chooser_open_with_title),
                        )
                        try {
                            context.startActivity(chooser)
                        } catch (_: ActivityNotFoundException) {
                            viewModel.onOpenPdfFailed()
                        }
                    }
                }

                is PageEditorEvent.SharePdf -> {
                    val shareableUri = runCatching {
                        PdfUriHelper.toShareableUri(context, event.uriString)
                    }.getOrNull()
                    if (shareableUri == null) {
                        viewModel.onOpenPdfFailed()
                    } else {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            putExtra(Intent.EXTRA_STREAM, shareableUri)
                            clipData = ClipData.newRawUri(event.displayFileName, shareableUri)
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
                }

                PageEditorEvent.NavigateBack -> onBack()
            }
        }
    }

    PageEditorScreen(
        uiState = uiState,
        pagerState = pagerState,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onTitleClick = viewModel::onOpenRename,
        onExportClick = viewModel::onOpenExport,
        onDismissExport = viewModel::onDismissExport,
        onExportFileNameChange = viewModel::onExportFileNameChanged,
        onExportPageSizeSelected = viewModel::onExportPageSizeSelected,
        onExportQualitySelected = viewModel::onExportQualitySelected,
        onToggleExportOcr = viewModel::onToggleExportOcr,
        onExportOcrEngineSelected = viewModel::onExportOcrEngineSelected,
        onToggleExportOcrLanguage = viewModel::onToggleExportOcrLanguage,
        onOpenOcrLanguages = onOpenOcrLanguages,
        onSavePdfClick = ::requestSavePdf,
        onSharePdfClick = viewModel::onSharePdf,
        onCancelExportClick = viewModel::onCancelExport,
        onDismissRename = viewModel::onDismissRename,
        onConfirmRename = viewModel::onConfirmRename,
        onDismissDeleteDocument = viewModel::onDismissDeleteDocument,
        onConfirmDeleteDocument = viewModel::onConfirmDeleteDocument,
        onFiltersClick = {
            if (uiState.pages.isNotEmpty()) {
                onOpenFilters(viewModel.documentId, pagerState.currentPage)
            }
        },
        onPreviewPdfClick = viewModel::onPreviewPdfClicked,
        onOpenWithPdfClick = viewModel::onOpenWithPdfClicked,
        onShareOverflowPdfClick = viewModel::onShareOverflowPdfClicked,
        onRotateClick = {
            val page = uiState.pages.getOrNull(pagerState.currentPage)
            if (page != null) viewModel.onRotatePage(page.id)
        },
        onCropClick = {
            val page = uiState.pages.getOrNull(pagerState.currentPage)
            if (page != null) {
                onCrop(viewModel.documentId, page.id)
            }
        },
        onDeleteClick = {
            val page = uiState.pages.getOrNull(pagerState.currentPage)
            if (page != null) viewModel.onDeletePageRequested(page)
        },
        onReorderClick = { onReorder(viewModel.documentId) },
        onCopyTextClick = {
            val page = uiState.pages.getOrNull(pagerState.currentPage)
            if (page != null) viewModel.onCopyPageText(page)
        },
        onAddPagesClick = {
            val remainingSlots = DocumentScannerClient.PAGE_LIMIT - uiState.pages.size
            if (remainingSlots <= 0) {
                viewModel.onScanLaunchError(R.string.editor_page_limit_reached)
            } else {
                launchAddPagesScanner(pageLimit = remainingSlots)
            }
        },
        modifier = modifier,
    )
}

/**
 * Interactive Liquid Glass Page Editor screen with swipeable opaque page preview, page counter,
 * renameable title, Export button, and 6-tool bottom dock.
 */
@Composable
fun PageEditorScreen(
    uiState: PageEditorUiState,
    pagerState: androidx.compose.foundation.pager.PagerState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onTitleClick: () -> Unit,
    onExportClick: () -> Unit,
    onDismissExport: () -> Unit,
    onExportFileNameChange: (String) -> Unit,
    onExportPageSizeSelected: (PdfPageSize) -> Unit,
    onExportQualitySelected: (PdfQuality) -> Unit,
    onToggleExportOcr: (Boolean) -> Unit,
    onExportOcrEngineSelected: (OcrEngine) -> Unit,
    onToggleExportOcrLanguage: (String) -> Unit,
    onOpenOcrLanguages: () -> Unit,
    onSavePdfClick: () -> Unit,
    onSharePdfClick: () -> Unit,
    onCancelExportClick: () -> Unit,
    onDismissRename: () -> Unit,
    onConfirmRename: (String) -> Unit,
    onDismissDeleteDocument: () -> Unit,
    onConfirmDeleteDocument: () -> Unit,
    onFiltersClick: () -> Unit,
    onPreviewPdfClick: () -> Unit,
    onOpenWithPdfClick: () -> Unit,
    onShareOverflowPdfClick: () -> Unit,
    onRotateClick: () -> Unit,
    onCropClick: () -> Unit,
    onDeleteClick: () -> Unit,
    onReorderClick: () -> Unit,
    onCopyTextClick: () -> Unit,
    onAddPagesClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val visualRotationMap = remember { mutableStateMapOf<Long, Float>() }
    var showOverflowSheet by remember { mutableStateOf(false) }

    LiquidGlassContainer(modifier = modifier.fillMaxSize()) { hazeState ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                GlassTopBar(
                    title = uiState.document?.name ?: stringResource(R.string.editor_default_title),
                    onTitleClick = if (uiState.document != null) onTitleClick else null,
                    titleTrailingIcon = if (uiState.document != null) Icons.Rounded.Edit else null,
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
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            GlassButton(
                                text = stringResource(R.string.editor_export),
                                onClick = onExportClick,
                                variant = GlassButtonVariant.Primary,
                                enabled = uiState.pages.isNotEmpty(),
                            )
                            GlassIconButton(
                                icon = Icons.Rounded.MoreVert,
                                contentDescription = stringResource(R.string.menu_more_options),
                                onClick = { showOverflowSheet = true },
                                enabled = uiState.pages.isNotEmpty(),
                                size = 38.dp,
                            )
                        }
                    },
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .hazeSource(state = hazeState, zIndex = 1f),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        uiState.isLoading -> {
                            CircularProgressIndicator(
                                color = ScannerColors.ElectricCyan,
                                modifier = Modifier.size(32.dp),
                            )
                        }

                        uiState.pages.isEmpty() -> {
                            GlassSurface(
                                cornerRadius = 24.dp,
                                modifier = Modifier.padding(horizontal = 24.dp),
                            ) {
                                Text(
                                    text = stringResource(R.string.editor_no_pages),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center,
                                    modifier = Modifier.padding(24.dp),
                                )
                            }
                        }

                        else -> {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                HorizontalPager(
                                    state = pagerState,
                                    beyondViewportPageCount = 1,
                                    contentPadding = PaddingValues(horizontal = 24.dp),
                                    pageSpacing = 16.dp,
                                    key = { index -> uiState.pages.getOrNull(index)?.id ?: index },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                ) { pageIndex ->
                                    val page = uiState.pages.getOrNull(pageIndex)
                                    if (page != null) {
                                        val targetVisualRotation = remember(page.id, page.rotation) {
                                            val previous = visualRotationMap[page.id]
                                            val next = if (previous == null) {
                                                page.rotation.toFloat()
                                            } else {
                                                val prevMod = ((previous.toInt() % 360) + 360) % 360
                                                val delta = ((page.rotation - prevMod) % 360 + 360) % 360
                                                previous + delta.toFloat()
                                            }
                                            visualRotationMap[page.id] = next
                                            next
                                        }
                                        PageCanvasCard(
                                            page = page,
                                            pageIndex = pageIndex,
                                            totalPages = uiState.pages.size,
                                            targetRotationDegrees = targetVisualRotation,
                                        )
                                    }
                                }

                                val currentDisplayPage = (pagerState.currentPage + 1)
                                    .coerceIn(1, uiState.pages.size)
                                GlassSurface(
                                    cornerRadius = 24.dp,
                                    modifier = Modifier.padding(top = 6.dp, bottom = 6.dp),
                                ) {
                                    Text(
                                        text = "$currentDisplayPage / ${uiState.pages.size}",
                                        style = MaterialTheme.typography.labelMedium.tabularNums,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier.padding(
                                            horizontal = 16.dp,
                                            vertical = 8.dp,
                                        ),
                                    )
                                }
                            }
                        }
                    }
                }

                GlassBottomDock(
                    applyNavigationBarPadding = false,
                    actions = listOf(
                        GlassDockAction(
                            label = stringResource(R.string.editor_action_filters),
                            icon = Icons.Rounded.Tune,
                            onClick = onFiltersClick,
                        ),
                        GlassDockAction(
                            label = stringResource(R.string.editor_action_rotate),
                            icon = Icons.AutoMirrored.Rounded.RotateRight,
                            onClick = onRotateClick,
                        ),
                        GlassDockAction(
                            label = stringResource(R.string.editor_action_crop),
                            icon = Icons.Rounded.Crop,
                            onClick = onCropClick,
                        ),
                        GlassDockAction(
                            label = stringResource(R.string.editor_action_delete),
                            icon = Icons.Rounded.DeleteOutline,
                            onClick = onDeleteClick,
                        ),
                        GlassDockAction(
                            label = stringResource(R.string.editor_action_reorder),
                            icon = Icons.Rounded.GridView,
                            onClick = onReorderClick,
                        ),
                        GlassDockAction(
                            label = stringResource(R.string.editor_action_copy_text),
                            icon = Icons.Rounded.ContentCopy,
                            onClick = onCopyTextClick,
                        ),
                        GlassDockAction(
                            label = stringResource(R.string.editor_action_add_pages),
                            icon = Icons.Rounded.AddPhotoAlternate,
                            onClick = onAddPagesClick,
                        ),
                    ),
                )
            }

            // Floating Glass Snackbar with Undo support
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 98.dp),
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

            // Overflow menu sheet (Preview / Open with / Share)
            GlassBottomSheet(
                visible = showOverflowSheet,
                onDismissRequest = { showOverflowSheet = false },
                level = GlassLevel.Dialog,
                title = uiState.document?.name,
            ) {
                GlassButton(
                    text = stringResource(R.string.action_preview),
                    onClick = {
                        showOverflowSheet = false
                        onPreviewPdfClick()
                    },
                    icon = Icons.Rounded.Visibility,
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassButton(
                    text = stringResource(R.string.action_open_with),
                    onClick = {
                        showOverflowSheet = false
                        onOpenWithPdfClick()
                    },
                    icon = Icons.AutoMirrored.Rounded.OpenInNew,
                    modifier = Modifier.fillMaxWidth(),
                )
                GlassButton(
                    text = stringResource(R.string.action_share),
                    onClick = {
                        showOverflowSheet = false
                        onShareOverflowPdfClick()
                    },
                    icon = Icons.Rounded.Share,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            // PDF Export bottom sheet
            ExportBottomSheet(
                visible = uiState.showExportSheet,
                fileName = uiState.exportFileName,
                fileNameError = uiState.exportFileNameError,
                pageSize = uiState.exportPageSize,
                quality = uiState.exportQuality,
                enableOcr = uiState.exportEnableOcr,
                ocrEngine = uiState.exportOcrEngine,
                selectedOcrLanguages = uiState.exportSelectedOcrLanguages,
                downloadedOcrLanguages = uiState.downloadedOcrLanguages,
                hasOsdPack = uiState.hasOsdPack,
                estimatedSizeBytes = uiState.estimatedPdfSizeBytes,
                pageCount = uiState.pages.size,
                isExporting = uiState.isExporting,
                progressDone = uiState.exportProgressDone,
                progressTotal = uiState.exportProgressTotal,
                onFileNameChange = onExportFileNameChange,
                onPageSizeSelected = onExportPageSizeSelected,
                onQualitySelected = onExportQualitySelected,
                onToggleOcr = onToggleExportOcr,
                onOcrEngineSelected = onExportOcrEngineSelected,
                onToggleOcrLanguage = onToggleExportOcrLanguage,
                onOpenOcrLanguages = onOpenOcrLanguages,
                onSaveClick = onSavePdfClick,
                onShareClick = onSharePdfClick,
                onCancelExport = onCancelExportClick,
                onDismissRequest = onDismissExport,
            )

            // Rename document sheet
            val docName = uiState.document?.name.orEmpty()
            var draftName by remember(uiState.showRenameSheet, docName) {
                mutableStateOf(docName)
            }
            GlassBottomSheet(
                visible = uiState.showRenameSheet,
                onDismissRequest = onDismissRename,
                level = GlassLevel.Dialog,
                title = stringResource(R.string.home_rename_title),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .imePadding(),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    GlassTextField(
                        value = draftName,
                        onValueChange = { draftName = it },
                        label = stringResource(R.string.home_rename_label),
                        placeholder = stringResource(R.string.home_rename_placeholder),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                if (draftName.trim().isNotEmpty()) {
                                    onConfirmRename(draftName)
                                }
                            },
                        ),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GlassButton(
                            text = stringResource(R.string.action_cancel),
                            onClick = onDismissRename,
                            variant = GlassButtonVariant.Secondary,
                            modifier = Modifier.weight(1f),
                        )
                        GlassButton(
                            text = stringResource(R.string.action_save),
                            onClick = { onConfirmRename(draftName) },
                            variant = GlassButtonVariant.Primary,
                            enabled = draftName.trim().isNotEmpty(),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Delete last page / document confirmation sheet
            GlassBottomSheet(
                visible = uiState.showDeleteDocumentSheet,
                onDismissRequest = onDismissDeleteDocument,
                level = GlassLevel.Dialog,
                title = stringResource(R.string.editor_delete_last_title),
            ) {
                Text(
                    text = stringResource(R.string.editor_delete_last_message, docName),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onDismissDeleteDocument,
                        variant = GlassButtonVariant.Secondary,
                        modifier = Modifier.weight(1f),
                    )
                    GlassButton(
                        text = stringResource(R.string.action_delete),
                        onClick = onConfirmDeleteDocument,
                        variant = GlassButtonVariant.Primary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

            // Processing overlay while recropping or appending pages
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
private fun PageCanvasCard(
    page: Page,
    pageIndex: Int,
    totalPages: Int,
    targetRotationDegrees: Float,
) {
    val context = LocalContext.current
    val animatedRotation by animateFloatAsState(
        targetValue = targetRotationDegrees,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium,
        ),
        label = "page_rotation",
    )

    val isQuarterTurn = (page.rotation % 180) != 0

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        val ratio = 3f / 4f
        val targetW = if (isQuarterTurn) {
            min(maxHeight, maxWidth * ratio)
        } else {
            min(maxWidth, maxHeight * ratio)
        }
        val targetH = targetW / ratio

        val cardWidth by animateDpAsState(targetValue = targetW, label = "card_w")
        val cardHeight by animateDpAsState(targetValue = targetH, label = "card_h")

        val request = remember(page.id, page.displayPath, page.filter, page.filterIntensity, page.rotation) {
            val file = File(page.displayPath)
            val cacheKey =
                "${file.absolutePath}:${file.lastModified()}:${page.filter.name}:i${page.filterIntensity}:r${page.rotation}"
            ImageRequest.Builder(context)
                .data(file)
                .memoryCacheKey(cacheKey)
                .diskCacheKey(cacheKey)
                .build()
        }

        Box(
            modifier = Modifier
                .size(width = cardWidth, height = cardHeight)
                .graphicsLayer {
                    rotationZ = animatedRotation
                }
                .shadow(
                    elevation = 20.dp,
                    shape = RoundedCornerShape(12.dp),
                    clip = false,
                )
                .clip(RoundedCornerShape(12.dp))
                .background(Color.White),
            contentAlignment = Alignment.Center,
        ) {
            AsyncImage(
                model = request,
                contentDescription = stringResource(
                    R.string.editor_page_cd,
                    pageIndex + 1,
                    totalPages,
                ),
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}
