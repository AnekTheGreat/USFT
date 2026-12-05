package com.usft.app.data

import android.app.DownloadManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** A newer build published on GitHub Releases. */
data class UpdateInfo(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val pageUrl: String,
    val sizeBytes: Long
)

/** What the Updates card is showing right now. */
sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    data object UpToDate : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val info: UpdateInfo, val progress: Float) : UpdateState
    data class Downloaded(val info: UpdateInfo) : UpdateState
    data class Failed(val message: String) : UpdateState
}

/** Where Android's downloader has got to with the APK. */
data class DownloadSnapshot(val status: Int, val progress: Float, val reason: Int)

class UpdateException(message: String) : Exception(message)

/**
 * Over-the-air updates, the Android version: ask GitHub for the newest release, then hand the APK
 * to Android's own downloader. The system installs the file from its notification, so USFT never
 * holds REQUEST_INSTALL_PACKAGES — an app that installs apps is what Play Protect blocks.
 */
object Updater {

    private const val OWNER = "AnekTheGreat"
    private const val REPO = "USFT"
    private const val LATEST = "https://api.github.com/repos/$OWNER/$REPO/releases/latest"
    private const val INSTALLER = "application/vnd.android.package-archive"

    /** Blocking. Returns the newer release, or null when this build is already the newest. */
    fun check(current: String): UpdateInfo? {
        val root = JSONObject(request(LATEST))
        val tag = clean(root.optString("tag_name")).removePrefix("v").removePrefix("V").trim()
        if (tag.isBlank()) throw UpdateException("The newest release has no version on it.")

        val page = clean(root.optString("html_url"))
            .ifBlank { "https://github.com/$OWNER/$REPO/releases" }
        val notes = clean(root.optString("body"))

        var apkUrl: String? = null
        var size = 0L
        val assets = root.optJSONArray("assets")
        if (assets != null) {
            for (index in 0 until assets.length()) {
                val asset = assets.optJSONObject(index) ?: continue
                if (!asset.optString("name").endsWith(".apk", ignoreCase = true)) continue
                apkUrl = clean(asset.optString("browser_download_url")).ifBlank { null }
                size = asset.optLong("size", 0L)
                break
            }
        }
        if (apkUrl == null) throw UpdateException("v$tag is published without an APK attached.")
        if (compareVersions(tag, current) <= 0) return null
        return UpdateInfo(tag, notes, apkUrl, page, size)
    }

    /**
     * Puts the APK in Downloads with Android's downloader, not in the app's own cache. The download
     * keeps going when the app is closed, the notification installs it, and no permission is asked.
     */
    fun enqueueDownload(context: Context, info: UpdateInfo): Long {
        val request = DownloadManager.Request(Uri.parse(info.apkUrl))
            .setTitle("USFT ${info.version}")
            .setDescription("Update package")
            .setMimeType(INSTALLER)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(true)
            .setAllowedOverRoaming(false)
            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, apkName(info))
        return runCatching { manager(context).enqueue(request) }
            .getOrElse { throw UpdateException("The phone's downloader didn't take the file.") }
    }

    /** Null when the downloader no longer knows the request (cleared from Downloads, app data wiped). */
    fun snapshot(context: Context, id: Long): DownloadSnapshot? {
        val cursor = runCatching {
            manager(context).query(DownloadManager.Query().setFilterById(id))
        }.getOrNull() ?: return null
        cursor.use {
            if (!it.moveToFirst()) return null
            val status = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val total = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val done = it.getLong(it.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val reason = it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON))
            val progress = if (total > 0) (done.toFloat() / total).coerceIn(0f, 1f) else 0f
            return DownloadSnapshot(status, progress, reason)
        }
    }

    /** Opens the system Downloads screen, where the APK installs with a tap. */
    fun openDownloads(context: Context) {
        runCatching {
            context.startActivity(
                Intent(DownloadManager.ACTION_VIEW_DOWNLOADS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun apkName(info: UpdateInfo): String = "USFT-${info.version}.apk"

    private fun manager(context: Context): DownloadManager =
        context.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager

    private fun request(url: String): String {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "USFT-Android")
        }
        return try {
            when (val code = connection.responseCode) {
                404 -> throw UpdateException("No release has been published yet.")
                403, 429 -> throw UpdateException("GitHub is limiting update checks. Try again in a minute.")
                !in 200..299 -> throw UpdateException("GitHub answered $code.")
                else -> connection.inputStream.bufferedReader().use { it.readText() }
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun clean(value: String): String =
        if (value.isBlank() || value == "null") "" else value.trim()

    private fun compareVersions(a: String, b: String): Int {
        val left = numbers(a)
        val right = numbers(b)
        for (index in 0 until maxOf(left.size, right.size)) {
            val one = left.getOrElse(index) { 0 }
            val other = right.getOrElse(index) { 0 }
            if (one != other) return one.compareTo(other)
        }
        return 0
    }

    private fun numbers(version: String): List<Int> =
        Regex("\\d+").findAll(version).map { it.value.toIntOrNull() ?: 0 }.toList()
}
