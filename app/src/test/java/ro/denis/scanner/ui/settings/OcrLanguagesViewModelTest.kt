package ro.denis.scanner.ui.settings

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.OcrLanguageCatalog
import ro.denis.scanner.domain.model.OcrLanguageDownloadState
import ro.denis.scanner.domain.repository.OcrLanguageRepository
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class OcrLanguagesViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeOcrLanguageRepository
    private lateinit var viewModel: OcrLanguagesViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = FakeOcrLanguageRepository()
        viewModel = OcrLanguagesViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `download updates language state to Downloaded and delete removes it with confirmation event`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        val events = mutableListOf<OcrLanguagesEvent>()
        val eventJob = launch { viewModel.events.collect { events += it } }
        advanceUntilIdle()

        assertEquals(14, viewModel.uiState.value.languages.size)
        assertEquals(1, viewModel.uiState.value.helpers.size)

        viewModel.onDownload("ron")
        advanceUntilIdle()

        val ronDownloaded = viewModel.uiState.value.languages.first { it.language.code == "ron" }.state
        assertTrue(ronDownloaded is OcrLanguageDownloadState.Downloaded)

        viewModel.onDelete("ron")
        advanceUntilIdle()

        val ronRemoved = viewModel.uiState.value.languages.first { it.language.code == "ron" }.state
        assertEquals(OcrLanguageDownloadState.NotDownloaded, ronRemoved)
        assertTrue(events.any { it is OcrLanguagesEvent.ShowFormattedMessage && it.messageResId == R.string.ocr_delete_done })

        eventJob.cancel()
        collectJob.cancel()
    }

    @Test
    fun `failed download emits formatted error message`() = runTest {
        repository.failNextDownload = true
        val collectJob = launch { viewModel.uiState.collect {} }
        val events = mutableListOf<OcrLanguagesEvent>()
        val eventJob = launch { viewModel.events.collect { events += it } }
        advanceUntilIdle()

        viewModel.onDownload("eng")
        advanceUntilIdle()

        assertTrue(events.any { it is OcrLanguagesEvent.ShowFormattedMessage && it.messageResId == R.string.ocr_download_error })

        eventJob.cancel()
        collectJob.cancel()
    }

    private class FakeOcrLanguageRepository : OcrLanguageRepository {
        var failNextDownload = false
        private val _states = MutableStateFlow<Map<String, OcrLanguageDownloadState>>(
            OcrLanguageCatalog.all.associate { it.code to OcrLanguageDownloadState.NotDownloaded },
        )
        override val states: StateFlow<Map<String, OcrLanguageDownloadState>> = _states

        override fun refreshInstalled() = Unit

        override suspend fun downloadLanguage(code: String): Result<Unit> {
            if (failNextDownload) {
                failNextDownload = false
                return Result.failure(IllegalStateException("Network failed"))
            }
            val approx = OcrLanguageCatalog.findByCode(code)?.approximateSizeBytes ?: 1_000_000L
            _states.update { it + (code to OcrLanguageDownloadState.Downloading(0.5f)) }
            _states.update { it + (code to OcrLanguageDownloadState.Downloaded(approx)) }
            return Result.success(Unit)
        }

        override fun cancelDownload(code: String) {
            _states.update { it + (code to OcrLanguageDownloadState.NotDownloaded) }
        }

        override suspend fun deleteLanguage(code: String): Boolean {
            _states.update { it + (code to OcrLanguageDownloadState.NotDownloaded) }
            return true
        }

        override fun isLanguageDownloaded(code: String): Boolean =
            _states.value[code] is OcrLanguageDownloadState.Downloaded

        override fun getDownloadedRecognitionCodes(): List<String> =
            OcrLanguageCatalog.recognitionLanguages
                .filter { isLanguageDownloaded(it.code) }
                .map { it.code }

        override fun getTessDataParentDir(): File = File(".")
    }
}
