package ro.denis.scanner.processing.ocr

import android.graphics.Bitmap
import com.googlecode.tesseract.android.TessBaseAPI
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ro.denis.scanner.domain.model.OcrLanguageCatalog
import ro.denis.scanner.domain.repository.OcrLanguageRepository
import java.io.IOException
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * Tesseract LSTM (`tesseract4android`) page OCR engine supporting multi-language packs,
 * OpenCV deskewing/upscaling, OSD 90/180/270° correction, block/column-preserving reading order,
 * exact inverse bounding-box mapping, and native cancellation via [TessBaseAPI.stop].
 */
@Singleton
class TesseractPageOcrEngine internal constructor(
    private val languageRepository: OcrLanguageRepository,
    private val preprocessor: TesseractPreprocessor,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : PageOcrEngine {

    @Inject
    constructor(
        languageRepository: OcrLanguageRepository,
        preprocessor: TesseractPreprocessor,
    ) : this(languageRepository, preprocessor, Dispatchers.Default)

    private val recognitionMutex = Mutex()

    override suspend fun recognizeBitmap(
        bitmap: Bitmap,
        engine: ro.denis.scanner.domain.model.OcrEngine,
        languageCodes: List<String>,
    ): PageOcrResult = withContext(defaultDispatcher) {
        recognitionMutex.withLock {
            coroutineContext.ensureActive()

            val downloadedSet = languageRepository.getDownloadedRecognitionCodes().toSet()
            val requestedCodes = languageCodes
                .map { it.trim() }
                .filter { it in downloadedSet }
                .distinct()
            val activeCodes = requestedCodes.ifEmpty {
                languageRepository.getDownloadedRecognitionCodes().take(1)
            }
            if (activeCodes.isEmpty()) {
                throw IllegalStateException("No OCR language packs downloaded for Tesseract")
            }

            val langSpec = activeCodes.joinToString("+")
            val hasOsd = languageRepository.isLanguageDownloaded(OcrLanguageCatalog.OSD_CODE)
            val dataPath = languageRepository.getTessDataParentDir().absolutePath

            val preprocessed = preprocessor.preprocess(bitmap)
            var rotatedBitmap: Bitmap? = null
            val tess = TessBaseAPI()

            try {
                if (!tess.init(dataPath, langSpec, TessBaseAPI.OEM_LSTM_ONLY)) {
                    throw IOException("Failed to initialize Tesseract for languages: $langSpec")
                }
                tess.setVariable("preserve_interword_spaces", "1")

                val initialPsm = if (hasOsd) {
                    TessBaseAPI.PageSegMode.PSM_AUTO_OSD
                } else {
                    TessBaseAPI.PageSegMode.PSM_AUTO
                }

                val pass1 = runInterruptibleRecognition(
                    tess = tess,
                    inputBitmap = preprocessed.bitmap,
                    psm = initialPsm,
                )

                var chosenPass = pass1
                var activeTransform = preprocessed.transform

                if (hasOsd) {
                    val clockwiseRotation = HocrOrientationParser
                        .detectClockwiseCorrectionDegrees(pass1.hocr)
                    val shouldRetryRotated = clockwiseRotation != 0 &&
                        (pass1.meanConfidence < OSD_RETRY_CONFIDENCE_THRESHOLD || pass1.wordCount < 6)
                    if (shouldRetryRotated) {
                        coroutineContext.ensureActive()
                        rotatedBitmap = preprocessor.rotateBitmapClockwise(
                            preprocessed.bitmap,
                            clockwiseRotation,
                        )
                        tess.clear()
                        val pass2 = runInterruptibleRecognition(
                            tess = tess,
                            inputBitmap = rotatedBitmap,
                            psm = TessBaseAPI.PageSegMode.PSM_AUTO,
                        )
                        if (pass2.qualityScore > pass1.qualityScore) {
                            chosenPass = pass2
                            activeTransform = preprocessed.transform.withOsdRotation(clockwiseRotation)
                        }
                    }
                }

                buildMappedPageResult(
                    rawBlocks = chosenPass.blocks,
                    transform = activeTransform,
                    originalWidth = bitmap.width,
                    originalHeight = bitmap.height,
                )
            } finally {
                tess.recycle()
                rotatedBitmap?.let { if (!it.isRecycled) it.recycle() }
                if (!preprocessed.bitmap.isRecycled) {
                    preprocessed.bitmap.recycle()
                }
            }
        }
    }

    override suspend fun recognizePage(
        imageFile: java.io.File,
        extraRotationDegrees: Int,
        engine: ro.denis.scanner.domain.model.OcrEngine,
        languageCodes: List<String>,
    ): PageOcrResult = withContext(defaultDispatcher) {
        val oriented = OcrBitmapLoader.loadOrientedBitmap(
            imageFile = imageFile,
            extraRotationDegrees = extraRotationDegrees,
            maxDimensionPx = MAX_PAGE_DECODE_DIMENSION_PX,
        )
        try {
            recognizeBitmap(oriented, engine, languageCodes)
        } finally {
            if (!oriented.isRecycled) oriented.recycle()
        }
    }

    private suspend fun runInterruptibleRecognition(
        tess: TessBaseAPI,
        inputBitmap: Bitmap,
        psm: Int,
    ): RawRecognitionPass {
        coroutineContext.ensureActive()
        val cancelRegistration = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null) {
                try {
                    tess.stop()
                } catch (_: Throwable) {
                }
            }
        }
        try {
            tess.setPageSegMode(psm)
            tess.setImage(inputBitmap)
            val hocr = tess.getHOCRText(0).orEmpty()
            coroutineContext.ensureActive()
            return extractBlocksFromIterator(tess, hocr)
        } finally {
            cancelRegistration?.dispose()
        }
    }

    private fun extractBlocksFromIterator(
        tess: TessBaseAPI,
        hocr: String,
    ): RawRecognitionPass {
        val iterator = tess.resultIterator ?: return RawRecognitionPass(
            hocr = hocr,
            blocks = emptyList(),
            wordCount = 0,
            meanConfidence = 0f,
        )
        val rawBlocks = mutableListOf<MutableList<MutableList<RawWord>>>()
        var currentBlock: MutableList<MutableList<RawWord>>? = null
        var currentLine: MutableList<RawWord>? = null
        var totalConfidence = 0f
        var wordCount = 0

        try {
            iterator.begin()
            do {
                if (iterator.isAtBeginningOf(TessBaseAPI.PageIteratorLevel.RIL_BLOCK) ||
                    currentBlock == null
                ) {
                    currentBlock = mutableListOf()
                    rawBlocks += currentBlock
                    currentLine = null
                }
                if (iterator.isAtBeginningOf(TessBaseAPI.PageIteratorLevel.RIL_TEXTLINE) ||
                    iterator.isAtBeginningOf(TessBaseAPI.PageIteratorLevel.RIL_PARA) ||
                    currentLine == null
                ) {
                    currentLine = mutableListOf()
                    currentBlock += currentLine
                }

                val wordText = iterator.getUTF8Text(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                    ?.trim()
                    .orEmpty()
                val box = iterator.getBoundingBox(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                if (wordText.isNotEmpty() && box != null && box.size == 4 &&
                    box[2] > box[0] && box[3] > box[1]
                ) {
                    val conf = iterator.confidence(TessBaseAPI.PageIteratorLevel.RIL_WORD)
                        .coerceIn(0f, 100f)
                    currentLine += RawWord(
                        text = wordText,
                        box = OcrBoundingBox(
                            left = box[0].toFloat(),
                            top = box[1].toFloat(),
                            right = box[2].toFloat(),
                            bottom = box[3].toFloat(),
                        ),
                    )
                    totalConfidence += conf
                    wordCount++
                }
            } while (iterator.next(TessBaseAPI.PageIteratorLevel.RIL_WORD))
        } finally {
            iterator.delete()
        }

        val meanConfidence = if (wordCount > 0) totalConfidence / wordCount else 0f
        return RawRecognitionPass(
            hocr = hocr,
            blocks = rawBlocks,
            wordCount = wordCount,
            meanConfidence = meanConfidence,
        )
    }

    private fun buildMappedPageResult(
        rawBlocks: List<List<List<RawWord>>>,
        transform: OcrCoordinateTransform,
        originalWidth: Int,
        originalHeight: Int,
    ): PageOcrResult {
        val mappedBlocks = mutableListOf<OcrTextBlock>()
        val flatLines = mutableListOf<OcrTextLine>()

        for (rawBlock in rawBlocks) {
            val mappedLinesInBlock = mutableListOf<OcrTextLine>()
            for (rawLine in rawBlock) {
                if (rawLine.isEmpty()) continue
                val mappedWords = rawLine.mapNotNull { rw ->
                    val mappedBox = transform.mapBoxToOriginal(rw.box)
                    if (mappedBox.width > 0.5f && mappedBox.height > 0.5f) {
                        OcrWord(text = rw.text, boundingBox = mappedBox)
                    } else {
                        null
                    }
                }
                if (mappedWords.isEmpty()) continue

                val lineBox = OcrBoundingBox(
                    left = mappedWords.minOf { it.boundingBox.left },
                    top = mappedWords.minOf { it.boundingBox.top },
                    right = mappedWords.maxOf { it.boundingBox.right },
                    bottom = mappedWords.maxOf { it.boundingBox.bottom },
                )
                val line = OcrTextLine(
                    text = mappedWords.joinToString(separator = " ") { it.text },
                    boundingBox = lineBox,
                    words = mappedWords,
                )
                mappedLinesInBlock += line
                flatLines += line
            }
            if (mappedLinesInBlock.isNotEmpty()) {
                mappedBlocks += OcrTextBlock(lines = mappedLinesInBlock)
            }
        }

        val fullText = mappedBlocks
            .joinToString(separator = "\n\n") { block ->
                block.lines.joinToString(separator = "\n") { it.text }
            }
            .trim()

        return PageOcrResult(
            fullText = fullText,
            lines = flatLines,
            imageWidthPx = originalWidth,
            imageHeightPx = originalHeight,
            blocks = mappedBlocks,
        )
    }

    private data class RawWord(
        val text: String,
        val box: OcrBoundingBox,
    )

    private data class RawRecognitionPass(
        val hocr: String,
        val blocks: List<List<List<RawWord>>>,
        val wordCount: Int,
        val meanConfidence: Float,
    ) {
        val qualityScore: Float get() = wordCount.toFloat() * meanConfidence
    }

    private companion object {
        const val OSD_RETRY_CONFIDENCE_THRESHOLD = 75f
        const val MAX_PAGE_DECODE_DIMENSION_PX = 2500
    }
}
