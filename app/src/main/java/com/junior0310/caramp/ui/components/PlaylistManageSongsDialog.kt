package com.junior0310.caramp.ui.components

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.youtube.NewPipeSource
import com.junior0310.caramp.ui.helpers.ViewContext

@Composable
fun PlaylistManageSongsDialog(
    context: ViewContext,
    selectedSongIds: List<String>,
    // BigCar: a YouTube / SoundCloud list picks from that source's Favorites and History.
    source: NewPipeSource? = null,
    onDone: (List<String>) -> Unit,
) {
    val localSongIds by context.core.groove.song.all.collectAsState()
    val allSongIds = remember(source, localSongIds) {
        if (source == null) localSongIds
        else (selectedSongIds + source.saved.value + source.history.value).distinct()
    }
    val nSelectedSongIds = remember { selectedSongIds.toMutableStateList() }
    var terms by remember { mutableStateOf("") }
    val songIds by remember(allSongIds, terms, selectedSongIds) {
        derivedStateOf {
            context.core.groove.song.search(allSongIds, terms, limit = -1)
                .map { it.entity }
                .sortedBy { !selectedSongIds.contains(it) }
        }
    }

    ScaffoldDialog(
        onDismissRequest = {
            onDone(nSelectedSongIds.toList())
        },
        title = {
            Text(context.core.t.ManageSongs)
        },
        titleLeading = {
            Box(
                modifier = Modifier
                    .padding(start = 8.dp)
                    .clip(CircleShape)
                    .clickable {
                        onDone(selectedSongIds)
                    },
            ) {
                Icon(
                    FaIcons.Close,
                    null,
                    modifier = Modifier.padding(8.dp)
                )
            }
        },
        titleTrailing = {
            Box(
                modifier = Modifier
                    .padding(end = 8.dp)
                    .clip(CircleShape)
                    .clickable {
                        onDone(nSelectedSongIds.toList())
                    },
            ) {
                Icon(
                    FaIcons.Done,
                    null,
                    modifier = Modifier.padding(8.dp)
                )
            }
        },
        content = {
            Column {
                TextField(
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RectangleShape,
                    colors = MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp).let {
                        TextFieldDefaults.colors(
                            focusedContainerColor = it,
                            unfocusedContainerColor = it,
                        )
                    },
                    placeholder = {
                        Text(context.core.t.SearchYourMusic)
                    },
                    value = terms,
                    onValueChange = {
                        terms = it
                    },
                )
                when {
                    songIds.isEmpty() -> Box(modifier = Modifier.padding(0.dp, 12.dp)) {
                        SubtleCaptionText(context.core.t.DamnThisIsSoEmpty)
                    }

                    else -> BoxWithConstraints {
                        LazyColumn(
                            modifier = Modifier
                                .height(this@BoxWithConstraints.maxHeight)
                                .padding(bottom = 4.dp)
                        ) {
                            items(songIds) { songId ->
                                context.core.groove.song.get(songId)?.let { song ->
                                    SongCard(
                                        context,
                                        song = song,
                                        thumbnailLabel = when {
                                            nSelectedSongIds.contains(song.id) -> ({
                                                Icon(
                                                    FaIcons.Check,
                                                    null,
                                                    modifier = Modifier.size(12.dp),
                                                )
                                            })

                                            else -> null
                                        },
                                        disableHeartIcon = true,
                                    ) {
                                        when {
                                            nSelectedSongIds.contains(song.id) -> {
                                                nSelectedSongIds.remove(song.id)
                                            }

                                            else -> nSelectedSongIds.add(song.id)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    )
}
