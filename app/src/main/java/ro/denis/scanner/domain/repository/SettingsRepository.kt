package ro.denis.scanner.domain.repository

import kotlinx.coroutines.flow.Flow
import ro.denis.scanner.domain.model.AppSettings
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.OcrEngine
import ro.denis.scanner.domain.model.PdfImportMode
import ro.denis.scanner.domain.model.PdfPageSize
import ro.denis.scanner.domain.model.PdfQuality

/** Persistence contract for offline app settings. */
interface SettingsRepository {
    val settings: Flow<AppSettings>

    suspend fun updateNameTemplate(template: String)

    suspend fun updateDefaultFilter(filter: FilterType)

    suspend fun updateDefaultQuality(quality: PdfQuality)

    suspend fun updateDefaultPageSize(pageSize: PdfPageSize)

    suspend fun updateOcrEngine(engine: OcrEngine)

    suspend fun updateSelectedOcrLanguages(languageCodes: List<String>)

    suspend fun updatePdfImportMode(mode: PdfImportMode)
}
