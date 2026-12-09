package ro.denis.scanner.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ro.denis.scanner.domain.model.AppSettings
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.OcrLanguageCatalog
import ro.denis.scanner.domain.model.OcrLanguageDownloadState
import ro.denis.scanner.domain.model.PdfImportMode
import ro.denis.scanner.domain.model.PdfPageSize
import ro.denis.scanner.domain.model.PdfQuality
import ro.denis.scanner.domain.repository.OcrLanguageRepository
import ro.denis.scanner.domain.repository.SettingsRepository
import javax.inject.Inject

/** ViewModel backing [SettingsScreen] with Jetpack DataStore persistence. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
    ocrLanguageRepository: OcrLanguageRepository,
) : ViewModel() {

    val uiState: StateFlow<AppSettings> = settingsRepository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AppSettings(),
    )

    val downloadedLanguageCount: StateFlow<Int> = ocrLanguageRepository.states
        .map { stateMap ->
            OcrLanguageCatalog.recognitionLanguages.count { language ->
                stateMap[language.code] is OcrLanguageDownloadState.Downloaded
            }
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = ocrLanguageRepository.getDownloadedRecognitionCodes().size,
        )

    fun onNameTemplateChanged(template: String) {
        viewModelScope.launch {
            settingsRepository.updateNameTemplate(template)
        }
    }

    fun onDefaultFilterSelected(filter: FilterType) {
        viewModelScope.launch {
            settingsRepository.updateDefaultFilter(filter)
        }
    }

    fun onDefaultPageSizeSelected(pageSize: PdfPageSize) {
        viewModelScope.launch {
            settingsRepository.updateDefaultPageSize(pageSize)
        }
    }

    fun onDefaultQualitySelected(quality: PdfQuality) {
        viewModelScope.launch {
            settingsRepository.updateDefaultQuality(quality)
        }
    }

    fun onPdfImportModeSelected(mode: PdfImportMode) {
        viewModelScope.launch {
            settingsRepository.updatePdfImportMode(mode)
        }
    }
}
