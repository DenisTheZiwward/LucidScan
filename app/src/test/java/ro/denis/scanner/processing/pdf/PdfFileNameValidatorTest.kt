package ro.denis.scanner.processing.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PdfFileNameValidatorTest {

    @Test
    fun `valid document names normalize and pass validation`() {
        assertNull(PdfFileNameValidator.validate("Contract chirie 2026"))
        assertNull(PdfFileNameValidator.validate("  Raport.pdf  "))
        assertEquals("Raport.pdf", PdfFileNameValidator.toPdfFileName("  Raport.pdf  "))
        assertEquals("Factură_01.pdf", PdfFileNameValidator.toPdfFileName("Factură_01"))
    }

    @Test
    fun `blank names return BLANK error`() {
        assertEquals(FileNameValidationError.BLANK, PdfFileNameValidator.validate(""))
        assertEquals(FileNameValidationError.BLANK, PdfFileNameValidator.validate("   "))
        assertEquals(FileNameValidationError.BLANK, PdfFileNameValidator.validate(".pdf"))
    }

    @Test
    fun `illegal filename characters and dot segments return ILLEGAL_CHARS`() {
        val illegalSamples = listOf(
            "doc/1",
            "doc\\1",
            "doc:1",
            "doc*1",
            "doc?1",
            "doc\"1",
            "doc<1",
            "doc>1",
            "doc|1",
            ".",
            "..",
            "bad\u0000name",
        )
        illegalSamples.forEach { sample ->
            assertEquals(
                "Expected ILLEGAL_CHARS for '$sample'",
                FileNameValidationError.ILLEGAL_CHARS,
                PdfFileNameValidator.validate(sample),
            )
        }
    }

    @Test
    fun `overlong filename returns TOO_LONG error`() {
        val okName = "a".repeat(PdfFileNameValidator.MAX_BASE_NAME_LENGTH)
        val tooLongName = "a".repeat(PdfFileNameValidator.MAX_BASE_NAME_LENGTH + 1)

        assertNull(PdfFileNameValidator.validate(okName))
        assertEquals(FileNameValidationError.TOO_LONG, PdfFileNameValidator.validate(tooLongName))
    }
}
