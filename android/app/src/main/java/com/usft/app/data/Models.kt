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

/**
 * A bar Excel draws behind a cell's number (a data bar), and how much of the cell's width it
 * fills: 0 is the shortest bar the rule allows, 1 the longest.
 */
data class DataBar(val fraction: Float, val color: Long)

data class Sheet(
    val name: String,
    val rows: List<List<String>>,
    /** Linked cells, keyed by where they sit in the sheet. */
    val links: Map<CellKey, CellLink> = emptyMap(),
    /** Cells with a data bar, keyed by where they sit in the sheet. */
    val dataBars: Map<CellKey, DataBar> = emptyMap()
)

data class Workbook(val fileName: String, val sheets: List<Sheet>)

class SpreadsheetException(message: String) : Exception(message)
