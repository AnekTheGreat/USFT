package com.usft.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usft.app.data.Workbook

private val RowNumberWidth = 44.dp
private val CellWidth = 132.dp
private val MinCellWidth = 72.dp
private val HeaderHeight = 34.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ViewerScreen(workbook: Workbook, onBack: () -> Unit, onSettings: () -> Unit) {
    var sheetIndex by remember(workbook) { mutableStateOf(0) }
    var query by remember(workbook) { mutableStateOf("") }
    var searching by remember(workbook) { mutableStateOf(false) }
    var sheetMenuOpen by remember { mutableStateOf(false) }
    var picked by remember(workbook) { mutableStateOf<Cell?>(null) }

    val safeIndex = sheetIndex.coerceIn(0, workbook.sheets.lastIndex)
    val sheet = workbook.sheets[safeIndex]
    val rows = remember(sheet, query) {
        val needle = query.trim()
        if (needle.isEmpty()) sheet.rows
        else sheet.rows.filter { row -> row.any { it.contains(needle, ignoreCase = true) } }
    }
    val columns = remember(rows) {
        (rows.maxOfOrNull { it.size } ?: 0).coerceAtLeast(1)
    }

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
                                .padding(vertical = 4.dp, horizontal = 2.dp)
                        ) {
                            Text(
                                workbook.fileName,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                fontSize = 15.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "${sheet.name} · ${sheet.rows.size} rows · $columns cols",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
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
                    IconButton(onClick = onSettings) {
                        Icon(
                            Icons.Default.Settings,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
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

            if (rows.isEmpty()) {
                EmptyState(
                    message = if (query.isBlank()) "This sheet is empty."
                    else "Nothing matches \"$query\"."
                )
            } else {
                SheetGrid(rows = rows, columns = columns) { cell -> picked = cell }
            }
        }
    }

    picked?.let { cell ->
        CellDialog(cell) { picked = null }
    }
}

private data class Cell(val label: String, val text: String)

@Composable
private fun SheetGrid(rows: List<List<String>>, columns: Int, onCell: (Cell) -> Unit) {
    // One scroll state for the header and every row keeps the columns lined up as they move.
    val horizontal = rememberScrollState()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // A sheet narrow enough to fit across the phone shows every column at once, so the first
        // columns and the row labels never scroll out of sight; wider sheets keep the fixed width
        // and scroll sideways.
        val fitting = (maxWidth - RowNumberWidth) / columns
        val cellWidth = if (fitting >= MinCellWidth) fitting.coerceAtMost(CellWidth) else CellWidth

        Column(Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier.width(RowNumberWidth).height(HeaderHeight),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        " # ",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row(Modifier.horizontalScroll(horizontal)) {
                    repeat(columns) { column ->
                        Box(
                            modifier = Modifier
                                .width(cellWidth)
                                .height(HeaderHeight)
                                .padding(horizontal = 9.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                columnName(column),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(bottom = 48.dp)
            ) {
                itemsIndexed(rows) { index, row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (index % 2 == 0) Color.Transparent
                                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f)
                            )
                    ) {
                        Box(
                            modifier = Modifier
                                .width(RowNumberWidth)
                                .heightIn(min = 40.dp)
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Text(
                                "${index + 1}",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(Modifier.horizontalScroll(horizontal)) {
                            repeat(columns) { column ->
                                val value = row.getOrNull(column).orEmpty()
                                Box(
                                    modifier = Modifier
                                        .width(cellWidth)
                                        .heightIn(min = 40.dp)
                                        .clickable { onCell(Cell("${columnName(column)}${index + 1}", value)) }
                                        .padding(horizontal = 9.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        value,
                                        fontSize = 13.sp,
                                        lineHeight = 17.sp,
                                        maxLines = 4,
                                        overflow = TextOverflow.Ellipsis,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                VerticalDivider(
                                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                                )
                            }
                        }
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
                    )
                }
            }
        }
    }
}

@Composable
private fun CellDialog(cell: Cell, onClose: () -> Unit) {
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onClose,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    cell.label,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (cell.text.isBlank()) "empty cell" else "${cell.text.length} characters",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            if (cell.text.isBlank()) {
                Text(
                    "This cell is empty.",
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(
                    Modifier
                        .heightIn(max = 360.dp)
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 4.dp)
                ) {
                    Text(cell.text, fontSize = 14.sp, lineHeight = 20.sp)
                }
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (cell.text.isNotBlank()) {
                    TextButton(onClick = {
                        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clipboard.setPrimaryClip(ClipData.newPlainText(cell.label, cell.text))
                        onClose()
                    }) { Text("Copy") }
                }
                TextButton(onClick = onClose) { Text("Close") }
            }
        }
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

/** 0 -> A, 25 -> Z, 26 -> AA. */
private fun columnName(index: Int): String {
    var value = index
    val name = StringBuilder()
    while (true) {
        name.insert(0, ('A' + value % 26))
        value = value / 26 - 1
        if (value < 0) break
    }
    return name.toString()
}
