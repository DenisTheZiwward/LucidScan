package ro.denis.scanner.ui.merge

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import ro.denis.scanner.R
import ro.denis.scanner.processing.pdf.FileNameValidationError
import ro.denis.scanner.ui.components.GlassBottomSheet
import ro.denis.scanner.ui.components.GlassButton
import ro.denis.scanner.ui.components.GlassButtonVariant
import ro.denis.scanner.ui.components.GlassLevel
import ro.denis.scanner.ui.components.GlassTextField
import ro.denis.scanner.ui.theme.ScannerColors
import ro.denis.scanner.ui.theme.tabularNums

/**
 * Dark Liquid Glass bottom sheet for naming and exporting a merged PDF (Save to
 * `Documents/Scanner` or Share via `FileProvider`) while preserving original PDF quality & OCR.
 */
@Composable
fun MergeExportBottomSheet(
    visible: Boolean,
    fileName: String,
    fileNameError: FileNameValidationError?,
    totalPages: Int,
    sourceCount: Int,
    isMerging: Boolean,
    progressDone: Int,
    progressTotal: Int,
    onFileNameChange: (String) -> Unit,
    onSaveClick: () -> Unit,
    onShareClick: () -> Unit,
    onCancelClick: () -> Unit,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val canExport = fileNameError == null && !isMerging && totalPages > 0

    GlassBottomSheet(
        visible = visible,
        onDismissRequest = {
            if (!isMerging) onDismissRequest()
        },
        level = GlassLevel.Sheet,
        title = stringResource(R.string.merge_export_sheet_title),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.merge_export_summary, totalPages, sourceCount),
                style = MaterialTheme.typography.bodySmall,
                color = ScannerColors.ElectricCyan,
            )

            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                GlassTextField(
                    value = fileName,
                    onValueChange = { if (!isMerging) onFileNameChange(it) },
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

            AnimatedVisibility(visible = isMerging) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val safeTotal = progressTotal.coerceAtLeast(1)
                    Text(
                        text = stringResource(
                            R.string.merge_generating_progress,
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
                        onClick = onCancelClick,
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
