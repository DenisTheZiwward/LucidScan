package ro.denis.scanner.processing.pdf

/** Validation error states for exported PDF filenames. */
enum class FileNameValidationError {
    BLANK,
    ILLEGAL_CHARS,
    TOO_LONG,
}

/** Validates and normalizes user-supplied PDF base filenames before writing to storage. */
object PdfFileNameValidator {
    const val MAX_BASE_NAME_LENGTH = 120

    private val ILLEGAL_CHARS = setOf('\\', '/', ':', '*', '?', '"', '<', '>', '|')

    fun normalizeBaseName(raw: String): String {
        val trimmed = raw.trim()
        val withoutExtension = if (trimmed.endsWith(".pdf", ignoreCase = true)) {
            trimmed.dropLast(4).trim()
        } else {
            trimmed
        }
        return withoutExtension
    }

    fun validate(raw: String): FileNameValidationError? {
        val base = normalizeBaseName(raw)
        if (base.isEmpty()) return FileNameValidationError.BLANK
        if (base == "." || base == "..") return FileNameValidationError.ILLEGAL_CHARS
        if (base.any { ch -> ch in ILLEGAL_CHARS || ch.code < 0x20 }) {
            return FileNameValidationError.ILLEGAL_CHARS
        }
        if (base.length > MAX_BASE_NAME_LENGTH) return FileNameValidationError.TOO_LONG
        return null
    }

    fun toPdfFileName(raw: String): String = "${normalizeBaseName(raw)}.pdf"
}
