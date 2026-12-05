package ro.denis.scanner.ui.navigation

/** Navigation route constants for the application. */
object ScannerRoute {
    const val HOME = "home"
    const val COMPONENT_GALLERY = "component_gallery"
    const val PAGE_EDITOR_ARG_ID = "documentId"
    const val PAGE_EDITOR = "editor/{$PAGE_EDITOR_ARG_ID}"
    const val REORDER_ARG_ID = "documentId"
    const val REORDER = "reorder/{$REORDER_ARG_ID}"
    const val EXPORT_ARG_ID = "documentId"
    const val EXPORT = "export/{$EXPORT_ARG_ID}"

    fun pageEditor(documentId: Long): String = "editor/$documentId"

    fun reorder(documentId: Long): String = "reorder/$documentId"

    fun export(documentId: Long): String = "export/$documentId"
}
