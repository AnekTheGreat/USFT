package com.usft.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usft.app.data.Workbook

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(workbook: Workbook, onBack: () -> Unit) {
    var sheetIndex by remember(workbook) { mutableStateOf(0) }
    var query by remember(workbook) { mutableStateOf("") }
    var searching by remember(workbook) { mutableStateOf(false) }
    var grid by remember(workbook) { mutableStateOf(false) }
    var sheetMenuOpen by remember { mutableStateOf(false) }

    val safeIndex = sheetIndex.coerceIn(0, workbook.sheets.lastIndex)
    val sheet = workbook.sheets[safeIndex]
    val rows = remember(sheet, query) {
        val needle = query.trim()
        if (needle.isEmpty()) sheet.rows
        else sheet.rows.filter { row -> row.any { it.contains(needle, ignoreCase = true) } }
    }
    val header = remember(sheet) { if (sheet.rows.size > 1) sheet.rows.first() else null }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                title = {
                    Box {
                        Column(
                            modifier = Modifier
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { sheetMenuOpen = true }
                                .padding(vertical = 6.dp, horizontal = 4.dp)
                        ) {
                            Text(
                                workbook.fileName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "${sheet.name} · ${sheet.rows.size} rows",
                                maxLines = 1,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        DropdownMenu(
                            expanded = sheetMenuOpen,
                            onDismissRequest = { sheetMenuOpen = false }
                        ) {
                            workbook.sheets.forEachIndexed { index, item ->
                                DropdownMenuItem(
                                    text = { Text(item.name) },
                                    onClick = {
                                        sheetIndex = index
                                        sheetMenuOpen = false
                                    },
                                    trailingIcon = {
                                        if (index == safeIndex) {
                                            Icon(Icons.Default.Check, contentDescription = null)
                                        }
                                    }
                                )
                            }
                        }
                    }
                },
                actions = {
                    IconButton(onClick = {
                        searching = !searching
                        if (!searching) query = ""
                    }) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = "Search this sheet",
                            tint = if (searching) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(onClick = { grid = !grid }) {
                        Text(if (grid) "Cards" else "Grid", fontSize = 13.sp)
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
        ) {
            if (searching) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search this sheet") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            when {
                rows.isEmpty() -> EmptyState(
                    message = if (query.isBlank()) "This sheet is empty." else "Nothing matches \"$query\"."
                )
                grid -> GridTable(rows)
                else -> CardsList(rows, header)
            }
        }
    }
}

@Composable
private fun CardsList(rows: List<List<String>>, header: List<String>?) {
    LazyColumn(
        contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 110.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        items(count = rows.size) { index ->
            RowCard(index + 1, rows[index], header)
        }
    }
}

@Composable
private fun RowCard(number: Int, cells: List<String>, header: List<String>?) {
    val titleIndex = cells.indexOfFirst { it.isNotBlank() }
    val title = if (titleIndex >= 0) cells[titleIndex] else "Row $number"
    val pairs = cells.mapIndexedNotNull { index, value ->
        if (value.isNotBlank() && index != titleIndex) index to value else null
    }
    val shown = pairs.take(8)

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "#$number",
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    title,
                    fontSize = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            shown.forEach { (index, value) ->
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    modifier = Modifier.padding(top = 9.dp, bottom = 9.dp)
                )
                Row {
                    Text(
                        label(index, header),
                        modifier = Modifier.weight(0.38f),
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        value,
                        modifier = Modifier.weight(0.62f),
                        fontSize = 14.sp,
                        maxLines = 6,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (pairs.size > shown.size) {
                Text(
                    "+${pairs.size - shown.size} more",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 10.dp)
                )
            }
        }
    }
}

@Composable
private fun GridTable(rows: List<List<String>>) {
    val horizontal = rememberScrollState()
    val vertical = rememberScrollState()
    val columns = remember(rows) { (rows.maxOfOrNull { it.size } ?: 0).coerceAtMost(30) }
    val cellWidth = 116.dp
    val tableWidth = cellWidth * columns.toFloat()
    val headerRow = rows.firstOrNull().orEmpty()

    Column(Modifier.fillMaxSize().horizontalScroll(horizontal)) {
        Row(
            modifier = Modifier
                .width(tableWidth)
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            repeat(columns) { column ->
                GridCell(headerRow.getOrElse(column) { "" }, cellWidth, isHeader = true)
            }
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

        Column(Modifier.weight(1f).verticalScroll(vertical)) {
            rows.drop(1).forEachIndexed { index, row ->
                Row(
                    modifier = Modifier
                        .width(tableWidth)
                        .background(
                            if (index % 2 == 0) Color.Transparent
                            else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        )
                ) {
                    repeat(columns) { column ->
                        GridCell(row.getOrElse(column) { "" }, cellWidth, isHeader = false)
                    }
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
                )
            }
            Spacer(Modifier.height(96.dp))
        }
    }
}

@Composable
private fun GridCell(text: String, width: Dp, isHeader: Boolean) {
    Text(
        text = text,
        modifier = Modifier
            .width(width)
            .padding(horizontal = 10.dp, vertical = 9.dp),
        fontSize = 12.5.sp,
        fontWeight = if (isHeader) FontWeight.SemiBold else FontWeight.Normal,
        maxLines = 4,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun EmptyState(message: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            message,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 15.sp,
            modifier = Modifier.padding(32.dp)
        )
    }
}

private fun label(index: Int, header: List<String>?): String {
    val fromHeader = header?.getOrNull(index)?.trim().orEmpty()
    return fromHeader.ifEmpty { "Column ${index + 1}" }
}
