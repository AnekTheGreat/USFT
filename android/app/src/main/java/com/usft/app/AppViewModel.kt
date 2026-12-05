package com.usft.app

import android.app.Application
import android.app.DownloadManager
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.usft.app.data.Changelog
import com.usft.app.data.Prefs
import com.usft.app.data.RecentFile
import com.usft.app.data.Recents
import com.usft.app.data.ReleaseNote
import com.usft.app.data.SpreadsheetException
import com.usft.app.data.SpreadsheetReader
import com.usft.app.data.UpdateState
import com.usft.app.data.Updater
import com.usft.app.data.Workbook
import com.usft.app.ui.SettingsTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val recents = Recents(application)
    private val prefs = Prefs(application)

    val version: String = Changelog.APP_VERSION

    var updateState by mutableStateOf<UpdateState>(UpdateState.Idle)
        private set

    var recentFiles by mutableStateOf(recents.list())
        private set

    var workbook by mutableStateOf<Workbook?>(null)
        private set

    var loading by mutableStateOf(false)
        private set

    var error by mutableStateOf<String?>(null)
        private set

    var settingsOpen by mutableStateOf(false)
        private set

    var settingsTab by mutableStateOf(SettingsTab.Updates)
        private set

    /** Non-null while the What's new popup should be on screen. */
    var whatsNew by mutableStateOf<ReleaseNote?>(null)
        private set

    init {
        // Show the notes once per version: open until this build's popup is dismissed.
        if (prefs.lastSeenVersion != Changelog.APP_VERSION) whatsNew = Changelog.latest
        // Quiet look at GitHub on launch; failures stay off the screen until asked for.
        checkForUpdates(silent = true)
    }

    fun open(uri: Uri) {
        loading = true
        error = null
        viewModelScope.launch {
            val outcome = runCatching { withContext(Dispatchers.IO) { load(uri) } }
            loading = false
            outcome.fold(
                onSuccess = { loaded ->
                    workbook = loaded.workbook
                    recents.touch(uri.toString(), loaded.name)
                    recentFiles = recents.list()
                },
                onFailure = { failure ->
                    error = (failure as? SpreadsheetException)?.message
                        ?: failure.message
                        ?: "Couldn't open that file."
                }
            )
        }
    }

    fun closeFile() {
        workbook = null
    }

    fun openSettings(tab: SettingsTab) {
        settingsTab = tab
        settingsOpen = true
    }

    fun closeSettings() {
        settingsOpen = false
    }

    fun showWhatsNew() {
        whatsNew = Changelog.latest
    }

    fun dismissWhatsNew() {
        prefs.lastSeenVersion = Changelog.APP_VERSION
        whatsNew = null
    }

    /** A silent check never replaces the card with an error; a tapped one does. */
    fun checkForUpdates(silent: Boolean = false) {
        if (updateState is UpdateState.Checking || updateState is UpdateState.Downloading) return
        if (!silent) updateState = UpdateState.Checking
        viewModelScope.launch {
            val outcome = runCatching {
                withContext(Dispatchers.IO) { Updater.check(Changelog.APP_VERSION) }
            }
            updateState = outcome.fold(
                onSuccess = { info ->
                    if (info == null) UpdateState.UpToDate else UpdateState.Available(info)
                },
                onFailure = { failure ->
                    if (silent) {
                        UpdateState.Idle
                    } else {
                        UpdateState.Failed(failure.message ?: "Couldn't check for updates.")
                    }
                }
            )
        }
    }

    fun downloadUpdate() {
        val info = (updateState as? UpdateState.Available)?.info ?: return
        val app = getApplication<Application>()
        updateState = UpdateState.Downloading(info, 0f)
        viewModelScope.launch {
            val id = runCatching {
                withContext(Dispatchers.IO) { Updater.enqueueDownload(app, info) }
            }.getOrElse { failure ->
                updateState = UpdateState.Failed(
                    failure.message ?: "The download didn't start. Try again."
                )
                return@launch
            }

            // Ride along with Android's downloader so the card can show how far it has got.
            repeat(1200) {
                val snapshot = withContext(Dispatchers.IO) { Updater.snapshot(app, id) }
                if (snapshot == null) {
                    updateState = UpdateState.Failed("The download disappeared. Try again.")
                    return@launch
                }
                when (snapshot.status) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        updateState = UpdateState.Downloaded(info)
                        return@launch
                    }
                    DownloadManager.STATUS_FAILED -> {
                        // ERROR_FILE_ALREADY_EXISTS: the same APK is already sitting in Downloads.
                        updateState = if (snapshot.reason == DownloadManager.ERROR_FILE_ALREADY_EXISTS) {
                            UpdateState.Downloaded(info)
                        } else {
                            UpdateState.Failed("The download failed. Tap Download update to try again.")
                        }
                        return@launch
                    }
                    else -> {
                        updateState = UpdateState.Downloading(info, snapshot.progress)
                        delay(700)
                    }
                }
            }
            updateState = UpdateState.Downloaded(info)
        }
    }

    /** The APK is in Downloads; Android's installer takes it from there. */
    fun openDownloads() {
        Updater.openDownloads(getApplication())
    }

    fun removeRecent(file: RecentFile) {
        recents.remove(file.uri)
        recentFiles = recents.list()
    }

    fun consumeError() {
        error = null
    }

    private class Loaded(val workbook: Workbook, val name: String)

    private fun load(uri: Uri): Loaded {
        val app = getApplication<Application>()
        runCatching {
            app.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }

        var name = displayName(uri)
            ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        if (name.isBlank()) name = "Spreadsheet"

        val temp = File(app.cacheDir, "usft-open.tmp")
        app.contentResolver.openInputStream(uri)?.use { input ->
            temp.outputStream().use { output -> input.copyTo(output) }
        } ?: throw SpreadsheetException("This app can't read that file.")

        if (!name.contains('.')) name += guessExtension(temp)
        val workbook = SpreadsheetReader.read(temp, name)
        temp.delete()
        return Loaded(workbook, name)
    }

    private fun displayName(uri: Uri): String? = runCatching {
        getApplication<Application>().contentResolver
            .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
            }
    }.getOrNull()

    private fun guessExtension(file: File): String {
        val header = ByteArray(2)
        val read = file.inputStream().use { it.read(header) }
        val isZip = read == 2 && header[0] == 'P'.code.toByte() && header[1] == 'K'.code.toByte()
        return if (isZip) ".xlsx" else ".csv"
    }
}
