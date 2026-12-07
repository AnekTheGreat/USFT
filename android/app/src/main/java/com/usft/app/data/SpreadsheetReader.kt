package com.usft.app.data

import android.util.Xml
import org.xmlpull.v1.XmlPullParser
import java.io.File
import java.math.BigDecimal
import java.math.MathContext
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import kotlin.math.abs

/**
 * Reads spreadsheets without any third-party library.
 *
 * xlsx/xlsm are zip containers of XML, so they are parsed with ZipFile + XmlPullParser.
 * ods is the same idea with a single content.xml. csv/tsv are parsed as delimited text.
 *
 * The xlsx side aims at the sheet Excel itself shows: shared strings (rich text included), the
 * cell's number format (percent, currency, decimals, dates and times), the sheet's own row numbers
 * even where Excel left empty rows out of the file, and both the 1900 and the 1904 date systems.
 */
object SpreadsheetReader {

    // Big enough for real sheets, small enough that a runaway file can't exhaust memory.
    private const val MAX_ROWS = 20_000
    private const val MAX_COLS = 256
    private const val MAX_CHARS = 20_000
    private const val MAX_SHEETS = 100
    private val DATE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm")

    /** A cell reference as links write it: "B7", "$B$7", "AA12". */
    private val CELL_REF = Regex("^\\$?([A-Za-z]{1,3})\\$?([0-9]{1,7})$")

    /**
     * Excel's HYPERLINK function, which is a formula rather than a cell hyperlink:
     * =HYPERLINK("https://example.com") or =HYPERLINK("#'Sheet 2'!A1","Go"). The friendly name
     * is optional here; the address is the part that matters.
     */
    private val HYPERLINK_FORMULA = Regex(
        "^\\s*HYPERLINK\\s*\\(\\s*\"((?:[^\"]|\"\")*)\"(?:\\s*,\\s*\"(?:[^\"]|\"\")*\")?\\s*\\)\\s*$",
        RegexOption.IGNORE_CASE
    )

    /** Excel's own blue, for a data bar whose colour is a theme colour we cannot resolve here. */
    private const val DEFAULT_BAR_COLOR = 0xFF638EC6

    /** One end of a data bar's scale: min, max, num 0, percent 50, percentile 90, ... */
    private data class BarLimit(val type: String?, val value: Double?)

    /** A dataBar rule while its XML is being read. */
    private class DataBarDraft(private val range: String) {
        var low: BarLimit? = null
        var high: BarLimit? = null
        var color: Long = DEFAULT_BAR_COLOR
        fun toRule() = DataBarRule(range, low, high, color)
    }

    private data class DataBarRule(
        val range: String,
        val low: BarLimit?,
        val high: BarLimit?,
        val color: Long
    )

    /** The built-in number formats a cell style can point at by id instead of spelling out. */
    private val BUILTIN_FORMATS: Map<Int, String> = mapOf(
        0 to "General", 1 to "0", 2 to "0.00", 3 to "#,##0", 4 to "#,##0.00",
        9 to "0%", 10 to "0.00%", 11 to "0.00E+00", 12 to "# ?/?", 13 to "# ??/??",
        14 to "m/d/yy", 15 to "d-mmm-yy", 16 to "d-mmm", 17 to "mmm-yy",
        18 to "h:mm AM/PM", 19 to "h:mm:ss AM/PM", 20 to "h:mm", 21 to "h:mm:ss",
        22 to "m/d/yy h:mm", 27 to "yyyy-mm-dd", 30 to "m/d/yy", 36 to "yyyy-mm-dd",
        37 to "#,##0 ;(#,##0)", 38 to "#,##0 ;[Red](#,##0)",
        39 to "#,##0.00;(#,##0.00)", 40 to "#,##0.00;[Red](#,##0.00)",
        45 to "mm:ss", 46 to "[h]:mm:ss", 47 to "mmss.0", 48 to "##0.0E+0", 49 to "@"
    )
    private val CURRENCY_SYMBOLS = charArrayOf('$', '€', '£', '¥', '₹')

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
        val styles = readStyles(zip)
        val date1904 = readDate1904(zip)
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
            // Web addresses a sheet's links point at live in a side file next to the sheet;
            // links to another tab of the workbook carry the tab name themselves.
            val external = readSheetRelationships(zip, target)
            sheets.add(
                readWorksheet(sheetName, zip, sheetEntry, shared, styles, date1904, external)
            )
        }
        Workbook(fileName, sheets)
    }

    private fun readWorksheet(
        sheetName: String,
        zip: ZipFile,
        sheetEntry: ZipEntry,
        shared: List<String>,
        styles: List<String>,
        date1904: Boolean,
        external: Map<String, String>
    ): Sheet {
        val rows = ArrayList<List<String>>()
        val links = HashMap<CellKey, CellLink>()
        // The numbers themselves, beside the formatted text: a data bar is drawn from the value,
        // never from the string the cell shows.
        val numbers = HashMap<CellKey, Double>()
        val barRules = ArrayList<DataBarRule>()
        parse(zip, sheetEntry) { parser ->
            var row = ArrayList<String>()
            var column = 0
            var type: String? = null
            var style = 0
            var value: String? = null
            var inValue = false
            var inInlineString = false
            var inline = StringBuilder()
            // A cell's formula, and the link it names when that formula is HYPERLINK(...).
            var inFormula = false
            var formula = StringBuilder()
            var formulaLink: CellLink? = null
            // Where the cell being read sits, so its raw number can be filed under it.
            var cellRow = 0
            var cellNumber = false
            // <conditionalFormatting sqref="D2:D28"><cfRule type="dataBar"><dataBar>...
            var barRange: String? = null
            var draft: DataBarDraft? = null

            while (rows.size < MAX_ROWS) {
                val event = parser.next()
                if (event == XmlPullParser.END_DOCUMENT) break
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "row" -> {
                            // Excel leaves rows that hold nothing out of the file, so the rows it
                            // does write are not contiguous. Pad the gaps with empty rows: row 17
                            // on screen is then row 17 in Excel, and the rows below never slide up
                            // under the wrong number.
                            val declared = parser.getAttributeValue(null, "r")?.toIntOrNull()
                            if (declared != null) {
                                while (rows.size < declared - 1 && rows.size < MAX_ROWS) {
                                    rows.add(emptyList())
                                }
                            }
                            row = ArrayList()
                            column = 0
                        }
                        "c" -> {
                            parser.getAttributeValue(null, "r")?.let { column = columnIndex(it) }
                            type = parser.getAttributeValue(null, "t")
                            style = parser.getAttributeValue(null, "s")?.toIntOrNull() ?: 0
                            value = null
                            inline = StringBuilder()
                            cellRow = rows.size
                            cellNumber = type == null || type == "n"
                        }
                        // Data bars. Excel writes these rules after the sheet's data; both the
                        // range a rule covers and the two ends of its scale are read here, and
                        // the bars are worked out once the whole sheet is in.
                        "conditionalFormatting" ->
                            barRange = parser.getAttributeValue(null, "sqref")
                        "cfRule" -> {
                            if (parser.getAttributeValue(null, "type") == "dataBar" &&
                                barRange != null
                            ) {
                                draft = DataBarDraft(barRange.orEmpty())
                            }
                        }
                        "cfvo" -> draft?.let { bar ->
                            val limit = BarLimit(
                                parser.getAttributeValue(null, "type"),
                                parser.getAttributeValue(null, "val")?.toDoubleOrNull()
                            )
                            if (bar.low == null) bar.low = limit
                            else if (bar.high == null) bar.high = limit
                        }
                        "color" -> draft?.let { bar ->
                            parser.getAttributeValue(null, "rgb")?.let { bar.color = argb(it) }
                        }
                        "v" -> inValue = true
                        "is" -> inInlineString = true
                        "f" -> {
                            inFormula = true
                            formula = StringBuilder()
                        }
                        // A cell that opens another tab (or a web address). Excel writes these
                        // after the sheet's data, one per linked cell. The relationship id is
                        // namespaced (r:id), so it is looked up in every shape a parser gives it.
                        "hyperlink" -> {
                            // A ref can cover a range ("A1:A4"); the first cell is the one that
                            // carries the link on screen.
                            val key = attribute(parser, "ref")
                                ?.substringBefore(':')
                                ?.let { cellRef(it) }
                            if (key != null) {
                                val link = hyperlink(
                                    sheetName,
                                    attribute(parser, "location"),
                                    attribute(parser, "r:id", "id")?.let { external[it] }
                                )
                                if (link != null) links[key] = link
                            }
                        }
                    }
                    XmlPullParser.TEXT -> {
                        if (inValue) value = (value ?: "") + parser.text
                        if (inInlineString) inline.append(parser.text)
                        if (inFormula) formula.append(parser.text)
                    }
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "v" -> inValue = false
                        "is" -> inInlineString = false
                        "f" -> {
                            inFormula = false
                            formulaLink = linkFromFormula(sheetName, formula.toString())
                        }
                        "c" -> {
                            if (column < MAX_COLS) {
                                val text = cellText(
                                    type, value, inline.toString(), style, shared, styles, date1904
                                )
                                while (row.size < column) row.add("")
                                if (row.size == column) row.add(text.take(MAX_CHARS))
                                else row[column] = text.take(MAX_CHARS)
                                if (cellNumber) {
                                    value?.trim()?.toDoubleOrNull()
                                        ?.let { numbers[CellKey(cellRow, column)] = it }
                                }
                                // =HYPERLINK("...") is a formula, not a <hyperlink>, and the
                                // sheet only stores the name it showed. The link it asked for is
                                // filed here, so the cell is tappable the way it is in Excel.
                                formulaLink?.let { links[CellKey(cellRow, column)] = it }
                            }
                            formulaLink = null
                            column++
                        }
                        "row" -> rows.add(trimRow(row))
                        "cfRule" -> {
                            draft?.let { barRules.add(it.toRule()) }
                            draft = null
                        }
                        "conditionalFormatting" -> {
                            barRange = null
                            draft = null
                        }
                    }
                }
            }
        }
        // Excel often carries formatted-but-empty rows past the data; those are not part of it.
        var end = rows.size
        while (end > 0 && rows[end - 1].isEmpty()) end--
        val kept = if (end == rows.size) rows else rows.subList(0, end).toList()
        return Sheet(sheetName, kept, links, dataBars(numbers, barRules))
    }

    /**
     * Turns the sheet's dataBar rules into one bar per cell: the share of the rule's range that
     * the cell's own number fills, which is exactly what Excel draws. A cell outside every
     * rule's range, or one holding text rather than a number, gets no bar.
     */
    private fun dataBars(
        numbers: Map<CellKey, Double>,
        rules: List<DataBarRule>
    ): Map<CellKey, DataBar> {
        if (rules.isEmpty() || numbers.isEmpty()) return emptyMap()
        val bars = HashMap<CellKey, DataBar>()
        for (rule in rules) {
            val covered = rangeCells(rule.range).filter { numbers.containsKey(it) }
            if (covered.isEmpty()) continue
            val values = covered.mapNotNull { numbers[it] }
            val autoLow = values.min()
            val autoHigh = values.max()
            val low = limitValue(rule.low, values, autoLow, autoHigh, autoLow)
            val high = limitValue(rule.high, values, autoLow, autoHigh, autoHigh)
            val span = high - low
            for (key in covered) {
                val value = numbers[key] ?: continue
                val fraction =
                    if (span > 0.0) ((value - low) / span).toFloat().coerceIn(0f, 1f) else 0f
                bars[key] = DataBar(fraction, rule.color)
            }
        }
        return bars
    }

    /** The cells a sqref covers: "D2:D28", "D2:D28 H2:H28", "Sheet1!D2", ... */
    private fun rangeCells(sqref: String): List<CellKey> {
        val cells = ArrayList<CellKey>()
        for (part in sqref.split(Regex("\\s+")).filter { it.isNotBlank() }) {
            val text = part.substringAfterLast('!')
            val ends = text.split(':')
            val from = cellRef(ends[0]) ?: continue
            val to = if (ends.size > 1) cellRef(ends[1]) ?: from else from
            val top = minOf(from.row, to.row)
            val bottom = maxOf(from.row, to.row)
            val left = minOf(from.column, to.column)
            val right = maxOf(from.column, to.column)
            // A runaway range (a whole column, say) is not something a bar is drawn across.
            if ((bottom - top + 1).toLong() * (right - left + 1) > 400_000L) continue
            for (row in top..bottom) for (column in left..right) cells.add(CellKey(row, column))
        }
        return cells
    }

    /** Where one end of a bar's scale sits, in the sheet's own numbers. */
    private fun limitValue(
        limit: BarLimit?,
        values: List<Double>,
        autoLow: Double,
        autoHigh: Double,
        fallback: Double
    ): Double {
        val value = limit?.value
        return when (limit?.type?.lowercase()) {
            null, "min", "automin" -> autoLow
            "max", "automax" -> autoHigh
            "num" -> value ?: fallback
            "percent" -> autoLow + (autoHigh - autoLow) * ((value ?: 0.0) / 100.0)
            "percentile" -> percentile(values, value ?: 0.0)
            // A formula end cannot be evaluated here; the data's own ends are what an automatic
            // scale would use anyway, so the bar still reads the way the sheet is shaped.
            else -> fallback
        }
    }

    /** The value at [percent] (0-100) of the numbers, interpolated the way Excel does. */
    private fun percentile(values: List<Double>, percent: Double): Double {
        if (values.isEmpty()) return 0.0
        val sorted = values.sorted()
        val position = (percent.coerceIn(0.0, 100.0) / 100.0) * (sorted.size - 1)
        val below = position.toInt().coerceIn(0, sorted.lastIndex)
        val above = (below + 1).coerceAtMost(sorted.lastIndex)
        val weight = position - below
        return sorted[below] + (sorted[above] - sorted[below]) * weight
    }

    /** "FF638EC6" or "638EC6" -> the ARGB colour Compose draws. */
    private fun argb(text: String): Long {
        val hex = text.trim().removePrefix("#")
        val value = hex.toLongOrNull(16) ?: return DEFAULT_BAR_COLOR
        return when (hex.length) {
            8 -> value
            6 -> 0xFF000000L or value
            else -> DEFAULT_BAR_COLOR
        }
    }

    /**
     * One <hyperlink> element: another tab ("'Wi-Fi standards'!A1"), a web address, or an address
     * that only exists in the sheet's relationships file (which is how Excel stores links to the web).
     */
    private fun hyperlink(
        currentSheet: String,
        location: String?,
        externalTarget: String?
    ): CellLink? {
        val target = location?.trim().orEmpty()
        if (target.isNotEmpty()) return linkTarget(currentSheet, target)
        val external = externalTarget?.trim().orEmpty()
        if (external.isEmpty()) return null
        return linkTarget(currentSheet, external)
    }

    /** =HYPERLINK("address","name") -> the link the address names. */
    private fun linkFromFormula(currentSheet: String, formula: String): CellLink? {
        val address = HYPERLINK_FORMULA.matchEntire(formula)
            ?.groupValues?.get(1)?.replace("\"\"", "\"")
            ?.trim().orEmpty()
        if (address.isEmpty()) return null
        return linkTarget(currentSheet, address)
    }

    /**
     * One address, in whichever way a sheet wrote it: a web address with or without its scheme, an
     * address that starts with "#" (this workbook), or "'Tab'!B7" / "B7" (a place in it).
     */
    private fun linkTarget(currentSheet: String, address: String): CellLink? {
        val target = address.trim()
        if (target.isEmpty()) return null
        if (target.startsWith("http://", true) ||
            target.startsWith("https://", true) ||
            target.startsWith("mailto:", true) ||
            target.startsWith("tel:", true)
        ) {
            return CellLink.UrlLink(target)
        }
        // "www.example.com" with no scheme is still a web address to everyone who wrote it.
        if (target.startsWith("www.", true)) return CellLink.UrlLink("https://$target")
        if (target.startsWith("#")) return sheetLink(currentSheet, target)
        if (target.contains("!")) return sheetLink(currentSheet, target)
        // A bare "B7" names a place in this sheet; anything else is not something we can follow.
        val cell = cellRef(target) ?: return null
        return CellLink.SheetLink(currentSheet, cell.row, cell.column)
    }

    /** An attribute by any of its names, whichever way the parser reports a namespace prefix. */
    private fun attribute(parser: XmlPullParser, vararg names: String): String? {
        for (name in names) {
            val value = parser.getAttributeValue(null, name)
            if (!value.isNullOrEmpty()) return value
        }
        for (index in 0 until parser.attributeCount) {
            val reported = parser.getAttributeName(index) ?: continue
            val local = reported.substringAfter(':')
            val matches = names.any { it == reported || it == local || it.substringAfter(':') == local }
            if (!matches) continue
            val value = parser.getAttributeValue(index)
            if (!value.isNullOrEmpty()) return value
        }
        return null
    }

    /** "'Sheet name'!B7", "#B7" or "Sheet name!B7" -> the tab, and the cell when it names one. */
    private fun sheetLink(currentSheet: String, location: String): CellLink? {
        val text = location.removePrefix("#").trim().removeSuffix("!")
        if (text.isEmpty()) return null
        val bang = text.lastIndexOf('!')
        if (bang < 0) {
            // A bare cell reference means this sheet. Anything else is a defined name we can't follow.
            val cell = cellRef(text) ?: return null
            return CellLink.SheetLink(currentSheet, cell.row, cell.column)
        }
        val name = unquoteSheet(text.substring(0, bang))
        if (name.isEmpty()) return null
        val cell = cellRef(text.substring(bang + 1))
        return CellLink.SheetLink(name, cell?.row, cell?.column)
    }

    private fun unquoteSheet(name: String): String {
        val trimmed = name.trim()
        return if (trimmed.length >= 2 && trimmed.startsWith("'") && trimmed.endsWith("'")) {
            trimmed.substring(1, trimmed.length - 1).replace("''", "'")
        } else {
            trimmed
        }
    }

    /** "B7" -> row 6, column 1: zero-based, the same way the viewer counts its rows. */
    private fun cellRef(reference: String): CellKey? {
        val match = CELL_REF.matchEntire(reference.trim()) ?: return null
        val row = match.groupValues[2].toIntOrNull() ?: return null
        if (row < 1) return null
        return CellKey(row - 1, columnIndex(match.groupValues[1]))
    }

    /** A sheet's side file lists the web addresses its hyperlinks point at. */
    private fun readSheetRelationships(zip: ZipFile, sheetPart: String): Map<String, String> {
        val folder = sheetPart.substringBeforeLast('/', missingDelimiterValue = "")
        val fileName = sheetPart.substringAfterLast('/')
        val path = if (folder.isEmpty()) "_rels/$fileName.rels" else "$folder/_rels/$fileName.rels"
        val relsEntry = entry(zip, path) ?: return emptyMap()
        val map = HashMap<String, String>()
        parse(zip, relsEntry) { parser ->
            while (true) {
                val event = parser.next()
                if (event == XmlPullParser.END_DOCUMENT) break
                if (event == XmlPullParser.START_TAG && parser.name == "Relationship") {
                    val id = parser.getAttributeValue(null, "Id")
                    val target = parser.getAttributeValue(null, "Target")
                    val mode = parser.getAttributeValue(null, "TargetMode")
                    if (id != null && target != null && mode != null &&
                        mode.equals("External", ignoreCase = true)
                    ) {
                        map[id] = target
                    }
                }
            }
        }
        return map
    }

    private fun cellText(
        type: String?,
        raw: String?,
        inline: String,
        style: Int,
        shared: List<String>,
        styles: List<String>,
        date1904: Boolean
    ): String {
        if (inline.isNotEmpty()) return inline
        val text = raw ?: return ""
        return when (type) {
            "s" -> text.trim().toIntOrNull()?.let { shared.getOrNull(it) } ?: ""
            "b" -> if (text.trim() == "1") "TRUE" else "FALSE"
            "e", "str", "inlineStr", "d" -> text
            else -> formatNumber(text, styles.getOrNull(style) ?: "General", date1904)
        }
    }

    /**
     * One number, printed the way its cell format says Excel prints it. Without the format a
     * percentage reads 0.153846 instead of 15.38%, a price loses its sign and a date shows 45678.
     */
    private fun formatNumber(raw: String, code: String, date1904: Boolean): String {
        val number = raw.trim().toDoubleOrNull() ?: return raw
        // "$"#,##0.00;[Red]-"$"#,##0.00  ->  the first section is the one for positive numbers.
        val format = code.substringBefore(';')
        if (isDateCode(format)) return excelDate(number, date1904)
        if (format.contains('%')) return withFormat(number * 100.0, format) + "%"
        currencySymbol(format)?.let { symbol ->
            val digits = withFormat(abs(number), format)
            return (if (number < 0) "-" else "") + symbol + digits
        }
        if (format.contains(',') || format.contains("0.0")) return withFormat(number, format)
        if (number == 0.0) return "0"
        if (abs(number) < 9e15 && number == Math.floor(number)) return number.toLong().toString()
        return BigDecimal(number).round(MathContext(10)).stripTrailingZeros().toPlainString()
    }

    /** Rounds to the decimals the format asks for, grouped when it asks for thousands. */
    private fun withFormat(value: Double, format: String): String {
        val decimals = decimalsIn(format)
        val pattern = if (format.contains(',')) "%,.${decimals}f" else "%.${decimals}f"
        return String.format(Locale.US, pattern, value)
    }

    private fun decimalsIn(format: String): Int {
        val dot = format.indexOf('.')
        if (dot < 0) return 0
        var count = 0
        for (index in dot + 1 until format.length) {
            when (format[index]) {
                '0' -> count++
                '#', '?' -> Unit
                else -> break
            }
        }
        return count.coerceIn(0, 6)
    }

    private fun currencySymbol(format: String): String? =
        CURRENCY_SYMBOLS.firstOrNull { format.contains(it) }?.toString()

    /** True when the format prints a date or a time: d/m/yy, mmm-yy, h:mm, [h]:mm:ss, ... */
    private fun isDateCode(format: String): Boolean {
        if (format.isBlank() || format.equals("General", ignoreCase = true)) return false
        val cleaned = format
            .replace(Regex("\"[^\"]*\""), "")
            .replace(Regex("\\[[^\\]]*]"), "")
        return cleaned.any {
            it == 'y' || it == 'Y' || it == 'd' || it == 'D' || it == 'h' || it == 'H' || it == 's'
        }
    }

    private fun excelDate(serial: Double, date1904: Boolean): String {
        if (serial <= 0.0 && !date1904) return "0"
        val seconds = Math.round(serial * 86400.0)
        val base = if (date1904) LocalDateTime.of(1904, 1, 1, 0, 0)
        else LocalDateTime.of(1899, 12, 30, 0, 0)
        val moment = base.plusSeconds(seconds)
        return if (seconds % 86400L == 0L) moment.toLocalDate().toString() else moment.format(DATE_TIME)
    }

    private fun readSharedStrings(zip: ZipFile): List<String> {
        val strings = ArrayList<String>()
        val sharedEntry = entry(zip, "xl/sharedStrings.xml") ?: return strings
        parse(zip, sharedEntry) { parser ->
            var inItem = false
            var inPhonetic = false
            val text = StringBuilder()
            while (true) {
                val event = parser.next()
                if (event == XmlPullParser.END_DOCUMENT) break
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "si" -> {
                            inItem = true
                            text.setLength(0)
                        }
                        // Pronunciation guides are not part of the cell's text.
                        "rPh" -> inPhonetic = true
                    }
                    XmlPullParser.TEXT -> if (inItem && !inPhonetic) text.append(parser.text)
                    XmlPullParser.END_TAG -> when (parser.name) {
                        "rPh" -> inPhonetic = false
                        "si" -> {
                            inItem = false
                            strings.add(text.toString())
                        }
                    }
                }
            }
        }
        return strings
    }

    /**
     * Cell style index -> its number format code, in the order styles.xml declares the cellXfs.
     * A cell only carries the index; the format that makes "0.1538" read "15.38%" lives here.
     */
    private fun readStyles(zip: ZipFile): List<String> {
        val stylesEntry = entry(zip, "xl/styles.xml") ?: return emptyList()
        val custom = HashMap<Int, String>()
        val formats = ArrayList<Int>()
        parse(zip, stylesEntry) { parser ->
            var inCellXfs = false
            while (true) {
                val event = parser.next()
                if (event == XmlPullParser.END_DOCUMENT) break
                when (event) {
                    XmlPullParser.START_TAG -> when (parser.name) {
                        "numFmt" -> parser.getAttributeValue(null, "numFmtId")?.toIntOrNull()?.let { id ->
                            custom[id] = parser.getAttributeValue(null, "formatCode").orEmpty()
                        }
                        "cellXfs" -> inCellXfs = true
                        "xf" -> if (inCellXfs) {
                            formats.add(parser.getAttributeValue(null, "numFmtId")?.toIntOrNull() ?: 0)
                        }
                    }
                    XmlPullParser.END_TAG -> if (parser.name == "cellXfs") inCellXfs = false
                }
            }
        }
        return formats.map { id -> custom[id] ?: BUILTIN_FORMATS[id] ?: "General" }
    }

    /** Mac-era workbooks count their days from 1904 instead of 1900. */
    private fun readDate1904(zip: ZipFile): Boolean {
        val workbookEntry = entry(zip, "xl/workbook.xml") ?: return false
        var flag = false
        parse(zip, workbookEntry) { parser ->
            while (true) {
                val event = parser.next()
                if (event == XmlPullParser.END_DOCUMENT) break
                if (event == XmlPullParser.START_TAG && parser.name == "workbookPr") {
                    val value = parser.getAttributeValue(null, "date1904")
                    flag = value == "1" || value.equals("true", ignoreCase = true)
                    break
                }
            }
        }
        return flag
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
