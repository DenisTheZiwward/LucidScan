package ro.denis.scanner.ui.settings

import android.widget.ImageView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.chrisbanes.haze.hazeSource
import ro.denis.scanner.BuildConfig
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.AppSettings
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.PdfImportMode
import ro.denis.scanner.domain.model.PdfPageSize
import ro.denis.scanner.domain.model.PdfQuality
import ro.denis.scanner.domain.usecase.DocumentNameFormatter
import ro.denis.scanner.ui.components.GlassIconButton
import ro.denis.scanner.ui.components.GlassSegmentedControl
import ro.denis.scanner.ui.components.GlassSurface
import ro.denis.scanner.ui.components.GlassTextField
import ro.denis.scanner.ui.components.GlassTopBar
import ro.denis.scanner.ui.components.LiquidGlassContainer
import ro.denis.scanner.ui.components.labelResId
import ro.denis.scanner.ui.theme.ScannerColors

/** Route composable connecting [SettingsViewModel] to [SettingsScreen]. */
@Composable
fun SettingsRoute(
    onBack: () -> Unit,
    onOpenOcrLanguages: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val downloadedLanguageCount by viewModel.downloadedLanguageCount.collectAsStateWithLifecycle()

    SettingsScreen(
        settings = uiState,
        downloadedOcrLanguageCount = downloadedLanguageCount,
        onBack = onBack,
        onOpenOcrLanguages = onOpenOcrLanguages,
        onNameTemplateChanged = viewModel::onNameTemplateChanged,
        onDefaultFilterSelected = viewModel::onDefaultFilterSelected,
        onDefaultPageSizeSelected = viewModel::onDefaultPageSizeSelected,
        onDefaultQualitySelected = viewModel::onDefaultQualitySelected,
        onPdfImportModeSelected = viewModel::onPdfImportModeSelected,
        modifier = modifier,
    )
}

/**
 * Liquid Glass settings screen configuring document naming template, default scan filter,
 * default PDF export size/quality, OCR language packs, and app information.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: AppSettings,
    downloadedOcrLanguageCount: Int,
    onBack: () -> Unit,
    onOpenOcrLanguages: () -> Unit,
    onNameTemplateChanged: (String) -> Unit,
    onDefaultFilterSelected: (FilterType) -> Unit,
    onDefaultPageSizeSelected: (PdfPageSize) -> Unit,
    onDefaultQualitySelected: (PdfQuality) -> Unit,
    onPdfImportModeSelected: (PdfImportMode) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val haptic = LocalHapticFeedback.current
    val previewName = remember(settings.nameTemplate) {
        DocumentNameFormatter.formatFromTemplate(settings.nameTemplate)
    }

    val pageSizeOptions = listOf(
        PdfPageSize.ORIGINAL to stringResource(R.string.export_size_original),
        PdfPageSize.A4 to stringResource(R.string.export_size_a4),
        PdfPageSize.LETTER to stringResource(R.string.export_size_letter),
    )
    val importModeOptions = listOf(
        PdfImportMode.ASK to stringResource(R.string.settings_pdf_import_ask),
        PdfImportMode.EDITABLE to stringResource(R.string.settings_pdf_import_editable),
        PdfImportMode.ORIGINAL_PDF to stringResource(R.string.settings_pdf_import_original),
    )
    val qualityOptions = listOf(
        PdfQuality.SMALL to stringResource(R.string.export_quality_small),
        PdfQuality.MEDIUM to stringResource(R.string.export_quality_medium),
        PdfQuality.LARGE to stringResource(R.string.export_quality_large),
    )

    LiquidGlassContainer(modifier = modifier.fillMaxSize()) { hazeState ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .imePadding(),
        ) {
            GlassTopBar(
                title = stringResource(R.string.settings_title),
                navigationIcon = {
                    GlassIconButton(
                        icon = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = stringResource(R.string.editor_back),
                        onClick = onBack,
                        size = 40.dp,
                    )
                },
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .hazeSource(state = hazeState, zIndex = 1f)
                    .verticalScroll(scrollState)
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                // Scanning defaults card
                SettingsSectionCard(title = stringResource(R.string.settings_section_scanning)) {
                    GlassTextField(
                        value = settings.nameTemplate,
                        onValueChange = onNameTemplateChanged,
                        label = stringResource(R.string.settings_name_template_label),
                        placeholder = stringResource(R.string.settings_name_template_placeholder),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    )
                    Text(
                        text = stringResource(R.string.settings_name_template_preview, previewName),
                        style = MaterialTheme.typography.labelMedium,
                        color = ScannerColors.ElectricCyan,
                    )
                    Text(
                        text = stringResource(R.string.settings_name_template_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        DocumentNameFormatter.PRESET_TEMPLATES.forEach { preset ->
                            val selected = settings.nameTemplate == preset
                            GlassChoiceChip(
                                label = preset,
                                selected = selected,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onNameTemplateChanged(preset)
                                },
                            )
                        }
                    }

                    Text(
                        text = stringResource(R.string.settings_default_filter_label),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterType.entries.forEach { filter ->
                            GlassChoiceChip(
                                label = stringResource(filter.labelResId()),
                                selected = settings.defaultFilter == filter,
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onDefaultFilterSelected(filter)
                                },
                            )
                        }
                    }
                }

                // Export defaults card
                SettingsSectionCard(title = stringResource(R.string.settings_section_export)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.settings_default_page_size_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        GlassSegmentedControl(
                            options = pageSizeOptions.map { it.second },
                            selectedIndex = pageSizeOptions.indexOfFirst {
                                it.first == settings.defaultPageSize
                            }.coerceAtLeast(0),
                            onOptionSelected = { index ->
                                onDefaultPageSizeSelected(pageSizeOptions[index].first)
                            },
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.settings_default_quality_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        GlassSegmentedControl(
                            options = qualityOptions.map { it.second },
                            selectedIndex = qualityOptions.indexOfFirst {
                                it.first == settings.defaultQuality
                            }.coerceAtLeast(0),
                            onOptionSelected = { index ->
                                onDefaultQualitySelected(qualityOptions[index].first)
                            },
                        )
                    }
                }

                // Import defaults card
                SettingsSectionCard(title = stringResource(R.string.settings_section_import)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = stringResource(R.string.settings_pdf_import_mode_label),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        GlassSegmentedControl(
                            options = importModeOptions.map { it.second },
                            selectedIndex = importModeOptions.indexOfFirst {
                                it.first == settings.pdfImportMode
                            }.coerceAtLeast(0),
                            onOptionSelected = { index ->
                                onPdfImportModeSelected(importModeOptions[index].first)
                            },
                        )
                    }
                }

                // OCR languages manager card
                SettingsSectionCard(title = stringResource(R.string.settings_section_ocr)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(ScannerColors.GlassTint)
                            .border(
                                width = 1.dp,
                                color = ScannerColors.GlassBorderSubtle,
                                shape = RoundedCornerShape(16.dp),
                            )
                            .clickable(role = Role.Button, onClick = onOpenOcrLanguages)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Translate,
                            contentDescription = null,
                            tint = ScannerColors.ElectricCyan,
                            modifier = Modifier.size(22.dp),
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = stringResource(R.string.settings_ocr_languages_title),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = if (downloadedOcrLanguageCount == 0) {
                                    stringResource(R.string.settings_ocr_languages_none)
                                } else {
                                    pluralStringResource(
                                        R.plurals.ocr_downloaded_languages_count,
                                        downloadedOcrLanguageCount,
                                        downloadedOcrLanguageCount,
                                    )
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (downloadedOcrLanguageCount > 0) {
                                    ScannerColors.ElectricCyan
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            )
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                // About card
                SettingsSectionCard(title = stringResource(R.string.settings_section_about)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                ImageView(ctx).apply {
                                    setImageResource(R.mipmap.ic_launcher)
                                    scaleType = ImageView.ScaleType.FIT_CENTER
                                }
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(RoundedCornerShape(14.dp)),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = stringResource(
                                    R.string.settings_about_version,
                                    BuildConfig.VERSION_NAME,
                                    BuildConfig.VERSION_CODE,
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = ScannerColors.ElectricCyan,
                            )
                        }
                    }
                    Text(
                        text = stringResource(R.string.settings_about_tagline),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    content: @Composable () -> Unit,
) {
    GlassSurface(
        cornerRadius = 24.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            content()
        }
    }
}

@Composable
private fun GlassChoiceChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(16.dp)
    val bgColor = if (selected) {
        ScannerColors.ElectricCyan.copy(alpha = 0.22f)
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
            .clickable(role = Role.RadioButton, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    )
}
