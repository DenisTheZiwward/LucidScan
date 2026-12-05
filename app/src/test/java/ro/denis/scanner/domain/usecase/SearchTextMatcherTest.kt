package ro.denis.scanner.domain.usecase

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTextMatcherTest {

    @Test
    fun `matches document name or aggregated OCR text ignoring diacritics and case`() {
        assertTrue(
            SearchTextMatcher.matches(
                query = "contract",
                documentName = "Contract chirie",
                aggregatedOcrText = null,
            ),
        )
        assertTrue(
            SearchTextMatcher.matches(
                query = "scoala",
                documentName = "Scan_2026",
                aggregatedOcrText = "Adeverință pentru Școală Gimnazială nr. 5",
            ),
        )
        assertTrue(
            SearchTextMatcher.matches(
                query = "țară",
                documentName = "Document",
                aggregatedOcrText = "ROMÂNIA TARA NOASTRĂ ȘI ÎNĂLȚIME",
            ),
        )
        assertFalse(
            SearchTextMatcher.matches(
                query = "factură",
                documentName = "Contract",
                aggregatedOcrText = "Acord de confidențialitate",
            ),
        )
    }

    @Test
    fun `empty query matches all documents`() {
        assertTrue(SearchTextMatcher.matches("   ", "Doc", null))
    }
}
