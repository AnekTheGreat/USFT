package com.usft.app.data

import android.util.Log
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * One published release: the app's version, what changed, and - when the release publishes one -
 * the page the app's screen is fetched from, and the version that page names.
 */
data class Update(
    val version: String,
    val notes: String,
    /** The release's `page.html`: a screen update, no installer involved. */
    val page: String? = null,
    /** The version the PAGE names (`USFT_PAGE`), never the release's own number. */
    val pageVersion: String? = null
)

/**
 * Over-the-air updates, the way SideCut does them: read what the newest release is, and when it
 * carries a newer page, fetch that page and swap it in place. Nothing is installed, nothing is
 * downloaded to the phone's Downloads folder, and no service worker or PWA is involved.
 *
 * The answer comes from a small manifest published with the release (`updates.json`): the version,
 * the page, its version and the notes. The GitHub API is the fallback for a release that predates
 * the manifest; there the page's version is read from the page itself.
 *
 * This is the app's only use of the network besides the page itself.
 */
object Updater {

    private const val TAG = "UsftUpdater"
    private const val REPO = "AnekTheGreat/USFT"

    /** `releases/latest/download/<asset>` always resolves to the newest release's copy. */
    private const val MANIFEST = "https://github.com/$REPO/releases/latest/download/updates.json"
    private const val DOWNLOADS = "https://github.com/$REPO/releases/download"
    private const val LATEST = "https://api.github.com/repos/$REPO/releases/latest"

    /** Runs [done] on a background thread. Null means "nothing newer", "offline", or "no answer". */
    fun check(done: (Update?) -> Unit) {
        Thread { done(fetch()) }.start()
    }

    /** A page, fetched whole. [limit] keeps a wrong URL from filling the phone. */
    fun download(url: String, limit: Int = PageStore.MAX_BYTES): ByteArray? = try {
        val c = open(url)
        if (c.responseCode != 200) {
            Log.w(TAG, "page answered ${c.responseCode}")
            null
        } else {
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            c.inputStream.use { input ->
                while (true) {
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (total > limit) break
                    out.write(buffer, 0, read)
                }
            }
            if (total == 0 || total > limit) null else out.toByteArray()
        }
    } catch (e: Exception) {
        Log.w(TAG, "page unreachable: ${e.javaClass.simpleName}")
        null
    }

    private fun open(url: String): HttpURLConnection =
        (URL(url).openConnection() as HttpURLConnection).apply {
            setRequestProperty("User-Agent", "USFT-Android")
            setRequestProperty("Accept", "application/json")
            connectTimeout = 12000
            readTimeout = 25000
            instanceFollowRedirects = true
        }

    private fun fetch(): Update? = fromManifest(manifestText()) ?: fromApi(apiText())

    private fun manifestText(): String? = try {
        val c = open(MANIFEST)
        val code = c.responseCode
        if (code == 200) c.inputStream.bufferedReader().use { it.readText() } else {
            Log.w(TAG, "no manifest at the newest release ($code)")
            null
        }
    } catch (e: Exception) {
        Log.w(TAG, "manifest unreachable: ${e.javaClass.simpleName}")
        null
    }

    /**
     * {"version":"1.0","apk":"USFT-1.0.apk","size":...,
     *  "notes":["..."],"page":"page.html","page_version":"1.0","page_url":"..."} - the same shape
     * SideCut's and My Hub's manifests carry.
     */
    private fun fromManifest(text: String?): Update? {
        if (text == null) return null
        return try {
            val j = JSONObject(text)
            val version = j.optString("version").removePrefix("v")
            if (version.isEmpty()) {
                Log.w(TAG, "the manifest names no version")
                return null
            }
            val notes = j.optJSONArray("notes")?.let { a ->
                (0 until a.length()).joinToString("\n") { a.optString(it) }
            } ?: j.optString("body", "")
            val page = j.optString("page_url").takeIf { it.isNotEmpty() }
            Update(
                version,
                notes,
                page,
                j.optString("page_version").takeIf { it.isNotEmpty() }
            )
        } catch (e: Exception) {
            Log.w(TAG, "unreadable manifest: ${e.javaClass.simpleName}")
            null
        }
    }

    private fun apiText(): String? = try {
        val c = open(LATEST)
        c.setRequestProperty("Accept", "application/vnd.github+json")
        val code = c.responseCode
        if (code == 200) c.inputStream.bufferedReader().use { it.readText() } else {
            Log.w(TAG, "api answered $code")
            null
        }
    } catch (e: Exception) {
        Log.w(TAG, "api unreachable: ${e.javaClass.simpleName}")
        null
    }

    /** The API fallback: the release's tag, notes and its page asset (its version is read later). */
    private fun fromApi(text: String?): Update? {
        if (text == null) return null
        return try {
            val j = JSONObject(text)
            val tag = j.optString("tag_name").removePrefix("v")
            if (tag.isEmpty()) return null
            var page: String? = null
            val assets = j.optJSONArray("assets")
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val a = assets.optJSONObject(i) ?: continue
                    val name = a.optString("name")
                    if (name == "page.html" || name == "USFT-page-$tag.html") {
                        page = a.optString("browser_download_url").takeIf { it.isNotEmpty() }
                        break
                    }
                }
            }
            if (page == null) {
                // release.yml always attaches page.html beside the APK.
                page = "$DOWNLOADS/v$tag/page.html"
            }
            Update(tag, j.optString("body", ""), page, null)
        } catch (e: Exception) {
            Log.w(TAG, "unreadable release: ${e.javaClass.simpleName}")
            null
        }
    }

    /** "1.10" is newer than "1.9": each part is compared as a number, never as text. */
    fun newer(a: String, b: String): Boolean {
        val x = a.split(".")
        val y = b.split(".")
        for (i in 0 until maxOf(x.size, y.size)) {
            val p = x.getOrNull(i)?.filter { it.isDigit() }?.toIntOrNull() ?: 0
            val q = y.getOrNull(i)?.filter { it.isDigit() }?.toIntOrNull() ?: 0
            if (p != q) return p > q
        }
        return false
    }
}
