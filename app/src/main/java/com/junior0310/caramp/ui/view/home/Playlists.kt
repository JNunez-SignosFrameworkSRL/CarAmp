package com.junior0310.caramp.ui.view.home

import com.junior0310.caramp.ui.icons.FaIcons

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ElevatedButton
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.groove.MediaExposer
import com.junior0310.caramp.services.groove.Playlist
import com.junior0310.caramp.services.youtube.NewPipeSource
import com.junior0310.caramp.ui.components.LoaderScaffold
import com.junior0310.caramp.ui.components.NewPlaylistDialog
import com.junior0310.caramp.ui.components.PlaylistGrid
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.utils.ActivityUtils
import com.junior0310.caramp.utils.Logger

@Composable
fun PlaylistsView(context: ViewContext, source: NewPipeSource? = null) {
    val isUpdating by context.core.groove.playlist.isUpdating.collectAsState()
    // BigCar: each source has its own lists (null: local).
    val allPlaylists by context.core.groove.playlist.all.collectAsState()
    val playlists = remember(allPlaylists, source) {
        allPlaylists.filter { context.core.newPipeSourceOf(it) == source }
    }
    var showPlaylistCreator by remember { mutableStateOf(false) }

    val openPlaylistLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        uris.forEach { x ->
            try {
                ActivityUtils.makePersistableReadableUri(context.core.applicationContext, x)
                val playlist = Playlist.parse(context.core, null, x, source)
                context.core.groove.playlist.add(playlist)
            } catch (err: Exception) {
                Logger.error("PlaylistView", "import failed (activity result)", err)
                Toast.makeText(
                    context.core.applicationContext,
                    context.core.t.InvalidM3UFile,
                    Toast.LENGTH_LONG,
                ).show()
            }
        }
    }

    LoaderScaffold(context, isLoading = isUpdating) {
        PlaylistGrid(
            context,
            playlistIds = playlists,
            playlistsCount = playlists.size,
            leadingContent = {
                PlaylistControlBar(
                    context,
                    showPlaylistCreator = {
                        showPlaylistCreator = true
                    },
                    showPlaylistPicker = {
                        openPlaylistLauncher.launch(arrayOf(MediaExposer.MIMETYPE_M3U))
                    },
                )
                Spacer(modifier = Modifier.height(4.dp))
            }
        )
    }

    if (showPlaylistCreator) {
        NewPlaylistDialog(
            context,
            source = source,
            onDone = { playlist ->
                showPlaylistCreator = false
                context.core.groove.playlist.add(playlist)
            },
            onDismissRequest = {
                showPlaylistCreator = false
            }
        )
    }
}

@Composable
private fun PlaylistControlBar(
    context: ViewContext,
    showPlaylistCreator: () -> Unit,
    showPlaylistPicker: () -> Unit,
) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(20.dp, 0.dp),
    ) {
        ElevatedButton(
            modifier = Modifier.weight(1f),
            onClick = showPlaylistCreator,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    FaIcons.Add,
                    null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                // BigCar: short captions; this page is already about lists.
                Text(context.core.t.New, maxLines = 1)
            }
        }
        ElevatedButton(
            modifier = Modifier.weight(1f),
            onClick = showPlaylistPicker,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    FaIcons.ImportExport,
                    null,
                    modifier = Modifier.size(16.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(context.core.t.Import, maxLines = 1)
            }
        }
    }
}
