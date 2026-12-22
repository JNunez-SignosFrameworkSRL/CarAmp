package com.junior0310.caramp.ui.components

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.junior0310.caramp.ui.helpers.ViewContext

@Composable
fun GenericSongListDropdown(
    context: ViewContext,
    songIds: List<String>,
    expanded: Boolean,
    onDismissRequest: () -> Unit,
) {
    var showAddToPlaylistDialog by remember { mutableStateOf(false) }

    ScaledDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest
    ) {
        DropdownMenuItem(
            leadingIcon = {
                Icon(FaIcons.PlaylistPlay, null)
            },
            text = {
                Text(context.core.t.ShufflePlay)
            },
            onClick = {
                onDismissRequest()
                context.core.radio.shorty.playQueue(songIds, shuffle = true)
            }
        )
        DropdownMenuItem(
            leadingIcon = {
                Icon(FaIcons.PlaylistPlay, null)
            },
            text = {
                Text(context.core.t.PlayNext)
            },
            onClick = {
                onDismissRequest()
                context.core.radio.queue.add(
                    songIds,
                    context.core.radio.queue.currentSongIndex + 1
                )
            }
        )
        DropdownMenuItem(
            leadingIcon = {
                Icon(FaIcons.PlaylistPlay, null)
            },
            text = {
                Text(context.core.t.AddToQueue)
            },
            onClick = {
                onDismissRequest()
                context.core.radio.queue.enqueue(songIds)
            }
        )
        DropdownMenuItem(
            leadingIcon = {
                Icon(FaIcons.PlaylistAdd, null)
            },
            text = {
                Text(context.core.t.AddToPlaylist)
            },
            onClick = {
                onDismissRequest()
                showAddToPlaylistDialog = true
            }
        )
    }

    if (showAddToPlaylistDialog) {
        AddToPlaylistDialog(
            context,
            songIds = songIds,
            onDismissRequest = {
                showAddToPlaylistDialog = false
            }
        )
    }
}
