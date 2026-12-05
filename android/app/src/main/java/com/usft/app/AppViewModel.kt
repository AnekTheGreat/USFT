package com.usft.app

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.usft.app.data.RecentFile
import com.usft.app.data.Recents
import com.usft.app.data.SpreadsheetException
import com.usft.app.data.SpreadsheetReader
import com.usft.app.data.Workbook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class AppViewModel(application: Application) : AndroidViewModel(application) {

    private val recents = Recents(application)

    var recentFiles by mutableStateOf(recents.list())
        private set

    var workbook by mutableStateOf<Workbook?>(null)
        private set

    var loading by mutableStateOf(false)
        private set

    var error by mutableStateOf<String?>(null)
        private set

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
