package com.usft.app.data

data class Sheet(val name: String, val rows: List<List<String>>)

data class Workbook(val fileName: String, val sheets: List<Sheet>)

class SpreadsheetException(message: String) : Exception(message)
