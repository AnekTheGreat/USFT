package com.usft.app.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.usft.app.data.Changelog
import com.usft.app.data.FamilyApps
import com.usft.app.data.OtherApp
import com.usft.app.data.ReleaseNote
import com.usft.app.data.UpdateState
import java.util.Locale

enum class SettingsTab(val label: String) {
    Updates("Updates"),
    OtherApps("Other apps"),
    About("About")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    initialTab: SettingsTab,
    updateState: UpdateState,
    onBack: () -> Unit,
    onShowWhatsNew: () -> Unit,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: () -> Unit,
    onInstallUpdate: () -> Unit
) {
    var tab by remember { mutableStateOf(initialTab) }
    val tabs = SettingsTab.entries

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
                    Text("Settings", fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                }
            )
        }
    ) { innerPadding ->
        Column(Modifier.fillMaxSize().padding(innerPadding)) {
            ScrollableTabRow(
                selectedTabIndex = tabs.indexOf(tab),
                containerColor = MaterialTheme.colorScheme.background,
                contentColor = MaterialTheme.colorScheme.primary,
                edgePadding = 14.dp,
                divider = { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
            ) {
                tabs.forEach { item ->
                    Tab(
                        selected = item == tab,
                        onClick = { tab = item },
                        text = {
                            Text(
                                item.label,
                                fontSize = 14.sp,
                                fontWeight = if (item == tab) FontWeight.Bold else FontWeight.Medium
                            )
                        }
                    )
                }
            }

            when (tab) {
                SettingsTab.Updates -> UpdatesPane(
                    state = updateState,
                    onCheck = onCheckUpdates,
                    onDownload = onDownloadUpdate,
                    onInstall = onInstallUpdate
                )
                SettingsTab.OtherApps -> OtherAppsPane()
                SettingsTab.About -> AboutPane(onShowWhatsNew = onShowWhatsNew)
            }
        }
    }
}

@Composable
private fun UpdatesPane(
    state: UpdateState,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onInstall: () -> Unit
) {
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { UpdateCard(state, onCheck, onDownload, onInstall) }

        item {
            Column(Modifier.padding(top = 6.dp, bottom = 4.dp)) {
                Text("Notifications", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Every release, newest first. Times are Eastern.",
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(count = Changelog.notes.size) { index ->
            val note = Changelog.notes[index]
            ReleaseCard(note, newest = index == 0)
        }
    }
}

@Composable
private fun UpdateCard(
    state: UpdateState,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onInstall: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "App updates",
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "v${Changelog.APP_VERSION}",
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(9.dp))

            when (state) {
                UpdateState.Idle -> {
                    Text(
                        "Checks this app's GitHub releases for a newer build, then installs it here. Nothing about your files is sent.",
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onCheck) { Text("Check for updates") }
                }

                UpdateState.Checking -> {
                    Text(
                        "Checking GitHub…",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = {}, enabled = false) { Text("Checking…") }
                }

                UpdateState.UpToDate -> {
                    Text(
                        "You're on the newest build.",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onCheck) { Text("Check again") }
                }

                is UpdateState.Available -> {
                    Text(
                        "v${state.info.version} is ready",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val notes = remember(state) { noteLines(state.info.notes) }
                    if (notes.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        notes.forEach { line ->
                            Row(Modifier.padding(bottom = 5.dp)) {
                                Text("•", color = Accent, fontSize = 13.sp)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    line,
                                    fontSize = 12.5.sp,
                                    lineHeight = 17.sp,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(3.dp))
                    Text(
                        listOfNotNull(sizeLabel(state.info.sizeBytes), "from GitHub Releases")
                            .joinToString(" · "),
                        fontSize = 12.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onDownload) { Text("Download update") }
                }

                is UpdateState.Downloading -> {
                    Text(
                        "Downloading v${state.info.version}… ${(state.progress * 100).toInt()}%",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(10.dp))
                    LinearProgressIndicator(
                        progress = { state.progress },
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                is UpdateState.Ready -> {
                    Text(
                        "v${state.info.version} downloaded",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Android will ask before installing. Your recent files and settings stay put.",
                        fontSize = 12.5.sp,
                        lineHeight = 17.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (state.permissionNeeded) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Allow USFT to install apps on the screen that just opened, then come back and tap Install update.",
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            color = Accent
                        )
                    }
                    if (state.sameSignature == false) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "This file is signed with a different key from the copy installed, so Android will refuse it. Uninstall USFT once, then install this file.",
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = onInstall) { Text("Install update") }
                        Spacer(Modifier.width(8.dp))
                        TextButton(onClick = onCheck) { Text("Check again") }
                    }
                }

                is UpdateState.Failed -> {
                    Text(
                        state.message,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        color = MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onCheck) { Text("Try again") }
                }
            }
        }
    }
}

private fun noteLines(notes: String): List<String> = notes.lineSequence()
    .map { it.trim().trimStart('-', '*', ' ').replace("**", "").replace("`", "").trim() }
    .filter { it.isNotEmpty() && !it.startsWith("USFT ") && !it.startsWith("Install the APK") }
    .take(4)
    .toList()

private fun sizeLabel(bytes: Long): String? =
    if (bytes <= 0) null else String.format(Locale.US, "%.1f MB", bytes / 1_048_576.0)

@Composable
private fun ReleaseCard(note: ReleaseNote, newest: Boolean) {
    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "v${note.version}",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Accent
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    note.date,
                    fontSize = 12.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (newest) {
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Accent.copy(alpha = 0.16f))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    ) {
                        Text(
                            "NEW",
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = Accent
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                note.title,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(10.dp))
            note.items.forEach { item ->
                Row(Modifier.padding(bottom = 8.dp)) {
                    Text("•", color = Accent, fontSize = 13.sp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        item,
                        fontSize = 13.5.sp,
                        lineHeight = 19.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            Text(
                "${note.items.size} updates",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

@Composable
private fun OtherAppsPane() {
    val context = LocalContext.current

    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 18.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            Column(Modifier.padding(bottom = 6.dp)) {
                Text("Other apps", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Six more, made the same way and free the same way.",
                    fontSize = 13.5.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        items(count = FamilyApps.size) { index ->
            OtherAppRow(FamilyApps[index]) { app ->
                runCatching {
                    context.startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(app.url))
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }
        }
        item {
            Text(
                "A card opens in the phone's own browser, at the page or the release the app installs from. Nothing is downloaded or installed from here.",
                fontSize = 12.sp,
                lineHeight = 17.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 8.dp)
            )
        }
    }
}

@Composable
private fun OtherAppRow(app: OtherApp, onOpen: (OtherApp) -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable { onOpen(app) },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(13.dp))
                    .background(
                        Brush.linearGradient(
                            listOf(Color(app.color), Color(app.color).copy(alpha = 0.72f))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    app.monogram,
                    color = Color.White,
                    fontSize = 19.sp,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Spacer(Modifier.width(13.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    app.name,
                    fontSize = 15.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    app.blurb,
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Open its page →",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Accent
                )
            }
            Text(
                "↗",
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AboutPane(onShowWhatsNew: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 18.dp)
    ) {
        Text("USFT", fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(4.dp))
        Text(
            "Version ${Changelog.APP_VERSION}",
            fontSize = 13.5.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(18.dp))
        SettingsRow("Read-only viewer", "Nothing leaves the phone, and it works offline.")
        SettingsRow("Formats", "xlsx · xlsm · ods · csv · tsv")
        SettingsRow("Sheets", "Up to 100 sheets, 20,000 rows and 256 columns each.")
        SettingsRow("Updates", "Settings → Updates checks GitHub and installs the new build.")
        Spacer(Modifier.height(14.dp))
        TextButton(onClick = onShowWhatsNew) {
            Text("Show what's new in v${Changelog.APP_VERSION}")
        }
    }
}

@Composable
private fun SettingsRow(title: String, body: String) {
    Column(Modifier.fillMaxWidth().padding(vertical = 9.dp)) {
        Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(2.dp))
        Text(
            body,
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
}
