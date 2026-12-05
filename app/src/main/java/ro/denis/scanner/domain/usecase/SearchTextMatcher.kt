package ro.denis.scanner.domain.usecase

import java.text.Normalizer
import java.util.Locale

/**
 * Diacritic- and case-insensitive search matcher checking both document names and recognized
 * page OCR text.
 */
object SearchTextMatcher {
    private val COMBINING_MARKS_REGEX = Regex("\\p{Mn}+")

    fun normalize(text: String): String {
        val decomposed = Normalizer.normalize(text, Normalizer.Form.NFD)
        return COMBINING_MARKS_REGEX.replace(decomposed, "")
            .lowercase(Locale.ROOT)
    }

    fun matches(
        query: String,
        documentName: String,
        aggregatedOcrText: String?,
    ): Boolean {
        val needle = normalize(query.trim())
        if (needle.isEmpty()) return true
        if (normalize(documentName).contains(needle)) return true
        if (!aggregatedOcrText.isNullOrBlank() && normalize(aggregatedOcrText).contains(needle)) {
            return true
        }
        return false
    }
}
