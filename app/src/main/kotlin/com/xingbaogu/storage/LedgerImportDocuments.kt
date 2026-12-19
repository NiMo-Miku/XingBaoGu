package com.xingbaogu.storage

/** SAF providers may report spreadsheets with a generic binary MIME type. */
internal object LedgerImportDocuments {
    fun mimeTypes() = arrayOf(
        "text/*", "application/csv", "text/comma-separated-values",
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/octet-stream",
    )
}
