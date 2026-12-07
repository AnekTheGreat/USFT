package com.usft.app

import android.webkit.JavascriptInterface
import android.widget.Toast
import com.usft.app.data.PageStore

/**
 * What the page may ask the phone to do: say it has drawn, open a file, check for a new screen, and
 * get out of the way. It is deliberately small - the page owns the app, this owns the hand-offs the
 * web cannot do by itself.
 *
 * Every method arrives on a background thread and hands the work to the UI thread before it touches
 * a WebView or an activity.
 */
class Bridge(private val activity: MainActivity) {

    /** The page has drawn. Without this within the shell's watchdog, the page is thrown away. */
    @JavascriptInterface
    fun ready() = activity.runOnUiThread { activity.pageReady() }

    /** The page version now running, so the page's own footer can never disagree with the shell. */
    @JavascriptInterface
    fun pageVersion(): String = PageStore.running(activity)

    @JavascriptInterface
    fun appVersion(): String = activity.appVersion

    /** The footer's "Check for updates", answered with a toast or a new screen. */
    @JavascriptInterface
    fun checkUpdates() = activity.runOnUiThread { activity.checkUpdates(silent = false) }

    /** The page's file button: the phone's own document picker, then the file lands back in the page. */
    @JavascriptInterface
    fun pickFile() = activity.runOnUiThread { activity.pickFile() }

    /** A spreadsheet made in the page: the phone's save dialog decides where it is kept. */
    @JavascriptInterface
    fun saveFile(name: String, base64: String) = activity.saveFile(name, base64)

    @JavascriptInterface
    fun toast(message: String) = activity.runOnUiThread {
        Toast.makeText(activity, message, Toast.LENGTH_SHORT).show()
    }

    @JavascriptInterface
    fun exit() = activity.runOnUiThread { activity.finish() }
}
