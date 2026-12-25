package com.wateruse.weartube.data

import android.content.Context
import android.net.Uri
import android.webkit.MimeTypeMap
import java.io.File
import java.util.UUID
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

    /**
     * Copy the chosen file into the app's private offline directory. This makes
     * an imported track independent from a cloud/document provider afterwards.
     */
    fun importTrack(context: Context, source: Uri, title: String): Track = synchronized(lock) {
        val directory = File(context.filesDir, "offline-music").apply { mkdirs() }
        val mime = context.contentResolver.getType(source).orEmpty()
        val extension = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
            ?: title.substringAfterLast('.', "audio").takeIf { it.length in 2..6 }
            ?: "audio"
        val target = File(directory, "track_${UUID.randomUUID()}.$extension")
        val input = context.contentResolver.openInputStream(source)
            ?: throw IllegalStateException("The selected audio file could not be opened.")
        input.use { stream ->
            target.outputStream().buffered().use { output -> stream.copyTo(output) }
        }
        val track = Track(Uri.fromFile(target).toString(), title.ifBlank { "Local audio" })
        val current = tracks().filterNot { it.uri == track.uri }.toMutableList()
        current.add(0, track)
        save(current.take(200))
        track
    }

    fun remove(context: Context, uri: String) = synchronized(lock) {
        val file = runCatching { File(Uri.parse(uri).path.orEmpty()) }.getOrNull()
        val offlineDir = File(context.filesDir, "offline-music").canonicalFile
        if (file != null) {
            val canonical = runCatching { file.canonicalFile }.getOrNull()
            if (canonical?.parentFile == offlineDir) canonical.delete()
        }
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
