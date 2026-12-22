package com.junior0310.caramp.ui.components

import com.junior0310.caramp.ui.icons.FaIcons

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.junior0310.caramp.services.groove.MediaExposer
import com.junior0310.caramp.services.groove.Playlist
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.theme.ThemeColors
import com.junior0310.caramp.ui.view.PlaylistViewRoute
import com.junior0310.caramp.utils.Logger

@Composable
fun PlaylistTile(context: ViewContext, playlist: Playlist) {
    val updateId by context.core.groove.playlist.updateId.collectAsState()

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .wrapContentHeight(),
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        onClick = {
            context.navController.navigate(PlaylistViewRoute(playlist.id))
        }
    ) {
        Box(modifier = Modifier.padding(12.dp)) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box {
                    AsyncImage(
                        // TODO: remove this hack after moving to reactive objects
                        remember(updateId, playlist) {
                            playlist.createArtworkImageRequest(context.core).build()
                        },
                        null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .aspectRatio(1f)
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp)),
                    )
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(top = 4.dp)
                    ) {
                        var showOptionsMenu by remember { mutableStateOf(false) }
                        IconButton(
                            onClick = { showOptionsMenu = !showOptionsMenu }
                        ) {
                            Icon(FaIcons.MoreVert, null)
                            PlaylistDropdownMenu(
                                context,
                                playlist,
                                expanded = showOptionsMenu,
                                onDismissRequest = {
                                    showOptionsMenu = false
                                }
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp)
                    ) {
                        IconButton(
                            modifier = Modifier
                                .background(
                                    MaterialTheme.colorScheme.surface,
                                    RoundedCornerShape(12.dp)
                                )
                                .then(Modifier.size(36.dp)),
                            onClick = {
                                context.core.radio.shorty.playQueue(
                                    playlist.getSortedSongIds(context.core)
                                )
                            }
                        ) {
                            Icon(FaIcons.PlayArrow, null)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    playlist.title,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

// BigCar: a list as a row: cover, name over song count, play at the right. A long press opens the
// menu, which is also at the top of the list's own page.
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PlaylistRow(context: ViewContext, playlist: Playlist) {
    val updateId by context.core.groove.playlist.updateId.collectAsState()
    val songsCount = remember(updateId, playlist) { playlist.getSongIds(context.core).size }
    var showOptionsMenu by remember { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onLongClick = { showOptionsMenu = true },
                onClick = { context.navController.navigate(PlaylistViewRoute(playlist.id)) },
            )
            .padding(start = 12.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
    ) {
        Box {
            AsyncImage(
                remember(updateId, playlist) {
                    playlist.createArtworkImageRequest(context.core).build()
                },
                null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(56.dp)
                    .clip(RoundedCornerShape(10.dp)),
            )
            PlaylistDropdownMenu(
                context,
                playlist,
                expanded = showOptionsMenu,
                onDismissRequest = { showOptionsMenu = false },
            )
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 15.dp)
        ) {
            Text(
                playlist.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                context.core.t.XSongs(songsCount.toString()),
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
            )
        }
        IconButton(
            onClick = {
                context.core.radio.shorty.playQueue(playlist.getSortedSongIds(context.core))
            }
        ) {
            Icon(FaIcons.PlayArrow, null)
        }
    }
}

@Composable
fun PlaylistDropdownMenu(
    context: ViewContext,
    playlist: Playlist,
    expanded: Boolean,
    // BigCar: opened while choosing a list to add songs to: only what manages the list itself
    // (rename, delete); playing, queueing, exporting... make no sense there.
    picking: Boolean = false,
    onSongsChanged: (() -> Unit) = {},
    onRename: (() -> Unit) = {},
    onDelete: (() -> Unit) = {},
    onDismissRequest: () -> Unit,
) {
    val savePlaylistLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(MediaExposer.MIMETYPE_M3U)
    ) { uri ->
        uri?.let { _ ->
            try {
                context.core.groove.playlist.savePlaylistToUri(playlist, uri)
                Toast.makeText(
                    context.activity,
                    context.core.t.ExportedX(playlist.title),
                    Toast.LENGTH_SHORT,
                ).show()
            } catch (err: Exception) {
                Logger.error("PlaylistTile", "export failed (activity result)", err)
                Toast.makeText(
                    context.activity,
                    context.core.t.ExportFailedX(
                        err.localizedMessage ?: err.toString()
                    ),
                    Toast.LENGTH_SHORT,
                ).show()
            }
        }
    }

    var showSongsPicker by remember { mutableStateOf(false) }
    var showInfoDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showAddToPlaylistDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf(false) }

    ScaledDropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest
    ) {
        if (!picking) {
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
                        playlist.getSortedSongIds(context.core),
                        shuffle = true,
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
                        playlist.getSortedSongIds(context.core),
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
                    context.core.radio.queue.enqueue(playlist.getSongIds(context.core))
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
            if (playlist.isNotLocal) {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(FaIcons.PlaylistAdd, null)
                    },
                    text = {
                        Text(context.core.t.ManageSongs)
                    },
                    onClick = {
                        onDismissRequest()
                        showSongsPicker = true
                    }
                )
            }
            DropdownMenuItem(
                leadingIcon = {
                    Icon(FaIcons.Info, null)
                },
                text = {
                    Text(context.core.t.Details)
                },
                onClick = {
                    onDismissRequest()
                    showInfoDialog = true
                }
            )
            if (playlist.isNotLocal) {
                DropdownMenuItem(
                    leadingIcon = {
                        Icon(FaIcons.Save, null)
                    },
                    text = {
                        Text(context.core.t.Export)
                    },
                    onClick = {
                        onDismissRequest()
                        try {
                            savePlaylistLauncher.launch("${playlist.title}.m3u")
                        } catch (err: Exception) {
                            Logger.error("PlaylistTile", "export failed", err)
                            Toast.makeText(
                                context.activity,
                                context.core.t.ExportFailedX(
                                    err.localizedMessage ?: err.toString()
                                ),
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                )
            }
        }
        if (playlist.isNotLocal) {
            DropdownMenuItem(
                leadingIcon = {
                    Icon(FaIcons.Edit, null)
                },
                text = {
                    Text(context.core.t.Rename)
                },
                onClick = {
                    onDismissRequest()
                    showRenameDialog = true
                }
            )
        }
        if (!context.core.groove.playlist.isBuiltInPlaylist(playlist)) {
            DropdownMenuItem(
                leadingIcon = {
                    Icon(
                        FaIcons.DeleteForever,
                        null,
                        tint = ThemeColors.Red,
                    )
                },
                text = {
                    Text(context.core.t.Delete)
                },
                onClick = {
                    onDismissRequest()
                    showDeleteDialog = true
                }
            )
        }
    }

    if (showInfoDialog) {
        PlaylistInformationDialog(
            context,
            playlist = playlist,
            onDismissRequest = {
                showInfoDialog = false
            }
        )
    }

    if (showSongsPicker) {
        PlaylistManageSongsDialog(
            context,
            selectedSongIds = playlist.getSongIds(context.core),
            source = context.core.newPipeSourceOf(playlist.id),
            onDone = {
                context.core.groove.playlist.update(playlist.id, it)
                onSongsChanged()
                showSongsPicker = false
            }
        )
    }

    if (showDeleteDialog) {
        ConfirmationDialog(
            context,
            title = {
                Text(context.core.t.DeletePlaylist)
            },
            description = {
                Text(context.core.t.AreYouSureThatYouWantToDeleteThisPlaylist)
            },
            onResult = { result ->
                showDeleteDialog = false
                if (result) {
                    onDelete()
                    context.core.groove.playlist.delete(playlist.id)
                }
            }
        )
    }

    if (showAddToPlaylistDialog) {
        AddToPlaylistDialog(
            context,
            songIds = playlist.getSongIds(context.core),
            onDismissRequest = {
                showAddToPlaylistDialog = false
            }
        )
    }

    if (showRenameDialog) {
        RenamePlaylistDialog(
            context,
            playlist = playlist,
            onRename = onRename,
            onDismissRequest = {
                showRenameDialog = false
            }
        )
    }
}
