package com.wateruse.weartube

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.navigation.NavHostController
import androidx.compose.foundation.layout.fillMaxSize
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.wateruse.weartube.data.Settings
import com.wateruse.weartube.data.Store
import com.wateruse.weartube.data.OfflineLibrary
import com.wateruse.weartube.data.TvAuth
import com.wateruse.weartube.player.PlayerScreen
import com.wateruse.weartube.ui.ChannelScreen
import com.wateruse.weartube.ui.CommentsScreen
import com.wateruse.weartube.ui.DetailsScreen
import com.wateruse.weartube.ui.HomeScreen
import com.wateruse.weartube.ui.LibraryScreen
import com.wateruse.weartube.ui.OfflineScreen
import com.wateruse.weartube.ui.MiniPlayer
import com.wateruse.weartube.ui.LibrarySectionScreen
import com.wateruse.weartube.ui.PlaylistScreen
import com.wateruse.weartube.ui.ResultsScreen
import com.wateruse.weartube.ui.SearchScreen
import com.wateruse.weartube.ui.TvSignInScreen
import com.wateruse.weartube.ui.WearTubeTheme
import java.net.URLDecoder
import java.net.URLEncoder

class MainActivity : ComponentActivity() {

    override fun onNewIntent(newIntent: android.content.Intent) {
        super.onNewIntent(newIntent)
        newIntent.removeExtra("open_video")
        newIntent.removeExtra("open_playlist")
        newIntent.removeExtra("open_channel")
        newIntent.removeExtra("open_tab")
        setIntent(newIntent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store.init(applicationContext)
        OfflineLibrary.init(applicationContext)
        Settings.init(applicationContext)
        TvAuth.init(applicationContext)

        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 1)
        }

        val debugVideo = intent?.getStringExtra("open_video")
        val debugPlaylist = intent?.getStringExtra("open_playlist")
        val debugChannel = intent?.getStringExtra("open_channel")
        val debugTab = intent?.getStringExtra("open_tab")
        intent?.apply {
            removeExtra("open_video")
            removeExtra("open_playlist")
            removeExtra("open_channel")
            removeExtra("open_tab")
        }
        setContent {
            WearTubeTheme {
                WearTubeNav(debugVideo, debugPlaylist, debugChannel, debugTab)
            }
        }
    }
}

private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")
private fun dec(s: String): String = URLDecoder.decode(s, "UTF-8")

@Composable
private fun WearTubeNav(
    debugVideo: String? = null,
    debugPlaylist: String? = null,
    debugChannel: String? = null,
    debugTab: String? = null,
) {
    val nav: NavHostController = rememberSwipeDismissableNavController()

    androidx.compose.runtime.LaunchedEffect(debugVideo, debugPlaylist, debugChannel, debugTab) {
        runCatching {
            if (!debugVideo.isNullOrEmpty()) nav.navigate("video/$debugVideo")
            if (!debugPlaylist.isNullOrEmpty()) nav.navigate("playlist/$debugPlaylist")
            if (!debugChannel.isNullOrEmpty()) nav.navigate("channel/$debugChannel")
            if (!debugTab.isNullOrEmpty()) nav.navigate(debugTab)
        }.onFailure { android.util.Log.w("SchneckeMusic", "debug navigation failed: " + it.message) }
    }

    fun openVideo(id: String) = nav.navigate("video/$id")
    fun openChannel(id: String) = nav.navigate("channel/$id")
    fun openPlaylist(id: String) = nav.navigate("playlist/$id")
    fun openSearchResults(query: String) {
        if (query.isBlank()) return
        nav.navigate("results/" + enc(query))
    }

    val backStackEntry by nav.currentBackStackEntryFlow
        .collectAsState(initial = nav.currentBackStackEntry)
    val onPlayerScreen = backStackEntry?.destination?.route?.startsWith("video/") == true

    androidx.compose.foundation.layout.Box(modifier = androidx.compose.ui.Modifier.fillMaxSize()) {
        SwipeDismissableNavHost(navController = nav, startDestination = "home") {
            composable("home") {
                HomeScreen(
                    onOpenVideo = ::openVideo,
                    onOpenSearch = { nav.navigate("search") },
                    onOpenLibrary = { nav.navigate("library") },
                    onOpenNowPlaying = {
                        com.wateruse.weartube.player.PlayerController.nowPlaying.value?.let {
                            if (it.id.startsWith("local:")) nav.navigate("offline") else openVideo(it.id)
                        }
                    },
                    onOpenOffline = { nav.navigate("offline") },
                    onOpenAccount = { nav.navigate("signin") },
                )
            }
            composable("signin") {
                TvSignInScreen(onSignedIn = { nav.popBackStack() })
            }
            composable("offline") {
                OfflineScreen()
            }
            composable("search") {
                SearchScreen(onSearch = ::openSearchResults)
            }
            composable("results/{query}") { entry ->
                val query = dec(entry.arguments?.getString("query").orEmpty())
                ResultsScreen(
                    query = query,
                    onOpenVideo = ::openVideo,
                    onOpenChannel = ::openChannel,
                    onOpenPlaylist = ::openPlaylist,
                    onSearch = ::openSearchResults,
                )
            }
            composable("video/{id}") { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                PlayerScreen(videoId = id, onOpenDetails = { nav.navigate("details/$it") })
            }
            composable("details/{id}") { entry ->
                val id = entry.arguments?.getString("id").orEmpty()
                DetailsScreen(
                    videoId = id,
                    onOpenVideo = { videoId ->
                        nav.popBackStack("video/{id}", inclusive = true)
                        openVideo(videoId)
                    },
                    onOpenChannel = ::openChannel,
                    onOpenComments = { nav.navigate("comments/$it") },
                )
            }
            composable("comments/{id}") { entry ->
                CommentsScreen(videoId = entry.arguments?.getString("id").orEmpty())
            }
            composable("channel/{id}") { entry ->
                ChannelScreen(
                    channelId = entry.arguments?.getString("id").orEmpty(),
                    onOpenVideo = ::openVideo,
                )
            }
            composable("playlist/{id}") { entry ->
                PlaylistScreen(
                    playlistId = entry.arguments?.getString("id").orEmpty(),
                    onOpenVideo = ::openVideo,
                )
            }
            composable("library") {
                LibraryScreen(
                    onOpenVideo = ::openVideo,
                    onOpenChannel = ::openChannel,
                    onOpenSection = {
                        if (it == "offline") nav.navigate("offline") else nav.navigate("library/$it")
                    },
                )
            }
            composable("library/{section}") { entry ->
                LibrarySectionScreen(
                    section = entry.arguments?.getString("section").orEmpty(),
                    onOpenVideo = ::openVideo,
                    onOpenChannel = ::openChannel,
                    onOpenPlaylist = ::openPlaylist,
                )
            }
        }

        if (!onPlayerScreen) {
            MiniPlayer(onOpen = { id ->
                if (id.startsWith("local:")) nav.navigate("offline") else nav.navigate("video/$id")
            })
        }
    }
}
