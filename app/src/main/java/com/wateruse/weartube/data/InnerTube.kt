package com.wateruse.weartube.data

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale

/**
 * Raw InnerTube (youtubei/v1) transport.
 *
 * YouTube Music search/catalogue stays on WEB_REMIX. Stream resolution uses the
 * proven upstream WearTube Android/iOS player clients in their original order;
 * the TV account token is used only for TVHTML5 account feeds/actions.
 */
object InnerTube {

    private val JSON = "application/json".toMediaType()
    private const val BASE = "https://www.youtube.com/youtubei/v1"
    private const val MUSIC_BASE = "https://music.youtube.com/youtubei/v1"
    private const val MUSIC_VERSION = "1.20260302.03.01"
    private const val MUSIC_CLIENT_ID = "67"
    private const val MUSIC_SONG_FILTER = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"

    data class PlayerClient(
        val name: String,
        val version: String,
        val headerId: String,
        val ua: String,
        val baseUrl: String = BASE,
        val origin: String = "https://www.youtube.com",
        val referer: String = "https://www.youtube.com/",
        val useVisitorData: Boolean = false,
    )

    /** Original WearTube player clients: Android first, then the pinned iOS fallbacks. */
    val playerClients = listOf(
        PlayerClient("ANDROID", "20.10.38", "3", "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip"),
        PlayerClient("IOS", "20.10.4", "5", iosUserAgent("20.10.4")),
        PlayerClient("IOS", "21.32.4", "5", iosUserAgent("21.32.4")),
    )

    private const val WEB_VERSION = "2.20250612.01.00"
    private const val WEB_UA =
        "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Safari/537.36"

    private fun hl(): String = Locale.getDefault().language.ifBlank { "en" }
    private fun gl(): String = Locale.getDefault().country.ifBlank { "US" }

    fun iosUserAgent(version: String) =
        "com.google.ios.youtube/$version (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"

    private fun webContext(): JSONObject = JSONObject().put(
        "client", JSONObject()
            .put("clientName", "WEB")
            .put("clientVersion", WEB_VERSION)
            .put("hl", hl())
            .put("gl", gl())
            .put("userAgent", WEB_UA)
            .put("platform", "DESKTOP")
    )

    private fun musicContext(): JSONObject = JSONObject().put(
        "client", JSONObject()
            .put("clientName", "WEB_REMIX")
            .put("clientVersion", MUSIC_VERSION)
            .put("hl", hl())
            .put("gl", gl())
            .put("userAgent", WEB_UA)
            .put("platform", "DESKTOP")
    )

    private fun musicPost(endpoint: String, body: JSONObject): JSONObject {
        val req = Request.Builder()
            .url("$MUSIC_BASE/$endpoint?prettyPrint=false")
            .post(body.toString().toRequestBody(JSON))
            .header("Content-Type", "application/json")
            .header("User-Agent", WEB_UA)
            .header("X-YouTube-Client-Name", MUSIC_CLIENT_ID)
            .header("X-YouTube-Client-Version", MUSIC_VERSION)
            .header("Origin", "https://music.youtube.com")
            .header("Referer", "https://music.youtube.com/")
            .header("X-Origin", "https://music.youtube.com")
            .header("X-Goog-Api-Format-Version", "1")
            .build()
        Net.client.newCall(req).execute().use { response ->
            if (!response.isSuccessful) throw IOException("$endpoint HTTP " + response.code)
            return JSONObject(response.body!!.string())
        }
    }

    private fun playerContext(client: PlayerClient): JSONObject {
        val context = JSONObject()
            .put("clientName", client.name)
            .put("clientVersion", client.version)
            .put("hl", hl())
            .put("gl", gl())
            .put("userAgent", client.ua)

        if (client.name.startsWith("IOS")) {
            context.put("deviceMake", "Apple")
                .put("deviceModel", "iPhone16,2")
                .put("osName", "iPhone")
                .put("osVersion", "18.3.2.22D82")
        } else {
            context.put("osName", "Android")
                .put("osVersion", "14")
                .put("androidSdkVersion", 34)
        }
        return JSONObject().put("client", context)
    }

    private fun post(endpoint: String, body: JSONObject, web: Boolean, client: PlayerClient? = null): JSONObject {
        val builder = Request.Builder()
            .url("$BASE/$endpoint?prettyPrint=false")
            .post(body.toString().toRequestBody(JSON))
            .header("Content-Type", "application/json")
        if (web) {
            builder.header("User-Agent", WEB_UA)
                .header("X-YouTube-Client-Name", "1")
                .header("X-YouTube-Client-Version", WEB_VERSION)
                .header("Origin", "https://www.youtube.com")
                .header("Referer", "https://www.youtube.com/")
            // No account token is attached to anonymous catalogue/player requests.
        } else {
            builder.header("User-Agent", client!!.ua)
                .header("X-YouTube-Client-Name", client.headerId)
                .header("X-YouTube-Client-Version", client.version)
        }
        Net.client.newCall(builder.build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("$endpoint HTTP " + response.code)
            return JSONObject(response.body!!.string())
        }
    }

    fun player(videoId: String, client: PlayerClient): JSONObject {
        val body = JSONObject()
            .put("context", playerContext(client))
            .put("videoId", videoId)
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)
        return post("player", body, web = false, client = client)
    }

    /** Search the YouTube Music catalogue; songs only. */
    fun search(query: String, params: String? = MUSIC_SONG_FILTER): JSONObject {
        val body = JSONObject().put("context", musicContext()).put("query", query)
        if (params != null) body.put("params", params)
        return musicPost("search", body)
    }

    fun searchContinuation(token: String): JSONObject =
        musicPost("search", JSONObject().put("context", musicContext()).put("continuation", token))

    fun browse(browseId: String, params: String? = null): JSONObject {
        val body = JSONObject().put("context", musicContext()).put("browseId", browseId)
        if (params != null) body.put("params", params)
        return musicPost("browse", body)
    }

    fun browseContinuation(token: String): JSONObject =
        musicPost("browse", JSONObject().put("context", musicContext()).put("continuation", token))

    private const val TV_VERSION = "7.20250101.00.00"
    private const val TV_UA =
        "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version,gzip(gfe) (unlike Gecko) v8/8.8.278.8-jit gles Starboard/13"

    /** Authenticated write against the TVHTML5 client. */
    fun tvAction(endpoint: String, body: JSONObject): Boolean {
        val token = TvAuth.accessToken ?: return false
        body.put(
            "context",
            JSONObject().put(
                "client", JSONObject()
                    .put("clientName", "TVHTML5")
                    .put("clientVersion", TV_VERSION)
                    .put("hl", hl())
                    .put("gl", gl())
            )
        )
        val request = Request.Builder()
            .url("$BASE/$endpoint?prettyPrint=false")
            .post(body.toString().toRequestBody(JSON))
            .header("Content-Type", "application/json")
            .header("User-Agent", TV_UA)
            .header("X-YouTube-Client-Name", "7")
            .header("X-YouTube-Client-Version", TV_VERSION)
            .header("Authorization", "Bearer $token")
            .build()
        return try {
            Net.client.newCall(request).execute().use { response ->
                android.util.Log.i("WTAuth", "tvAction $endpoint -> HTTP " + response.code)
                response.isSuccessful
            }
        } catch (error: Exception) {
            android.util.Log.w("WTAuth", "tvAction $endpoint failed: " + error.message)
            false
        }
    }

    fun subscribeAccount(channelId: String): Boolean =
        tvAction(
            "subscription/subscribe",
            JSONObject()
                .put("channelIds", JSONArray().put(channelId))
                .put("params", "EgIIAhgA")
        )

    fun unsubscribeAccount(channelId: String): Boolean =
        tvAction(
            "subscription/unsubscribe",
            JSONObject()
                .put("channelIds", JSONArray().put(channelId))
                .put("params", "CgIIAhgA")
        )

    /** Account feeds and libraries require the matching TVHTML5 client context. */
    fun tvBrowse(browseId: String, params: String? = null, continuation: String? = null): JSONObject {
        val token = TvAuth.accessToken ?: throw IOException("not signed in to TV client")
        val context = JSONObject().put(
            "client", JSONObject()
                .put("clientName", "TVHTML5")
                .put("clientVersion", TV_VERSION)
                .put("hl", hl())
                .put("gl", gl())
                .put("userAgent", TV_UA)
                .put("platform", "TV")
        )
        val body = JSONObject().put("context", context)
        if (continuation != null) body.put("continuation", continuation) else body.put("browseId", browseId)
        if (params != null) body.put("params", params)

        val request = Request.Builder()
            .url("$BASE/browse?prettyPrint=false")
            .post(body.toString().toRequestBody(JSON))
            .header("Content-Type", "application/json")
            .header("User-Agent", TV_UA)
            .header("X-YouTube-Client-Name", "7")
            .header("X-YouTube-Client-Version", TV_VERSION)
            .header("Authorization", "Bearer $token")
            .header("Origin", "https://www.youtube.com")
            .build()
        Net.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("tvBrowse HTTP " + response.code)
            return JSONObject(response.body!!.string())
        }
    }

    fun next(videoId: String): JSONObject =
        musicPost("next", JSONObject().put("context", musicContext()).put("videoId", videoId))

    fun nextContinuation(token: String): JSONObject =
        musicPost("next", JSONObject().put("context", musicContext()).put("continuation", token))

    /** Search suggestions from YouTube Music. */
    fun suggestions(query: String): List<String> {
        val response = musicPost(
            "music/get_search_suggestions",
            JSONObject().put("context", musicContext()).put("input", query)
        )
        val out = LinkedHashSet<String>()
        fun walk(node: Any?) {
            when (node) {
                is JSONObject -> {
                    val renderer = node.optJSONObject("searchSuggestionRenderer")
                    if (renderer != null) {
                        val suggestion = renderer.optJSONObject("suggestion")
                        val simple = suggestion?.optString("simpleText").orEmpty()
                        val runs = suggestion?.optJSONArray("runs")
                        val label = if (simple.isNotBlank()) simple else buildString {
                            if (runs != null) for (index in 0 until runs.length()) {
                                append(runs.optJSONObject(index)?.optString("text").orEmpty())
                            }
                        }
                        if (label.isNotBlank()) out.add(label)
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) walk(node.opt(keys.next()))
                }
                is JSONArray -> for (index in 0 until node.length()) walk(node.opt(index))
            }
        }
        walk(response)
        return out.toList().take(8)
    }
}
