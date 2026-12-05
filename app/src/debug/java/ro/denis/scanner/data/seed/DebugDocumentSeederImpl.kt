package ro.denis.scanner.data.seed

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.domain.repository.DocumentRepository
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Debug-only seeder that inserts 3 realistic fake scanned documents on first launch.
 * Uses a SharedPreferences flag so deleting all 3 documents still shows the empty state.
 */
@Singleton
class DebugDocumentSeederImpl @Inject constructor(
    @ApplicationContext private val context: Context,
    private val repository: DocumentRepository,
    private val fileStore: DocumentFileStore,
) : DebugSeeder {

    private val mutex = Mutex()

    override suspend fun seedIfNeeded() = mutex.withLock {
        withContext(Dispatchers.IO) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            if (prefs.getBoolean(KEY_SEEDED, false)) return@withContext
            if (repository.countDocuments() > 0) {
                prefs.edit().putBoolean(KEY_SEEDED, true).apply()
                return@withContext
            }

            val now = System.currentTimeMillis()
            val specs = listOf(
                SeedSpec(
                    name = "Contract închiriere",
                    timestamp = now - TimeUnit.HOURS.toMillis(2),
                    pageCount = 5,
                    accentColor = Color.rgb(15, 76, 129),
                ),
                SeedSpec(
                    name = "Factură utilități Q4",
                    timestamp = now - TimeUnit.DAYS.toMillis(2),
                    pageCount = 2,
                    accentColor = Color.rgb(0, 140, 168),
                ),
                SeedSpec(
                    name = "Chitanță service auto",
                    timestamp = now - TimeUnit.DAYS.toMillis(5),
                    pageCount = 1,
                    accentColor = Color.rgb(91, 33, 182),
                ),
            )

            specs.forEach { spec ->
                val docId = repository.createDocument(name = spec.name, createdAt = spec.timestamp)
                repeat(spec.pageCount) { pageIndex ->
                    val file = fileStore.createOriginalPageFile(
                        docId = docId,
                        fileName = "seed_page_${pageIndex + 1}.jpg",
                    )
                    writeSyntheticDocumentPage(
                        targetFile = file,
                        title = spec.name,
                        pageNumber = pageIndex + 1,
                        totalPages = spec.pageCount,
                        accentColor = spec.accentColor,
                    )
                    repository.addPage(
                        documentId = docId,
                        originalPath = file.absolutePath,
                        position = pageIndex,
                        updatedAt = spec.timestamp,
                    )
                }
            }

            prefs.edit().putBoolean(KEY_SEEDED, true).apply()
        }
    }

    private fun writeSyntheticDocumentPage(
        targetFile: File,
        title: String,
        pageNumber: Int,
        totalPages: Int,
        accentColor: Int,
    ) {
        val width = 600
        val height = 800
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(bitmap)
            canvas.drawColor(Color.rgb(248, 250, 252))

            val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentColor }
            canvas.drawRoundRect(
                RectF(48f, 52f, width - 48f, 118f),
                14f,
                14f,
                headerPaint,
            )

            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                textSize = 24f
                isFakeBoldText = true
            }
            canvas.drawText(title, 70f, 94f, titlePaint)

            val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(203, 213, 225) }
            val strongLinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.rgb(100, 116, 139) }
            var y = 166f
            for (row in 0 until 14) {
                val paint = if (row % 5 == 0) strongLinePaint else linePaint
                val lineWidth = when {
                    row % 5 == 0 -> width * 0.56f
                    row % 3 == 2 -> width * 0.64f
                    else -> width * 0.80f
                }
                canvas.drawRoundRect(
                    RectF(48f, y, 48f + lineWidth, y + 14f),
                    7f,
                    7f,
                    paint,
                )
                y += if (row % 5 == 4) 44f else 32f
            }

            val stampPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = accentColor
                style = Paint.Style.STROKE
                strokeWidth = 3f
            }
            canvas.drawRoundRect(
                RectF(width - 210f, height - 138f, width - 56f, height - 70f),
                12f,
                12f,
                stampPaint,
            )

            val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(71, 85, 105)
                textSize = 20f
            }
            canvas.drawText("$pageNumber / $totalPages", 48f, height - 64f, footerPaint)

            FileOutputStream(targetFile).use { stream ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 90, stream)
            }
        } finally {
            bitmap.recycle()
        }
    }

    private data class SeedSpec(
        val name: String,
        val timestamp: Long,
        val pageCount: Int,
        val accentColor: Int,
    )

    private companion object {
        const val PREFS_NAME = "scanner_debug_prefs"
        const val KEY_SEEDED = "seeded_stage2_v1"
    }
}
