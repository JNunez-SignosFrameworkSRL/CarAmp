package com.junior0310.caramp.ui.components

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import com.junior0310.caramp.services.groove.Artist
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.view.ArtistViewRoute

@Composable
fun ArtistTile(context: ViewContext, artist: Artist) {
    SquareGrooveTile(
        image = artist.createArtworkImageRequest(context.core).build(),
        options = { expanded, onDismissRequest ->
            ArtistDropdownMenu(
                context,
                artist,
                expanded = expanded,
                onDismissRequest = onDismissRequest,
            )
        },
        content = {
            Text(
                artist.name,
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        },
        onPlay = {
            context.core.radio.shorty.playQueue(artist.getSortedSongIds(context.core))
        },
        onClick = {
            context.navController.navigate(ArtistViewRoute(artist.name))
        }
    )
}

@Composable
fun ArtistDropdownMenu(
    context: ViewContext,
    artist: Artist,
    expanded: Boolean,
    onDismissRequest: () -> Unit,
) {
    var showAddToPlaylistDialog by remember { mutableStateOf(false) }

    ScaledDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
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
                context.core.radio.shorty.playQueue(
                    artist.getSortedSongIds(context.core),
                    shuffle = true
                )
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
                    artist.getSortedSongIds(context.core),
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
                context.core.radio.queue.enqueue(artist.getSortedSongIds(context.core))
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
            songIds = artist.getSongIds(context.core),
            onDismissRequest = {
                showAddToPlaylistDialog = false
            }
        )
    }
}
