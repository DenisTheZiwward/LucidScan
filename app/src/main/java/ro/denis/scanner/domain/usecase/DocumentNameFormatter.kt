package ro.denis.scanner.domain.usecase

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Formats default names for newly scanned documents. */
object DocumentNameFormatter {
    private const val SCAN_NAME_PATTERN = "'Scan_'yyyy-MM-dd_HHmm"

    fun defaultScanName(timestampMillis: Long = System.currentTimeMillis()): String {
        val formatter = SimpleDateFormat(SCAN_NAME_PATTERN, Locale.US)
        return formatter.format(Date(timestampMillis))
    }
}
