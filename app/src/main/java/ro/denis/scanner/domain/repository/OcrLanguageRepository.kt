package ro.denis.scanner.domain.repository

import kotlinx.coroutines.flow.StateFlow
import ro.denis.scanner.domain.model.OcrLanguageDownloadState
import java.io.File

/** Manages offline Tesseract `.traineddata` language packs inside `filesDir/tessdata`. */
interface OcrLanguageRepository {
    val states: StateFlow<Map<String, OcrLanguageDownloadState>>

    fun refreshInstalled()

    suspend fun downloadLanguage(code: String): Result<Unit>

    fun cancelDownload(code: String)

    suspend fun deleteLanguage(code: String): Boolean

    fun isLanguageDownloaded(code: String): Boolean

    fun getDownloadedRecognitionCodes(): List<String>

    /** Parent directory containing the `tessdata/` subdirectory required by `TessBaseAPI.init`. */
    fun getTessDataParentDir(): File
}
