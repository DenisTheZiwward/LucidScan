package ro.denis.scanner.processing.ocr

/**
 * Extracts dominant clockwise page rotation needed (`0`, `90`, `180`, or `270` degrees) from
 * hOCR markup produced by Tesseract `PSM_AUTO_OSD`.
 */
object HocrOrientationParser {
    private val lineTitleRegex = Regex("""class=['"]ocr_line['"][^>]*title=['"]([^'"]+)['"]""")
    private val textAngleRegex = Regex("""\btextangle\s+(90|180|270)\b""")

    fun detectClockwiseCorrectionDegrees(hocr: String?): Int {
        if (hocr.isNullOrBlank()) return 0
        val lineMatches = lineTitleRegex.findAll(hocr).toList()
        if (lineMatches.isEmpty()) {
            val fallback = textAngleRegex.findAll(hocr)
                .mapNotNull { it.groupValues.getOrNull(1)?.toIntOrNull() }
                .groupingBy { it }
                .eachCount()
            return fallback.maxByOrNull { it.value }?.key ?: 0
        }

        val counts = mutableMapOf(0 to 0, 90 to 0, 180 to 0, 270 to 0)
        for (match in lineMatches) {
            val title = match.groupValues[1]
            val angle = textAngleRegex.find(title)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
            counts[angle] = (counts[angle] ?: 0) + 1
        }
        val bestAngle = counts.maxByOrNull { it.value }?.key ?: 0
        val nonZeroCount = counts[bestAngle] ?: 0
        return if (bestAngle != 0 && nonZeroCount > (counts[0] ?: 0)) bestAngle else 0
    }
}
