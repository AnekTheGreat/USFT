package com.usft.app.data

/** Where a cell sits in its sheet: row 0, column 0 is A1. */
data class CellKey(val row: Int, val column: Int)

/** What a linked cell opens. */
sealed class CellLink {

    /** Another tab of this workbook, at the row the workbook names (when it names one). */
    data class SheetLink(
        val sheet: String,
        val row: Int? = null,
        val column: Int? = null
    ) : CellLink()

    /** A web address, which opens outside the app. */
    data class UrlLink(val url: String) : CellLink()
}

data class Sheet(
    val name: String,
    val rows: List<List<String>>,
    /** Linked cells, keyed by where they sit in the sheet. */
    val links: Map<CellKey, CellLink> = emptyMap()
)

data class Workbook(val fileName: String, val sheets: List<Sheet>)

class SpreadsheetException(message: String) : Exception(message)
