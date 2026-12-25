package com.wateruse.weartube.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Feed assembly on top of YouTube Music's public catalogue surface and local
 * playback state. Google account identity/subscriptions/playlists are read
 * separately through the official YouTube Data API.
 */
object Repo {
    suspend fun search(query: String): Page<SearchItem> = withContext(Dispatchers.IO) {
        val response = InnerTube.search(query)
        Page(Parsers.searchItems(response), Parsers.continuationToken(response))
    }

    suspend fun searchMore(token: String): Page<SearchItem> = withContext(Dispatchers.IO) {
        val response = InnerTube.searchContinuation(token)
        Page(Parsers.searchItems(response), Parsers.continuationToken(response))
    }

    suspend fun suggestions(query: String): List<String> = withContext(Dispatchers.IO) {
        try {
            InnerTube.suggestions(query)
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun channel(channelId: String): Pair<Channel, Page<Video>> = withContext(Dispatchers.IO) {
        val response = InnerTube.browse(channelId)
        val header = Parsers.channelHeader(response, channelId)
        Pair(header, Page(Parsers.videos(response), Parsers.continuationToken(response)))
    }

    suspend fun channelMore(token: String): Page<Video> = withContext(Dispatchers.IO) {
        val response = InnerTube.browseContinuation(token)
        Page(Parsers.videos(response), Parsers.continuationToken(response))
    }

    suspend fun playlist(playlistId: String): Pair<String, Page<Video>> = withContext(Dispatchers.IO) {
        val response = InnerTube.browse("VL" + playlistId)
        Pair(Parsers.playlistTitle(response), Page(Parsers.videos(response), Parsers.continuationToken(response)))
    }

    suspend fun related(videoId: String): List<Video> = withContext(Dispatchers.IO) {
        val response = InnerTube.next(videoId)
        Parsers.videos(response).filterNot { it.id == videoId }
    }

    suspend fun commentsFirstPage(videoId: String): Page<Comment>? = withContext(Dispatchers.IO) {
        val response = InnerTube.next(videoId)
        val token = Parsers.commentsToken(response) ?: return@withContext null
        Parsers.comments(InnerTube.nextContinuation(token))
    }

    suspend fun commentsMore(token: String): Page<Comment> = withContext(Dispatchers.IO) {
        Parsers.comments(InnerTube.nextContinuation(token))
    }

    suspend fun videoMeta(videoId: String): Pair<String, String> = withContext(Dispatchers.IO) {
        try {
            Parsers.videoMetaFromNext(InnerTube.next(videoId))
        } catch (_: Exception) {
            "" to ""
        }
    }

    data class HomeFeed(
        val subscriptionVideos: List<Video>,
        val forYou: List<Video>,
    )

    suspend fun homeFeed(): HomeFeed = withContext(Dispatchers.IO) {
        val response = InnerTube.browse("FEmusic_home")
        HomeFeed(subscriptionVideos = emptyList(), forYou = Parsers.videos(response))
    }

    private const val ACCOUNT_CACHE_MS = 5 * 60_000L
    private var accountChannelsCache: List<Channel> = emptyList()
    private var accountPlaylistsCache: List<Playlist> = emptyList()
    private var accountChannelsAt: Long = 0
    private var accountPlaylistsAt: Long = 0

    /** Subscriptions in the linked YouTube account, fetched with YouTube Data API v3. */
    suspend fun accountChannels(forceRefresh: Boolean = false): List<Channel> = withContext(Dispatchers.IO) {
        val token = TvAuth.refreshIfNeeded() ?: return@withContext emptyList()
        val cacheFresh = System.currentTimeMillis() - accountChannelsAt < ACCOUNT_CACHE_MS
        if (!forceRefresh && cacheFresh) return@withContext accountChannelsCache

        val list = GoogleApi.mySubscriptions(token)
        accountChannelsCache = list
        accountChannelsAt = System.currentTimeMillis()
        list
    }

    /** Playlists owned by the linked YouTube account, fetched with YouTube Data API v3. */
    suspend fun accountPlaylists(forceRefresh: Boolean = false): List<Playlist> = withContext(Dispatchers.IO) {
        val token = TvAuth.refreshIfNeeded() ?: return@withContext emptyList()
        val cacheFresh = System.currentTimeMillis() - accountPlaylistsAt < ACCOUNT_CACHE_MS
        if (!forceRefresh && cacheFresh) return@withContext accountPlaylistsCache

        val list = GoogleApi.myPlaylists(token)
        accountPlaylistsCache = list
        accountPlaylistsAt = System.currentTimeMillis()
        list
    }

    suspend fun accountSubscribed(channelId: String): Boolean =
        accountChannels().any { it.id == channelId }
}
