package com.wateruse.weartube.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlaylistPlay
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextAlign
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.ToggleChip
import androidx.wear.compose.material.ToggleChipDefaults
import com.wateruse.weartube.data.Playlist
import com.wateruse.weartube.data.Channel
import com.wateruse.weartube.data.Repo
import com.wateruse.weartube.data.Settings
import com.wateruse.weartube.data.Store
import com.wateruse.weartube.data.TvAuth

@Composable
fun LibraryScreen(
    onOpenVideo: (String) -> Unit,
    onOpenChannel: (String) -> Unit,
    onOpenSection: (String) -> Unit,
) {
    val state = rememberScalingLazyListState(initialCenterItemIndex = 0)
    Scaffold(
        timeText = { TimeText() },
        positionIndicator = { PositionIndicator(scalingLazyListState = state) },
    ) {
        ScalingLazyColumn(
            state = state,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                top = 28.dp, bottom = 28.dp, start = 8.dp, end = 8.dp
            ),
            autoCentering = null,
        ) {
            item { SectionHeader("Library") }
            item {
                Chip(
                    onClick = { onOpenSection("watchlater") },
                    label = { Text("Watch Later") },
                    icon = { Icon(Icons.Filled.WatchLater, contentDescription = null) },
                    colors = ChipDefaults.secondaryChipColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Chip(
                    onClick = { onOpenSection("history") },
                    label = { Text("History") },
                    icon = { Icon(Icons.Filled.History, contentDescription = null) },
                    colors = ChipDefaults.secondaryChipColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Chip(
                    onClick = { onOpenSection("subs") },
                    label = { Text("Subscriptions") },
                    icon = { Icon(Icons.Filled.Subscriptions, contentDescription = null) },
                    colors = ChipDefaults.secondaryChipColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Chip(
                    onClick = { onOpenSection("playlists") },
                    label = { Text("Playlists") },
                    icon = { Icon(Icons.Filled.PlaylistPlay, contentDescription = null) },
                    colors = ChipDefaults.secondaryChipColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Chip(
                    onClick = { onOpenSection("offline") },
                    label = { Text("Offline MP3 music") },
                    secondaryLabel = { Text("MP3 files stored on this watch") },
                    icon = { Icon(Icons.Filled.PlaylistPlay, contentDescription = null) },
                    colors = ChipDefaults.secondaryChipColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            item { SectionHeader("Settings") }
            item {
                var height by remember { mutableIntStateOf(Settings.preferredHeight) }
                Chip(
                    onClick = {
                        height = when (height) {
                            0 -> 144
                            144 -> 240
                            240 -> 360
                            360 -> 480
                            else -> 0
                        }
                        Settings.preferredHeight = height
                    },
                    label = { Text("Quality: " + if (height == 0) "Auto" else height.toString() + "p") },
                    icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                    colors = ChipDefaults.secondaryChipColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                var autoplay by remember { mutableStateOf(Settings.autoplayNext) }
                ToggleChip(
                    checked = autoplay,
                    onCheckedChange = {
                        autoplay = it
                        Settings.autoplayNext = it
                    },
                    label = { Text("Autoplay next") },
                    toggleControl = {
                        Icon(ToggleChipDefaults.switchIcon(autoplay), contentDescription = null)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                var audioOnly by remember { mutableStateOf(Settings.audioOnly) }
                ToggleChip(
                    checked = audioOnly,
                    onCheckedChange = {
                        audioOnly = it
                        Settings.audioOnly = it
                    },
                    label = { Text("Audio only") },
                    toggleControl = {
                        Icon(ToggleChipDefaults.switchIcon(audioOnly), contentDescription = null)
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
fun LibrarySectionScreen(
    section: String,
    onOpenVideo: (String) -> Unit,
    onOpenChannel: (String) -> Unit,
    onOpenPlaylist: (String) -> Unit,
) {
    val state = rememberScalingLazyListState(initialCenterItemIndex = 0)
    var refresh by remember { mutableIntStateOf(0) }
    var accountChannels by remember { mutableStateOf<List<Channel>>(emptyList()) }
    var accountPlaylists by remember { mutableStateOf<List<Playlist>>(emptyList()) }
    var accountLoading by remember { mutableStateOf(false) }

    LaunchedEffect(section, refresh) {
        if (section == "subs" || section == "playlists") {
            if (TvAuth.isSignedIn) {
                accountLoading = true
                try {
                    if (section == "subs") {
                        accountChannels = Repo.accountChannels(forceRefresh = refresh > 0)
                    } else {
                        accountPlaylists = Repo.accountPlaylists(forceRefresh = refresh > 0)
                    }
                } finally {
                    accountLoading = false
                }
            } else {
                accountChannels = emptyList()
                accountPlaylists = emptyList()
            }
        }
    }

    Scaffold(
        timeText = { TimeText() },
        positionIndicator = { PositionIndicator(scalingLazyListState = state) },
    ) {
        ScalingLazyColumn(
            state = state,
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                top = 28.dp, bottom = 28.dp, start = 8.dp, end = 8.dp
            ),
            autoCentering = null,
        ) {
            when (section) {
                "watchlater" -> {
                    item { SectionHeader("Watch Later") }
                    val list = Store.watchLater()
                    if (list.isEmpty()) item { EmptyNote("Videos you save appear here.") }
                    items(list, key = { it.id }) { video ->
                        VideoCard(video) { NavCache.put(video); onOpenVideo(video.id) }
                    }
                }
                "history" -> {
                    item { SectionHeader("History") }
                    val list = Store.history()
                    if (list.isEmpty()) item { EmptyNote("Watched videos appear here.") }
                    items(list, key = { it.id }) { video ->
                        VideoCard(video) { NavCache.put(video); onOpenVideo(video.id) }
                    }
                    if (list.isNotEmpty()) {
                        item {
                            Chip(
                                onClick = {
                                    Store.clearHistory()
                                    refresh++
                                },
                                label = { Text("Clear history") },
                                icon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                colors = ChipDefaults.secondaryChipColors(),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                "subs" -> {
                    item { SectionHeader("YouTube account") }
                    if (!TvAuth.isSignedIn) {
                        item { EmptyNote("Sign in with a TV code from the home screen to view your YouTube subscriptions.") }
                    } else if (accountLoading) {
                        item { EmptyNote("Loading your YouTube subscriptions…") }
                    } else if (accountChannels.isEmpty()) {
                        item { EmptyNote("No subscriptions returned. Check the linked account or refresh.") }
                    } else {
                        items(accountChannels, key = { "account-" + it.id }) { channel ->
                            ChannelRow(channel) { onOpenChannel(channel.id) }
                        }
                    }

                    item {
                        Chip(
                            onClick = { refresh++ },
                            label = { Text("Refresh subscriptions") },
                            icon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                            colors = ChipDefaults.secondaryChipColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    item { SectionHeader("Saved on this watch") }
                    val local = Store.subscriptions()
                    if (local.isEmpty()) item { EmptyNote("Channels saved locally appear here.") }
                    items(local, key = { "local-" + it.id }) { channel ->
                        ChannelRow(channel) { onOpenChannel(channel.id) }
                    }
                }
                "playlists" -> {
                    item { SectionHeader("YouTube account playlists") }
                    if (!TvAuth.isSignedIn) {
                        item { EmptyNote("Sign in with a TV code from the home screen to view your YouTube playlists.") }
                    } else if (accountLoading) {
                        item { EmptyNote("Loading your YouTube playlists…") }
                    } else if (accountPlaylists.isEmpty()) {
                        item { EmptyNote("No account playlists returned. Check the linked account or refresh.") }
                    } else {
                        items(accountPlaylists, key = { "account-" + it.id }) { playlist ->
                            PlaylistCard(playlist) { onOpenPlaylist(playlist.id) }
                        }
                    }

                    item {
                        Chip(
                            onClick = { refresh++ },
                            label = { Text("Refresh playlists") },
                            icon = { Icon(Icons.Filled.Refresh, contentDescription = null) },
                            colors = ChipDefaults.secondaryChipColors(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }

                    item { SectionHeader("Saved on this watch") }
                    val local = Store.savedPlaylists()
                    if (local.isEmpty()) item { EmptyNote("Playlists saved locally appear here.") }
                    items(local, key = { "local-" + it.id }) { playlist ->
                        PlaylistCard(playlist) { onOpenPlaylist(playlist.id) }
                    }
                }
                else -> {
                    item { SectionHeader("Library") }
                    item { EmptyNote("Nothing here.") }
                }
            }
        }
    }
}

@Composable
private fun EmptyNote(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.caption2,
        color = MaterialTheme.colors.secondary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(),
    )
}
