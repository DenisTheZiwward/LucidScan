package ro.denis.scanner.ui.navigation

/** Navigation route constants for the application. */
object ScannerRoute {
    const val HOME = "home"
    const val SETTINGS = "settings"
    const val OCR_LANGUAGES = "ocr_languages"
    const val PAGE_EDITOR_ARG_ID = "documentId"
    const val PAGE_EDITOR = "editor/{$PAGE_EDITOR_ARG_ID}"
    const val CROP_ARG_DOC_ID = "documentId"
    const val CROP_ARG_PAGE_ID = "pageId"
    const val CROP = "crop/{$CROP_ARG_DOC_ID}/{$CROP_ARG_PAGE_ID}"
    const val REORDER_ARG_ID = "documentId"
    const val REORDER = "reorder/{$REORDER_ARG_ID}"
    const val MERGE_ARG_IDS = "documentIds"
    const val MERGE = "merge/{$MERGE_ARG_IDS}"
    const val PDF_VIEWER_ARG_ID = "documentId"
    const val PDF_VIEWER = "pdf_viewer/{$PDF_VIEWER_ARG_ID}"
    const val FILTERS_ARG_DOC_ID = "documentId"
    const val FILTERS_ARG_PAGE_INDEX = "pageIndex"
    const val FILTERS = "filters/{$FILTERS_ARG_DOC_ID}/{$FILTERS_ARG_PAGE_INDEX}"

    fun pageEditor(documentId: Long): String = "editor/$documentId"

    fun crop(documentId: Long, pageId: Long): String = "crop/$documentId/$pageId"

    fun reorder(documentId: Long): String = "reorder/$documentId"

    fun merge(documentIds: List<Long>): String = "merge/${documentIds.joinToString(",")}"

    fun pdfViewer(documentId: Long): String = "pdf_viewer/$documentId"

    fun filters(documentId: Long, pageIndex: Int): String = "filters/$documentId/$pageIndex"
}
