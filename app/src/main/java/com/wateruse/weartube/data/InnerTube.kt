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
 * Client selection rules (hard-won on WristTube + re-measured here 2026-08-18):
 *  - YouTube Music playback tries the Android Music player client on music.youtube.com first.
 *  - The original WearTube pinned Android/iOS clients remain as fallbacks for compatibility.
 *  - The stream request User-Agent must match the player client that issued the URLs.
 *  - Music catalogue/search uses WEB_REMIX; playback is resolved independently.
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

    /**
     * Music-first playback client, followed by the upstream WearTube clients.
     * The Android Music app uses client id 21 and the music.youtube.com player
     * endpoint. If Google changes or blocks this client, StreamResolver falls
     * through to the original Android/iOS clients.
     */
    val playerClients = listOf(
        PlayerClient(
            name = "ANDROID_MUSIC",
            version = "9.47.52",
            headerId = "21",
            ua = "com.google.android.apps.youtube.music/9.47.52 (Linux; U; Android 14) gzip",
            baseUrl = MUSIC_BASE,
            origin = "https://music.youtube.com",
            referer = "https://music.youtube.com/",
            useVisitorData = true,
        ),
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

    /**
     * YouTube Music's WEB_REMIX transport. Catalog/search/browse requests stay on
     * music.youtube.com; stream resolution remains a separate player operation.
     */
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
        Net.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("$endpoint HTTP " + resp.code)
            return JSONObject(resp.body!!.string())
        }
    }

    private fun playerContext(client: PlayerClient, visitorData: String? = null): JSONObject {
        val c = JSONObject()
            .put("clientName", client.name)
            .put("clientVersion", client.version)
            .put("hl", hl())
            .put("gl", gl())
            .put("userAgent", client.ua)

        if (client.name.startsWith("IOS")) {
            c.put("deviceMake", "Apple")
                .put("deviceModel", "iPhone16,2")
                .put("osName", "iPhone")
                .put("osVersion", "18.3.2.22D82")
        } else {
            c.put("osName", "Android")
                .put("osVersion", "14")
                .put("androidSdkVersion", 34)
            if (client.name == "ANDROID_MUSIC") {
                c.put("deviceMake", "Google")
                    .put("deviceModel", "Pixel 8")
            }
        }

        if (!visitorData.isNullOrBlank()) c.put("visitorData", visitorData)
        return JSONObject().put("client", c)
    }

    @Volatile
    private var musicVisitorData: String? = null

    /** Get the anonymous visitor id used by the YouTube Music web/app surfaces. */
    private fun getMusicVisitorData(): String? {
        musicVisitorData?.let { return it }
        return try {
            val request = Request.Builder()
                .url("$MUSIC_BASE/sw.js_data")
                .header("User-Agent", WEB_UA)
                .header("Origin", "https://music.youtube.com")
                .header("Referer", "https://music.youtube.com/")
                .build()
            Net.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val payload = response.body?.string().orEmpty()
                // sw.js_data contains a quoted Cgt…/Cgs… visitorData token.
                val match = Regex("\\\"(Cg[ts][^\\\"]+)\\\"").find(payload)
                    ?: Regex("\\\"(Cg[^\\\"]{20,})\\\"").find(payload)
                    ?: return null
                match.groupValues[1].also { musicVisitorData = it }
            }
        } catch (error: Exception) {
            android.util.Log.w("WTStream", "YouTube Music visitorData unavailable: ${error.message}")
            null
        }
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
            // NOTE: no Authorization here on purpose. Personal OAuth tokens are not
            // valid for youtubei endpoints; the account is used via GoogleApi (Data API)
            // and every InnerTube request stays anonymous.
        } else {
            builder.header("User-Agent", client!!.ua)
                .header("X-YouTube-Client-Name", client.headerId)
                .header("X-YouTube-Client-Version", client.version)
        }
        Net.client.newCall(builder.build()).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("$endpoint HTTP ${resp.code}")
            return JSONObject(resp.body!!.string())
        }
    }

    // ---- endpoints ----

    fun player(videoId: String, client: PlayerClient): JSONObject {
        val visitorData = if (client.useVisitorData) getMusicVisitorData() else null
        val body = JSONObject()
            .put("context", playerContext(client, visitorData))
            .put("videoId", videoId)
            .put("contentCheckOk", true)
            .put("racyCheckOk", true)

        val request = Request.Builder()
            .url("${client.baseUrl}/player?prettyPrint=false")
            .post(body.toString().toRequestBody(JSON))
            .header("Content-Type", "application/json")
            .header("User-Agent", client.ua)
            .header("X-YouTube-Client-Name", client.headerId)
            .header("X-YouTube-Client-Version", client.version)
            .header("X-Goog-Api-Format-Version", "1")
            .header("Origin", client.origin)
            .header("X-Origin", client.origin)
            .header("Referer", client.referer)
            .apply {
                if (!visitorData.isNullOrBlank()) header("X-Goog-Visitor-Id", visitorData)
            }
            .build()

        Net.client.newCall(request).execute().use { response ->
            val payload = response.body?.string().orEmpty()
            if (!response.isSuccessful) throw IOException("player HTTP ${response.code}")
            if (payload.isBlank()) throw IOException("player returned an empty response")
            return JSONObject(payload)
        }
    }

    /** Search the YouTube Music catalog. WearTube intentionally requests songs only. */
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

    /**
     * Authenticated write against the TV client (subscribe/unsubscribe/playlist edits).
     * Verified working: returns responseContext with logged_in=1.
     * The `params` value is the standard subscribe token InnerTube expects alongside
     * channelIds — channelIds alone yields HTTP 400.
     */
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
        val req = Request.Builder()
            .url("$BASE/$endpoint?prettyPrint=false")
            .post(body.toString().toRequestBody(JSON))
            .header("Content-Type", "application/json")
            .header("User-Agent", TV_UA)
            .header("X-YouTube-Client-Name", "7")
            .header("X-YouTube-Client-Version", TV_VERSION)
            .header("Authorization", "Bearer $token")
            .build()
        return try {
            Net.client.newCall(req).execute().use { resp ->
                val ok = resp.isSuccessful
                android.util.Log.i("WTAuth", "tvAction $endpoint -> HTTP ${resp.code}")
                ok
            }
        } catch (e: Exception) {
            android.util.Log.w("WTAuth", "tvAction $endpoint failed: ${e.message}")
            false
        }
    }

    /** Subscribe the signed-in account to [channelId]. No-op when not signed in. */
    fun subscribeAccount(channelId: String): Boolean =
        tvAction(
            "subscription/subscribe",
            JSONObject()
                .put("channelIds", org.json.JSONArray().put(channelId))
                .put("params", "EgIIAhgA")
        )

    /** Unsubscribe the signed-in account from [channelId]. */
    fun unsubscribeAccount(channelId: String): Boolean =
        tvAction(
            "subscription/unsubscribe",
            JSONObject()
                .put("channelIds", org.json.JSONArray().put(channelId))
                .put("params", "CgIIAhgA")
        )

    private const val TV_VERSION = "7.20250101.00.00"
    private const val TV_UA =
        "Mozilla/5.0 (ChromiumStylePlatform) Cobalt/Version,gzip(gfe) (unlike Gecko) v8/8.8.278.8-jit gles Starboard/13"

    /**
     * Authenticated browse against the TVHTML5 client — the only route to the
     * account's personalized feeds (FEwhat_to_watch, FEsubscriptions). The context
     * client must match the client the TV token was minted for.
     */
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

        val req = Request.Builder()
            .url("$BASE/browse?prettyPrint=false")
            .post(body.toString().toRequestBody(JSON))
            .header("Content-Type", "application/json")
            .header("User-Agent", TV_UA)
            .header("X-YouTube-Client-Name", "7")
            .header("X-YouTube-Client-Version", TV_VERSION)
            .header("Authorization", "Bearer $token")
            .header("Origin", "https://www.youtube.com")
            .build()
        Net.client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("tvBrowse HTTP ${resp.code}")
            return JSONObject(resp.body!!.string())
        }
    }

    fun next(videoId: String): JSONObject =
        musicPost("next", JSONObject().put("context", musicContext()).put("videoId", videoId))

    fun nextContinuation(token: String): JSONObject =
        musicPost("next", JSONObject().put("context", musicContext()).put("continuation", token))

    /** Search suggestions from YouTube Music only. */
    fun suggestions(q: String): List<String> {
        val response = musicPost(
            "music/get_search_suggestions",
            JSONObject().put("context", musicContext()).put("input", q)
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
                            if (runs != null) for (i in 0 until runs.length()) {
                                append(runs.optJSONObject(i)?.optString("text").orEmpty())
                            }
                        }
                        if (label.isNotBlank()) out.add(label)
                    }
                    val keys = node.keys()
                    while (keys.hasNext()) walk(node.opt(keys.next()))
                }
                is JSONArray -> for (i in 0 until node.length()) walk(node.opt(i))
            }
        }
        walk(response)
        return out.toList().take(8)
    }
}
