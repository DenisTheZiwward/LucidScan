package ro.denis.scanner.domain.usecase

import java.util.Calendar
import java.util.Locale

/** Formats default names and user-configured templates for newly scanned documents. */
object DocumentNameFormatter {
    const val DEFAULT_TEMPLATE = "Scan_yyyy-MM-dd_HHmm"
    const val DEFAULT_MERGED_TEMPLATE = "Merged_yyyy-MM-dd_HHmm"
    const val DEFAULT_IMPORTED_PDF_TEMPLATE = "PDF_yyyy-MM-dd_HHmm"

    val PRESET_TEMPLATES = listOf(
        "Scan_yyyy-MM-dd_HHmm",
        "Lucid_yyyy-MM-dd_HHmm",
        "Doc_yyyy-MM-dd",
    )

    private val ILLEGAL_CHARS = setOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')

    fun formatFromTemplate(
        template: String,
        timestampMillis: Long = System.currentTimeMillis(),
    ): String {
        val rawTemplate = template.trim().ifEmpty { DEFAULT_TEMPLATE }
        val cal = Calendar.getInstance().apply { timeInMillis = timestampMillis }
        val year = String.format(Locale.US, "%04d", cal.get(Calendar.YEAR))
        val month = String.format(Locale.US, "%02d", cal.get(Calendar.MONTH) + 1)
        val day = String.format(Locale.US, "%02d", cal.get(Calendar.DAY_OF_MONTH))
        val hour = String.format(Locale.US, "%02d", cal.get(Calendar.HOUR_OF_DAY))
        val minute = String.format(Locale.US, "%02d", cal.get(Calendar.MINUTE))
        val second = String.format(Locale.US, "%02d", cal.get(Calendar.SECOND))

        val formatted = rawTemplate
            .replace("yyyy", year)
            .replace("MM", month)
            .replace("dd", day)
            .replace("HH", hour)
            .replace("mm", minute)
            .replace("ss", second)

        val sanitized = buildString(formatted.length) {
            formatted.forEach { ch ->
                if (ch !in ILLEGAL_CHARS && ch.code >= 0x20) {
                    append(ch)
                } else {
                    append('_')
                }
            }
        }.trim()

        return if (sanitized.isEmpty() || sanitized == "." || sanitized == "..") {
            formatFromTemplate(DEFAULT_TEMPLATE, timestampMillis)
        } else {
            sanitized
        }
    }

    fun defaultScanName(timestampMillis: Long = System.currentTimeMillis()): String =
        formatFromTemplate(DEFAULT_TEMPLATE, timestampMillis)

    fun defaultMergedName(timestampMillis: Long = System.currentTimeMillis()): String =
        formatFromTemplate(DEFAULT_MERGED_TEMPLATE, timestampMillis)

    fun defaultImportedPdfName(timestampMillis: Long = System.currentTimeMillis()): String =
        formatFromTemplate(DEFAULT_IMPORTED_PDF_TEMPLATE, timestampMillis)
}
