package com.usft.app

import android.app.AlertDialog
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Base64
import android.util.Log
import android.view.WindowInsets
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.webkit.WebViewAssetLoader
import com.usft.app.data.PageStore
import com.usft.app.data.Update
import com.usft.app.data.Updater
import org.json.JSONObject
import java.io.ByteArrayOutputStream

/**
 * The shell: one WebView, one bridge, and the update that keeps the screen current.
 *
 * The screen itself is the page in `assets/index.html` - the same page the repository publishes -
 * so a wording change, a fix to the sheet reader or a new screen ship by replacing one file over
 * the air, exactly the way SideCut's screen updates. The APK only changes when this file or the
 * shell's own behaviour does.
 *
 * Two things guard the phone against a bad page, because the one failure that matters is an app
 * that opens to a blank screen and has no way to ask for a better one:
 *
 *  - [PageStore] refuses a download without the marker or without the promised version.
 *  - A page has to call back `ready()` after drawing. If it does not within [WATCHDOG] ms the
 *    stored copy is deleted and the bundled one is loaded, so the worst an update can do is put
 *    the shipped screen back on the phone.
 */
class MainActivity : ComponentActivity() {

    private lateinit var frame: FrameLayout
    private lateinit var web: WebView
    private lateinit var assets: WebViewAssetLoader
    private val main = Handler(Looper.getMainLooper())

    /** Set by the page's `ready()`, cleared on every load. */
    var ready = false
        private set

    /** True once the bundled page has been tried, so a broken build cannot reload for ever. */
    private var fellBack = false
    private var watchdog: Runnable? = null

    /** A file handed to us before the page could take it. */
    private var pending: Pair<String, ByteArray>? = null

    /** A spreadsheet made in the page, waiting for the phone to say where it goes. */
    private var saving: Pair<String, ByteArray>? = null

    /** The APK's own version, for the "a new build exists" case. */
    val appVersion: String = BuildConfig.VERSION_NAME

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // A page stored by an older install is dropped: the APK on the phone is the newer thing.
        PageStore.dropStale(this)

        frame = FrameLayout(this).apply { setBackgroundColor(background()) }
        assets = WebViewAssetLoader.Builder()
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .addPathHandler("/page/", WebViewAssetLoader.InternalStoragePathHandler(this, PageStore.dir(this)))
            .build()

        web = WebView(this).apply {
            setBackgroundColor(background())
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.databaseEnabled = true
            // The page comes through the asset loader, so file:// and content:// stay shut.
            settings.allowFileAccess = false
            settings.allowContentAccess = false
            webViewClient = object : WebViewClient() {
                override fun shouldInterceptRequest(
                    view: WebView?,
                    request: WebResourceRequest?
                ) = request?.url?.let { assets.shouldInterceptRequest(it) }

                override fun onPageFinished(view: WebView?, url: String?) = watch()

                override fun onReceivedError(
                    view: WebView?,
                    request: WebResourceRequest?,
                    error: WebResourceError?
                ) {
                    // A stored page that will not even load is the same case as one that never
                    // draws: the next start uses the bundled copy.
                    if (request?.isForMainFrame == true) watch()
                }

                override fun shouldOverrideUrlLoading(
                    view: WebView?,
                    request: WebResourceRequest?
                ): Boolean {
                    val url = request?.url?.toString() ?: return true
                    if (url.startsWith(ORIGIN)) return false
                    return openElsewhere(url)
                }
            }
        }
        web.addJavascriptInterface(Bridge(this), "Usft")
        frame.addView(
            web,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        setContentView(frame)
        bars()

        // The phone's back button asks the page first. Only the home screen answers "nothing to go
        // back to", and only then does the exit question appear.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() = back()
        })

        loadPage()
        openFrom(intent)
        // One quiet check per launch. A page update is installed and drawn without a question;
        // an app update is mentioned only when someone asks.
        checkUpdates(silent = true)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        openFrom(intent)
    }

    override fun onResume() {
        super.onResume()
        eval("window.usftResume&&window.usftResume()")
    }

    // ---- the page ----

    /** Load the stored page when there is one, the bundled page otherwise. */
    fun loadPage() {
        ready = false
        val path = if (PageStore.stored(this)) "/page/index.html" else "/assets/index.html"
        web.loadUrl(ORIGIN + path)
    }

    /** Start, or restart, the wait for the page to say it has drawn. */
    private fun watch() {
        ready = false
        watchdog?.let { main.removeCallbacks(it) }
        val check = Runnable { if (!ready) fallback() }
        watchdog = check
        main.postDelayed(check, WATCHDOG)
    }

    /** The page called `ready()`: it is a working screen, and the wait is over. */
    fun pageReady() {
        ready = true
        watchdog?.let { main.removeCallbacks(it) }
        val waiting = pending
        pending = null
        if (waiting != null) sendFile(waiting.first, waiting.second)
    }

    /**
     * The page loaded but never drew - a script error in a downloaded copy, most likely. The stored
     * copy is thrown away and the bundled one is loaded, which is the whole reason an over-the-air
     * page is safe to keep: it can always be taken back.
     */
    private fun fallback() {
        if (fellBack) return
        fellBack = true
        if (PageStore.stored(this)) {
            PageStore.clear(this)
            toast("USFT went back to the screen it ships with")
            loadPage()
        } else {
            toast("USFT could not draw its screen")
        }
    }

    /** Run a statement in the page. Safe to call from any thread, and before the page exists. */
    fun eval(js: String) = runOnUiThread {
        if (::web.isInitialized) web.evaluateJavascript(js, null)
    }

    fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    /** What the phone's back button does: ask the page, and only leave from the home screen. */
    private fun back() {
        if (!::web.isInitialized) {
            askExit()
            return
        }
        web.evaluateJavascript("(window.usftBack&&window.usftBack())||false") { result ->
            if (result != "true") askExit()
        }
    }

    private fun askExit() {
        if (isFinishing) return
        AlertDialog.Builder(this)
            .setTitle("Exit USFT?")
            .setMessage("Your files stay on the phone, and the next launch opens on your recent files.")
            .setPositiveButton("Exit") { _, _ -> finish() }
            .setNegativeButton("Stay", null)
            .show()
    }

    // ---- files ----

    /** A file opened from another app (tap an .xlsx, or Share → USFT). */
    private fun openFrom(intent: Intent?) {
        if (intent == null) return
        val action = intent.action
        if (action != Intent.ACTION_VIEW && action != Intent.ACTION_SEND) return
        val uri = intent.data ?: stream(intent) ?: return
        read(uri)
    }

    private fun stream(intent: Intent): Uri? =
        @Suppress("DEPRECATION")
        intent.getParcelableExtra(Intent.EXTRA_STREAM)

    /** The page's file button: the phone's own document picker. */
    fun pickFile() {
        runCatching { startActivityForResult(pickIntent(), PICK) }
            .onFailure { toast("This phone has no file picker") }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        when (requestCode) {
            PICK -> read(uri)
            SAVE -> write(uri)
        }
    }

    /**
     * The page made a spreadsheet and wants it kept: the phone's own save dialog picks the place,
     * so the file lands in Documents or Drive like any other, and nothing is left in a cache the
     * user cannot find. The bytes arrive as base64 because that is the only way across the bridge.
     */
    fun saveFile(name: String, base64: String) {
        Thread {
            val bytes = runCatching { Base64.decode(base64, Base64.DEFAULT) }.getOrNull()
            runOnUiThread {
                if (bytes == null) {
                    toast("That spreadsheet did not come through")
                    return@runOnUiThread
                }
                saving = name to bytes
                runCatching { startActivityForResult(saveIntent(name), SAVE) }
                    .onFailure {
                        saving = null
                        toast("This phone has nowhere to save files")
                    }
            }
        }.start()
    }

    private fun write(uri: Uri) {
        val (name, bytes) = saving ?: return
        saving = null
        Thread {
            val ok = runCatching {
                contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    ?: error("no stream")
            }.isSuccess
            runOnUiThread { toast(if (ok) "Saved $name" else "USFT could not save that file") }
        }.start()
    }

    private fun read(uri: Uri) {
        Thread {
            runCatching {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            val loaded = runCatching { readFile(uri) }.getOrNull()
            runOnUiThread {
                when {
                    loaded == null -> toast("USFT couldn't open that file")
                    ready -> sendFile(loaded.first, loaded.second)
                    else -> pending = loaded
                }
            }
        }.start()
    }

    private fun readFile(uri: Uri): Pair<String, ByteArray> {
        var name = displayName(uri) ?: uri.lastPathSegment?.substringAfterLast('/').orEmpty()
        if (name.isBlank()) name = "Spreadsheet"

        val out = ByteArrayOutputStream()
        contentResolver.openInputStream(uri)?.use { input ->
            val buffer = ByteArray(64 * 1024)
            var total = 0
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                total += read
                if (total > MAX_FILE) throw IllegalStateException("That file is too big to open here.")
                out.write(buffer, 0, read)
            }
        } ?: throw IllegalStateException("This app can't read that file.")

        val bytes = out.toByteArray()
        if (!name.contains('.')) name += guessExtension(bytes)
        return name to bytes
    }

    private fun displayName(uri: Uri): String? = runCatching {
        contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getString(0) else null
            }
    }.getOrNull()

    private fun guessExtension(bytes: ByteArray): String {
        val zip = bytes.size >= 2 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
        return if (zip) ".xlsx" else ".csv"
    }

    /**
     * Hand a workbook to the page in base64 pieces, so a multi-megabyte file is never one long
     * string across the bridge.
     */
    private fun sendFile(name: String, bytes: ByteArray) {
        val encoded = Base64.encodeToString(bytes, Base64.NO_WRAP)
        eval("window.usftStart&&window.usftStart(${JSONObject.quote(name)})")
        var index = 0
        while (index < encoded.length) {
            val end = minOf(index + CHUNK, encoded.length)
            eval("window.usftChunk&&window.usftChunk('${encoded.substring(index, end)}')")
            index = end
        }
        eval("window.usftEnd&&window.usftEnd()")
    }

    private fun saveIntent(name: String): Intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
        addCategory(Intent.CATEGORY_OPENABLE)
        type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
        putExtra(Intent.EXTRA_TITLE, name)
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
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }

    private fun openElsewhere(url: String): Boolean {
        val scheme = Uri.parse(url).scheme?.lowercase() ?: return true
        if (scheme != "http" && scheme != "https" && scheme != "mailto" && scheme != "tel") return true
        return runCatching {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            true
        }.getOrDefault(true)
    }

    // ---- updates ----

    /**
     * Ask GitHub what is newest. A newer page is the ordinary update: it is fetched and swapped in
     * place with nothing installed, the way SideCut's screen updates. The APK is never downloaded
     * here; if the shell itself changed, the release page is the way to it.
     */
    fun checkUpdates(silent: Boolean) {
        if (!silent) eval("usftToast('Checking for updates…')")
        Updater.check { update -> runOnUiThread { offered(update, silent) } }
    }

    private fun offered(update: Update?, silent: Boolean) {
        val running = PageStore.running(this)
        val page = update?.page
        if (update != null && page != null) {
            val target = update.pageVersion
            if (target != null && Updater.newer(target, running)) {
                applyPage(page, target, silent)
                return
            }
            // A release without a page version: the file names its own, but a silent launch must
            // not download the same page every time.
            if (target == null && !silent) {
                applyPage(page, null, silent)
                return
            }
        }
        // The screen is what updates by itself. When the shell itself is newer, the release page
        // is the way to a new APK - and that only when someone asked.
        if (update != null && Updater.newer(update.version, appVersion)) {
            if (!silent) {
                eval("usftToast('USFT ${update.version} comes with a new shell')")
                openRelease(update.version)
            }
            return
        }
        if (!silent) eval("usftToast('USFT $running is the newest there is')")
    }

    private fun applyPage(url: String, expected: String?, silent: Boolean) {
        Thread {
            val bytes = Updater.download(url)
            var arrived: String? = null
            if (bytes != null) {
                val version = expected ?: PageStore.versionOf(String(bytes, Charsets.UTF_8))
                if (version != null && Updater.newer(version, PageStore.running(this)) &&
                    PageStore.save(this, bytes, version)
                ) {
                    arrived = version
                }
            }
            runOnUiThread {
                if (arrived != null) {
                    loadPage()
                    toast("USFT's screen updated to $arrived")
                } else if (!silent) {
                    toast("That update did not arrive in one piece")
                }
            }
        }.start()
    }

    private fun openRelease(version: String) {
        runCatching {
            startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://github.com/AnekTheGreat/USFT/releases/tag/v$version")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }

    // ---- the bars ----

    private fun background(): Int = Color.parseColor(if (night()) "#0c0d1c" else "#f5f5fb")

    private fun night(): Boolean =
        (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    /** The page is padded by the system bars and the keyboard instead of drawn under them. */
    private fun bars() {
        @Suppress("DEPRECATION")
        runCatching { window.statusBarColor = background() }
        @Suppress("DEPRECATION")
        runCatching { window.navigationBarColor = background() }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            frame.setOnApplyWindowInsetsListener { view, insets ->
                val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.ime())
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                insets
            }
        }
    }

    private companion object {
        /** Where the page is served from: a real HTTPS origin, so storage and IndexedDB work. */
        const val ORIGIN = "https://appassets.androidplatform.net"

        /** How long a page gets to draw before the bundled copy is put back. */
        const val WATCHDOG = 9000L

        const val PICK = 41
        const val SAVE = 42
        const val CHUNK = 400_000
        const val MAX_FILE = 60L * 1024 * 1024
    }
}
