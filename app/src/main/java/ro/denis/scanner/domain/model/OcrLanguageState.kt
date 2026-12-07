package ro.denis.scanner.domain.model

/** Live download and installation status for a Tesseract `.traineddata` pack. */
sealed interface OcrLanguageDownloadState {
    data object NotDownloaded : OcrLanguageDownloadState

    data class Downloading(val progress: Float) : OcrLanguageDownloadState

    data class Downloaded(val sizeBytes: Long) : OcrLanguageDownloadState
}
