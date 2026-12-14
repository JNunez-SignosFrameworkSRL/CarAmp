package com.junior0310.caramp.ui.components

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.MenuDefaults
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.surfaceColorAtElevation
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.junior0310.caramp.services.groove.repositories.SongRepository
import com.junior0310.caramp.services.radio.Radio
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.utils.SimplePath
import com.junior0310.caramp.utils.StringListUtils

@Composable
fun SongTreeList(
    context: ViewContext,
    songIds: List<String>,
    songsCount: Int? = null,
    initialDisabled: List<String>,
    onDisable: ((List<String>) -> Unit),
) {
    val tree by remember(songIds) {
        derivedStateOf { createLinearTree(context, songIds) }
    }
    val disabled = remember {
        mutableStateListOf<String>().apply {
            addAll(initialDisabled)
        }
    }
    val pathsSortBy by context.core.settings.lastUsedTreePathSortBy.flow.collectAsState()
    val pathsSortReverse by context.core.settings.lastUsedTreePathSortReverse.flow.collectAsState()
    val songsSortBy by context.core.settings.lastUsedSongsSortBy.flow.collectAsState()
    val songsSortReverse by context.core.settings.lastUsedSongsSortReverse.flow.collectAsState()
    val sortedTree by remember(tree, pathsSortBy, pathsSortReverse, songsSortBy, songsSortReverse) {
        derivedStateOf {
            val pairs = StringListUtils.sort(tree.keys.toList(), pathsSortBy, pathsSortReverse)
                .map {
                    it to context.core.groove.song.sort(
                        tree[it]!!,
                        songsSortBy,
                        songsSortReverse
                    )
                }
            mapOf(*pairs.toTypedArray())
        }
    }
    val sortedSongIds by remember(sortedTree) {
        derivedStateOf { sortedTree.values.flatten() }
    }

    MediaSortBarScaffold(
        mediaSortBar = {
            SongTreeListMediaSortBar(
                context,
                songsCount = songsCount ?: songIds.size,
                pathsSortBy = pathsSortBy,
                pathsSortReverse = pathsSortReverse,
                songsSortBy = songsSortBy,
                songsSortReverse = songsSortReverse,
                setPathsSortBy = {
                    context.core.settings.lastUsedTreePathSortBy.setValue(it)
                },
                setPathsSortReverse = {
                    context.core.settings.lastUsedTreePathSortReverse.setValue(it)
                },
                setSongsSortBy = {
                    context.core.settings.lastUsedSongsSortBy.setValue(it)
                },
                setSongsSortReverse = {
                    context.core.settings.lastUsedSongsSortReverse.setValue(it)
                },
            )
        },
        content = {
            when {
                songIds.isEmpty() -> IconTextBody(
                    icon = { modifier ->
                        Icon(
                            FaIcons.MusicNote,
                            null,
                            modifier = modifier,
                        )
                    },
                    content = { Text(context.core.t.DamnThisIsSoEmpty) }
                )

                else -> SongTreeListContent(
                    context,
                    tree = sortedTree,
                    songIds = sortedSongIds,
                    disabled = disabled,
                    togglePath = { dirname ->
                        when {
                            disabled.contains(dirname) -> disabled.remove(dirname)
                            else -> disabled.add(dirname)
                        }
                        onDisable(disabled.toList())
                    }
                )
            }
        }
    )
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SongTreeListContent(
    context: ViewContext,
    tree: Map<String, List<String>>,
    songIds: List<String>,
    disabled: List<String>,
    togglePath: (String) -> Unit,
) {
    val lazyListState = rememberLazyListState()
    val queue by context.core.radio.observatory.queue.collectAsState()
    val queueIndex by context.core.radio.observatory.queueIndex.collectAsState()
    val currentPlayingSongId by remember(queue, queueIndex) {
        derivedStateOf { queue.getOrNull(queueIndex) }
    }
    val favoriteIds by context.core.groove.playlist.favorites.collectAsState()

    LazyColumn(
        state = lazyListState,
        modifier = Modifier.drawScrollBar(lazyListState),
    ) {
        tree.forEach { (dirname, childSongIds) ->
            val show = !disabled.contains(dirname)
            val sepPadding = if (show) 4.dp else 0.dp

            stickyHeader {
                Box(modifier = Modifier.padding(bottom = sepPadding)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.surfaceColorAtElevation(1.dp))
                            .clickable { togglePath(dirname) }
                            .padding(
                                start = 12.dp,
                                end = 8.dp,
                                top = 4.dp,
                                bottom = 4.dp
                            )
                    ) {
                        Icon(
                            when {
                                show -> FaIcons.ExpandMore
                                else -> FaIcons.ChevronRight
                            },
                            null,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(dirname, style = MaterialTheme.typography.labelMedium)
                        Spacer(modifier = Modifier.weight(1f))

                        var showOptionsMenu by remember { mutableStateOf(false) }
                        SongTreeListSongCardIconButton(
                            icon = { modifier ->
                                Icon(
                                    FaIcons.MoreVert,
                                    null,
                                    modifier = modifier,
                                )
                                GenericSongListDropdown(
                                    context,
                                    songIds = childSongIds,
                                    expanded = showOptionsMenu,
                                    onDismissRequest = {
                                        showOptionsMenu = false
                                    }
                                )
                            },
                            onClick = {
                                showOptionsMenu = !showOptionsMenu
                            }
                        )
                    }
                }
            }

            if (show) {
                items(childSongIds) { songId ->
                    context.core.groove.song.get(songId)?.let { song ->
                        val isCurrentPlaying by remember(song, currentPlayingSongId) {
                            derivedStateOf { song.id == currentPlayingSongId }
                        }
                        val isFavorite by remember(favoriteIds, song) {
                            derivedStateOf { favoriteIds.contains(song.id) }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(5.dp))
                                .clickable {
                                    context.core.radio.shorty.playQueue(
                                        songIds,
                                        Radio.PlayOptions(index = songIds.indexOf(song.id))
                                    )
                                }
                                .padding(start = 12.dp, end = 8.dp, top = 6.dp, bottom = 6.dp)
                        ) {
                            AsyncImage(
                                song.createArtworkImageRequest(context.core)
                                    .build(),
                                null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(RoundedCornerShape(5.dp)),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    song.title,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        color = when {
                                            isCurrentPlaying -> MaterialTheme.colorScheme.primary
                                            else -> LocalTextStyle.current.color
                                        }
                                    ),
                                )
                                if (song.artists.isNotEmpty()) {
                                    Text(
                                        song.artists.joinToString(),
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                }
                            }
                            Row {
                                if (isFavorite) {
                                    SongTreeListSongCardIconButton(
                                        icon = { modifier ->
                                            Icon(
                                                FaIcons.Favorite,
                                                null,
                                                modifier = modifier,
                                                tint = MaterialTheme.colorScheme.primary,
                                            )
                                        },
                                        onClick = {
                                            context.core.groove.playlist.unfavorite(song.id)
                                        }
                                    )
                                }
                                Spacer(modifier = Modifier.width(4.dp))

                                var showOptionsMenu by remember { mutableStateOf(false) }
                                SongTreeListSongCardIconButton(
                                    icon = { modifier ->
                                        Icon(
                                            FaIcons.MoreVert,
                                            null,
                                            modifier = modifier,
                                        )
                                        SongDropdownMenu(
                                            context,
                                            song,
                                            isFavorite = isFavorite,
                                            expanded = showOptionsMenu,
                                            onDismissRequest = {
                                                showOptionsMenu = false
                                            }
                                        )
                                    },
                                    onClick = {
                                        showOptionsMenu = !showOptionsMenu
                                    }
                                )
                            }
                        }
                    }
                }
            }

            item {
                HorizontalDivider(modifier = Modifier.padding(top = sepPadding))
            }
        }
    }
}

@Composable
fun SongTreeListSongCardIconButton(
    icon: @Composable (Modifier) -> Unit,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .clickable { onClick() }
    ) {
        icon(
            Modifier
                .size(20.dp)
                .padding(start = 5.dp, top = 5.dp),
        )
    }
}

@Composable
private fun SongTreeListMediaSortBar(
    context: ViewContext,
    songsCount: Int,
    pathsSortBy: StringListUtils.SortBy,
    pathsSortReverse: Boolean,
    songsSortBy: SongRepository.SortBy,
    songsSortReverse: Boolean,
    setPathsSortBy: (StringListUtils.SortBy) -> Unit,
    setPathsSortReverse: (Boolean) -> Unit,
    setSongsSortBy: (SongRepository.SortBy) -> Unit,
    setSongsSortReverse: (Boolean) -> Unit,
) {
    val currentTextStyle = MaterialTheme.typography.bodySmall.run {
        copy(color = MaterialTheme.colorScheme.onSurface)
    }
    var showSortMenu by remember { mutableStateOf(false) }

    Row(
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Box(
            modifier = Modifier
                .padding(8.dp, 4.dp)
                .clip(RoundedCornerShape(100))
                .clickable {
                    showSortMenu = !showSortMenu
                }
                .padding(8.dp, 8.dp)
        ) {
            ProvideTextStyle(value = currentTextStyle) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(end = 2.dp),
                ) {
                    Icon(
                        when {
                            pathsSortReverse -> FaIcons.ArrowDownward
                            else -> FaIcons.ArrowUpward
                        },
                        null,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(pathsSortBy.label(context))
                    HorizontalDivider(
                        modifier = Modifier
                            .size(9.dp, 12.dp)
                            .padding(4.dp, 0.dp)
                    )
                    Icon(
                        when {
                            songsSortReverse -> FaIcons.ArrowDownward
                            else -> FaIcons.ArrowUpward
                        },
                        null,
                        modifier = Modifier.size(12.dp),
                    )
                    Text(songsSortBy.label(context))
                }
            }
            ScaledDropdownMenu(
                expanded = showSortMenu,
                onDismissRequest = {
                    showSortMenu = false
                },
            ) {
                Row {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            context.core.t.Folders,
                            style = currentTextStyle,
                            modifier = Modifier.padding(16.dp, 8.dp),
                        )
                        StringListUtils.SortBy.entries.forEach { sortBy ->
                            SongTreeListMediaSortBarDropdownMenuItem(
                                selected = pathsSortBy == sortBy,
                                reversed = pathsSortReverse,
                                text = { Text(sortBy.label(context)) },
                                onClick = {
                                    when (pathsSortBy) {
                                        sortBy -> setPathsSortReverse(!pathsSortReverse)
                                        else -> setPathsSortBy(sortBy)
                                    }
                                },
                            )
                        }
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            context.core.t.Songs,
                            style = currentTextStyle,
                            modifier = Modifier.padding(16.dp, 8.dp),
                        )
                        SongRepository.SortBy.entries.forEach { sortBy ->
                            SongTreeListMediaSortBarDropdownMenuItem(
                                selected = songsSortBy == sortBy,
                                reversed = songsSortReverse,
                                text = { Text(sortBy.label(context)) },
                                onClick = {
                                    when (songsSortBy) {
                                        sortBy -> setSongsSortReverse(!songsSortReverse)
                                        else -> setSongsSortBy(sortBy)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        }
        Text(
            context.core.t.XSongs(songsCount.toString()),
            style = currentTextStyle,
            modifier = Modifier.padding(16.dp, 0.dp),
        )
    }
}

@Composable
private fun SongTreeListMediaSortBarDropdownMenuItem(
    selected: Boolean,
    reversed: Boolean,
    text: @Composable () -> Unit,
    onClick: () -> Unit,
) {
    DropdownMenuItem(
        contentPadding = MenuDefaults.DropdownMenuItemContentPadding.run {
            val horizontalPadding = calculateLeftPadding(LayoutDirection.Ltr)
            PaddingValues(
                start = horizontalPadding.div(2),
                end = horizontalPadding.times(4),
            )
        },
        leadingIcon = {
            when {
                selected -> IconButton(
                    content = {
                        Icon(
                            when {
                                reversed -> FaIcons.ArrowCircleDown
                                else -> FaIcons.ArrowCircleUp
                            },
                            null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    },
                    onClick = onClick,
                )

                else -> RadioButton(
                    selected = false,
                    onClick = onClick,
                )
            }
        },
        text = text,
        onClick = onClick,
    )
}

fun StringListUtils.SortBy.label(context: ViewContext) = when (this) {
    StringListUtils.SortBy.CUSTOM -> context.core.t.Custom
    StringListUtils.SortBy.NAME -> context.core.t.Name
}

private fun createLinearTree(
    context: ViewContext,
    songIds: List<String>,
): Map<String, List<String>> {
    val result = mutableMapOf<String, MutableList<String>>()
    songIds.forEach { songId ->
        val song = context.core.groove.song.get(songId) ?: return@forEach
        val parsedPath = SimplePath(song.path)
        val dirname = parsedPath.parent!!.pathString
        if (!result.containsKey(dirname)) {
            result[dirname] = mutableListOf()
        }
        result[dirname]!!.add(songId)
    }
    return result
}
