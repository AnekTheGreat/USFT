package com.usft.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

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
    data class Ready(
        val info: UpdateInfo,
        val apk: File,
        val sameSignature: Boolean?,
        val permissionNeeded: Boolean = false
    ) : UpdateState
    data class Failed(val message: String) : UpdateState
}

class UpdateException(message: String) : Exception(message)

/**
 * Over-the-air updates, the Android version: ask GitHub for the newest release, download its APK,
 * check it is signed like the copy already on the phone, then hand it to the system installer.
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

    /** Blocking. Downloads to cache/updates and reports 0f..1f as it goes. */
    fun download(context: Context, info: UpdateInfo, onProgress: (Float) -> Unit): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "USFT-${info.version}.apk")
        val part = File(dir, "USFT-${info.version}.part")
        if (part.exists()) part.delete()

        val connection = (URL(info.apkUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            setRequestProperty("Accept", "application/octet-stream")
            setRequestProperty("User-Agent", "USFT-Android")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw UpdateException("GitHub answered $code while downloading.")
            val total = if (connection.contentLengthLong > 0) {
                connection.contentLengthLong
            } else {
                info.sizeBytes
            }
            connection.inputStream.use { input ->
                part.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) onProgress((done.toFloat() / total).coerceIn(0f, 1f))
                    }
                }
            }
        } finally {
            connection.disconnect()
        }

        if (part.length() < 4096) {
            part.delete()
            throw UpdateException("The download stopped early. Try again.")
        }
        if (target.exists()) target.delete()
        if (!part.renameTo(target)) throw UpdateException("Couldn't save the update file.")
        return target
    }

    /**
     * True when the downloaded APK carries the same signing certificate as the installed app,
     * false when it doesn't (Android would refuse the install), null when it can't be read.
     */
    fun signatureMatches(context: Context, apk: File): Boolean? {
        val archive = archiveInfo(context.packageManager, apk) ?: return null
        val installed = installedInfo(context) ?: return null
        val archiveDigests = digests(archive)
        val installedDigests = digests(installed)
        if (archiveDigests.isEmpty() || installedDigests.isEmpty()) return null
        return archiveDigests == installedDigests
    }

    /** Android 8+ needs a per-app grant before an app may open a package installer. */
    fun canInstall(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    fun openInstallPermissionSettings(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            context.startActivity(
                Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    fun install(context: Context, apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, INSTALLER)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }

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

    private fun archiveInfo(manager: PackageManager, apk: File): PackageInfo? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            manager.getPackageArchiveInfo(
                apk.absolutePath,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            manager.getPackageArchiveInfo(apk.absolutePath, PackageManager.GET_SIGNATURES)
        }

    private fun installedInfo(context: Context): PackageInfo? = runCatching {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(
                context.packageName,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong())
            )
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        }
    }.getOrNull()

    private fun digests(info: PackageInfo): Set<String> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            info.signingInfo?.apkContentsSigners ?: info.signingInfo?.signingCertificateHistory
        } else {
            @Suppress("DEPRECATION")
            info.signatures
        }
        return signatures.orEmpty().mapTo(mutableSetOf()) { signature ->
            MessageDigest.getInstance("SHA-256")
                .digest(signature.toByteArray())
                .joinToString("") { byte -> "%02x".format(byte) }
        }
    }
}
