package com.wateruse.weartube.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

/**
 * User-owned audio files imported through Android's Storage Access Framework.
 * Only content URIs are stored; the underlying media stays where the user put it.
 */
object OfflineLibrary {
    data class Track(val uri: String, val title: String)

    private const val PREFS = "weartube_offline"
    private const val KEY_TRACKS = "tracks"
    private val lock = Any()
    private lateinit var prefs: android.content.SharedPreferences

    fun init(context: Context) {
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    }

    fun tracks(): List<Track> = synchronized(lock) {
        val raw = prefs.getString(KEY_TRACKS, "[]") ?: "[]"
        runCatching {
            val json = JSONArray(raw)
            buildList {
                for (i in 0 until json.length()) {
                    val item = json.optJSONObject(i) ?: continue
                    val uri = item.optString("uri")
                    if (uri.isNotBlank()) add(Track(uri, item.optString("title").ifBlank { "Local audio" }))
                }
            }
        }.getOrDefault(emptyList())
    }

    fun add(uri: Uri, title: String) = synchronized(lock) {
        val current = tracks().filterNot { it.uri == uri.toString() }.toMutableList()
        current.add(0, Track(uri.toString(), title.ifBlank { "Local audio" }))
        save(current.take(200))
    }

    fun remove(uri: String) = synchronized(lock) {
        save(tracks().filterNot { it.uri == uri })
    }

    private fun save(items: List<Track>) {
        val json = JSONArray()
        items.forEach { track ->
            json.put(JSONObject().put("uri", track.uri).put("title", track.title))
        }
        prefs.edit().putString(KEY_TRACKS, json.toString()).apply()
    }
}
