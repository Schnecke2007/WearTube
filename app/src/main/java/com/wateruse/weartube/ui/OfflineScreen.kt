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
import androidx.compose.runtime.rememberCoroutineScope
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun OfflineScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val state = rememberScalingLazyListState(initialCenterItemIndex = 0)
    var tracks by remember { mutableStateOf(OfflineLibrary.tracks()) }
    var message by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }

    val importAudio = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && !importing) {
            val displayName = runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) cursor.getString(0) else null
                }
            }.getOrNull()
            val title = displayName?.substringBeforeLast('.', displayName)
                ?.takeIf { it.isNotBlank() } ?: "Local audio"

            importing = true
            message = "Converting audio to MP3…"
            scope.launch {
                val result = withContext(Dispatchers.IO) {
                    runCatching { OfflineLibrary.importTrack(context, uri, title) }
                }
                result.onSuccess {
                    tracks = OfflineLibrary.tracks()
                    message = "MP3 created and saved offline."
                }.onFailure { failure ->
                    message = "Conversion failed: " + (failure.message ?: "unknown error")
                }
                importing = false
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
            item { SectionHeader("Offline MP3 music") }
            item {
                Chip(
                    onClick = { if (!importing) importAudio.launch(arrayOf("audio/*")) },
                    label = { Text(if (importing) "Converting…" else "Add audio file") },
                    secondaryLabel = { Text("Convert local audio to MP3 and save it") },
                    icon = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                    colors = ChipDefaults.primaryChipColors(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            item {
                Text(
                    "Selected local audio is converted to MP3 (192 kbit/s) and stored on this watch. YouTube Music Premium downloads stay inside the official app.",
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
                item { OfflineEmptyNote("No offline MP3 files yet. Add an audio file stored on this watch.") }
            } else {
                item { SectionHeader("On this watch") }
                items(tracks, key = { it.uri }) { track ->
                    Chip(
                        onClick = {
                            PlayerController.ensureService(context)
                            PlayerController.playLocal(Uri.parse(track.uri), track.title)
                            message = "Playing offline MP3"
                        },
                        label = {
                            Text(
                                track.title,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        },
                        secondaryLabel = { Text("Play offline MP3") },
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
                        label = { Text("Remove " + track.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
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
