package ro.denis.scanner.domain.model

import java.util.Locale

/** Metadata describing a downloadable Tesseract `tessdata_fast` traineddata pack. */
data class OcrLanguage(
    val code: String,
    val displayName: String,
    val approximateSizeBytes: Long,
    val isHelper: Boolean = false,
) {
    val fileName: String get() = "$code.traineddata"

    val downloadUrl: String
        get() = "https://github.com/tesseract-ocr/tessdata_fast/raw/main/$code.traineddata"
}

/** Curated catalog of offline Tesseract language packs downloadable on demand. */
object OcrLanguageCatalog {
    const val OSD_CODE = "osd"

    val all: List<OcrLanguage> = listOf(
        OcrLanguage("ron", "Română", 2_376_323L),
        OcrLanguage("eng", "English", 4_113_088L),
        OcrLanguage("hun", "Magyar", 5_296_273L),
        OcrLanguage("deu", "Deutsch", 1_525_436L),
        OcrLanguage("fra", "Français", 1_130_365L),
        OcrLanguage("ita", "Italiano", 2_701_314L),
        OcrLanguage("spa", "Español", 2_294_433L),
        OcrLanguage("por", "Português", 1_982_756L),
        OcrLanguage("pol", "Polski", 4_765_518L),
        OcrLanguage("bul", "Български", 1_675_212L),
        OcrLanguage("rus", "Русский", 3_861_738L),
        OcrLanguage("ukr", "Українська", 3_825_102L),
        OcrLanguage("tur", "Türkçe", 4_550_554L),
        OcrLanguage("ell", "Ελληνικά", 1_419_514L),
        OcrLanguage("osd", "Orientare și script", 10_562_727L, isHelper = true),
    )

    val recognitionLanguages: List<OcrLanguage> = all.filterNot { it.isHelper }

    val helperLanguages: List<OcrLanguage> = all.filter { it.isHelper }

    private val byCode: Map<String, OcrLanguage> = all.associateBy { it.code }

    fun findByCode(code: String): OcrLanguage? = byCode[code]

    fun formatSizeMb(bytes: Long): String {
        val megabytes = bytes.coerceAtLeast(0L).toDouble() / (1024.0 * 1024.0)
        return String.format(Locale.US, "%.1f MB", megabytes)
    }
}
