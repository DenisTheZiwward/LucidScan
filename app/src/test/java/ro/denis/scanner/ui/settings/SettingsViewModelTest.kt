package ro.denis.scanner.ui.settings

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import ro.denis.scanner.domain.model.AppSettings
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.PdfPageSize
import ro.denis.scanner.domain.model.PdfQuality
import ro.denis.scanner.domain.repository.SettingsRepository

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: FakeSettingsRepository
    private lateinit var viewModel: SettingsViewModel

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
        repository = FakeSettingsRepository()
        viewModel = SettingsViewModel(repository)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `updating template, filter, quality, and page size persists to repository and updates uiState`() = runTest {
        val collectJob = launch { viewModel.uiState.collect {} }
        advanceUntilIdle()

        assertEquals(AppSettings(), viewModel.uiState.value)

        assertEquals(PdfPageSize.ORIGINAL, viewModel.uiState.value.defaultPageSize)

        viewModel.onNameTemplateChanged("Lucid_yyyy-MM-dd_HHmm")
        viewModel.onDefaultFilterSelected(FilterType.ENHANCED)
        viewModel.onDefaultPageSizeSelected(PdfPageSize.LETTER)
        viewModel.onDefaultQualitySelected(PdfQuality.LARGE)
        advanceUntilIdle()

        val updated = viewModel.uiState.value
        assertEquals("Lucid_yyyy-MM-dd_HHmm", updated.nameTemplate)
        assertEquals(FilterType.ENHANCED, updated.defaultFilter)
        assertEquals(PdfPageSize.LETTER, updated.defaultPageSize)
        assertEquals(PdfQuality.LARGE, updated.defaultQuality)

        collectJob.cancel()
    }

    private class FakeSettingsRepository : SettingsRepository {
        private val flow = MutableStateFlow(AppSettings())
        override val settings: Flow<AppSettings> = flow

        override suspend fun updateNameTemplate(template: String) {
            flow.value = flow.value.copy(nameTemplate = template)
        }

        override suspend fun updateDefaultFilter(filter: FilterType) {
            flow.value = flow.value.copy(defaultFilter = filter)
        }

        override suspend fun updateDefaultQuality(quality: PdfQuality) {
            flow.value = flow.value.copy(defaultQuality = quality)
        }

        override suspend fun updateDefaultPageSize(pageSize: PdfPageSize) {
            flow.value = flow.value.copy(defaultPageSize = pageSize)
        }
    }
}
