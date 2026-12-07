package ro.denis.scanner.ui.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.OcrLanguage
import ro.denis.scanner.domain.model.OcrLanguageCatalog
import ro.denis.scanner.domain.model.OcrLanguageDownloadState
import ro.denis.scanner.domain.repository.OcrLanguageRepository
import javax.inject.Inject

/** UI model for a single OCR language pack row in [OcrLanguagesScreen]. */
@Immutable
data class OcrLanguageItemUi(
    val language: OcrLanguage,
    val state: OcrLanguageDownloadState,
)

/** Full immutable UI state for [OcrLanguagesScreen]. */
@Immutable
data class OcrLanguagesUiState(
    val languages: List<OcrLanguageItemUi> = emptyList(),
    val helpers: List<OcrLanguageItemUi> = emptyList(),
)

/** One-shot events emitted by [OcrLanguagesViewModel]. */
sealed interface OcrLanguagesEvent {
    data class ShowFormattedMessage(
        @param:StringRes val messageResId: Int,
        val formatArg: String,
    ) : OcrLanguagesEvent
}

/** ViewModel managing on-demand Tesseract `tessdata_fast` pack downloads and deletions. */
@HiltViewModel
class OcrLanguagesViewModel @Inject constructor(
    private val languageRepository: OcrLanguageRepository,
) : ViewModel() {

    private val _events = MutableSharedFlow<OcrLanguagesEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<OcrLanguagesEvent> = _events.asSharedFlow()

    val uiState: StateFlow<OcrLanguagesUiState> = languageRepository.states
        .map { stateMap ->
            OcrLanguagesUiState(
                languages = OcrLanguageCatalog.recognitionLanguages.map { language ->
                    OcrLanguageItemUi(
                        language = language,
                        state = stateMap[language.code] ?: OcrLanguageDownloadState.NotDownloaded,
                    )
                },
                helpers = OcrLanguageCatalog.helperLanguages.map { helper ->
                    OcrLanguageItemUi(
                        language = helper,
                        state = stateMap[helper.code] ?: OcrLanguageDownloadState.NotDownloaded,
                    )
                },
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000L),
            initialValue = buildInitialState(languageRepository.states.value),
        )

    init {
        languageRepository.refreshInstalled()
    }

    fun onDownload(code: String) {
        val language = OcrLanguageCatalog.findByCode(code) ?: return
        viewModelScope.launch {
            try {
                val result = languageRepository.downloadLanguage(code)
                if (result.isFailure) {
                    _events.tryEmit(
                        OcrLanguagesEvent.ShowFormattedMessage(
                            messageResId = R.string.ocr_download_error,
                            formatArg = language.displayName,
                        ),
                    )
                }
            } catch (_: CancellationException) {
                // User-cancelled downloads exit cleanly without displaying an error snackbar.
            }
        }
    }

    fun onCancelDownload(code: String) {
        languageRepository.cancelDownload(code)
    }

    fun onDelete(code: String) {
        val language = OcrLanguageCatalog.findByCode(code) ?: return
        viewModelScope.launch {
            if (languageRepository.deleteLanguage(code)) {
                _events.tryEmit(
                    OcrLanguagesEvent.ShowFormattedMessage(
                        messageResId = R.string.ocr_delete_done,
                        formatArg = language.displayName,
                    ),
                )
            }
        }
    }

    private fun buildInitialState(
        stateMap: Map<String, OcrLanguageDownloadState>,
    ): OcrLanguagesUiState = OcrLanguagesUiState(
        languages = OcrLanguageCatalog.recognitionLanguages.map { language ->
            OcrLanguageItemUi(
                language = language,
                state = stateMap[language.code] ?: OcrLanguageDownloadState.NotDownloaded,
            )
        },
        helpers = OcrLanguageCatalog.helperLanguages.map { helper ->
            OcrLanguageItemUi(
                language = helper,
                state = stateMap[helper.code] ?: OcrLanguageDownloadState.NotDownloaded,
            )
        },
    )
}
