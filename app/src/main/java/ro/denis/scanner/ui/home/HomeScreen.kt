package ro.denis.scanner.ui.home

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.hazeSource
import ro.denis.scanner.R
import ro.denis.scanner.data.storage.PdfUriHelper
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.PdfImportMode
import ro.denis.scanner.ui.capture.DocumentScannerClient
import ro.denis.scanner.ui.capture.ScannerLaunchResult
import ro.denis.scanner.ui.capture.findActivity
import ro.denis.scanner.ui.components.GlassBottomSheet
import ro.denis.scanner.ui.components.GlassButton
import ro.denis.scanner.ui.components.GlassButtonVariant
import ro.denis.scanner.ui.components.GlassFab
import ro.denis.scanner.ui.components.GlassIconButton
import ro.denis.scanner.ui.components.GlassLevel
import ro.denis.scanner.ui.components.GlassSurface
import ro.denis.scanner.ui.components.GlassTextField
import ro.denis.scanner.ui.components.LiquidGlassContainer
import ro.denis.scanner.ui.theme.ScannerColors
import ro.denis.scanner.ui.theme.ScannerTheme
import ro.denis.scanner.ui.theme.tabularNums

/** Stateful route composable connecting [HomeViewModel], scanner capture, and PDF import to [HomeScreen]. */
@Composable
fun HomeRoute(
    modifier: Modifier = Modifier,
    viewModel: HomeViewModel = hiltViewModel(),
    onOpenSettings: () -> Unit = {},
    onOpenDocument: (Long) -> Unit = {},
    onOpenMerge: (List<Long>) -> Unit = {},
    onOpenPdfViewer: (Long) -> Unit = {},
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    val resources = LocalResources.current

    BackHandler(enabled = uiState.isSelectionMode) {
        viewModel.onClearSelection()
    }

    val scannerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uris = DocumentScannerClient.extractPageUris(result.data)
            if (uris.isNotEmpty()) {
                viewModel.onScanPagesCaptured(uris)
            }
        }
    }

    val importPdfLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            viewModel.onImportExternalPdf(uri)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is HomeEvent.NavigateToEditor -> onOpenDocument(event.documentId)
                is HomeEvent.NavigateToMerge -> onOpenMerge(event.documentIds)
                is HomeEvent.NavigateToPdfViewer -> onOpenPdfViewer(event.documentId)
                is HomeEvent.OpenPdfWith -> {
                    val shareableUri = runCatching {
                        PdfUriHelper.toShareableUri(context, event.uriString)
                    }.getOrNull()
                    if (shareableUri == null) {
                        viewModel.onOpenPdfFailed()
                    } else {
                        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(shareableUri, "application/pdf")
                            clipData = ClipData.newRawUri(event.title, shareableUri)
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

                is HomeEvent.SharePdf -> {
                    val shareableUri = runCatching {
                        PdfUriHelper.toShareableUri(context, event.uriString)
                    }.getOrNull()
                    if (shareableUri == null) {
                        viewModel.onOpenPdfFailed()
                    } else {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "application/pdf"
                            putExtra(Intent.EXTRA_STREAM, shareableUri)
                            clipData = ClipData.newRawUri(event.title, shareableUri)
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

                is HomeEvent.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(resources.getString(event.messageResId))
                }
            }
        }
    }

    HomeScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onSearchQueryChange = viewModel::onSearchQueryChange,
        onDocumentClick = viewModel::onDocumentClick,
        onDocumentLongPress = viewModel::onDocumentLongPress,
        onOpenCardMenu = viewModel::onOpenCardMenu,
        onDismissCardMenu = viewModel::onDismissCardMenu,
        onPreviewDocument = viewModel::onPreviewDocument,
        onOpenWithDocument = viewModel::onOpenWithDocument,
        onShareDocument = viewModel::onShareDocument,
        onRequestRenameFromMenu = viewModel::onRequestRenameFromMenu,
        onRequestDeleteFromMenu = viewModel::onRequestDeleteFromMenu,
        onClearSelection = viewModel::onClearSelection,
        onRequestMergeSelected = viewModel::onRequestMergeSelected,
        onRequestRenameSelected = viewModel::onRequestRenameSelected,
        onConfirmRename = viewModel::onConfirmRename,
        onDismissRename = viewModel::onDismissRename,
        onRequestDeleteSelected = viewModel::onRequestDeleteSelected,
        onConfirmDelete = viewModel::onConfirmDelete,
        onDismissDelete = viewModel::onDismissDelete,
        onDismissUnexportedDialog = viewModel::onDismissUnexportedDialog,
        onConfirmExportAndMerge = viewModel::onConfirmExportAndMerge,
        onOpenUnexportedInEditor = viewModel::onOpenUnexportedInEditor,
        onDismissMissingPdfDialog = viewModel::onDismissMissingPdfDialog,
        onReexportMissingDocument = viewModel::onReexportMissingDocument,
        onConvertDocumentToEditable = viewModel::onConvertDocumentToEditable,
        onConfirmImportChoice = viewModel::onConfirmImportChoice,
        onDismissImportChoice = viewModel::onDismissImportChoice,
        onCancelPdfConversion = viewModel::onCancelPdfConversion,
        onImportPdfClick = {
            if (!uiState.isImporting) {
                importPdfLauncher.launch(arrayOf("application/pdf"))
            }
        },
        onScanClick = {
            if (uiState.isImporting) return@HomeScreen
            val activity = context.findActivity()
            if (activity == null) {
                viewModel.onScanLaunchError(R.string.scan_module_unavailable)
                return@HomeScreen
            }
            DocumentScannerClient.requestScanIntent(activity) { launchResult ->
                when (launchResult) {
                    is ScannerLaunchResult.Ready -> {
                        try {
                            val request = IntentSenderRequest
                                .Builder(launchResult.intentSender)
                                .build()
                            scannerLauncher.launch(request)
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
        },
        onOpenSettings = onOpenSettings,
        modifier = modifier,
    )
}

/** Stateless Home screen displaying the Liquid Glass document grid, multi-select top bar, search, and PDF import. */
@Composable
fun HomeScreen(
    uiState: HomeUiState,
    onSearchQueryChange: (String) -> Unit,
    onDocumentClick: (Document) -> Unit,
    onDocumentLongPress: (Document) -> Unit,
    onOpenCardMenu: (Document) -> Unit,
    onDismissCardMenu: () -> Unit,
    onPreviewDocument: (Document) -> Unit,
    onOpenWithDocument: (Document) -> Unit,
    onShareDocument: (Document) -> Unit,
    onRequestRenameFromMenu: (Document) -> Unit,
    onRequestDeleteFromMenu: (Document) -> Unit,
    onClearSelection: () -> Unit,
    onRequestMergeSelected: () -> Unit,
    onRequestRenameSelected: () -> Unit,
    onConfirmRename: (String) -> Unit,
    onDismissRename: () -> Unit,
    onRequestDeleteSelected: () -> Unit,
    onConfirmDelete: () -> Unit,
    onDismissDelete: () -> Unit,
    onDismissUnexportedDialog: () -> Unit,
    onConfirmExportAndMerge: () -> Unit,
    onOpenUnexportedInEditor: () -> Unit,
    onDismissMissingPdfDialog: () -> Unit,
    onReexportMissingDocument: (Document) -> Unit,
    onConvertDocumentToEditable: (Document) -> Unit,
    onConfirmImportChoice: (PdfImportMode, Boolean) -> Unit,
    onDismissImportChoice: () -> Unit,
    onCancelPdfConversion: () -> Unit,
    onImportPdfClick: () -> Unit,
    onScanClick: () -> Unit,
    modifier: Modifier = Modifier,
    snackbarHostState: SnackbarHostState = remember { SnackbarHostState() },
    onOpenSettings: () -> Unit = {},
) {
    val statusBarTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val selectionIndexMap = remember(uiState.selectedDocumentIds) {
        uiState.selectedDocumentIds.withIndex().associate { (idx, id) -> id to (idx + 1) }
    }

    LiquidGlassContainer(modifier = modifier.fillMaxSize()) { hazeState ->
        Box(modifier = Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxSize()
                    .hazeSource(state = hazeState, zIndex = 1f),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = statusBarTop + 20.dp,
                    bottom = navBarBottom + 124.dp,
                ),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                item(
                    key = "home_header",
                    span = { GridItemSpan(maxLineSpan) },
                ) {
                    if (uiState.isSelectionMode) {
                        SelectionTopBar(
                            selectedCount = uiState.selectedDocumentIds.size,
                            onClearSelection = onClearSelection,
                            onMergeClick = onRequestMergeSelected,
                            onRenameClick = onRequestRenameSelected,
                            onDeleteClick = onRequestDeleteSelected,
                        )
                    } else {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.displayMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            GlassIconButton(
                                icon = Icons.Rounded.Settings,
                                contentDescription = stringResource(R.string.settings_open_cd),
                                onClick = onOpenSettings,
                            )
                        }
                    }
                }

                if (!uiState.isSelectionMode) {
                    item(
                        key = "home_search_and_import",
                        span = { GridItemSpan(maxLineSpan) },
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            GlassTextField(
                                value = uiState.searchQuery,
                                onValueChange = onSearchQueryChange,
                                placeholder = stringResource(R.string.home_search_placeholder),
                                leadingIcon = Icons.Rounded.Search,
                                trailingIcon = if (uiState.searchQuery.isNotEmpty()) {
                                    {
                                        GlassIconButton(
                                            icon = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.home_clear_search),
                                            onClick = { onSearchQueryChange("") },
                                            size = 32.dp,
                                        )
                                    }
                                } else {
                                    null
                                },
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                            )
                            GlassButton(
                                text = stringResource(R.string.home_import_pdf),
                                onClick = onImportPdfClick,
                                variant = GlassButtonVariant.Secondary,
                                icon = Icons.Rounded.FileOpen,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }

                if (uiState.isLoading) {
                    item(
                        key = "home_loading",
                        span = { GridItemSpan(maxLineSpan) },
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 64.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(
                                color = ScannerColors.ElectricCyan,
                                modifier = Modifier.size(32.dp),
                            )
                        }
                    }
                } else if (uiState.documents.isEmpty()) {
                    item(
                        key = "home_empty",
                        span = { GridItemSpan(maxLineSpan) },
                    ) {
                        HomeEmptyState(
                            isSearchActive = uiState.searchQuery.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 48.dp),
                        )
                    }
                } else {
                    items(
                        items = uiState.documents,
                        key = { it.id },
                    ) { document ->
                        DocumentCard(
                            document = document,
                            isSelectionMode = uiState.isSelectionMode,
                            selectionOrder = selectionIndexMap[document.id],
                            onClick = { onDocumentClick(document) },
                            onLongClick = { onDocumentLongPress(document) },
                            onMenuClick = { onOpenCardMenu(document) },
                        )
                    }
                }
            }

            if (!uiState.isSelectionMode) {
                GlassFab(
                    text = stringResource(R.string.home_scan_fab),
                    icon = Icons.Rounded.DocumentScanner,
                    onClick = onScanClick,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(bottom = 24.dp),
                )
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 96.dp),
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

            // Document card menu sheet (Preview / Open with / Share / Rename / Delete)
            val menuDoc = uiState.menuDocument
            GlassBottomSheet(
                visible = menuDoc != null,
                onDismissRequest = onDismissCardMenu,
                level = GlassLevel.Dialog,
                title = menuDoc?.name,
            ) {
                if (menuDoc != null) {
                    if (uiState.menuDocumentCanConvert) {
                        GlassButton(
                            text = stringResource(R.string.action_convert_for_editing),
                            onClick = { onConvertDocumentToEditable(menuDoc) },
                            icon = Icons.Rounded.AutoFixHigh,
                            variant = GlassButtonVariant.Primary,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    GlassButton(
                        text = stringResource(R.string.action_preview),
                        onClick = { onPreviewDocument(menuDoc) },
                        icon = Icons.Rounded.Visibility,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GlassButton(
                        text = stringResource(R.string.action_open_with),
                        onClick = { onOpenWithDocument(menuDoc) },
                        icon = Icons.AutoMirrored.Rounded.OpenInNew,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GlassButton(
                        text = stringResource(R.string.action_share),
                        onClick = { onShareDocument(menuDoc) },
                        icon = Icons.Rounded.Share,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GlassButton(
                        text = stringResource(R.string.home_action_rename),
                        onClick = { onRequestRenameFromMenu(menuDoc) },
                        icon = Icons.Rounded.Edit,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    GlassButton(
                        text = stringResource(R.string.home_action_delete),
                        onClick = { onRequestDeleteFromMenu(menuDoc) },
                        icon = Icons.Rounded.DeleteOutline,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Missing PDF dialog with re-export option
            val missingDoc = uiState.missingPdfDocument
            GlassBottomSheet(
                visible = missingDoc != null,
                onDismissRequest = onDismissMissingPdfDialog,
                level = GlassLevel.Dialog,
                title = missingDoc?.name,
            ) {
                if (missingDoc != null) {
                    Text(
                        text = stringResource(R.string.pdf_missing_error),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GlassButton(
                            text = stringResource(R.string.action_cancel),
                            onClick = onDismissMissingPdfDialog,
                            variant = GlassButtonVariant.Secondary,
                            modifier = Modifier.weight(1f),
                        )
                        GlassButton(
                            text = stringResource(R.string.pdf_missing_reexport),
                            onClick = { onReexportMissingDocument(missingDoc) },
                            variant = GlassButtonVariant.Primary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Rename bottom sheet
            val renameDoc = uiState.renameDocument
            var draftName by remember(renameDoc?.id) {
                mutableStateOf(renameDoc?.name.orEmpty())
            }
            LaunchedEffect(renameDoc?.id) {
                draftName = renameDoc?.name.orEmpty()
            }
            GlassBottomSheet(
                visible = renameDoc != null,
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

            // Delete confirmation bottom sheet (single or multiple selected)
            val deleteDocs = uiState.deleteDocuments
            val deleteTitle = if (deleteDocs.size > 1) {
                stringResource(R.string.home_delete_multi_title)
            } else {
                stringResource(R.string.home_delete_title)
            }
            GlassBottomSheet(
                visible = deleteDocs.isNotEmpty(),
                onDismissRequest = onDismissDelete,
                level = GlassLevel.Dialog,
                title = deleteTitle,
            ) {
                if (deleteDocs.isNotEmpty()) {
                    val message = if (deleteDocs.size > 1) {
                        stringResource(R.string.home_delete_multi_message, deleteDocs.size)
                    } else {
                        stringResource(R.string.home_delete_message, deleteDocs.first().name)
                    }
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        GlassButton(
                            text = stringResource(R.string.action_cancel),
                            onClick = onDismissDelete,
                            variant = GlassButtonVariant.Secondary,
                            modifier = Modifier.weight(1f),
                        )
                        GlassButton(
                            text = stringResource(R.string.action_delete),
                            onClick = onConfirmDelete,
                            variant = GlassButtonVariant.Primary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }

            // Unexported documents for merge dialog
            val missingForMerge = uiState.unexportedForMerge
            GlassBottomSheet(
                visible = missingForMerge.isNotEmpty(),
                onDismissRequest = onDismissUnexportedDialog,
                level = GlassLevel.Dialog,
                title = stringResource(R.string.home_merge_export_required_title),
            ) {
                if (missingForMerge.isNotEmpty()) {
                    val docNames = missingForMerge.joinToString(", ") { "„${it.name}”" }
                    Text(
                        text = stringResource(R.string.home_merge_export_required_message, docNames),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (uiState.isExportingForMerge) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                color = ScannerColors.ElectricCyan,
                                strokeWidth = 2.5.dp,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(R.string.home_merge_exporting_progress),
                                style = MaterialTheme.typography.labelMedium,
                                color = ScannerColors.ElectricCyan,
                            )
                        }
                    }
                    GlassButton(
                        text = stringResource(R.string.home_merge_export_and_merge),
                        onClick = onConfirmExportAndMerge,
                        variant = GlassButtonVariant.Primary,
                        enabled = !uiState.isExportingForMerge,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    if (missingForMerge.size == 1) {
                        GlassButton(
                            text = stringResource(R.string.home_merge_open_editor),
                            onClick = onOpenUnexportedInEditor,
                            variant = GlassButtonVariant.Secondary,
                            enabled = !uiState.isExportingForMerge,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    GlassButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onDismissUnexportedDialog,
                        variant = GlassButtonVariant.Secondary,
                        enabled = !uiState.isExportingForMerge,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Import PDF choice dialog ("Editabil" vs "Păstrează PDF-ul original")
            var selectedImportMode by remember(uiState.showImportChoiceDialog) {
                mutableStateOf(PdfImportMode.EDITABLE)
            }
            var dontAskAgain by remember(uiState.showImportChoiceDialog) {
                mutableStateOf(false)
            }
            GlassBottomSheet(
                visible = uiState.showImportChoiceDialog,
                onDismissRequest = onDismissImportChoice,
                level = GlassLevel.Dialog,
                title = stringResource(R.string.pdf_import_choice_title),
            ) {
                PdfImportChoiceOptionCard(
                    title = stringResource(R.string.pdf_import_choice_editable_title),
                    subtitle = stringResource(R.string.pdf_import_choice_editable_hint),
                    badgeText = stringResource(R.string.pdf_import_choice_recommended),
                    selected = selectedImportMode == PdfImportMode.EDITABLE,
                    onClick = { selectedImportMode = PdfImportMode.EDITABLE },
                )
                PdfImportChoiceOptionCard(
                    title = stringResource(R.string.pdf_import_choice_original_title),
                    subtitle = stringResource(R.string.pdf_import_choice_original_hint),
                    badgeText = null,
                    selected = selectedImportMode == PdfImportMode.ORIGINAL_PDF,
                    onClick = { selectedImportMode = PdfImportMode.ORIGINAL_PDF },
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { dontAskAgain = !dontAskAgain }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Checkbox(
                        checked = dontAskAgain,
                        onCheckedChange = { dontAskAgain = it },
                        colors = CheckboxDefaults.colors(
                            checkedColor = ScannerColors.ElectricCyan,
                            uncheckedColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            checkmarkColor = ScannerColors.NavyDeep,
                        ),
                    )
                    Text(
                        text = stringResource(R.string.pdf_import_choice_dont_ask),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    GlassButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onDismissImportChoice,
                        variant = GlassButtonVariant.Secondary,
                        modifier = Modifier.weight(1f),
                    )
                    GlassButton(
                        text = stringResource(R.string.action_continue),
                        onClick = { onConfirmImportChoice(selectedImportMode, dontAskAgain) },
                        variant = GlassButtonVariant.Primary,
                        modifier = Modifier.weight(1f),
                    )
                }
            }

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
                        onClick = onCancelPdfConversion,
                        variant = GlassButtonVariant.Secondary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Importing scanned pages or external PDF overlay
            if (uiState.isImporting || uiState.isExportingForMerge) {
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
                                text = stringResource(
                                    if (uiState.isExportingForMerge) {
                                        R.string.home_merge_exporting_progress
                                    } else {
                                        R.string.scan_importing_pages
                                    },
                                ),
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
private fun SelectionTopBar(
    selectedCount: Int,
    onClearSelection: () -> Unit,
    onMergeClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    GlassSurface(
        level = GlassLevel.Floating,
        cornerRadius = 24.dp,
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp),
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
                contentDescription = stringResource(R.string.home_selection_close),
                onClick = onClearSelection,
                size = 38.dp,
            )
            Text(
                text = pluralStringResource(
                    id = R.plurals.home_selected_count,
                    count = selectedCount,
                    selectedCount,
                ),
                style = MaterialTheme.typography.titleMedium.tabularNums,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            if (selectedCount == 1) {
                GlassIconButton(
                    icon = Icons.Rounded.Edit,
                    contentDescription = stringResource(R.string.home_action_rename),
                    onClick = onRenameClick,
                    size = 38.dp,
                )
            }
            GlassIconButton(
                icon = Icons.Rounded.DeleteOutline,
                contentDescription = stringResource(R.string.home_action_delete),
                onClick = onDeleteClick,
                size = 38.dp,
            )
            GlassButton(
                text = stringResource(R.string.home_action_merge),
                onClick = onMergeClick,
                variant = GlassButtonVariant.Primary,
                icon = Icons.AutoMirrored.Rounded.CallMerge,
                enabled = selectedCount >= 2,
            )
        }
    }
}

@Composable
private fun HomeEmptyState(
    isSearchActive: Boolean,
    modifier: Modifier = Modifier,
) {
    GlassSurface(
        modifier = modifier,
        cornerRadius = 28.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 36.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            GlassSurface(
                modifier = Modifier.size(84.dp),
                cornerRadius = 42.dp,
                tintColor = ScannerColors.ElectricCyan.copy(alpha = 0.14f),
                borderColor = ScannerColors.ElectricCyan.copy(alpha = 0.35f),
            ) {
                Icon(
                    imageVector = if (isSearchActive) {
                        Icons.Rounded.SearchOff
                    } else {
                        Icons.Rounded.DocumentScanner
                    },
                    contentDescription = null,
                    tint = ScannerColors.ElectricCyan,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(38.dp),
                )
            }
            Text(
                text = stringResource(
                    if (isSearchActive) R.string.home_search_empty_title else R.string.home_empty_title,
                ),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = stringResource(
                    if (isSearchActive) {
                        R.string.home_search_empty_subtitle
                    } else {
                        R.string.home_empty_subtitle
                    },
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun PdfImportChoiceOptionCard(
    title: String,
    subtitle: String,
    badgeText: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val borderColor = if (selected) {
        ScannerColors.ElectricCyan
    } else {
        ScannerColors.GlassBorderSubtle
    }
    val fillColor = if (selected) {
        ScannerColors.ElectricCyan.copy(alpha = 0.12f)
    } else {
        ScannerColors.GlassTint
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(fillColor)
            .border(width = if (selected) 1.5.dp else 1.dp, color = borderColor, shape = RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        RadioButton(
            selected = selected,
            onClick = onClick,
            colors = RadioButtonDefaults.colors(
                selectedColor = ScannerColors.ElectricCyan,
                unselectedColor = MaterialTheme.colorScheme.onSurfaceVariant,
            ),
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (!badgeText.isNullOrBlank()) {
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = ScannerColors.ElectricCyan,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(ScannerColors.ElectricCyan.copy(alpha = 0.18f))
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Preview(showBackground = true)
@Composable
private fun HomeScreenPopulatedPreview() {
    val now = 1_765_000_000_000L
    ScannerTheme {
        HomeScreen(
            uiState = HomeUiState(
                isLoading = false,
                documents = listOf(
                    Document(1L, "Contract închiriere", now, now, 5, null, null),
                    Document(2L, "Factură utilități Q4", now, now, 2, null, null),
                    Document(3L, "Chitanță service auto", now, now, 1, null, null),
                ),
            ),
            onSearchQueryChange = {},
            onDocumentClick = {},
            onDocumentLongPress = {},
            onOpenCardMenu = {},
            onDismissCardMenu = {},
            onPreviewDocument = {},
            onOpenWithDocument = {},
            onShareDocument = {},
            onRequestRenameFromMenu = {},
            onRequestDeleteFromMenu = {},
            onClearSelection = {},
            onRequestMergeSelected = {},
            onRequestRenameSelected = {},
            onConfirmRename = {},
            onDismissRename = {},
            onRequestDeleteSelected = {},
            onConfirmDelete = {},
            onDismissDelete = {},
            onDismissUnexportedDialog = {},
            onConfirmExportAndMerge = {},
            onOpenUnexportedInEditor = {},
            onDismissMissingPdfDialog = {},
            onReexportMissingDocument = {},
            onConvertDocumentToEditable = {},
            onConfirmImportChoice = { _, _ -> },
            onDismissImportChoice = {},
            onCancelPdfConversion = {},
            onImportPdfClick = {},
            onScanClick = {},
        )
    }
}
