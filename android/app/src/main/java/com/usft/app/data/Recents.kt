package com.usft.app.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class RecentFile(val uri: String, val name: String, val openedAt: Long)

/** Recently opened files, kept in shared preferences so they survive restarts. */
class Recents(context: Context) {

    private val prefs = context.getSharedPreferences("usft", Context.MODE_PRIVATE)

    fun list(): List<RecentFile> {
        val raw = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index ->
                val item = array.optJSONObject(index) ?: return@mapNotNull null
                val uri = item.optString("uri").takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                RecentFile(uri, item.optString("name", "Spreadsheet"), item.optLong("at", 0L))
            }
        }.getOrDefault(emptyList())
    }

    fun touch(uri: String, name: String) {
        val entry = RecentFile(uri, name, System.currentTimeMillis())
        save((listOf(entry) + list().filterNot { it.uri == uri }).take(MAX))
    }

    fun remove(uri: String) {
        save(list().filterNot { it.uri == uri })
    }

    private fun save(files: List<RecentFile>) {
        val array = JSONArray()
        files.forEach { file ->
            array.put(
                JSONObject()
                    .put("uri", file.uri)
                    .put("name", file.name)
                    .put("at", file.openedAt)
            )
        }
        prefs.edit().putString(KEY, array.toString()).apply()
    }

    private companion object {
        const val KEY = "recents"
        const val MAX = 12
    }
}
