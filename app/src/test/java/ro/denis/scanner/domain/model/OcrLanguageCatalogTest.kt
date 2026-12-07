package ro.denis.scanner.domain.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OcrLanguageCatalogTest {

    @Test
    fun `catalog contains all 14 recognition languages plus osd helper with valid tessdata_fast URLs`() {
        val expectedCodes = setOf(
            "ron", "eng", "hun", "deu", "fra", "ita", "spa",
            "por", "pol", "bul", "rus", "ukr", "tur", "ell", "osd",
        )
        assertEquals(15, OcrLanguageCatalog.all.size)
        assertEquals(expectedCodes, OcrLanguageCatalog.all.map { it.code }.toSet())
        assertEquals(14, OcrLanguageCatalog.recognitionLanguages.size)
        assertEquals(1, OcrLanguageCatalog.helperLanguages.size)
        assertEquals("osd", OcrLanguageCatalog.helperLanguages.single().code)
        assertTrue(OcrLanguageCatalog.findByCode("osd")!!.isHelper)
        assertFalse(OcrLanguageCatalog.findByCode("ron")!!.isHelper)

        OcrLanguageCatalog.all.forEach { language ->
            assertEquals(
                "https://github.com/tesseract-ocr/tessdata_fast/raw/main/${language.code}.traineddata",
                language.downloadUrl,
            )
            assertTrue(language.approximateSizeBytes > 500_000L)
        }
    }
}
