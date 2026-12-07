package ro.denis.scanner.ui.crop

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import androidx.annotation.StringRes
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ro.denis.scanner.R
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.usecase.ApplyPageCropUseCase
import ro.denis.scanner.processing.crop.CropGeometry
import ro.denis.scanner.processing.crop.CropQuad
import ro.denis.scanner.processing.crop.NormalizedPoint
import ro.denis.scanner.processing.crop.PageCropProcessor
import ro.denis.scanner.ui.navigation.ScannerRoute
import java.io.File
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.roundToInt

/** One-shot navigation and message events emitted by [CropViewModel]. */
sealed interface CropEvent {
    data class ShowMessage(@param:StringRes val messageResId: Int) : CropEvent
    data object NavigateBack : CropEvent
}

/**
 * ViewModel managing manual quad adjustments, OpenCV auto-detection, 90° preview rotation,
 * reset to first capture, and perspective-warped Apply persistence.
 */
@HiltViewModel
class CropViewModel internal constructor(
    savedStateHandle: SavedStateHandle,
    private val repository: DocumentRepository,
    private val cropProcessor: PageCropProcessor,
    private val applyPageCropUseCase: ApplyPageCropUseCase,
    private val defaultDispatcher: CoroutineDispatcher,
    private val previewLoader: suspend (File, Int) -> Bitmap?,
) : ViewModel() {

    @Inject
    constructor(
        savedStateHandle: SavedStateHandle,
        repository: DocumentRepository,
        cropProcessor: PageCropProcessor,
        applyPageCropUseCase: ApplyPageCropUseCase,
    ) : this(
        savedStateHandle = savedStateHandle,
        repository = repository,
        cropProcessor = cropProcessor,
        applyPageCropUseCase = applyPageCropUseCase,
        defaultDispatcher = Dispatchers.Default,
        previewLoader = ::decodePreviewBitmap,
    )

    val documentId: Long = checkNotNull(savedStateHandle.get<Long>(ScannerRoute.CROP_ARG_DOC_ID))
    val pageId: Long = checkNotNull(savedStateHandle.get<Long>(ScannerRoute.CROP_ARG_PAGE_ID))

    private val _uiState = MutableStateFlow(CropUiState())
    val uiState: StateFlow<CropUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<CropEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<CropEvent> = _events.asSharedFlow()

    private var activeSourceFile: File? = null
    private var hasInitializedSession = false

    init {
        viewModelScope.launch {
            repository.observePages(documentId).collect { pages ->
                val targetPage = pages.firstOrNull { it.id == pageId }
                if (targetPage == null) {
                    if (hasInitializedSession) {
                        _events.tryEmit(CropEvent.NavigateBack)
                    }
                    return@collect
                }
                if (!hasInitializedSession) {
                    hasInitializedSession = true
                    val source = File(targetPage.editableSourcePath)
                    activeSourceFile = source
                    val bitmap = withContext(defaultDispatcher) {
                        previewLoader(source, targetPage.rotation)
                    }
                    _uiState.value = CropUiState(
                        page = targetPage,
                        previewBitmap = bitmap,
                        quad = CropQuad.defaultInset(),
                        rotationDegrees = targetPage.rotation,
                        isFromOriginal = targetPage.croppedPath == null,
                        isLoading = false,
                        isBusy = false,
                    )
                } else {
                    _uiState.value = _uiState.value.copy(page = targetPage)
                }
            }
        }
    }

    fun onMoveCorner(cornerIndex: Int, target: NormalizedPoint) {
        val current = _uiState.value
        val nextQuad = CropGeometry.moveCorner(current.quad, cornerIndex, target)
        if (nextQuad != current.quad) {
            _uiState.value = current.copy(quad = nextQuad)
        }
    }

    fun onMoveEdgeMidpoint(edgeIndex: Int, deltaX: Float, deltaY: Float) {
        val current = _uiState.value
        val nextQuad = CropGeometry.moveEdgeMidpoint(current.quad, edgeIndex, deltaX, deltaY)
        if (nextQuad != current.quad) {
            _uiState.value = current.copy(quad = nextQuad)
        }
    }

    fun onAutoDetect() {
        val current = _uiState.value
        val source = activeSourceFile ?: return
        if (current.isBusy || current.isLoading) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true)
            val detected = cropProcessor.detectDocumentQuad(
                imageFile = source,
                rotationDegrees = _uiState.value.rotationDegrees,
            )
            _uiState.value = _uiState.value.copy(
                quad = detected ?: _uiState.value.quad,
                isBusy = false,
            )
            if (detected == null) {
                _events.tryEmit(CropEvent.ShowMessage(R.string.crop_auto_detect_none))
            }
        }
    }

    fun onRotateClockwise() {
        val current = _uiState.value
        val source = activeSourceFile ?: return
        if (current.isBusy || current.isLoading) return

        val nextRotation = ((current.rotationDegrees + 90) % 360 + 360) % 360
        val nextQuad = current.quad.rotateClockwise90()
        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true)
            val newBitmap = withContext(defaultDispatcher) {
                previewLoader(source, nextRotation)
            }
            val oldBitmap = _uiState.value.previewBitmap
            _uiState.value = _uiState.value.copy(
                previewBitmap = newBitmap ?: oldBitmap,
                quad = nextQuad,
                rotationDegrees = nextRotation,
                isBusy = false,
            )
            if (newBitmap != null && oldBitmap != null && oldBitmap !== newBitmap && !oldBitmap.isRecycled) {
                oldBitmap.recycle()
            }
        }
    }

    fun onResetToOriginal() {
        val current = _uiState.value
        val page = current.page ?: return
        if (current.isBusy || current.isLoading) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true)
            val resetResult = if (page.croppedPath != null || page.rotation != 0) {
                applyPageCropUseCase.resetToOriginal(page)
            } else {
                Result.success(page)
            }

            if (resetResult.isFailure) {
                _uiState.value = _uiState.value.copy(isBusy = false)
                _events.tryEmit(CropEvent.ShowMessage(R.string.crop_apply_error))
                return@launch
            }

            val restoredPage = resetResult.getOrThrow()
            val originalFile = File(restoredPage.originalPath)
            activeSourceFile = originalFile
            val reloadedBitmap = withContext(defaultDispatcher) {
                previewLoader(originalFile, 0)
            }
            val oldBitmap = _uiState.value.previewBitmap
            _uiState.value = _uiState.value.copy(
                page = restoredPage,
                previewBitmap = reloadedBitmap ?: oldBitmap,
                quad = CropQuad.FULL_IMAGE,
                rotationDegrees = 0,
                isFromOriginal = true,
                isBusy = false,
            )
            if (reloadedBitmap != null && oldBitmap != null && oldBitmap !== reloadedBitmap && !oldBitmap.isRecycled) {
                oldBitmap.recycle()
            }
            _events.tryEmit(CropEvent.ShowMessage(R.string.crop_reset_done))
        }
    }

    fun onApply() {
        val current = _uiState.value
        val page = current.page ?: return
        val source = activeSourceFile ?: return
        if (current.isBusy || current.isLoading) return

        viewModelScope.launch {
            _uiState.value = _uiState.value.copy(isBusy = true)
            val result = applyPageCropUseCase.applyCrop(
                page = page,
                sourceFile = source,
                rotationDegrees = current.rotationDegrees,
                quad = current.quad,
                isFromOriginal = current.isFromOriginal,
            )
            _uiState.value = _uiState.value.copy(isBusy = false)
            if (result.isSuccess) {
                _events.tryEmit(CropEvent.NavigateBack)
            } else {
                _events.tryEmit(CropEvent.ShowMessage(R.string.crop_apply_error))
            }
        }
    }

    override fun onCleared() {
        val bmp = _uiState.value.previewBitmap
        if (bmp != null && !bmp.isRecycled) {
            bmp.recycle()
        }
        super.onCleared()
    }

    private companion object {
        const val PREVIEW_MAX_DIMENSION_PX = 1600

        fun decodePreviewBitmap(
            sourceFile: File,
            extraRotationDegrees: Int,
        ): Bitmap? {
            if (!sourceFile.exists()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(sourceFile.absolutePath, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var inSampleSize = 1
            while ((bounds.outWidth / (inSampleSize * 2)) >= PREVIEW_MAX_DIMENSION_PX ||
                (bounds.outHeight / (inSampleSize * 2)) >= PREVIEW_MAX_DIMENSION_PX
            ) {
                inSampleSize *= 2
            }

            val decoded = BitmapFactory.decodeFile(
                sourceFile.absolutePath,
                BitmapFactory.Options().apply { inSampleSize = inSampleSize },
            ) ?: return null

            var oriented: Bitmap? = null
            try {
                val exifRotation = readExifRotationDegrees(sourceFile)
                val totalRotation = ((exifRotation + extraRotationDegrees) % 360 + 360) % 360
                oriented = if (totalRotation != 0) {
                    val matrix = Matrix().apply { postRotate(totalRotation.toFloat()) }
                    Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                } else {
                    decoded
                }
                val maxSide = max(oriented.width, oriented.height)
                val finalBmp = if (maxSide > PREVIEW_MAX_DIMENSION_PX) {
                    val scale = PREVIEW_MAX_DIMENSION_PX.toFloat() / maxSide.toFloat()
                    val targetW = max(1, (oriented.width * scale).roundToInt())
                    val targetH = max(1, (oriented.height * scale).roundToInt())
                    Bitmap.createScaledBitmap(oriented, targetW, targetH, true)
                } else {
                    oriented
                }
                if (oriented !== decoded && finalBmp !== oriented && !oriented.isRecycled) {
                    oriented.recycle()
                }
                if (finalBmp !== decoded && !decoded.isRecycled) {
                    decoded.recycle()
                }
                return finalBmp
            } catch (t: Throwable) {
                if (oriented != null && oriented !== decoded && !oriented.isRecycled) {
                    oriented.recycle()
                }
                if (!decoded.isRecycled) {
                    decoded.recycle()
                }
                throw t
            }
        }

        fun readExifRotationDegrees(file: File): Int = try {
            val orientation = ExifInterface(file.absolutePath).getAttributeInt(
                ExifInterface.TAG_ORIENTATION,
                ExifInterface.ORIENTATION_NORMAL,
            )
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90
                ExifInterface.ORIENTATION_ROTATE_180 -> 180
                ExifInterface.ORIENTATION_ROTATE_270 -> 270
                else -> 0
            }
        } catch (_: Throwable) {
            0
        }
    }
}
