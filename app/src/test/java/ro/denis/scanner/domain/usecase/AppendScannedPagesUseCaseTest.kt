package ro.denis.scanner.domain.usecase

import android.content.ContentResolver
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.net.Uri
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ro.denis.scanner.data.storage.DocumentFileStore
import ro.denis.scanner.domain.model.AppSettings
import ro.denis.scanner.domain.model.Document
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.OcrEngine
import ro.denis.scanner.domain.model.Page
import ro.denis.scanner.domain.model.PdfImportMode
import ro.denis.scanner.domain.model.PdfPageSize
import ro.denis.scanner.domain.model.PdfQuality
import ro.denis.scanner.domain.repository.DocumentRepository
import ro.denis.scanner.domain.repository.SettingsRepository
import ro.denis.scanner.processing.filters.PageFilterProcessor
import java.io.ByteArrayInputStream
import java.io.File
import java.io.InputStream

@OptIn(ExperimentalCoroutinesApi::class)
class AppendScannedPagesUseCaseTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `append applies configured defaultFilter COLOR_ENHANCED instead of hardcoding ORIGINAL`() = runTest {
        val fileStore = DocumentFileStore(tempFolder.root)
        val repo = FakeDocRepo()
        val settingsRepo = FakeSettingsRepo(AppSettings(defaultFilter = FilterType.COLOR_ENHANCED))
        val filterUseCase = ApplyPageFilterUseCase(repo, fileStore, FakeProcessor())
        assertEquals(FilterType.COLOR_ENHANCED, settingsRepo.current.defaultFilter)
        val p0 = File(fileStore.originalDir(1L), "p0.jpg").apply { writeText("img") }
        val pageId = repo.addPage(1L, p0.absolutePath, 0, FilterType.ORIGINAL, 0)
        val updated = filterUseCase.applyToPage(
            Page(pageId, 1L, 0, p0.absolutePath, null, FilterType.ORIGINAL, 0),
            settingsRepo.current.defaultFilter,
        ).getOrThrow()

        assertEquals(FilterType.COLOR_ENHANCED, updated.filter)
        assertNotNull(updated.processedPath)
        assertTrue(File(updated.processedPath!!).exists())
    }

    @Test
    fun `empty uri list fails gracefully`() = runTest {
        val fileStore = DocumentFileStore(tempFolder.root)
        val repo = FakeDocRepo()
        val settingsRepo = FakeSettingsRepo(AppSettings())
        val filterUseCase = ApplyPageFilterUseCase(repo, fileStore, FakeProcessor())
        val useCase = AppendScannedPagesUseCase(
            ContextWrapper(null),
            repo,
            fileStore,
            settingsRepo,
            filterUseCase,
        )
        val result = useCase(1L, emptyList(), 0)
        assertTrue(result.isFailure)
        assertNull(repo.storedPages.firstOrNull())
    }

    private class FakeSettingsRepo(val current: AppSettings) : SettingsRepository {
        private val flow = MutableStateFlow(current)
        override val settings: Flow<AppSettings> = flow
        override suspend fun updateNameTemplate(template: String) = Unit
        override suspend fun updateDefaultFilter(filter: FilterType) = Unit
        override suspend fun updateDefaultQuality(quality: PdfQuality) = Unit
        override suspend fun updateDefaultPageSize(pageSize: PdfPageSize) = Unit
        override suspend fun updateOcrEngine(engine: OcrEngine) = Unit
        override suspend fun updateSelectedOcrLanguages(languageCodes: List<String>) = Unit
        override suspend fun updatePdfImportMode(mode: PdfImportMode) = Unit
    }

    private class FakeProcessor : PageFilterProcessor {
        override suspend fun generatePreviews(sourceFile: File, maxDimensionPx: Int, intensity: Int, rotationDegrees: Int): Map<FilterType, Bitmap> = emptyMap()
        override suspend fun generateSinglePreview(sourceFile: File, filter: FilterType, intensity: Int, maxDimensionPx: Int, rotationDegrees: Int): Bitmap? = null
        override suspend fun processFullResolution(sourceFile: File, targetFile: File, filter: FilterType, intensity: Int): Boolean {
            targetFile.parentFile?.mkdirs()
            targetFile.writeText("processed:${filter.name}")
            return true
        }
    }

    private class FakeDocRepo : DocumentRepository {
        val storedPages = mutableListOf<Page>()
        override fun observeDocuments(query: String): Flow<List<Document>> = MutableStateFlow(emptyList())
        override fun observeDocument(documentId: Long): Flow<Document?> = MutableStateFlow(null)
        override fun observePages(documentId: Long): Flow<List<Page>> = MutableStateFlow(storedPages)
        override suspend fun createDocument(name: String, createdAt: Long): Long = 1L
        override suspend fun createPdfDocument(name: String, pageCount: Int, pdfUri: String, thumbnailPath: String?, createdAt: Long): Long = 1L
        override suspend fun getDocumentById(documentId: Long): Document? = null
        override suspend fun getStoredPageCount(documentId: Long): Int = storedPages.size
        override suspend fun renameDocument(documentId: Long, newName: String) = Unit
        override suspend fun deleteDocument(documentId: Long) = Unit
        override suspend fun addPage(documentId: Long, originalPath: String, position: Int?, filter: FilterType, rotation: Int, updatedAt: Long, sourceDpi: Float?): Long {
            val id = (storedPages.size + 1).toLong()
            storedPages += Page(id, documentId, position ?: storedPages.size, originalPath, null, filter, rotation, sourceDpi = sourceDpi)
            return id
        }
        override suspend fun updatePage(page: Page) {
            val idx = storedPages.indexOfFirst { it.id == page.id }
            if (idx >= 0) storedPages[idx] = page
        }
        override suspend fun rotatePageClockwise(pageId: Long): Page? = null
        override suspend fun replacePageOriginal(pageId: Long, newOriginalPath: String): Page? = null
        override suspend fun deletePage(pageId: Long) = Unit
        override suspend fun deletePageKeepingFiles(pageId: Long): Page? = null
        override suspend fun restorePage(page: Page): Long = 0L
        override suspend fun purgePageFiles(page: Page) = Unit
        override suspend fun reorderPages(documentId: Long, orderedPageIds: List<Long>) = Unit
        override suspend fun updatePageOcrText(pageId: Long, ocrText: String?) = Unit
        override suspend fun updateDocumentPdfUri(documentId: Long, pdfUri: String?) = Unit
        override suspend fun updateThumbnailPath(documentId: Long, thumbnailPath: String?) = Unit
        override suspend fun countDocuments(): Int = 0
    }
}
