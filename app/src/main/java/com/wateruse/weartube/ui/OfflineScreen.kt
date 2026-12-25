package com.wateruse.weartube.ui

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.MusicNote
import com.wateruse.weartube.data.OfflineLibrary
import com.wateruse.weartube.player.PlayerController

@Composable
fun OfflineScreen() {
    val context = LocalContext.current
    val state = rememberScalingLazyListState(initialCenterItemIndex = 0)
    var tracks by remember { mutableStateOf(OfflineLibrary.tracks()) }
    var message by remember { mutableStateOf<String?>(null) }

    val importAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            val displayName = runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }.getOrNull()
            val title = displayName?.substringBeforeLast('.', displayName)
                ?.takeIf { it.isNotBlank() } ?: "Local audio"
            runCatching {
                OfflineLibrary.importTrack(context, uri, title)
            }.onSuccess {
                tracks = OfflineLibrary.tracks()
                message = "Copied to offline storage"
            }.onFailure { error ->
                message = "Import failed: ${error.message ?: "unknown error"}"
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
                top = 28.dp, bottom = 36.dp, start = 8.dp, end = 8.dp
            ),
            autoCentering = null,
        ) {
            item { SectionHeader("Offline music") }
            item {
                Chip(
                    onClick = { importAudio.launch(arrayOf("audio/*")) },
                    label = { Text("Add audio file") },
                    secondaryLabel = { Text("Copy audio into this watch's offline storage") },
                    icon = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                    colors = ChipDefaults.primaryChipColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Text(
                    "Imported files are copied to app storage and play without a network connection. YouTube Music Premium downloads stay inside the official YouTube Music app.",
                    style = MaterialTheme.typography.caption2,
                    color = MaterialTheme.colors.secondary,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            message?.let { status ->
                item {
                    Text(
                        status,
                        style = MaterialTheme.typography.caption2,
                        color = MaterialTheme.colors.primary,
                        modifier = Modifier.fillMaxWidth().padding(6.dp),
                    )
                }
            }
            if (tracks.isEmpty()) {
                item { OfflineEmptyNote("No offline audio yet. Add a file stored on this watch.") }
            } else {
                item { SectionHeader("On this watch") }
                items(tracks, key = { it.uri }) { track ->
                    Chip(
                        onClick = {
                            PlayerController.ensureService(context)
                            PlayerController.playLocal(Uri.parse(track.uri), track.title)
                            message = "Playing offline"
                        },
                        label = {
                            Text(
                                track.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        secondaryLabel = { Text("Tap to play offline") },
                        icon = { Icon(Icons.Filled.MusicNote, contentDescription = null) },
                        colors = ChipDefaults.secondaryChipColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Chip(
                        onClick = {
                            OfflineLibrary.remove(context, track.uri)
                            tracks = OfflineLibrary.tracks()
                            message = "Removed from offline library"
                        },
                        label = { Text("Remove ${track.title}", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        icon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        colors = ChipDefaults.secondaryChipColors(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
    }
}


@Composable
private fun OfflineEmptyNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.caption2,
        color = MaterialTheme.colors.secondary,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
    )
}
