package com.junior0310.caramp.ui.components

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.utils.mutate

@Composable
fun AddToPlaylistDialog(
    context: ViewContext,
    songIds: List<String>,
    onDismissRequest: () -> Unit,
) {
    // BigCar: only the lists of the songs' own source.
    val source = songIds.firstOrNull()?.let { context.core.newPipeSourceOf(it) }
    val allPlaylistsIds by context.core.groove.playlist.all.collectAsState()
    val playlists by remember(allPlaylistsIds) {
        derivedStateOf {
            allPlaylistsIds
                .mapNotNull { context.core.groove.playlist.get(it) }
                .filter { it.isNotLocal && context.core.newPipeSourceOf(it.id) == source }
                .toMutableStateList()
        }
    }
    // BigCar: with no list yet, go straight to naming a new one (it gets the songs).
    val startWithNew = remember { playlists.isEmpty() }
    var showNewPlaylistDialog by remember { mutableStateOf(startWithNew) }

    if (startWithNew) {
        NewPlaylistDialog(
            context = context,
            initialSongIds = songIds,
            onDone = { playlist ->
                context.core.groove.playlist.add(playlist)
                onDismissRequest()
            },
            onDismissRequest = onDismissRequest,
        )
        return
    }

    ScaffoldDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(context.core.t.AddToPlaylist)
        },
        content = {
            when {
                playlists.isEmpty() -> SubtleCaptionText(context.core.t.NoInAppPlaylistsFound)
                else -> LazyColumn(modifier = Modifier.padding(bottom = 4.dp)) {
                    items(playlists) { playlist ->
                        val playlistSongIds = playlist.getSongIds(context.core)
                        // BigCar: nothing left to add: the list is marked and can't be chosen.
                        val hasAll = songIds.isNotEmpty() && playlistSongIds.containsAll(songIds)

                        GenericGrooveCard(
                            image = playlist
                                .createArtworkImageRequest(context.core)
                                .build(),
                            enabled = !hasAll,
                            title = {
                                Text(playlist.title)
                            },
                            subtitle = when {
                                hasAll -> ({
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(
                                            FaIcons.Check,
                                            null,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(context.core.t.AlreadyInPlaylist)
                                    }
                                })

                                else -> null
                            },
                            options = { expanded, onDismissRequest ->
                                PlaylistDropdownMenu(
                                    context,
                                    playlist,
                                    expanded = expanded,
                                    picking = true,
                                    onDismissRequest = onDismissRequest,
                                )
                            },
                            onClick = {
                                context.core.groove.playlist.update(
                                    playlist.id,
                                    playlistSongIds.mutate { addAll(songIds) },
                                )
                                onDismissRequest()
                            }
                        )
                    }
                }
            }
        },
        removeActionsVerticalPadding = true,
        actions = {
            TextButton(
                modifier = Modifier.offset(y = (-8).dp),
                onClick = {
                    showNewPlaylistDialog = !showNewPlaylistDialog
                }
            ) {
                Text(context.core.t.NewPlaylist)
            }
            Spacer(modifier = Modifier.weight(1f))
        },
    )

    if (showNewPlaylistDialog) {
        // BigCar: the new list is created with the songs being added, and the dialog closes.
        NewPlaylistDialog(
            context = context,
            initialSongIds = songIds,
            onDone = { playlist ->
                showNewPlaylistDialog = false
                context.core.groove.playlist.add(playlist)
                onDismissRequest()
            },
            onDismissRequest = {
                showNewPlaylistDialog = false
            }
        )
    }
}
