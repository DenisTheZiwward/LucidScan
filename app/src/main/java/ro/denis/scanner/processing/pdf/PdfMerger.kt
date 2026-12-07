package ro.denis.scanner.processing.pdf

import ro.denis.scanner.domain.model.PdfMergePageSpec
import java.io.OutputStream

/** Composes a new PDF document from selected source PDF pages without rasterizing pages. */
interface PdfMerger {
    suspend fun mergePages(
        pages: List<PdfMergePageSpec>,
        outputStream: OutputStream,
        onProgress: (completedPages: Int, totalPages: Int) -> Unit = { _, _ -> },
    ): Long
}
