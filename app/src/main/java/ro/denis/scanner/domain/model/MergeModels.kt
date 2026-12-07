package ro.denis.scanner.domain.model

import androidx.compose.runtime.Immutable

/** Metadata representing one PDF source document participating in a merge session. */
@Immutable
data class MergePdfSource(
    val documentId: Long,
    val name: String,
    val pdfUri: String,
    val colorIndex: Int,
    val totalPages: Int,
)

/** Individual page tile shown in the Merge screen grid. */
@Immutable
data class MergePageItem(
    val id: String,
    val sourceDocumentId: Long,
    val sourceName: String,
    val sourceUri: String,
    val sourcePageIndex: Int,
    val colorIndex: Int,
    val rotationDegrees: Int = 0,
)

/** Page specification passed to [ro.denis.scanner.processing.pdf.PdfMerger]. */
data class PdfMergePageSpec(
    val sourceUri: String,
    val pageIndex: Int,
    val extraRotationDegrees: Int = 0,
)
