package com.wateruse.weartube.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Feed assembly on top of YouTube Music's catalogue surface and the original
 * WearTube TVHTML5 account feeds. Player requests remain anonymous.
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

    /**
     * Signed-in home uses the same TVHTML5 feeds as the original WearTube:
     * FEsubscriptions and FEwhat_to_watch. If sign-in is unavailable, retain
     * the public YouTube Music home catalogue.
     */
    suspend fun homeFeed(): HomeFeed = withContext(Dispatchers.IO) {
        if (TvAuth.isSignedIn && TvAuth.refreshIfNeeded() != null) {
            val recommendations = try {
                Parsers.videos(InnerTube.tvBrowse("FEwhat_to_watch"))
            } catch (error: Exception) {
                android.util.Log.w("WTAuth", "TV recommendations unavailable: " + error.message)
                emptyList()
            }
            val subscriptions = try {
                Parsers.videos(InnerTube.tvBrowse("FEsubscriptions"))
            } catch (error: Exception) {
                android.util.Log.w("WTAuth", "TV subscription feed unavailable: " + error.message)
                emptyList()
            }
            if (recommendations.isNotEmpty() || subscriptions.isNotEmpty()) {
                val seen = subscriptions.mapTo(HashSet()) { it.id }
                return@withContext HomeFeed(
                    subscriptionVideos = subscriptions,
                    forYou = recommendations.filter { seen.add(it.id) },
                )
            }
        }

        val response = InnerTube.browse("FEmusic_home")
        HomeFeed(subscriptionVideos = emptyList(), forYou = Parsers.videos(response))
    }

    private const val ACCOUNT_CACHE_MS = 5 * 60_000L
    private var accountChannelsCache: List<Channel> = emptyList()
    private var accountPlaylistsCache: List<Playlist> = emptyList()
    private var accountChannelsAt: Long = 0
    private var accountPlaylistsAt: Long = 0

    /** Subscribed channels from the signed-in TVHTML5 account (FEchannels). */
    suspend fun accountChannels(forceRefresh: Boolean = false): List<Channel> = withContext(Dispatchers.IO) {
        if (!TvAuth.isSignedIn || TvAuth.refreshIfNeeded() == null) return@withContext emptyList()
        val fresh = System.currentTimeMillis() - accountChannelsAt < ACCOUNT_CACHE_MS
        if (!forceRefresh && fresh) return@withContext accountChannelsCache

        val list = try {
            Parsers.channelTiles(InnerTube.tvBrowse("FEchannels"))
        } catch (error: Exception) {
            android.util.Log.w("WTAuth", "TV account channels unavailable: " + error.message)
            emptyList()
        }
        accountChannelsCache = list
        accountChannelsAt = System.currentTimeMillis()
        list
    }

    /** Playlists from the signed-in TVHTML5 account, including Watch Later / Likes. */
    suspend fun accountPlaylists(forceRefresh: Boolean = false): List<Playlist> = withContext(Dispatchers.IO) {
        if (!TvAuth.isSignedIn || TvAuth.refreshIfNeeded() == null) return@withContext emptyList()
        val fresh = System.currentTimeMillis() - accountPlaylistsAt < ACCOUNT_CACHE_MS
        if (!forceRefresh && fresh) return@withContext accountPlaylistsCache

        val list = try {
            Parsers.playlistTiles(InnerTube.tvBrowse("FEplaylist_aggregation"))
        } catch (error: Exception) {
            android.util.Log.w("WTAuth", "TV account playlists unavailable: " + error.message)
            emptyList()
        }
        accountPlaylistsCache = list
        accountPlaylistsAt = System.currentTimeMillis()
        list
    }

    suspend fun accountSubscribed(channelId: String): Boolean =
        accountChannels().any { it.id == channelId }
}
