package ro.denis.scanner.data.storage

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import ro.denis.scanner.domain.model.OcrLanguage
import ro.denis.scanner.domain.model.OcrLanguageCatalog
import ro.denis.scanner.domain.model.OcrLanguageDownloadState
import ro.denis.scanner.domain.repository.OcrLanguageRepository
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/**
 * Downloads and stores Tesseract `tessdata_fast` `.traineddata` packs exclusively inside
 * `filesDir/tessdata`. Internet access is restricted strictly to URLs defined in [OcrLanguageCatalog].
 */
@Singleton
class OcrLanguageManager internal constructor(
    private val baseDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : OcrLanguageRepository {

    @Inject
    constructor(@ApplicationContext context: Context) : this(context.filesDir, Dispatchers.IO)

    private val tessdataDir: File = File(baseDir, TESSDATA_DIR)
    private val activeDownloadJobs = ConcurrentHashMap<String, Job>()
    private val _states = MutableStateFlow<Map<String, OcrLanguageDownloadState>>(emptyMap())
    override val states: StateFlow<Map<String, OcrLanguageDownloadState>> = _states.asStateFlow()

    init {
        refreshInstalled()
    }

    override fun refreshInstalled() {
        tessdataDir.mkdirs()
        _states.update { current ->
            OcrLanguageCatalog.all.associate { language ->
                val active = current[language.code]
                if (active is OcrLanguageDownloadState.Downloading &&
                    activeDownloadJobs.containsKey(language.code)
                ) {
                    language.code to active
                } else {
                    val file = targetFile(language.code)
                    val state = if (file.exists() && file.length() >= MIN_VALID_TRAINEDDATA_BYTES) {
                        OcrLanguageDownloadState.Downloaded(file.length())
                    } else {
                        OcrLanguageDownloadState.NotDownloaded
                    }
                    language.code to state
                }
            }
        }
    }

    override suspend fun downloadLanguage(code: String): Result<Unit> {
        val language = OcrLanguageCatalog.findByCode(code)
            ?: return Result.failure(IllegalArgumentException("Unsupported OCR language code: $code"))

        return withContext(ioDispatcher) {
            val currentJob = coroutineContext.job
            activeDownloadJobs[code] = currentJob
            tessdataDir.mkdirs()
            val tmpFile = tempFile(code)
            val finalFile = targetFile(code)
            updateLanguageState(code, OcrLanguageDownloadState.Downloading(0f))

            try {
                downloadToFileWithRedirects(
                    language = language,
                    destination = tmpFile,
                    onProgress = { progress ->
                        updateLanguageState(code, OcrLanguageDownloadState.Downloading(progress))
                    },
                )
                coroutineContext.ensureActive()

                if (!tmpFile.exists() || tmpFile.length() < MIN_VALID_TRAINEDDATA_BYTES) {
                    throw IOException("Downloaded file for $code is incomplete or empty")
                }

                if (finalFile.exists()) {
                    finalFile.delete()
                }
                if (!tmpFile.renameTo(finalFile)) {
                    tmpFile.copyTo(finalFile, overwrite = true)
                    tmpFile.delete()
                }

                updateLanguageState(
                    code,
                    OcrLanguageDownloadState.Downloaded(finalFile.length()),
                )
                Result.success(Unit)
            } catch (cancel: CancellationException) {
                tmpFile.delete()
                refreshSingleLanguageState(code)
                throw cancel
            } catch (t: Throwable) {
                tmpFile.delete()
                refreshSingleLanguageState(code)
                Result.failure(t)
            } finally {
                activeDownloadJobs.remove(code, currentJob)
                if (tmpFile.exists()) {
                    tmpFile.delete()
                }
            }
        }
    }

    override fun cancelDownload(code: String) {
        activeDownloadJobs.remove(code)?.cancel()
        tempFile(code).delete()
        refreshSingleLanguageState(code)
    }

    override suspend fun deleteLanguage(code: String): Boolean = withContext(ioDispatcher) {
        if (OcrLanguageCatalog.findByCode(code) == null) return@withContext false
        activeDownloadJobs.remove(code)?.cancel()
        tempFile(code).delete()
        val deleted = targetFile(code).let { !it.exists() || it.delete() }
        refreshSingleLanguageState(code)
        deleted
    }

    override fun isLanguageDownloaded(code: String): Boolean {
        if (OcrLanguageCatalog.findByCode(code) == null) return false
        val file = targetFile(code)
        return file.exists() && file.length() >= MIN_VALID_TRAINEDDATA_BYTES
    }

    override fun getDownloadedRecognitionCodes(): List<String> =
        OcrLanguageCatalog.recognitionLanguages
            .filter { isLanguageDownloaded(it.code) }
            .map { it.code }

    override fun getTessDataParentDir(): File = baseDir

    private suspend fun downloadToFileWithRedirects(
        language: OcrLanguage,
        destination: File,
        onProgress: (Float) -> Unit,
    ) {
        var currentUrl = language.downloadUrl
        var connection: HttpURLConnection? = null
        try {
            var redirectsRemaining = MAX_REDIRECTS
            while (true) {
                coroutineContext.ensureActive()
                connection?.disconnect()
                connection = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = CONNECT_TIMEOUT_MS
                    readTimeout = READ_TIMEOUT_MS
                    instanceFollowRedirects = false
                    setRequestProperty("User-Agent", USER_AGENT)
                }
                val code = connection.responseCode
                if (code in 300..399) {
                    val location = connection.getHeaderField("Location")
                        ?: throw IOException("Redirect without Location header for ${language.code}")
                    if (redirectsRemaining-- <= 0) {
                        throw IOException("Too many redirects downloading ${language.code}")
                    }
                    val resolved = URL(URL(currentUrl), location)
                    if (!resolved.protocol.equals("https", ignoreCase = true)) {
                        throw IOException("Blocked non-HTTPS redirect for ${language.code}")
                    }
                    currentUrl = resolved.toString()
                    continue
                }
                if (code !in 200..299) {
                    throw IOException("HTTP $code downloading ${language.code}")
                }
                break
            }

            val totalBytes = connection.contentLengthLong.takeIf { it > 0L }
                ?: language.approximateSizeBytes.coerceAtLeast(1L)
            var downloadedBytes = 0L
            var lastReportedPercent = -1

            connection.inputStream.use { input ->
                FileOutputStream(destination).use { output ->
                    val buffer = ByteArray(STREAM_BUFFER_SIZE)
                    while (true) {
                        coroutineContext.ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloadedBytes += read

                        val rawProgress = (downloadedBytes.toDouble() / totalBytes.toDouble())
                            .toFloat()
                            .coerceIn(0f, 0.99f)
                        val percent = (rawProgress * 100f).toInt()
                        if (percent != lastReportedPercent) {
                            lastReportedPercent = percent
                            onProgress(rawProgress)
                        }
                    }
                    output.flush()
                }
            }
        } finally {
            connection?.disconnect()
        }
    }

    private fun updateLanguageState(code: String, newState: OcrLanguageDownloadState) {
        _states.update { current ->
            current + (code to newState)
        }
    }

    private fun refreshSingleLanguageState(code: String) {
        val file = targetFile(code)
        val newState = if (file.exists() && file.length() >= MIN_VALID_TRAINEDDATA_BYTES) {
            OcrLanguageDownloadState.Downloaded(file.length())
        } else {
            OcrLanguageDownloadState.NotDownloaded
        }
        updateLanguageState(code, newState)
    }

    private fun targetFile(code: String): File = File(tessdataDir, "$code.traineddata")

    private fun tempFile(code: String): File = File(tessdataDir, "$code.traineddata.tmp")

    private companion object {
        const val TESSDATA_DIR = "tessdata"
        const val MIN_VALID_TRAINEDDATA_BYTES = 10_000L
        const val STREAM_BUFFER_SIZE = 16 * 1024
        const val CONNECT_TIMEOUT_MS = 15_000
        const val READ_TIMEOUT_MS = 30_000
        const val MAX_REDIRECTS = 5
        const val USER_AGENT = "LucidScan/1.0 (Offline Tesseract Language Downloader)"
    }
}
