package com.usft.app.data

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlin.math.abs

/**
 * Reads spreadsheets without any third-party library.
 *
 * xlsx/xlsm are zip containers of XML, so they are parsed with ZipFile + XmlPullParser.
 * ods is the same idea with a single content.xml. csv/tsv are parsed as delimited text.
 */
object SpreadsheetReader {

    // Big enough for real sheets, small enough that a runaway file can't exhaust memory.
    private const val MAX_ROWS = 20_000
    private const val MAX_COLS = 256
    private const val MAX_CHARS = 20_000
    private const val MAX_SHEETS = 100
    private val DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    fun read(file: File, fileName: String): Workbook {
        val name = fileName.lowercase()
        val workbook = when {
            name.endsWith(".csv") -> readDelimited(file, fileName, ',')
            name.endsWith(".tsv") || name.endsWith(".tab") -> readDelimited(file, fileName, '\t')
            name.endsWith(".xlsx") || name.endsWith(".xlsm") -> readXlsx(file, fileName)
            name.endsWith(".ods") -> readOds(file, fileName)
            name.endsWith(".xls") -> throw SpreadsheetException(
                "Old Excel (.xls) files can't be read here yet. Open it in Excel and save it as .xlsx."
            )
            else -> throw SpreadsheetException("That file type isn't supported.")
        }
        if (workbook.sheets.isEmpty()) throw SpreadsheetException("This file has no sheets.")
        return workbook
    }

    // ---- xlsx / xlsm ----

    private fun readXlsx(file: File, fileName: String): Workbook = ZipFile(file).use { zip ->
        val shared = readSharedStrings(zip)
        val dateStyles = readDateStyles(zip)
        val rels = readRelationships(zip)

        val sheetRefs = ArrayList<Pair<String, String>>()
        entry(zip, "xl/workbook.xml")?.let { entry ->
            parse(zip, entry) { parser ->
                while (true) {
                    val event = parser.next()
                    if (event == XmlPullParser.END_DOCUMENT) break
                    if (event == XmlPullParser.START_TAG && parser.name == "sheet") {
                        val sheetName = parser.getAttributeValue(null, "name") ?: "Sheet"
                        val relId = parser.getAttributeValue(null, "r:id")
                            ?: parser.getAttributeValue(null, "id")
                        val target = rels[relId] ?: "xl/worksheets/sheet${sheetRefs.size + 1}.xml"
                        sheetRefs.add(sheetName to target)
                    }
                }
            }
        }

        val sheets = ArrayList<Sheet>()
        for ((sheetName, target) in sheetRefs.take(MAX_SHEETS)) {
            val sheetEntry = entry(zip, target) ?: continue
            sheets.add(Sheet(sheetName, readWorksheet(zip, sheetEntry, shared, dateStyles)))
        }
        Workbook(fileName, sheets)
    }

    private fun readWorksheet(
        zip: ZipFile,
        sheetEntry: ZipEntry,
        shared: List<String>,
        dateStyles: Set<Int>
    ): List<List<String>> {
        val rows = ArrayList<List<String>>()
        parse(zip, sheetEntry) { parser ->
            var row = ArrayList<String>()
            var column = 0
            var type: String? = null
            var style = 0
            var value: String? = null
            var inValue = false
            var inInlineString = false
            var inline = StringBuilder()

            while (rows.size < MAX_ROWS) {
                val event = parser.next()
                if (event == XmlPullParser.END_DOCUMENT) break
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "row" -> {
                            row = ArrayList()
                            column = 0
                        }
                        "c" -> {
                            parser.getAttributeValue(null, "r")?.let { column = columnIndex(it) }
                            type = parser.getAttributeValue(null, "t")
                            style = parser.getAttributeValue(null, "s")?.toIntOrNull() ?: 0
                            value = null
                            inline = StringBuilder()
                        }
                        "v" -> inValue = true
                        "is" -> inInlineString = true
                    }
                    XmlPullParser.TEXT -> {
                        if (inValue) value = (value ?: "") + parser.text
                        if (inInlineString) inline.append(parser.text)
                    }
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "v" -> inValue = false
                        "is" -> inInlineString = false
                        "c" -> {
                            if (column < MAX_COLS) {
                                val text = cellText(type, value, inline.toString(), style, shared, dateStyles)
                                while (row.size < column) row.add("")
                                if (row.size == column) row.add(text.take(MAX_CHARS)) else row[column] = text.take(MAX_CHARS)
                            }
                            column++
                        }
                        "row" -> {
                            val trimmed = trimRow(row)
                            if (trimmed.isNotEmpty()) rows.add(trimmed)
                        }
                    }
                }
            }
        }
        return rows
    }

    private fun cellText(
        type: String?,
        raw: String?,
        inline: String,
        style: Int,
        shared: List<String>,
        dateStyles: Set<Int>
    ): String {
        if (inline.isNotEmpty()) return inline
        val text = raw ?: return ""
        return when (type) {
            "s" -> text.trim().toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
            "b" -> if (text.trim() == "1") "TRUE" else "FALSE"
            "e", "str", "inlineStr" -> text
            else -> formatNumber(text, style, dateStyles)
        }
    }

    private fun formatNumber(raw: String, style: Int, dateStyles: Set<Int>): String {
        val number = raw.trim().toDoubleOrNull() ?: return raw
        if (style in dateStyles) return excelDate(number)
        if (number == 0.0) return "0"
        if (abs(number) < 9e15 && number == Math.floor(number)) return number.toLong().toString()
        return BigDecimal(number).round(MathContext(10)).stripTrailingZeros().toPlainString()
    }

    private fun excelDate(serial: Double): String {
        if (serial <= 0.0) return "0"
        val base = LocalDateTime.of(1899, 12, 30, 0, 0)
        val seconds = Math.round(serial * 86400.0)
        val moment = base.plusSeconds(seconds)
        return if (seconds % 86400L == 0L) moment.toLocalDate().toString() else moment.format(DATE_TIME)
    }

    private fun readSharedStrings(zip: ZipFile): List<String> {
        val strings = ArrayList<String>()
        val sharedEntry = entry(zip, "xl/sharedStrings.xml") ?: return strings
        parse(zip, sharedEntry) { parser ->
            var inItem = false
            val text = StringBuilder()
            while (true) {
                val event = parser.next()
                if (event == XmlPullParser.END_DOCUMENT) break
                when (event) {
                    XmlPullParser.START_TAG -> if (parser.name == "si") {
                        inItem = true
                        text.setLength(0)
                    }
                    XmlPullParser.TEXT -> if (inItem) text.append(parser.text)
                    XmlPullParser.END_TAG -> if (parser.name == "si") {
                        inItem = false
                        strings.add(text.toString())
                    }
                }
            }
        }
        return strings
    }

    private fun readDateStyles(zip: ZipFile): Set<Int> {
        val stylesEntry = entry(zip, "xl/styles.xml") ?: return emptySet()
        val customFormats = HashMap<Int, String>()
        val cellFormats = ArrayList<Int>()
        parse(zip, stylesEntry) { parser ->
            var inCellXfs = false
            while (true) {
                val event = parser.next()
                if (event == XmlPullParser.END_DOCUMENT) break
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "numFmt" -> parser.getAttributeValue(null, "numFmtId")?.toIntOrNull()?.let { id ->
                            customFormats[id] = parser.getAttributeValue(null, "formatCode") ?: ""
                        }
                        "cellXfs" -> inCellXfs = true
                        "xf" -> if (inCellXfs) {
                            cellFormats.add(parser.getAttributeValue(null, "numFmtId")?.toIntOrNull() ?: 0)
                        }
                    }
                    XmlPullParser.END_TAG -> if (parser.name == "cellXfs") inCellXfs = false
                }
            }
        }
        val dates = HashSet<Int>()
        cellFormats.forEachIndexed { index, formatId ->
            if (isDateStyle(formatId, customFormats[formatId])) dates.add(index)
        }
        return dates
    }

    private fun isDateStyle(formatId: Int, code: String?): Boolean {
        if (formatId in 14..22 || formatId in 45..47) return true
        if (code.isNullOrBlank()) return false
        val cleaned = code
            .replace(Regex("\"[^\"]*\""), "")
            .replace(Regex("\\[[^\\]]*]"), "")
        return cleaned.any { it == 'y' || it == 'Y' || it == 'd' || it == 'D' || it == 'h' || it == 'H' || it == 's' }
    }

    private fun readRelationships(zip: ZipFile): Map<String, String> {
        val relsEntry = entry(zip, "xl/_rels/workbook.xml.rels") ?: return emptyMap()
        val map = HashMap<String, String>()
        parse(zip, relsEntry) { parser ->
            while (true) {
                val event = parser.next()
                if (event == XmlPullParser.END_DOCUMENT) break
                if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                    val id = parser.getAttributeValue(null, "Id")
                    val target = parser.getAttributeValue(null, "Target")
                    if (id != null && target != null) map[id] = normalizeTarget(target)
                }
            }
        }
        return map
    }

    private fun normalizeTarget(target: String): String = when {
        target.startsWith("/") -> target.substring(1)
        target.startsWith("xl/") -> target
        else -> "xl/$target"
    }

    private fun columnIndex(reference: String): Int {
        var index = 0
        for (char in reference) {
            if (char !in 'A'..'Z') break
            index = index * 26 + (char - 'A' + 1)
        }
        return (index - 1).coerceAtLeast(0)
    }

    // ---- ods ----

    private fun readOds(file: File, fileName: String): Workbook = ZipFile(file).use { zip ->
        val contentEntry = entry(zip, "content.xml")
            ?: throw SpreadsheetException("This .ods file looks damaged.")
        val sheets = ArrayList<Sheet>()
        parse(zip, contentEntry) { parser ->
            var sheetName: String? = null
            var sheetRows: ArrayList<List<String>>? = null
            var row: ArrayList<String>? = null
            var cellText = StringBuilder()
            var inCell = false
            var columnsLeft = 1
            var rowsLeft = 1

            while (sheets.size < MAX_SHEETS) {
                val event = parser.next()
                if (event == XmlPullParser.END_DOCUMENT) break
                when (event) {
                    XmlPullParser.START_TAG -> when {
                        parser.name == "table:table" -> {
                            sheetName = parser.getAttributeValue(null, "table:name") ?: "Sheet"
                            sheetRows = ArrayList()
                        }
                        parser.name == "table:table-row" -> {
                            row = ArrayList()
                            rowsLeft = repeatCount(parser, "table:number-rows-repeated")
                        }
                        parser.name == "table:table-cell" || parser.name == "table:covered-table-cell" -> {
                            inCell = true
                            cellText = StringBuilder()
                            columnsLeft = repeatCount(parser, "table:number-columns-repeated")
                        }
                        inCell && parser.name == "text:p" && cellText.isNotEmpty() -> cellText.append('\n')
                        inCell && parser.name == "text:s" -> cellText.append(' ')
                    }
                    XmlPullParser.TEXT -> if (inCell) cellText.append(parser.text)
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "table:table-cell", "table:covered-table-cell" -> {
                            inCell = false
                            val value = cellText.toString().trim().take(MAX_CHARS)
                            val currentRow = row
                            if (currentRow != null) {
                                repeat(columnsLeft.coerceIn(1, MAX_COLS)) {
                                    if (currentRow.size < MAX_COLS) currentRow.add(value)
                                }
                            }
                        }
                        "table:table-row" -> {
                            val currentRow = row
                            val currentRows = sheetRows
                            if (currentRow != null && currentRows != null && currentRow.any { it.isNotBlank() }) {
                                repeat(rowsLeft.coerceIn(1, 3)) {
                                    if (currentRows.size < MAX_ROWS) currentRows.add(trimRow(currentRow))
                                }
                            }
                            row = null
                        }
                        "table:table" -> {
                            val currentRows = sheetRows
                            if (currentRows != null) sheets.add(Sheet(sheetName ?: "Sheet", currentRows))
                            sheetRows = null
                        }
                    }
                }
            }
        }
        Workbook(fileName, sheets)
    }

    private fun repeatCount(parser: XmlPullParser, attribute: String): Int =
        parser.getAttributeValue(null, attribute)?.toIntOrNull()?.coerceAtLeast(1) ?: 1

    // ---- csv / tsv ----

    private fun readDelimited(file: File, fileName: String, delimiter: Char): Workbook {
        val text = file.inputStream().bufferedReader().use { reader ->
            val buffer = CharArray(32 * 1024 * 1024)
            val read = reader.read(buffer)
            if (read <= 0) "" else String(buffer, 0, read).removePrefix("\uFEFF")
        }
        val sheetName = fileName.substringBeforeLast('.').ifBlank { "Sheet" }
        return Workbook(fileName, listOf(Sheet(sheetName, parseDelimited(text, delimiter))))
    }

    private fun parseDelimited(text: String, delimiter: Char): List<List<String>> {
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var index = 0
        while (index < text.length && rows.size < MAX_ROWS) {
            val char = text[index]
            when {
                quoted -> {
                    if (char == '"') {
                        if (index + 1 < text.length && text[index + 1] == '"') {
                            cell.append('"')
                            index++
                        } else {
                            quoted = false
                        }
                    } else {
                        cell.append(char)
                    }
                }
                char == '"' -> quoted = true
                char == delimiter -> {
                    row.add(cell.toString().take(MAX_CHARS))
                    cell.setLength(0)
                }
                char == '\n' || char == '\r' -> {
                    if (char == '\r' && index + 1 < text.length && text[index + 1] == '\n') index++
                    row.add(cell.toString().take(MAX_CHARS))
                    cell.setLength(0)
                    if (row.any { it.isNotBlank() }) rows.add(trimRow(row))
                    row = ArrayList()
                }
                else -> cell.append(char)
            }
            index++
        }
        if (row.isNotEmpty() || cell.isNotEmpty()) {
            row.add(cell.toString().take(MAX_CHARS))
            if (row.any { it.isNotBlank() }) rows.add(trimRow(row))
        }
        return rows
    }

    // ---- helpers ----

    private fun trimRow(row: List<String>): List<String> {
        var end = row.size
        while (end > 0 && row[end - 1].isBlank()) end--
        return if (end == row.size) row else row.subList(0, end).toList()
    }

    private fun entry(zip: ZipFile, path: String): ZipEntry? =
        zip.getEntry(path) ?: zip.getEntry(path.removePrefix("/"))

    private inline fun parse(zip: ZipFile, zipEntry: ZipEntry, block: (XmlPullParser) -> Unit) {
        zip.getInputStream(zipEntry).use { input ->
            val parser = Xml.newPullParser()
            parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
            parser.setInput(input, null)
            block(parser)
        }
    }
}
