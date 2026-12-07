package com.usft.app.data

import android.content.Context
import java.io.File

/**
 * The page USFT draws, and the over-the-air copy of it.
 *
 * The screen is a web page: the APK carries a copy in assets, and a newer copy replaces it without
 * Play and without an installer - the way SideCut, MeasureT and My Hub have always updated. The
 * page version has its own clock (`USFT_PAGE`), separate from the app's `versionName`, so a screen
 * can move without a new build and a build can ship without touching the screen.
 *
 * Three rules make that safe:
 *
 *  - Only a page carrying [MARK] and a `USFT_PAGE` is accepted. GitHub answers an error with a
 *    perfectly valid download, and a page that is not the page would otherwise become the only
 *    screen the app can draw.
 *  - A new APK wins: a page stored before this install is deleted, so the screen a phone draws is
 *    never older than the code around it.
 *  - [clear] exists because the shell watches for the first draw: a page that loads but never says
 *    it is up is thrown away and the bundled copy is drawn instead.
 *
 * The stored copy lives in the app's own files and is replaced by a rename, so a half-written
 * download is never served.
 */
object PageStore {

    /** Every copy carries this word; a download without it is not USFT's screen. */
    const val MARK = "usft-page"

    /** A page is one file of about 300 KB. Anything this size is a wrong URL, not an update. */
    const val MAX_BYTES = 8 * 1024 * 1024

    private const val DIR = "page"
    private const val NAME = "index.html"

    fun dir(ctx: Context): File = File(ctx.filesDir, DIR).apply { mkdirs() }

    fun file(ctx: Context): File = File(dir(ctx), NAME)

    /** Whether an over-the-air copy is being served instead of the bundled one. */
    fun stored(ctx: Context): Boolean = file(ctx).let { it.isFile && it.length() > 0L }

    /** The version a page names - `USFT_PAGE='1.0'` - or null when it names none. */
    fun versionOf(text: String): String? =
        Regex("USFT_PAGE\\s*=\\s*[\"']([0-9][^\"']*)[\"']").find(text)?.groupValues?.get(1)

    /** The version running on this phone, for the update comparison and the page's own footer. */
    fun running(ctx: Context): String {
        val text = try {
            if (stored(ctx)) file(ctx).readText() else bundled(ctx)
        } catch (e: Exception) {
            return "0"
        }
        return versionOf(text) ?: "0"
    }

    private fun bundled(ctx: Context): String =
        ctx.assets.open(NAME).bufferedReader().use { it.readText() }

    /**
     * Take a downloaded page as the one to draw from now on. [version] is what the release
     * promised; a file that names another version, or carries no marker, is refused rather than
     * installed - the release and the page must agree about what just arrived.
     */
    fun save(ctx: Context, bytes: ByteArray, version: String): Boolean {
        if (bytes.isEmpty() || bytes.size > MAX_BYTES) return false
        val text = try {
            String(bytes, Charsets.UTF_8)
        } catch (e: Exception) {
            return false
        }
        if (!text.contains(MARK)) return false
        if (versionOf(text) != version) return false
        return try {
            val d = dir(ctx)
            val tmp = File(d, "$NAME.tmp")
            tmp.writeBytes(bytes)
            val target = file(ctx)
            if (target.exists()) target.delete()
            val placed = tmp.renameTo(target)
            if (!placed) tmp.delete()
            placed
        } catch (e: Exception) {
            false
        }
    }

    /** Throw the stored page away; the bundled one is drawn from the next start. */
    fun clear(ctx: Context) {
        try {
            file(ctx).delete()
        } catch (e: Exception) {
        }
    }

    /**
     * A page stored before this APK was installed is dropped: an install is newer than anything it
     * replaced, and a screen must not outlive the code that was meant to run it.
     */
    fun dropStale(ctx: Context) {
        if (!stored(ctx)) return
        val installed = try {
            ctx.packageManager.getPackageInfo(ctx.packageName, 0).lastUpdateTime
        } catch (e: Exception) {
            0L
        }
        if (installed > 0L && file(ctx).lastModified() < installed) clear(ctx)
    }
}
