package com.usft.app.ui

import android.app.Activity
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.usft.app.AppViewModel
import com.usft.app.data.UpdateState

@Composable
fun UsftApp(model: AppViewModel) {
    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uri = result.data?.data
        if (result.resultCode == Activity.RESULT_OK && uri != null) model.open(uri)
    }
    val openPicker: () -> Unit = { picker.launch(pickIntent()) }
    val snackbar = remember { SnackbarHostState() }
    val activity = LocalContext.current as? Activity

    // Only the file list asks before leaving. The viewer and Settings each answer back with a step
    // of their own, so pressing back in a file never drops out of the app.
    var confirmExit by remember { mutableStateOf(false) }
    BackHandler(enabled = !model.settingsOpen && model.workbook == null) {
        confirmExit = true
    }

    LaunchedEffect(model.error) {
        val message = model.error
        if (message != null) {
            snackbar.showSnackbar(message, withDismissAction = true)
            model.consumeError()
        }
    }

    // Surface supplies the content colour, so plain Text gets onBackground instead of black.
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground
    ) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val workbook = model.workbook
            when {
                model.settingsOpen -> SettingsScreen(
                    initialTab = model.settingsTab,
                    updateState = model.updateState,
                    onBack = { model.closeSettings() },
                    onShowWhatsNew = { model.showWhatsNew() },
                    onCheckUpdates = { model.checkForUpdates() },
                    onDownloadUpdate = { model.downloadUpdate() },
                    onOpenDownloads = { model.openDownloads() }
                )
                workbook != null -> ViewerScreen(
                    workbook = workbook,
                    onBack = { model.closeFile() },
                    onSettings = { model.openSettings(SettingsTab.Updates) }
                )
                else -> HomeScreen(
                    recents = model.recentFiles,
                    version = model.version,
                    updateVersion = (model.updateState as? UpdateState.Available)?.info?.version,
                    onUpdate = { model.openSettings(SettingsTab.Updates) },
                    onOpen = openPicker,
                    onOpenRecent = { model.open(Uri.parse(it.uri)) },
                    onRemoveRecent = { model.removeRecent(it) },
                    onSettings = { model.openSettings(SettingsTab.Updates) }
                )
            }

            SnackbarHost(hostState = snackbar, modifier = Modifier.align(Alignment.BottomCenter))

            if (model.loading) {
                Box(
                    modifier = Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = Accent)
                }
            }
        }
    }

    if (confirmExit) {
        AlertDialog(
            onDismissRequest = { confirmExit = false },
            title = { Text("Exit USFT?") },
            text = {
                Text("Your files stay on the phone, and the next launch opens on your recent files.")
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmExit = false
                    activity?.finish()
                }) { Text("Exit") }
            },
            dismissButton = {
                TextButton(onClick = { confirmExit = false }) { Text("Stay") }
            }
        )
    }

    val whatsNew = model.whatsNew
    if (whatsNew != null) {
        WhatsNewDialog(
            note = whatsNew,
            onDismiss = { model.dismissWhatsNew() },
            onReadAll = {
                model.dismissWhatsNew()
                model.openSettings(SettingsTab.Updates)
            }
        )
    }
}

private fun pickIntent(): Intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
    addCategory(Intent.CATEGORY_OPENABLE)
    type = "*/*"
    putExtra(
        Intent.EXTRA_MIME_TYPES,
        arrayOf(
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-excel.sheet.macroEnabled.12",
            "application/vnd.ms-excel",
            "application/vnd.oasis.opendocument.spreadsheet",
            "text/csv",
            "text/comma-separated-values",
            "text/tab-separated-values",
            "application/zip",
            "text/plain"
        )
    )
    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
}
