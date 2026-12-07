package ro.denis.scanner.processing.pdf

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ro.denis.scanner.data.storage.PdfUriHelper
import javax.inject.Inject
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Lazily renders small PDF page thumbnails using Android [PdfRenderer]. */
interface PdfPageThumbnailLoader {
    suspend fun getPageCount(pdfUri: String): Int

    suspend fun loadThumbnail(
        pdfUri: String,
        pageIndex: Int,
        targetWidthPx: Int = DEFAULT_THUMBNAIL_WIDTH_PX,
    ): Bitmap?

    fun release()

    companion object {
        const val DEFAULT_THUMBNAIL_WIDTH_PX = 280
    }
}

/**
 * Thread-safe, memory-bounded [PdfPageThumbnailLoader] backed by [PdfRenderer] and an
 * in-memory [LruCache]. Scoped per merge session and cleaned up via [release].
 */
class AndroidPdfPageThumbnailLoader @Inject constructor(
    @ApplicationContext private val context: Context,
) : PdfPageThumbnailLoader {

    private val handleMapLock = Any()
    private val openRenderers = LinkedHashMap<String, RendererEntry>(8, 0.75f, true)

    private val thumbnailCache = object : LruCache<String, Bitmap>(CACHE_SIZE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            max(1, value.byteCount / 1024)
    }

    override suspend fun getPageCount(pdfUri: String): Int = withContext(Dispatchers.IO) {
        val entry = getOrOpenRenderer(pdfUri) ?: return@withContext 0
        entry.mutex.withLock {
            entry.renderer.pageCount
        }
    }

    override suspend fun loadThumbnail(
        pdfUri: String,
        pageIndex: Int,
        targetWidthPx: Int,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val cacheKey = "$pdfUri#$pageIndex#$targetWidthPx"
        thumbnailCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        val entry = getOrOpenRenderer(pdfUri) ?: return@withContext null
        val rendered = entry.mutex.withLock {
            if (pageIndex !in 0 until entry.renderer.pageCount) {
                return@withLock null
            }
            entry.renderer.openPage(pageIndex).use { page ->
                val rawW = max(1, page.width)
                val rawH = max(1, page.height)
                val maxHeightPx = targetWidthPx * 2
                val widthScale = targetWidthPx.toFloat() / rawW.toFloat()
                val heightScale = maxHeightPx.toFloat() / rawH.toFloat()
                val scale = min(widthScale, heightScale)
                val outW = max(1, (rawW * scale).roundToInt())
                val outH = max(1, (rawH * scale).roundToInt())

                val bitmap = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap
            }
        } ?: return@withContext null

        thumbnailCache.put(cacheKey, rendered)
        rendered
    }

    override fun release() {
        val snapshot: List<RendererEntry>
        synchronized(handleMapLock) {
            snapshot = openRenderers.values.toList()
            openRenderers.clear()
        }
        snapshot.forEach { entry ->
            closeEntryQuietly(entry)
        }
        thumbnailCache.evictAll()
    }

    private suspend fun getOrOpenRenderer(pdfUri: String): RendererEntry? {
        synchronized(handleMapLock) {
            openRenderers[pdfUri]?.let { return it }
        }

        val pfd = runCatching {
            PdfUriHelper.openParcelFileDescriptor(context, pdfUri)
        }.getOrNull() ?: return null

        val renderer = try {
            PdfRenderer(pfd)
        } catch (_: Throwable) {
            runCatching { pfd.close() }
            return null
        }

        val newEntry = RendererEntry(pfd = pfd, renderer = renderer)
        val evicted = mutableListOf<RendererEntry>()
        val activeEntry = synchronized(handleMapLock) {
            openRenderers[pdfUri]?.also {
                closeEntryQuietly(newEntry)
            } ?: run {
                openRenderers[pdfUri] = newEntry
                while (openRenderers.size > MAX_OPEN_RENDERERS) {
                    val eldestKey = openRenderers.keys.firstOrNull() ?: break
                    if (eldestKey == pdfUri) break
                    openRenderers.remove(eldestKey)?.let { evicted += it }
                }
                newEntry
            }
        }
        evicted.forEach { old ->
            old.mutex.withLock {
                closeEntryQuietly(old)
            }
        }
        return activeEntry
    }

    private fun closeEntryQuietly(entry: RendererEntry) {
        runCatching { entry.renderer.close() }
        runCatching { entry.pfd.close() }
    }

    private class RendererEntry(
        val pfd: ParcelFileDescriptor,
        val renderer: PdfRenderer,
        val mutex: Mutex = Mutex(),
    )

    private companion object {
        const val MAX_OPEN_RENDERERS = 4
        const val CACHE_SIZE_KB = 16 * 1024
    }
}
