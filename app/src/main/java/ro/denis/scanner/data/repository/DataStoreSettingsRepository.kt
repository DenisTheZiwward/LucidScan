package ro.denis.scanner.data.repository

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ro.denis.scanner.domain.model.AppSettings
import ro.denis.scanner.domain.model.FilterType
import ro.denis.scanner.domain.model.OcrEngine
import ro.denis.scanner.domain.model.OcrLanguageCatalog
import ro.denis.scanner.domain.model.PdfImportMode
import ro.denis.scanner.domain.model.PdfPageSize
import ro.denis.scanner.domain.model.PdfQuality
import ro.denis.scanner.domain.repository.SettingsRepository
import ro.denis.scanner.domain.usecase.DocumentNameFormatter
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "lucid_scan_settings",
)

/** Jetpack DataStore implementation of [SettingsRepository]. */
@Singleton
class DataStoreSettingsRepository @Inject constructor(
    @ApplicationContext private val context: Context,
) : SettingsRepository {

    override val settings: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            nameTemplate = prefs[KEY_NAME_TEMPLATE] ?: DocumentNameFormatter.DEFAULT_TEMPLATE,
            defaultFilter = parseFilterOrDefault(prefs[KEY_DEFAULT_FILTER]),
            defaultQuality = parseEnumOrDefault(
                prefs[KEY_DEFAULT_QUALITY],
                PdfQuality.MEDIUM,
            ),
            defaultPageSize = parsePageSizeOrDefault(prefs[KEY_DEFAULT_PAGE_SIZE]),
            ocrEngine = parseEnumOrDefault(prefs[KEY_OCR_ENGINE], OcrEngine.RAPID),
            selectedOcrLanguages = parseOcrLanguages(prefs[KEY_OCR_LANGUAGES]),
            pdfImportMode = parseEnumOrDefault(prefs[KEY_PDF_IMPORT_MODE], PdfImportMode.ASK),
        )
    }

    private fun parsePageSizeOrDefault(raw: String?): PdfPageSize = when (raw) {
        null, "" -> PdfPageSize.ORIGINAL
        "AUTO" -> PdfPageSize.ORIGINAL
        else -> parseEnumOrDefault(raw, PdfPageSize.ORIGINAL)
    }

    override suspend fun updateNameTemplate(template: String) {
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_NAME_TEMPLATE] = template
        }
    }

    override suspend fun updateDefaultFilter(filter: FilterType) {
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_DEFAULT_FILTER] = filter.name
        }
    }

    override suspend fun updateDefaultQuality(quality: PdfQuality) {
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_DEFAULT_QUALITY] = quality.name
        }
    }

    override suspend fun updateDefaultPageSize(pageSize: PdfPageSize) {
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_DEFAULT_PAGE_SIZE] = pageSize.name
        }
    }

    override suspend fun updateOcrEngine(engine: OcrEngine) {
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_OCR_ENGINE] = engine.name
        }
    }

    override suspend fun updateSelectedOcrLanguages(languageCodes: List<String>) {
        val sanitized = sanitizeLanguageCodes(languageCodes)
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_OCR_LANGUAGES] = sanitized.joinToString("+")
        }
    }

    override suspend fun updatePdfImportMode(mode: PdfImportMode) {
        context.settingsDataStore.edit { prefs ->
            prefs[KEY_PDF_IMPORT_MODE] = mode.name
        }
    }

    private fun parseOcrLanguages(raw: String?): List<String> {
        if (raw.isNullOrBlank()) return emptyList()
        return sanitizeLanguageCodes(raw.split('+'))
    }

    private fun sanitizeLanguageCodes(codes: List<String>): List<String> {
        val validRecognitionCodes = OcrLanguageCatalog.recognitionLanguages.map { it.code }.toSet()
        val chosen = codes.map { it.trim() }.filter { it in validRecognitionCodes }.toSet()
        return OcrLanguageCatalog.recognitionLanguages
            .map { it.code }
            .filter { it in chosen }
    }

    private fun parseFilterOrDefault(raw: String?): FilterType {
        if (raw.isNullOrBlank()) return FilterType.COLOR_ENHANCED
        return FilterType.fromName(raw)
    }

    private inline fun <reified T : Enum<T>> parseEnumOrDefault(
        raw: String?,
        fallback: T,
    ): T {
        if (raw.isNullOrBlank()) return fallback
        return enumValues<T>().firstOrNull { it.name == raw } ?: fallback
    }

    private companion object {
        val KEY_NAME_TEMPLATE = stringPreferencesKey("name_template")
        val KEY_DEFAULT_FILTER = stringPreferencesKey("default_filter")
        val KEY_DEFAULT_QUALITY = stringPreferencesKey("default_quality")
        val KEY_DEFAULT_PAGE_SIZE = stringPreferencesKey("default_page_size")
        val KEY_OCR_ENGINE = stringPreferencesKey("ocr_engine")
        val KEY_OCR_LANGUAGES = stringPreferencesKey("ocr_languages")
        val KEY_PDF_IMPORT_MODE = stringPreferencesKey("pdf_import_mode")
    }
}
