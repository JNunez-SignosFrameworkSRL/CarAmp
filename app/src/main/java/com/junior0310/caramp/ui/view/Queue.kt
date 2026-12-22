package com.junior0310.caramp.ui.view

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.TriStateCheckbox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.groove.Groove
import com.junior0310.caramp.ui.components.DraggableSongRow
import com.junior0310.caramp.ui.components.IconButtonPlaceholderSize
import com.junior0310.caramp.ui.components.NewPlaylistDialog
import com.junior0310.caramp.ui.components.SongCard
import com.junior0310.caramp.ui.components.TopAppBarMinimalTitle
import com.junior0310.caramp.ui.components.rememberSongRows
import com.junior0310.caramp.ui.components.rememberSongRowsDragState
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.view.nowPlaying.NothingPlayingBody
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

@Serializable
object QueueViewRoute

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueView(context: ViewContext) {
    val coroutineScope = rememberCoroutineScope()
    val queue by context.core.radio.observatory.queue.collectAsState()
    val queueIndex by context.core.radio.observatory.queueIndex.collectAsState()
    val listState = rememberLazyListState(
        initialFirstVisibleItemIndex = queueIndex,
    )
    // BigCar: songs can be dragged to another place.
    val songRows = rememberSongRows(queue)
    val dragState = rememberSongRowsDragState(listState, songRows)
    // BigCar: checked songs, by row, so they stay checked when the order changes.
    var selectedKeys by remember { mutableStateOf(emptySet<String>()) }
    val selectedRows = songRows.rows.filter { it.key in selectedKeys }
    val allSelected = selectedRows.isNotEmpty() && selectedRows.size == songRows.rows.size
    var showSaveDialog by remember { mutableStateOf(false) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    TopAppBarMinimalTitle(
                        modifier = Modifier.padding(start = IconButtonPlaceholderSize)
                    ) {
                        Text(context.core.t.Queue)
                    }
                },
                colors = TopAppBarDefaults.mediumTopAppBarColors(
                    containerColor = Color.Transparent
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            context.navController.popBackStack()
                        }
                    ) {
                        Icon(
                            FaIcons.ExpandMore,
                            null,
                            modifier = Modifier.size(32.dp)
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = {
                            showSaveDialog = !showSaveDialog
                        }
                    ) {
                        Icon(FaIcons.Save, null)
                    }

                    // BigCar: clears the checked songs only; with all of them checked, the whole queue.
                    IconButton(
                        enabled = selectedRows.isNotEmpty(),
                        onClick = {
                            if (allSelected) {
                                context.core.radio.stop()
                                // Cleared on purpose: it must not come back on the next start.
                                context.core.settings.previousSongQueue.setValue(null)
                            } else {
                                context.core.radio.queue.remove(selectedRows.map { it.index })
                            }
                            selectedKeys = emptySet()
                        }
                    ) {
                        Icon(FaIcons.Delete, null)
                    }
                }
            )
        },
        content = { contentPadding ->
            Column(
                modifier = Modifier
                    .padding(contentPadding)
                    .fillMaxSize()
            ) {
                if (queue.isEmpty()) {
                    NothingPlayingBody(context)
                } else {
                    val toggleAll = {
                        selectedKeys = when {
                            allSelected -> emptySet()
                            else -> songRows.rows.map { it.key }.toSet()
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = toggleAll)
                            .padding(start = 12.dp, end = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TriStateCheckbox(
                            state = when {
                                allSelected -> ToggleableState.On
                                selectedRows.isNotEmpty() -> ToggleableState.Indeterminate
                                else -> ToggleableState.Off
                            },
                            onClick = toggleAll,
                            modifier = Modifier.offset((-4).dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            when {
                                selectedRows.isEmpty() -> context.core.t.SelectAll
                                else -> context.core.t.XSelected(selectedRows.size.toString())
                            }
                        )
                    }
                    LazyColumn(state = listState) {
                        itemsIndexed(
                            songRows.rows,
                            key = { _, row -> row.key },
                            contentType = { _, _ -> Groove.Kind.SONG },
                        ) { position, row ->
                            // BigCar: its place in the real queue, also while it is being dragged.
                            val i = row.index
                            context.core.groove.song.get(row.songId)?.let { song ->
                                DraggableSongRow(
                                    dragState,
                                    songRows,
                                    row,
                                    onDrop = { from, to ->
                                        context.core.radio.queue.move(from, to)
                                    },
                                ) {
                                    SongCard(
                                        context,
                                        song,
                                        autoHighlight = false,
                                        highlighted = i == queueIndex,
                                        leading = {
                                            Checkbox(
                                                checked = row.key in selectedKeys,
                                                onCheckedChange = { checked ->
                                                    selectedKeys = when {
                                                        checked -> selectedKeys + row.key
                                                        else -> selectedKeys - row.key
                                                    }
                                                },
                                                modifier = Modifier.offset((-4).dp)
                                            )
                                            Spacer(modifier = Modifier.width(8.dp))
                                        },
                                        thumbnailLabel = {
                                            Text((position + 1).toString())
                                        },
                                        onClick = {
                                            context.core.radio.jumpTo(i)
                                            coroutineScope.launch {
                                                listState.animateScrollToItem(i)
                                            }
                                        },
                                    )
                                    if (i < queueIndex) {
                                        Box(
                                            modifier = Modifier
                                                .matchParentSize()
                                                .background(
                                                    MaterialTheme.colorScheme.background.copy(alpha = 0.3f)
                                                )
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    )

    if (showSaveDialog) {
        NewPlaylistDialog(
            context,
            initialSongIds = queue.toList(),
            onDone = { playlist ->
                showSaveDialog = false
                context.core.groove.playlist.add(playlist)
            },
            onDismissRequest = {
                showSaveDialog = false
            }
        )
    }
}
