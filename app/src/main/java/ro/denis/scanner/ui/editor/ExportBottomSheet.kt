package ro.denis.scanner.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.OcrEngine
import ro.denis.scanner.domain.model.OcrLanguage
import ro.denis.scanner.domain.model.PdfPageSize
import ro.denis.scanner.domain.model.PdfQuality
import ro.denis.scanner.processing.pdf.FileNameValidationError
import ro.denis.scanner.processing.pdf.PdfSizeEstimator
import ro.denis.scanner.ui.components.GlassBottomSheet
import ro.denis.scanner.ui.components.GlassButton
import ro.denis.scanner.ui.components.GlassButtonVariant
import ro.denis.scanner.ui.components.GlassSegmentedControl
import ro.denis.scanner.ui.components.GlassTextField
import ro.denis.scanner.ui.components.GlassToggleRow
import ro.denis.scanner.ui.theme.ScannerColors
import ro.denis.scanner.ui.theme.tabularNums

/**
 * Liquid Glass bottom sheet for configuring PDF filename, page size, quality preset (with live
 * estimated MB size), OCR engine and languages, progress with cancel support, and saving/sharing.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ExportBottomSheet(
    visible: Boolean,
    fileName: String,
    fileNameError: FileNameValidationError?,
    pageSize: PdfPageSize,
    quality: PdfQuality,
    enableOcr: Boolean,
    ocrEngine: OcrEngine,
    selectedOcrLanguages: List<String>,
    downloadedOcrLanguages: List<OcrLanguage>,
    hasOsdPack: Boolean,
    estimatedSizeBytes: Long?,
    pageCount: Int,
    isExporting: Boolean,
    progressDone: Int,
    progressTotal: Int,
    onFileNameChange: (String) -> Unit,
    onPageSizeSelected: (PdfPageSize) -> Unit,
    onQualitySelected: (PdfQuality) -> Unit,
    onToggleOcr: (Boolean) -> Unit,
    onOcrEngineSelected: (OcrEngine) -> Unit,
    onToggleOcrLanguage: (String) -> Unit,
    onOpenOcrLanguages: () -> Unit,
    onSaveClick: () -> Unit,
    onShareClick: () -> Unit,
    onCancelExport: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val requiresLanguageChoice =
        enableOcr && ocrEngine == OcrEngine.PRECISE && selectedOcrLanguages.isEmpty()
    val canExport = fileNameError == null && !isExporting && pageCount > 0 && !requiresLanguageChoice
    val scrollState = rememberScrollState()
    val haptic = LocalHapticFeedback.current

    val pageSizeOptions = listOf(
        PdfPageSize.ORIGINAL to stringResource(R.string.export_size_original),
        PdfPageSize.A4 to stringResource(R.string.export_size_a4),
        PdfPageSize.LETTER to stringResource(R.string.export_size_letter),
    )
    val qualityOptions = listOf(
        PdfQuality.SMALL to stringResource(R.string.export_quality_small),
        PdfQuality.MEDIUM to stringResource(R.string.export_quality_medium),
        PdfQuality.LARGE to stringResource(R.string.export_quality_large),
    )
    val ocrEngineOptions = listOf(
        OcrEngine.RAPID to stringResource(R.string.export_ocr_engine_rapid),
        OcrEngine.PRECISE to stringResource(R.string.export_ocr_engine_precise),
    )

    GlassBottomSheet(
        visible = visible,
        onDismissRequest = {
            if (!isExporting) onDismissRequest()
        },
        title = stringResource(R.string.export_sheet_title),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GlassTextField(
                    value = fileName,
                    onValueChange = { if (!isExporting) onFileNameChange(it) },
                    label = stringResource(R.string.export_file_name_label),
                    placeholder = stringResource(R.string.export_file_name_placeholder),
                    trailingText = ".pdf",
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                )
                if (fileNameError != null) {
                    val errorRes = when (fileNameError) {
                        FileNameValidationError.BLANK -> R.string.export_name_error_empty
                        FileNameValidationError.ILLEGAL_CHARS -> R.string.export_name_error_illegal
                        FileNameValidationError.TOO_LONG -> R.string.export_name_error_too_long
                    }
                    Text(
                        text = stringResource(errorRes),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = stringResource(R.string.export_page_size_label),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                GlassSegmentedControl(
                    options = pageSizeOptions.map { it.second },
                    selectedIndex = pageSizeOptions.indexOfFirst { it.first == pageSize }
                        .coerceAtLeast(0),
                    onOptionSelected = { index ->
                        if (!isExporting) {
                            onPageSizeSelected(pageSizeOptions[index].first)
                        }
                    },
                )
            }

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.export_quality_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = if (estimatedSizeBytes != null) {
                            PdfSizeEstimator.formatMegabytes(estimatedSizeBytes)
                        } else {
                            stringResource(R.string.export_estimating_size)
                        },
                        style = MaterialTheme.typography.labelMedium.tabularNums,
                        color = ScannerColors.ElectricCyan,
                    )
                }
                GlassSegmentedControl(
                    options = qualityOptions.map { it.second },
                    selectedIndex = qualityOptions.indexOfFirst { it.first == quality }
                        .coerceAtLeast(0),
                    onOptionSelected = { index ->
                        if (!isExporting) {
                            onQualitySelected(qualityOptions[index].first)
                        }
                    },
                )
            }

            GlassToggleRow(
                label = stringResource(R.string.export_ocr_toggle),
                checked = enableOcr,
                onCheckedChange = { checked ->
                    if (!isExporting) onToggleOcr(checked)
                },
            )

            AnimatedVisibility(visible = enableOcr) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = stringResource(R.string.export_ocr_engine_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        GlassSegmentedControl(
                            options = ocrEngineOptions.map { it.second },
                            selectedIndex = ocrEngineOptions.indexOfFirst { it.first == ocrEngine }
                                .coerceAtLeast(0),
                            onOptionSelected = { index ->
                                if (!isExporting) {
                                    onOcrEngineSelected(ocrEngineOptions[index].first)
                                }
                            },
                        )
                    }

                    AnimatedVisibility(visible = ocrEngine == OcrEngine.PRECISE) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            if (downloadedOcrLanguages.isEmpty()) {
                                Text(
                                    text = stringResource(R.string.export_ocr_no_languages),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                GlassButton(
                                    text = stringResource(R.string.export_ocr_download_languages),
                                    onClick = onOpenOcrLanguages,
                                    variant = GlassButtonVariant.Secondary,
                                    icon = Icons.Rounded.Download,
                                    enabled = !isExporting,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(R.string.export_ocr_languages_label),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    TextButton(
                                        onClick = onOpenOcrLanguages,
                                        enabled = !isExporting,
                                    ) {
                                        Text(
                                            text = stringResource(R.string.export_ocr_manage_languages),
                                            style = MaterialTheme.typography.labelMedium,
                                            color = ScannerColors.ElectricCyan,
                                        )
                                    }
                                }

                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    downloadedOcrLanguages.forEach { language ->
                                        val isSelected = language.code in selectedOcrLanguages
                                        ExportLanguageChip(
                                            label = "${language.displayName} (${language.code})",
                                            selected = isSelected,
                                            enabled = !isExporting,
                                            onClick = {
                                                haptic.performHapticFeedback(
                                                    HapticFeedbackType.TextHandleMove,
                                                )
                                                onToggleOcrLanguage(language.code)
                                            },
                                        )
                                    }
                                }

                                Text(
                                    text = if (hasOsdPack) {
                                        stringResource(R.string.export_ocr_osd_active)
                                    } else {
                                        stringResource(R.string.export_ocr_osd_tip)
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (hasOsdPack) {
                                        ScannerColors.ElectricCyan
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                )
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = isExporting) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val safeTotal = progressTotal.coerceAtLeast(1)
                    val progressRes = if (enableOcr) {
                        R.string.export_generating_ocr_progress
                    } else {
                        R.string.export_generating_progress
                    }
                    Text(
                        text = stringResource(
                            progressRes,
                            progressDone.coerceAtMost(safeTotal),
                            safeTotal,
                        ),
                        style = MaterialTheme.typography.labelMedium.tabularNums,
                        color = ScannerColors.ElectricCyan,
                    )
                    LinearProgressIndicator(
                        progress = {
                            (progressDone.toFloat() / safeTotal.toFloat()).coerceIn(0f, 1f)
                        },
                        color = ScannerColors.ElectricCyan,
                        trackColor = ScannerColors.GlassTint,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp)),
                    )
                    GlassButton(
                        text = stringResource(R.string.action_cancel),
                        onClick = onCancelExport,
                        variant = GlassButtonVariant.Secondary,
                        icon = Icons.Rounded.Close,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                GlassButton(
                    text = stringResource(R.string.export_action_save),
                    onClick = onSaveClick,
                    variant = GlassButtonVariant.Primary,
                    icon = Icons.Rounded.Download,
                    enabled = canExport,
                    modifier = Modifier.weight(1f),
                )
                GlassButton(
                    text = stringResource(R.string.export_action_share),
                    onClick = onShareClick,
                    variant = GlassButtonVariant.Secondary,
                    icon = Icons.Rounded.Share,
                    enabled = canExport,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun ExportLanguageChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val bgColor = if (selected) {
        ScannerColors.ElectricCyan.copy(alpha = 0.24f)
    } else {
        ScannerColors.GlassTint
    }
    val borderColor = if (selected) {
        ScannerColors.ElectricCyan
    } else {
        ScannerColors.GlassBorderSubtle
    }
    val textColor = if (selected) {
        ScannerColors.ElectricCyan
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        color = textColor,
        modifier = Modifier
            .clip(shape)
            .background(bgColor)
            .border(width = 1.dp, color = borderColor, shape = shape)
            .clickable(enabled = enabled, role = Role.Checkbox, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}
