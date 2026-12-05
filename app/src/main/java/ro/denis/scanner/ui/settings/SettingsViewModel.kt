package ro.denis.scanner.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ro.denis.scanner.domain.model.AppSettings
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.PdfPageSize
import ro.denis.scanner.domain.model.PdfQuality
import ro.denis.scanner.domain.repository.SettingsRepository
import javax.inject.Inject

/** ViewModel backing [SettingsScreen] with Jetpack DataStore persistence. */
@HiltViewModel
class SettingsViewModel @Inject constructor(
    private val settingsRepository: SettingsRepository,
) : ViewModel() {

    val uiState: StateFlow<AppSettings> = settingsRepository.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = AppSettings(),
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
}
