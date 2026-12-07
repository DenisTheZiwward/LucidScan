package ro.denis.scanner.processing.pdf

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import ro.denis.scanner.data.storage.PdfUriHelper
import ro.denis.scanner.domain.model.PdfMergePageSpec
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext

/** Page merge input resolved to an actual readable local [File]. */
internal data class LocalPdfMergePageSpec(
    val sourceFile: File,
    val pageIndex: Int,
    val extraRotationDegrees: Int = 0,
)

/**
 * Non-rasterizing `PdfBox-Android` implementation of [PdfMerger].
 *
 * Uses disk-backed `MemoryUsageSetting.setupTempFileOnly()` scratch buffers on both loaded source
 * documents and the composed output [PDDocument] so large PDFs keep low RAM usage while preserving
 * embedded fonts, vector content, image compression, and invisible OCR text layers.
 */
@Singleton
class PdfMergerImpl internal constructor(
    private val context: Context?,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : PdfMerger {

    @Inject
    constructor(@ApplicationContext context: Context) : this(context, Dispatchers.IO)

    override suspend fun mergePages(
        pages: List<PdfMergePageSpec>,
        outputStream: OutputStream,
        onProgress: (completedPages: Int, totalPages: Int) -> Unit,
    ): Long = withContext(ioDispatcher) {
        require(pages.isNotEmpty()) { "Cannot merge zero pages" }
        val appContext = requireNotNull(context?.applicationContext) {
            "Context required for URI-based PDF merging"
        }
        PDFBoxResourceLoader.init(appContext)

        val scratchDir = File(appContext.cacheDir, "pdf_merge_${UUID.randomUUID()}").apply {
            mkdirs()
        }
        try {
            val stagedFiles = mutableMapOf<String, File>()
            var sourceCounter = 0
            val localSpecs = pages.map { spec ->
                coroutineContext.ensureActive()
                val staged = stagedFiles.getOrPut(spec.sourceUri) {
                    resolveOrStageFile(
                        context = appContext,
                        uriString = spec.sourceUri,
                        scratchDir = scratchDir,
                        index = sourceCounter++,
                    )
                }
                LocalPdfMergePageSpec(
                    sourceFile = staged,
                    pageIndex = spec.pageIndex,
                    extraRotationDegrees = spec.extraRotationDegrees,
                )
            }
            mergeLocalFiles(
                pages = localSpecs,
                outputStream = outputStream,
                scratchDir = scratchDir,
                onProgress = onProgress,
            )
        } finally {
            scratchDir.deleteRecursively()
        }
    }

    internal suspend fun mergeLocalFiles(
        pages: List<LocalPdfMergePageSpec>,
        outputStream: OutputStream,
        scratchDir: File,
        onProgress: (completedPages: Int, totalPages: Int) -> Unit = { _, _ -> },
    ): Long = withContext(ioDispatcher) {
        require(pages.isNotEmpty()) { "Cannot merge zero pages" }
        scratchDir.mkdirs()

        val outputMemorySetting = MemoryUsageSetting.setupTempFileOnly().setTempDir(scratchDir)
        val outputDocument = PDDocument(outputMemorySetting)
        val openSources = linkedMapOf<String, PDDocument>()
        val countingOut = ByteCountingOutputStream(outputStream)

        try {
            outputDocument.documentInformation.creator = JpegPdfWriter.DEFAULT_PRODUCER
            outputDocument.documentInformation.producer = JpegPdfWriter.DEFAULT_PRODUCER

            pages.forEachIndexed { index, spec ->
                coroutineContext.ensureActive()
                val sourceKey = spec.sourceFile.absolutePath
                val sourceDoc = openSources.getOrPut(sourceKey) {
                    val srcMem = MemoryUsageSetting.setupTempFileOnly().setTempDir(scratchDir)
                    PDDocument.load(spec.sourceFile, srcMem)
                }
                if (spec.pageIndex !in 0 until sourceDoc.numberOfPages) {
                    throw IndexOutOfBoundsException(
                        "Page index ${spec.pageIndex} out of bounds for ${spec.sourceFile.name} (${sourceDoc.numberOfPages})",
                    )
                }

                val sourcePage = sourceDoc.getPage(spec.pageIndex)
                val importedPage = outputDocument.importPage(sourcePage)
                val combinedRotation =
                    ((sourcePage.rotation + spec.extraRotationDegrees) % 360 + 360) % 360
                importedPage.rotation = combinedRotation

                onProgress(index + 1, pages.size)
            }

            coroutineContext.ensureActive()
            // Save while all source PDDocuments remain open so imported COSStreams serialize intact.
            outputDocument.save(countingOut)
            countingOut.flush()
            return@withContext countingOut.bytesWritten
        } finally {
            runCatching { outputDocument.close() }
            openSources.values.forEach { src ->
                runCatching { src.close() }
            }
        }
    }

    private fun resolveOrStageFile(
        context: Context,
        uriString: String,
        scratchDir: File,
        index: Int,
    ): File {
        val uri: Uri = uriString.toUri()
        if (uri.scheme.equals("file", ignoreCase = true)) {
            val path = uri.path
            if (!path.isNullOrBlank()) {
                val direct = File(path)
                if (direct.exists() && direct.canRead()) {
                    return direct
                }
            }
        }
        val destFile = File(scratchDir, "source_$index.pdf")
        val input = PdfUriHelper.openInputStream(context, uriString)
            ?: throw IOException("Unable to read source PDF: $uriString")
        input.use { inStream ->
            FileOutputStream(destFile).use { outStream ->
                inStream.copyTo(outStream, bufferSize = STREAM_BUFFER_SIZE)
                outStream.flush()
            }
        }
        return destFile
    }

    private class ByteCountingOutputStream(private val delegate: OutputStream) : OutputStream() {
        var bytesWritten: Long = 0L
            private set

        override fun write(b: Int) {
            delegate.write(b)
            bytesWritten += 1L
        }

        override fun write(b: ByteArray) {
            delegate.write(b)
            bytesWritten += b.size.toLong()
        }

        override fun write(b: ByteArray, off: Int, len: Int) {
            delegate.write(b, off, len)
            bytesWritten += len.toLong()
        }

        override fun flush() {
            delegate.flush()
        }
    }

    private companion object {
        const val STREAM_BUFFER_SIZE = 16 * 1024
    }
}
