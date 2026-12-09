package ro.denis.scanner.ui.filters

import android.graphics.Bitmap
import androidx.annotation.StringRes
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.usecase.ApplyPageFilterUseCase
import ro.denis.scanner.processing.filters.PageFilterProcessor
import ro.denis.scanner.ui.navigation.ScannerRoute
import java.io.File
import javax.inject.Inject

/** Apply scope options in [FilterScreen]. */
enum class FilterApplyScope {
    PAGE,
    ALL,
    CUSTOM,
}

/** Immutable UI state for the full-height [FilterScreen]. */
@Immutable
data class FilterUiState(
    val isLoading: Boolean = true,
    val pages: List<Page> = emptyList(),
    val currentPageIndex: Int = 0,
    val selectedFilter: FilterType = FilterType.LUCID,
    val intensity: Int = Page.DEFAULT_FILTER_INTENSITY,
    val scope: FilterApplyScope = FilterApplyScope.PAGE,
    val customSelectedPageIds: Set<Long> = emptySet(),
    val showPagePickerDialog: Boolean = false,
    val thumbnails: Map<FilterType, ImageBitmap> = emptyMap(),
    val originalPreview: ImageBitmap? = null,
    val filteredPreview: ImageBitmap? = null,
    val isGeneratingThumbnails: Boolean = false,
    val isGeneratingPreview: Boolean = false,
    val isApplying: Boolean = false,
    val progressDone: Int = 0,
    val progressTotal: Int = 0,
) {
    val currentPage: Page? get() = pages.getOrNull(currentPageIndex)
}

/** One-shot events emitted by [FilterViewModel]. */
sealed interface FilterEvent {
    data class ShowMessage(@param:StringRes val messageResId: Int) : FilterEvent
    data object NavigateBack : FilterEvent
}

/**
 * ViewModel powering the full-height Filter editor screen with ~1200px cached live previews,
 * press-and-hold original comparison, intensity slider, and `Pagină / Toate / Pagini…` apply scopes.
 */
@HiltViewModel
class FilterViewModel @Inject constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: DocumentRepository,
    private val filterProcessor: PageFilterProcessor,
    private val applyPageFilterUseCase: ApplyPageFilterUseCase,
) : ViewModel() {

    private val documentId: Long = checkNotNull(
        savedStateHandle.get<Number>(ScannerRoute.FILTERS_ARG_DOC_ID)?.toLong(),
    )
    private val initialPageIndex: Int =
        savedStateHandle.get<Number>(ScannerRoute.FILTERS_ARG_PAGE_INDEX)?.toInt() ?: 0

    private val _uiState = MutableStateFlow(FilterUiState())
    val uiState: StateFlow<FilterUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<FilterEvent>(extraBufferCapacity = 4)
    val events: SharedFlow<FilterEvent> = _events.asSharedFlow()

    private var thumbnailsJob: Job? = null
    private var previewJob: Job? = null
    private var applyJob: Job? = null
    private var rawThumbnails: Map<FilterType, Bitmap> = emptyMap()

    init {
        viewModelScope.launch {
            val pages = repository.observePages(documentId).first()
            val safeIndex = if (pages.isEmpty()) 0 else initialPageIndex.coerceIn(0, pages.lastIndex)
            val initialPage = pages.getOrNull(safeIndex)
            _uiState.update {
                it.copy(
                    isLoading = false,
                    pages = pages,
                    currentPageIndex = safeIndex,
                    selectedFilter = initialPage?.filter ?: FilterType.LUCID,
                    intensity = initialPage?.filterIntensity ?: Page.DEFAULT_FILTER_INTENSITY,
                    customSelectedPageIds = initialPage?.let { p -> setOf(p.id) } ?: emptySet(),
                )
            }
            if (initialPage != null) {
                loadThumbnailsAndOriginal(initialPage)
                refreshLargePreview(debounced = false)
            }
        }
    }

    fun onPreviousPage() {
        val current = _uiState.value
        if (current.currentPageIndex <= 0 || current.isApplying) return
        switchToPage(current.currentPageIndex - 1)
    }

    fun onNextPage() {
        val current = _uiState.value
        if (current.currentPageIndex >= current.pages.lastIndex || current.isApplying) return
        switchToPage(current.currentPageIndex + 1)
    }

    private fun switchToPage(newIndex: Int) {
        val page = _uiState.value.pages.getOrNull(newIndex) ?: return
        _uiState.update {
            it.copy(
                currentPageIndex = newIndex,
                thumbnails = emptyMap(),
                originalPreview = null,
                filteredPreview = null,
            )
        }
        loadThumbnailsAndOriginal(page)
        refreshLargePreview(debounced = false)
    }

    fun onSelectFilter(filter: FilterType) {
        if (_uiState.value.isApplying) return
        _uiState.update { it.copy(selectedFilter = filter) }
        refreshLargePreview(debounced = false)
    }

    fun onIntensityChanged(intensity: Int) {
        if (_uiState.value.isApplying) return
        val clamped = intensity.coerceIn(0, 100)
        if (_uiState.value.intensity == clamped) return
        _uiState.update { it.copy(intensity = clamped) }
        refreshLargePreview(debounced = true)
    }

    fun onSelectScope(scope: FilterApplyScope) {
        if (_uiState.value.isApplying) return
        val current = _uiState.value
        val updatedSelection = if (scope == FilterApplyScope.CUSTOM && current.customSelectedPageIds.isEmpty()) {
            current.currentPage?.let { setOf(it.id) } ?: emptySet()
        } else {
            current.customSelectedPageIds
        }
        _uiState.update {
            it.copy(
                scope = scope,
                customSelectedPageIds = updatedSelection,
                showPagePickerDialog = scope == FilterApplyScope.CUSTOM,
            )
        }
    }

    fun onToggleCustomPage(pageId: Long) {
        _uiState.update { state ->
            val next = if (pageId in state.customSelectedPageIds) {
                state.customSelectedPageIds - pageId
            } else {
                state.customSelectedPageIds + pageId
            }
            state.copy(customSelectedPageIds = next)
        }
    }

    fun onDismissPagePicker() {
        _uiState.update { state ->
            val fallbackScope = if (state.customSelectedPageIds.isEmpty()) {
                FilterApplyScope.PAGE
            } else {
                state.scope
            }
            state.copy(
                showPagePickerDialog = false,
                scope = fallbackScope,
            )
        }
    }

    fun onApplyFilter() {
        val current = _uiState.value
        if (current.isApplying || current.pages.isEmpty()) return

        val targets = when (current.scope) {
            FilterApplyScope.PAGE -> listOfNotNull(current.currentPage)
            FilterApplyScope.ALL -> current.pages
            FilterApplyScope.CUSTOM -> current.pages.filter { it.id in current.customSelectedPageIds }
        }
        if (targets.isEmpty()) return

        applyJob?.cancel()
        applyJob = viewModelScope.launch {
            _uiState.update {
                it.copy(
                    isApplying = true,
                    progressDone = 0,
                    progressTotal = targets.size,
                )
            }
            val result = applyPageFilterUseCase.applyToAllPages(
                pages = targets,
                filter = current.selectedFilter,
                intensity = current.intensity,
            ) { done, total ->
                _uiState.update {
                    it.copy(
                        progressDone = done,
                        progressTotal = total,
                    )
                }
            }
            _uiState.update {
                it.copy(
                    isApplying = false,
                    progressDone = 0,
                    progressTotal = 0,
                )
            }
            if (result.isSuccess) {
                _events.tryEmit(FilterEvent.NavigateBack)
            } else {
                _events.tryEmit(FilterEvent.ShowMessage(R.string.filters_error))
            }
        }
    }

    private fun loadThumbnailsAndOriginal(page: Page) {
        val sourceFile = File(page.editableSourcePath)
        thumbnailsJob?.cancel()
        _uiState.update { it.copy(isGeneratingThumbnails = true) }

        thumbnailsJob = viewModelScope.launch {
            val origBmp = filterProcessor.generateSinglePreview(
                sourceFile = sourceFile,
                filter = FilterType.ORIGINAL,
                intensity = 0,
                maxDimensionPx = LARGE_PREVIEW_MAX_PX,
            )
            if (_uiState.value.currentPage?.id == page.id && origBmp != null) {
                _uiState.update { it.copy(originalPreview = origBmp.asImageBitmap()) }
            }

            val thumbs = filterProcessor.generatePreviews(
                sourceFile = sourceFile,
                maxDimensionPx = THUMBNAIL_MAX_PX,
            )
            if (_uiState.value.currentPage?.id != page.id) {
                thumbs.values.forEach { if (!it.isRecycled) it.recycle() }
                return@launch
            }
            val old = rawThumbnails
            rawThumbnails = thumbs
            _uiState.update {
                it.copy(
                    isGeneratingThumbnails = false,
                    thumbnails = thumbs.mapValues { (_, bmp) -> bmp.asImageBitmap() },
                )
            }
            old.values.forEach { if (!it.isRecycled) it.recycle() }
        }
    }

    private fun refreshLargePreview(debounced: Boolean) {
        val page = _uiState.value.currentPage ?: return
        val filter = _uiState.value.selectedFilter
        val intensity = _uiState.value.intensity
        val sourceFile = File(page.editableSourcePath)

        previewJob?.cancel()
        previewJob = viewModelScope.launch {
            if (debounced) {
                delay(PREVIEW_DEBOUNCE_MS)
            }
            if (filter == FilterType.ORIGINAL) {
                val orig = _uiState.value.originalPreview ?: filterProcessor.generateSinglePreview(
                    sourceFile = sourceFile,
                    filter = FilterType.ORIGINAL,
                    intensity = 0,
                    maxDimensionPx = LARGE_PREVIEW_MAX_PX,
                )?.asImageBitmap()
                _uiState.update {
                    it.copy(
                        isGeneratingPreview = false,
                        filteredPreview = orig,
                    )
                }
                return@launch
            }

            _uiState.update { it.copy(isGeneratingPreview = true) }
            val bmp = filterProcessor.generateSinglePreview(
                sourceFile = sourceFile,
                filter = filter,
                intensity = intensity,
                maxDimensionPx = LARGE_PREVIEW_MAX_PX,
            )
            if (_uiState.value.currentPage?.id == page.id &&
                _uiState.value.selectedFilter == filter &&
                _uiState.value.intensity == intensity
            ) {
                _uiState.update {
                    it.copy(
                        isGeneratingPreview = false,
                        filteredPreview = bmp?.asImageBitmap(),
                    )
                }
            }
        }
    }

    override fun onCleared() {
        thumbnailsJob?.cancel()
        previewJob?.cancel()
        applyJob?.cancel()
        rawThumbnails.values.forEach { if (!it.isRecycled) it.recycle() }
        rawThumbnails = emptyMap()
        super.onCleared()
    }

    private companion object {
        const val LARGE_PREVIEW_MAX_PX = 1200
        const val THUMBNAIL_MAX_PX = 200
        const val PREVIEW_DEBOUNCE_MS = 45L
    }
}
