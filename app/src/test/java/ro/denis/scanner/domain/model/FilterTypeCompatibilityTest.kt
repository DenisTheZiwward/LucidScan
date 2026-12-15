package ro.denis.scanner.domain.model

import org.junit.Assert.assertEquals
import org.junit.Test

class FilterTypeCompatibilityTest {

    @Test
    fun `default filter for new scans is COLOR_ENHANCED`() {
        assertEquals(FilterType.COLOR_ENHANCED, AppSettings().defaultFilter)
    }

    @Test
    fun `fromName maps all 7 Stage 15 enum names`() {
        FilterType.entries.forEach { expected ->
            assertEquals(expected, FilterType.fromName(expected.name))
            assertEquals(expected, FilterType.fromName(" ${expected.name.lowercase()} "))
        }
    }

    @Test
    fun `fromName maps every legacy Stage 13 and Stage 5 alias losslessly`() {
        // Stage 13 legacy names
        assertEquals(FilterType.COLOR_ENHANCED, FilterType.fromName("LUCID"))
        assertEquals(FilterType.COLOR_ENHANCED, FilterType.fromName("CLAR"))
        assertEquals(FilterType.COLOR_ENHANCED, FilterType.fromName("LUMINA"))
        assertEquals(FilterType.CLEAN_DOCUMENT, FilterType.fromName("CURAT"))
        assertEquals(FilterType.BW_ENHANCED, FilterType.fromName("CERNEALA"))
        assertEquals(FilterType.GRAYSCALE_ENHANCED, FilterType.fromName("GRI"))

        // Stage 5 legacy names
        assertEquals(FilterType.COLOR_ENHANCED, FilterType.fromName("ENHANCED"))
        assertEquals(FilterType.COLOR_ENHANCED, FilterType.fromName("SHARP_COLOR"))
        assertEquals(FilterType.COLOR_ENHANCED, FilterType.fromName("NO_SHADOWS"))
        assertEquals(FilterType.BW_ENHANCED, FilterType.fromName("BLACK_AND_WHITE"))
        assertEquals(FilterType.BW_ENHANCED, FilterType.fromName("SHARP_BW"))
        assertEquals(FilterType.GRAYSCALE_ENHANCED, FilterType.fromName("GRAYSCALE"))

        // Fallback on unknown string
        assertEquals(FilterType.ORIGINAL, FilterType.fromName("NON_EXISTENT_FILTER"))
    }
}
