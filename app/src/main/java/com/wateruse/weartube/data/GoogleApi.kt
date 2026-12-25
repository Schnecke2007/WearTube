package com.wateruse.weartube.data

import android.util.Log
import okhttp3.Request
import org.json.JSONObject
import java.io.IOException

/**
 * YouTube Data API v3 account access. Tokens come from the Google device-code
 * authorization flow and are passed explicitly; no second sign-in mechanism
 * or shared global token is used.
 */
object GoogleApi {
    private const val BASE = "https://www.googleapis.com/youtube/v3"

    private fun get(url: String, accessToken: String): JSONObject {
        val request = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer " + accessToken)
            .build()
        Net.client.newCall(request).execute().use { response ->
            if (response.code == 401) {
                TvAuth.invalidateAccessToken()
                throw IOException("Google rejected the access token; it will be refreshed on retry.")
            }
            if (!response.isSuccessful) throw IOException("YouTube Data API HTTP " + response.code)
            return JSONObject(response.body?.string().orEmpty())
        }
    }

    /** The signed-in account's channel subscriptions (first 50). */
    fun mySubscriptions(accessToken: String): List<Channel> {
        val out = ArrayList<Channel>()
        try {
            val response = get(
                "$BASE/subscriptions?part=snippet&mine=true&maxResults=50&order=unread",
                accessToken,
            )
            val items = response.optJSONArray("items") ?: return out
            for (i in 0 until items.length()) {
                val snippet = items.optJSONObject(i)?.optJSONObject("snippet") ?: continue
                val channelId = snippet.optJSONObject("resourceId")?.optString("channelId").orEmpty()
                if (channelId.isEmpty()) continue
                out.add(
                    Channel(
                        id = channelId,
                        title = snippet.optString("title"),
                        thumb = snippet.optJSONObject("thumbnails")
                            ?.optJSONObject("medium")?.optString("url")
                            ?: snippet.optJSONObject("thumbnails")
                                ?.optJSONObject("default")?.optString("url").orEmpty(),
                    )
                )
            }
        } catch (error: Exception) {
            Log.w("SchneckeAuth", "mySubscriptions failed: " + error.message)
        }
        return out
    }

    /** The signed-in account's own playlists (first 50). */
    fun myPlaylists(accessToken: String): List<Playlist> {
        val out = ArrayList<Playlist>()
        try {
            val response = get(
                "$BASE/playlists?part=snippet,contentDetails&mine=true&maxResults=50",
                accessToken,
            )
            val items = response.optJSONArray("items") ?: return out
            for (i in 0 until items.length()) {
                val item = items.optJSONObject(i) ?: continue
                val id = item.optString("id")
                if (id.isEmpty()) continue
                val snippet = item.optJSONObject("snippet")
                out.add(
                    Playlist(
                        id = id,
                        title = snippet?.optString("title").orEmpty(),
                        count = item.optJSONObject("contentDetails")?.optInt("itemCount")?.toString().orEmpty(),
                        thumb = snippet?.optJSONObject("thumbnails")
                            ?.optJSONObject("medium")?.optString("url").orEmpty(),
                    )
                )
            }
        } catch (error: Exception) {
            Log.w("SchneckeAuth", "myPlaylists failed: " + error.message)
        }
        return out
    }
}
