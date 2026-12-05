package com.usft.app.data

import android.content.Context

/** The handful of values USFT keeps between launches. */
class Prefs(context: Context) {

    private val store = context.getSharedPreferences("usft", Context.MODE_PRIVATE)

    /** The last version whose What's new popup was dismissed, or null on a fresh install. */
    var lastSeenVersion: String?
        get() = store.getString(KEY_LAST_SEEN, null)
        set(value) {
            store.edit().putString(KEY_LAST_SEEN, value).apply()
        }

    private companion object {
        const val KEY_LAST_SEEN = "lastSeenVersion"
    }
}
