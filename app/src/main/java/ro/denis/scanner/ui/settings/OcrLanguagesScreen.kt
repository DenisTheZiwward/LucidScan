package ro.denis.scanner.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PrivacyTip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.hazeSource
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.OcrLanguageCatalog
import ro.denis.scanner.domain.model.OcrLanguageDownloadState
import ro.denis.scanner.ui.components.GlassIconButton
import ro.denis.scanner.ui.components.GlassSurface
import ro.denis.scanner.ui.components.GlassTopBar
import ro.denis.scanner.ui.components.LiquidGlassContainer
import ro.denis.scanner.ui.theme.ScannerColors
import ro.denis.scanner.ui.theme.tabularNums
import java.util.Locale
import kotlin.math.roundToInt

/** Route composable connecting [OcrLanguagesViewModel] to [OcrLanguagesScreen]. */
@Composable
fun OcrLanguagesRoute(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: OcrLanguagesViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val resources = LocalResources.current

    LaunchedEffect(viewModel) {
        viewModel.events.collect { event ->
            when (event) {
                is OcrLanguagesEvent.ShowFormattedMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        resources.getString(event.messageResId, event.formatArg),
                    )
                }
            }
        }
    }

    OcrLanguagesScreen(
        uiState = uiState,
        snackbarHostState = snackbarHostState,
        onBack = onBack,
        onDownloadClick = viewModel::onDownload,
        onCancelDownloadClick = viewModel::onCancelDownload,
        onDeleteClick = viewModel::onDelete,
        modifier = modifier,
    )
}

/** Liquid Glass manager screen for downloading and removing offline Tesseract language packs. */
@Composable
fun OcrLanguagesScreen(
    uiState: OcrLanguagesUiState,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onDownloadClick: (String) -> Unit,
    onCancelDownloadClick: (String) -> Unit,
    onDeleteClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    LiquidGlassContainer(modifier = modifier.fillMaxSize()) { hazeState ->
        Box(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
            ) {
                GlassTopBar(
                    title = stringResource(R.string.ocr_languages_title),
                    navigationIcon = {
                        GlassIconButton(
                            icon = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.editor_back),
                            onClick = onBack,
                            size = 40.dp,
                        )
                    },
                )

                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .hazeSource(state = hazeState, zIndex = 1f),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    item(key = "privacy_notice") {
                        GlassSurface(
                            cornerRadius = 20.dp,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.Top,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PrivacyTip,
                                    contentDescription = null,
                                    tint = ScannerColors.ElectricCyan,
                                    modifier = Modifier.size(22.dp),
                                )
                                Text(
                                    text = stringResource(R.string.ocr_languages_privacy_note),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }

                    item(key = "header_main") {
                        Text(
                            text = stringResource(R.string.ocr_languages_section_main),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = 6.dp, bottom = 2.dp),
                        )
                    }

                    items(
                        items = uiState.languages,
                        key = { it.language.code },
                    ) { item ->
                        OcrLanguageRow(
                            item = item,
                            subtitleNote = null,
                            onDownloadClick = { onDownloadClick(item.language.code) },
                            onCancelClick = { onCancelDownloadClick(item.language.code) },
                            onDeleteClick = { onDeleteClick(item.language.code) },
                        )
                    }

                    item(key = "header_helper") {
                        Text(
                            text = stringResource(R.string.ocr_languages_section_helper),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(top = 8.dp, bottom = 2.dp),
                        )
                    }

                    items(
                        items = uiState.helpers,
                        key = { it.language.code },
                    ) { helper ->
                        OcrLanguageRow(
                            item = helper,
                            subtitleNote = stringResource(R.string.ocr_language_osd_desc),
                            onDownloadClick = { onDownloadClick(helper.language.code) },
                            onCancelClick = { onCancelDownloadClick(helper.language.code) },
                            onDeleteClick = { onDeleteClick(helper.language.code) },
                        )
                    }
                }
            }

            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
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
        }
    }
}

@Composable
private fun OcrLanguageRow(
    item: OcrLanguageItemUi,
    subtitleNote: String?,
    onDownloadClick: () -> Unit,
    onCancelClick: () -> Unit,
    onDeleteClick: () -> Unit,
) {
    val language = item.language
    val state = item.state
    val displaySize = when (state) {
        is OcrLanguageDownloadState.Downloaded -> OcrLanguageCatalog.formatSizeMb(state.sizeBytes)
        else -> OcrLanguageCatalog.formatSizeMb(language.approximateSizeBytes)
    }

    GlassSurface(
        cornerRadius = 20.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = language.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = language.code.uppercase(Locale.US),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = ScannerColors.ElectricCyan,
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(ScannerColors.ElectricCyan.copy(alpha = 0.16f))
                                .border(
                                    width = 1.dp,
                                    color = ScannerColors.ElectricCyan.copy(alpha = 0.40f),
                                    shape = RoundedCornerShape(8.dp),
                                )
                                .padding(horizontal = 7.dp, vertical = 2.dp),
                        )
                        if (state is OcrLanguageDownloadState.Downloaded) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = ScannerColors.ElectricCyan,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }

                    val statusText = when (state) {
                        OcrLanguageDownloadState.NotDownloaded ->
                            "${stringResource(R.string.ocr_state_not_downloaded)} • $displaySize"

                        is OcrLanguageDownloadState.Downloading -> {
                            val pct = (state.progress * 100f).roundToInt().coerceIn(0, 100)
                            stringResource(R.string.ocr_state_downloading, pct)
                        }

                        is OcrLanguageDownloadState.Downloaded ->
                            stringResource(R.string.ocr_state_downloaded, displaySize)
                    }
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelMedium.tabularNums,
                        color = if (state is OcrLanguageDownloadState.Downloaded) {
                            ScannerColors.ElectricCyan
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                    )
                    if (!subtitleNote.isNullOrBlank()) {
                        Text(
                            text = subtitleNote,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                when (state) {
                    OcrLanguageDownloadState.NotDownloaded -> {
                        GlassIconButton(
                            icon = Icons.Rounded.Download,
                            contentDescription = stringResource(
                                R.string.ocr_action_download,
                                language.displayName,
                            ),
                            onClick = onDownloadClick,
                            size = 42.dp,
                            tint = ScannerColors.ElectricCyan,
                        )
                    }

                    is OcrLanguageDownloadState.Downloading -> {
                        GlassIconButton(
                            icon = Icons.Rounded.Close,
                            contentDescription = stringResource(
                                R.string.ocr_action_cancel_download,
                                language.displayName,
                            ),
                            onClick = onCancelClick,
                            size = 42.dp,
                        )
                    }

                    is OcrLanguageDownloadState.Downloaded -> {
                        GlassIconButton(
                            icon = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(
                                R.string.ocr_action_delete,
                                language.displayName,
                            ),
                            onClick = onDeleteClick,
                            size = 42.dp,
                        )
                    }
                }
            }

            if (state is OcrLanguageDownloadState.Downloading) {
                LinearProgressIndicator(
                    progress = { state.progress.coerceIn(0f, 1f) },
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
