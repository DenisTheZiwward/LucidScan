package ro.denis.scanner.processing.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.JPEGFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.util.Matrix as PdfMatrix
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import ro.denis.scanner.domain.model.OcrEngine
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.model.PdfExportOptions
import ro.denis.scanner.domain.model.PdfQuality
import ro.denis.scanner.processing.ocr.OcrTextBlock
import ro.denis.scanner.processing.ocr.OcrTextLine
import ro.denis.scanner.processing.ocr.PageOcrEngine
import ro.denis.scanner.processing.ocr.PageOcrResult
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.coroutines.coroutineContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Generates offline PDF files on [Dispatchers.Default] by downscaling and JPEG-recompressing
 * each page image (processed copy if present, otherwise original) and applying saved rotation.
 *
 * When [PdfExportOptions.enableOcr] is enabled, builds the PDF with `PdfBox-Android`, recognizes
 * each oriented page via [PageOcrEngine], and writes an invisible Unicode text layer at each
 * line's bounding box using an embedded subset font supporting Romanian diacritics.
 */
@Singleton
class PdfGeneratorImpl internal constructor(
    private val context: Context,
    private val pageOcrEngine: PageOcrEngine,
    private val defaultDispatcher: CoroutineDispatcher = Dispatchers.Default,
) : PdfGenerator {

    @Inject
    constructor(
        @ApplicationContext context: Context,
        pageOcrEngine: PageOcrEngine,
    ) : this(context, pageOcrEngine, Dispatchers.Default)

    override suspend fun estimateSizeBytes(
        pages: List<Page>,
        quality: PdfQuality,
        enableOcr: Boolean,
    ): Long = withContext(defaultDispatcher) {
        if (pages.isEmpty()) return@withContext 0L
        val inputs = pages.mapNotNull { page ->
            val file = resolveSourceFile(page) ?: return@mapNotNull null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val width = bounds.outWidth
            val height = bounds.outHeight
            if (width <= 0 || height <= 0) return@mapNotNull null

            val rotation = readExifRotationDegrees(file)
            val isQuarterTurn = ((rotation + page.rotation) % 180) != 0
            val orientedW = if (isQuarterTurn) height else width
            val orientedH = if (isQuarterTurn) width else height
            PageEstimateInput(
                widthPx = orientedW,
                heightPx = orientedH,
                fileSizeBytes = file.length(),
                filter = page.filter,
            )
        }
        PdfSizeEstimator.estimateBytes(inputs, quality, enableOcr)
    }

    override suspend fun generatePdf(
        pages: List<Page>,
        options: PdfExportOptions,
        outputStream: OutputStream,
        onPageOcrText: suspend (pageId: Long, ocrText: String) -> Unit,
        onProgress: (completedPages: Int, totalPages: Int) -> Unit,
    ): Long = withContext(defaultDispatcher) {
        require(pages.isNotEmpty()) { "Cannot generate PDF for a document with zero pages" }

        if (options.enableOcr) {
            generateSearchablePdfWithPdfBox(pages, options, outputStream, onPageOcrText, onProgress)
        } else {
            generateFastImagePdf(pages, options, outputStream, onProgress)
        }
    }

    private suspend fun generateFastImagePdf(
        pages: List<Page>,
        options: PdfExportOptions,
        outputStream: OutputStream,
        onProgress: (completedPages: Int, totalPages: Int) -> Unit,
    ): Long {
        val writer = JpegPdfWriter(outputStream)
        val maxLongEdge = options.quality.maxLongEdgePx
        val jpegQuality = options.quality.jpegQuality

        pages.forEachIndexed { index, page ->
            coroutineContext.ensureActive()
            val prepared = prepareOrientedScaledBitmap(page, maxLongEdge)
            val bitmap = prepared.bitmap
            try {
                val jpegBytes = compressBitmapToJpeg(bitmap, jpegQuality, page.id)
                val layout = PdfLayoutCalculator.calculate(
                    pageSize = options.pageSize,
                    imageWidthPx = bitmap.width,
                    imageHeightPx = bitmap.height,
                    sourceDpi = prepared.effectiveDpi,
                )
                writer.addJpegPage(
                    jpegBytes = jpegBytes,
                    imageWidthPx = bitmap.width,
                    imageHeightPx = bitmap.height,
                    layout = layout,
                )
                onProgress(index + 1, pages.size)
            } finally {
                if (!bitmap.isRecycled) bitmap.recycle()
            }
        }
        return writer.finish()
    }

    private suspend fun generateSearchablePdfWithPdfBox(
        pages: List<Page>,
        options: PdfExportOptions,
        outputStream: OutputStream,
        onPageOcrText: suspend (pageId: Long, ocrText: String) -> Unit,
        onProgress: (completedPages: Int, totalPages: Int) -> Unit,
    ): Long {
        PDFBoxResourceLoader.init(context.applicationContext)

        val maxLongEdge = options.quality.maxLongEdgePx
        val jpegQuality = options.quality.jpegQuality
        val countingOut = ByteCountingOutputStream(outputStream)
        val scratchDir = File(context.cacheDir, "pdf_ocr_${UUID.randomUUID()}").apply {
            mkdirs()
        }
        val memoryUsageSetting = MemoryUsageSetting.setupTempFileOnly().setTempDir(scratchDir)
        val document = PDDocument(memoryUsageSetting)

        try {
            document.documentInformation.creator = JpegPdfWriter.DEFAULT_PRODUCER
            document.documentInformation.producer = JpegPdfWriter.DEFAULT_PRODUCER

            val font = context.assets.open(EMBEDDED_UNICODE_FONT_ASSET).use { fontStream ->
                PDType0Font.load(document, fontStream, true)
            }

            pages.forEachIndexed { index, page ->
                coroutineContext.ensureActive()
                val ocrTargetLongEdge = if (options.ocrEngine == OcrEngine.PRECISE) {
                    max(maxLongEdge, PRECISE_OCR_MIN_LONG_EDGE_PX)
                } else {
                    maxLongEdge
                }
                val preparedOcr = prepareOrientedScaledBitmap(page, ocrTargetLongEdge)
                val ocrBitmap = preparedOcr.bitmap
                var embedBitmap: Bitmap? = null
                val imgW: Int
                val imgH: Int
                val embedEffectiveDpi: Float?
                val ocrResult: PageOcrResult
                val jpegBytes: ByteArray
                try {
                    ocrResult = pageOcrEngine.recognizeBitmap(
                        bitmap = ocrBitmap,
                        engine = options.ocrEngine,
                        languageCodes = options.ocrLanguages,
                    )
                    coroutineContext.ensureActive()
                    embedBitmap = downscaleIfLargerThan(ocrBitmap, maxLongEdge)
                    imgW = embedBitmap.width
                    imgH = embedBitmap.height
                    embedEffectiveDpi = preparedOcr.effectiveDpi?.let { ocrDpi ->
                        val ocrLong = max(ocrBitmap.width, ocrBitmap.height).toFloat()
                        val embLong = max(imgW, imgH).toFloat()
                        if (ocrLong > 0f) ocrDpi * (embLong / ocrLong) else ocrDpi
                    }
                    jpegBytes = compressBitmapToJpeg(embedBitmap, jpegQuality, page.id)
                } finally {
                    if (embedBitmap != null && embedBitmap !== ocrBitmap && !embedBitmap.isRecycled) {
                        embedBitmap.recycle()
                    }
                    if (!ocrBitmap.isRecycled) ocrBitmap.recycle()
                }

                coroutineContext.ensureActive()
                onPageOcrText(page.id, ocrResult.fullText)

                val layout = PdfLayoutCalculator.calculate(
                    pageSize = options.pageSize,
                    imageWidthPx = imgW,
                    imageHeightPx = imgH,
                    sourceDpi = embedEffectiveDpi,
                )
                val pdPage = PDPage(PDRectangle(layout.pageWidthPt, layout.pageHeightPt))
                document.addPage(pdPage)

                val pdImage = JPEGFactory.createFromByteArray(document, jpegBytes)
                PDPageContentStream(document, pdPage).use { content ->
                    content.setNonStrokingColor(255, 255, 255)
                    content.addRect(0f, 0f, layout.pageWidthPt, layout.pageHeightPt)
                    content.fill()

                    content.drawImage(
                        pdImage,
                        layout.drawX,
                        layout.drawY,
                        layout.drawWidth,
                        layout.drawHeight,
                    )

                    writeInvisibleOcrLayer(
                        content = content,
                        ocrResult = ocrResult,
                        layout = layout,
                        font = font,
                    )
                }
                onProgress(index + 1, pages.size)
            }

            coroutineContext.ensureActive()
            document.save(countingOut)
            countingOut.flush()
            return countingOut.bytesWritten
        } finally {
            runCatching { document.close() }
            runCatching { scratchDir.deleteRecursively() }
        }
    }

    private fun writeInvisibleOcrLayer(
        content: PDPageContentStream,
        ocrResult: PageOcrResult,
        layout: PdfPageLayout,
        font: PDType0Font,
    ) {
        val blocks: List<OcrTextBlock> = ocrResult.blocks.ifEmpty {
            if (ocrResult.lines.isEmpty()) emptyList() else listOf(OcrTextBlock(ocrResult.lines))
        }
        if (blocks.isEmpty()) return

        content.setRenderingMode(RenderingMode.NEITHER)
        for (block in blocks) {
            for (line in block.lines) {
                writeInvisibleLine(
                    content = content,
                    line = line,
                    imageWidthPx = ocrResult.imageWidthPx,
                    imageHeightPx = ocrResult.imageHeightPx,
                    layout = layout,
                    font = font,
                )
            }
        }
    }

    private fun writeInvisibleLine(
        content: PDPageContentStream,
        line: OcrTextLine,
        imageWidthPx: Int,
        imageHeightPx: Int,
        layout: PdfPageLayout,
        font: PDType0Font,
    ) {
        if (line.words.isEmpty()) {
            val safeText = sanitizeForFont(line.text, font)
            if (safeText.isEmpty()) return
            val placement = SearchablePdfTextMapper.mapLine(
                line = line,
                imageWidthPx = imageWidthPx,
                imageHeightPx = imageHeightPx,
                layout = layout,
            )
            val naturalWidthPt = font.getStringWidth(safeText) / 1000f * placement.fontSizePt
            val hScale = SearchablePdfTextMapper.computeHorizontalScalingPercent(
                targetWidthPt = placement.boxWidthPt,
                naturalWidthPt = naturalWidthPt,
            )
            content.beginText()
            content.setFont(font, placement.fontSizePt)
            content.setHorizontalScaling(hScale)
            content.setTextMatrix(PdfMatrix.getTranslateInstance(placement.xPt, placement.baselineYPt))
            content.showText(safeText)
            content.endText()
            return
        }

        val sanitizedWords = line.words.mapNotNull { word ->
            val safe = sanitizeForFont(word.text, font)
            if (safe.isEmpty()) null else word to safe
        }
        if (sanitizedWords.isEmpty()) return

        content.beginText()
        sanitizedWords.forEachIndexed { index, (word, safeWord) ->
            val placement = SearchablePdfTextMapper.mapWord(
                word = word,
                imageWidthPx = imageWidthPx,
                imageHeightPx = imageHeightPx,
                layout = layout,
            )
            val naturalWidthPt = font.getStringWidth(safeWord) / 1000f * placement.fontSizePt
            val hScale = SearchablePdfTextMapper.computeHorizontalScalingPercent(
                targetWidthPt = placement.boxWidthPt,
                naturalWidthPt = naturalWidthPt,
            )
            content.setFont(font, placement.fontSizePt)
            content.setHorizontalScaling(hScale)
            content.setTextMatrix(PdfMatrix.getTranslateInstance(placement.xPt, placement.baselineYPt))
            content.showText(safeWord)

            if (index < sanitizedWords.lastIndex) {
                content.setFont(font, (placement.fontSizePt * 0.5f).coerceAtLeast(1f))
                content.setHorizontalScaling(100f)
                content.setTextMatrix(
                    PdfMatrix.getTranslateInstance(
                        placement.xPt + placement.boxWidthPt,
                        placement.baselineYPt,
                    ),
                )
                content.showText(" ")
            }
        }
        content.endText()
    }

    private fun downscaleIfLargerThan(bitmap: Bitmap, maxLongEdge: Int): Bitmap {
        val longSide = max(bitmap.width, bitmap.height)
        if (longSide <= maxLongEdge) return bitmap
        val ratio = maxLongEdge.toFloat() / longSide.toFloat()
        val targetW = max(1, (bitmap.width * ratio).roundToInt())
        val targetH = max(1, (bitmap.height * ratio).roundToInt())
        return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
    }

    private data class PreparedPageBitmap(
        val bitmap: Bitmap,
        val effectiveDpi: Float?,
    )

    private fun prepareOrientedScaledBitmap(
        page: Page,
        maxLongEdge: Int,
    ): PreparedPageBitmap {
        val file = resolveSourceFile(page)
            ?: throw IOException("Missing image file for page ${page.id}")

        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
            throw IOException("Invalid image bounds for ${file.name}")
        }

        val sampleSize = computeInSampleSize(
            width = bounds.outWidth,
            height = bounds.outHeight,
            maxDimension = maxLongEdge,
        )
        val decoded = BitmapFactory.decodeFile(
            file.absolutePath,
            BitmapFactory.Options().apply { inSampleSize = sampleSize },
        ) ?: throw IOException("Failed to decode ${file.name}")

        var oriented: Bitmap? = null
        try {
            val rotationDegrees =
                ((readExifRotationDegrees(file) + page.rotation) % 360 + 360) % 360
            oriented = if (rotationDegrees != 0) {
                val matrix = Matrix().apply { postRotate(rotationDegrees.toFloat()) }
                Bitmap.createBitmap(
                    decoded,
                    0,
                    0,
                    decoded.width,
                    decoded.height,
                    matrix,
                    true,
                )
            } else {
                decoded
            }

            val longSide = max(oriented.width, oriented.height)
            val scaled = if (longSide > maxLongEdge) {
                val ratio = maxLongEdge.toFloat() / longSide.toFloat()
                val targetW = max(1, (oriented.width * ratio).roundToInt())
                val targetH = max(1, (oriented.height * ratio).roundToInt())
                Bitmap.createScaledBitmap(oriented, targetW, targetH, true)
            } else {
                oriented
            }

            if (scaled !== oriented && oriented !== decoded) {
                oriented.recycle()
            }
            if (scaled !== decoded && !decoded.isRecycled) {
                decoded.recycle()
            }
            val origLongEdge = max(bounds.outWidth, bounds.outHeight).toFloat()
            val scaledLongEdge = max(scaled.width, scaled.height).toFloat()
            val effectiveDpi = page.sourceDpi?.takeIf { it > 0f }?.let { dpi ->
                if (origLongEdge > 0f) dpi * (scaledLongEdge / origLongEdge) else dpi
            }
            return PreparedPageBitmap(bitmap = scaled, effectiveDpi = effectiveDpi)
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

    private fun compressBitmapToJpeg(
        bitmap: Bitmap,
        jpegQuality: Int,
        pageId: Long,
    ): ByteArray {
        val jpegOut = ByteArrayOutputStream()
        if (!bitmap.compress(Bitmap.CompressFormat.JPEG, jpegQuality, jpegOut)) {
            throw IOException("Failed to compress page $pageId as JPEG")
        }
        return jpegOut.toByteArray()
    }

    private fun sanitizeForFont(
        raw: String,
        font: PDType0Font,
    ): String {
        val singleLine = raw.replace('\r', ' ').replace('\n', ' ').trim()
        if (singleLine.isEmpty()) return ""
        return buildString(singleLine.length) {
            for (ch in singleLine) {
                val candidate = ch.toString()
                val encodable = try {
                    font.encode(candidate)
                    true
                } catch (_: Throwable) {
                    false
                }
                if (encodable) {
                    append(ch)
                } else {
                    append(' ')
                }
            }
        }.trim()
    }

    private fun resolveSourceFile(page: Page): File? {
        val processed = page.processedPath?.let(::File)?.takeIf { it.exists() }
        if (processed != null) return processed
        val cropped = page.croppedPath?.let(::File)?.takeIf { it.exists() }
        if (cropped != null) return cropped
        val original = File(page.originalPath)
        return if (original.exists()) original else null
    }

    private fun computeInSampleSize(
        width: Int,
        height: Int,
        maxDimension: Int,
    ): Int {
        var inSampleSize = 1
        while ((width / (inSampleSize * 2)) >= maxDimension ||
            (height / (inSampleSize * 2)) >= maxDimension
        ) {
            inSampleSize *= 2
        }
        return inSampleSize
    }

    private fun readExifRotationDegrees(file: File): Int = try {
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
        const val PRECISE_OCR_MIN_LONG_EDGE_PX = 2200
        const val EMBEDDED_UNICODE_FONT_ASSET =
            "com/tom_roush/pdfbox/resources/ttf/LiberationSans-Regular.ttf"
    }
}
