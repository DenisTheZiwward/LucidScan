package ro.denis.scanner.domain.usecase

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

class DocumentNameFormatterTest {

    @Test
    fun `defaultScanName matches Scan_yyyy-MM-dd_HHmm template`() {
        val defaultZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        try {
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                set(2026, Calendar.DECEMBER, 5, 9, 7, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val formatted = DocumentNameFormatter.defaultScanName(cal.timeInMillis)
            assertEquals("Scan_2026-12-05_0907", formatted)
            assertTrue(formatted.matches(Regex("""^Scan_\d{4}-\d{2}-\d{2}_\d{4}$""")))
        } finally {
            TimeZone.setDefault(defaultZone)
        }
    }

    @Test
    fun `formatFromTemplate replaces tokens, sanitizes illegal chars, and handles blank`() {
        val defaultZone = TimeZone.getDefault()
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
        try {
            val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
                set(2026, Calendar.MARCH, 14, 15, 9, 26)
                set(Calendar.MILLISECOND, 0)
            }
            assertEquals(
                "Lucid_2026-03-14_1509",
                DocumentNameFormatter.formatFromTemplate("Lucid_yyyy-MM-dd_HHmm", cal.timeInMillis),
            )
            assertEquals(
                "Facturi_2026_03",
                DocumentNameFormatter.formatFromTemplate("Facturi/yyyy:MM", cal.timeInMillis),
            )
            assertEquals(
                "Scan_2026-03-14_1509",
                DocumentNameFormatter.formatFromTemplate("   ", cal.timeInMillis),
            )
        } finally {
            TimeZone.setDefault(defaultZone)
        }
    }
}
