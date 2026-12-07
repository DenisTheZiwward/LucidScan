package ro.denis.scanner.ui.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import ro.denis.scanner.R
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
 * estimated MB size), generation progress, and saving/sharing actions.
 */
@Composable
fun ExportBottomSheet(
    visible: Boolean,
    fileName: String,
    fileNameError: FileNameValidationError?,
    pageSize: PdfPageSize,
    quality: PdfQuality,
    enableOcr: Boolean,
    estimatedSizeBytes: Long?,
    pageCount: Int,
    isExporting: Boolean,
    progressDone: Int,
    progressTotal: Int,
    onFileNameChange: (String) -> Unit,
    onPageSizeSelected: (PdfPageSize) -> Unit,
    onQualitySelected: (PdfQuality) -> Unit,
    onToggleOcr: (Boolean) -> Unit,
    onSaveClick: () -> Unit,
    onShareClick: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canExport = fileNameError == null && !isExporting && pageCount > 0
    val scrollState = rememberScrollState()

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

            AnimatedVisibility(visible = isExporting) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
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
