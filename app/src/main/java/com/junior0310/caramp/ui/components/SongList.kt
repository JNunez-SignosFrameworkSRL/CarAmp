package com.junior0310.caramp.ui.components

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.groove.Groove
import com.junior0310.caramp.services.groove.Song
import com.junior0310.caramp.services.groove.repositories.SongRepository
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.utils.ActivityUtils
import kotlinx.coroutines.launch

enum class SongListType {
    Default,
    Playlist,
    Album,
}

@Composable
fun SongList(
    context: ViewContext,
    songIds: List<String>,
    songsCount: Int? = null,
    leadingContent: (LazyListScope.() -> Unit)? = null,
    trailingContent: (LazyListScope.() -> Unit)? = null,
    trailingOptionsContent: (@Composable ColumnScope.(Int, Song, () -> Unit) -> Unit)? = null,
    cardThumbnailLabel: (@Composable (Int, Song) -> Unit)? = null,
    cardThumbnailLabelStyle: SongCardThumbnailLabelStyle = SongCardThumbnailLabelStyle.Default,
    type: SongListType = SongListType.Default,
    disableHeartIcon: Boolean = false,
    enableAddMediaFoldersHint: Boolean = false,
    // BigCar: gets the new order when a song is dragged; only in the "Custom" sort.
    onReorder: ((List<String>) -> Unit)? = null,
) {
    val sortBy by type.getLastUsedSortBy(context).flow.collectAsState()
    val sortReverse by type.getLastUsedSortReverse(context).flow.collectAsState()
    val sortedSongIds by remember(songIds, sortBy, sortReverse) {
        derivedStateOf {
            context.core.groove.song.sort(songIds, sortBy, sortReverse)
        }
    }

    MediaSortBarScaffold(
        mediaSortBar = {
            MediaSortBar(
                context,
                reverse = sortReverse,
                onReverseChange = {
                    type.setLastUsedSortReverse(context, it)
                },
                sort = sortBy,
                sorts = SongRepository.SortBy.entries
                    .associateWith { x -> ViewContext.parameterizedFn { x.label(it) } },
                onSortChange = {
                    type.setLastUsedSortBy(context, it)
                },
                label = {
                    Text(context.core.t.XSongs((songsCount ?: songIds.size).toString()))
                },
                onShufflePlay = {
                    context.core.radio.shorty.playQueue(sortedSongIds, shuffle = true)
                }
            )
        },
        content = {
            when {
                songIds.isEmpty() -> IconTextBody(
                    icon = { modifier ->
                        Icon(FaIcons.MusicNote, null, modifier = modifier)
                    },
                    content = {
                        Text(context.core.t.DamnThisIsSoEmpty)
                        if (enableAddMediaFoldersHint) {
                            // BigCar: one-tap first-run setup — the text-only hint was unfindable
                            // on the car's factory-fresh install. Opens the system folder picker
                            // directly and scans the picked folder immediately.
                            val pickFolderLauncher = rememberLauncherForActivityResult(
                                ActivityResultContracts.OpenDocumentTree()
                            ) { uri ->
                                uri?.let {
                                    ActivityUtils.makePersistableReadableUri(
                                        context.core.applicationContext, it
                                    )
                                    context.core.settings.mediaFolders.setValue(
                                        context.core.settings.mediaFolders.value + it
                                    )
                                    context.core.radio.stop()
                                    context.core.groove.coroutineScope.launch {
                                        context.core.groove.fetch(
                                            Groove.FetchOptions(resetInMemoryCache = true)
                                        )
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(12.dp))
                            FilledTonalButton(
                                onClick = { pickFolderLauncher.launch(null) },
                            ) {
                                Icon(
                                    FaIcons.RuleFolder,
                                    null,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(context.core.t.SelectMediaFolder)
                            }
                        }
                    }
                )

                else -> {
                    val lazyListState = rememberLazyListState()
                    val songRows = rememberSongRows(sortedSongIds)
                    val dragState = rememberSongRowsDragState(lazyListState, songRows)
                    val canReorder = onReorder != null && sortBy == SongRepository.SortBy.CUSTOM

                    LazyColumn(
                        state = lazyListState,
                        modifier = Modifier.drawScrollBar(lazyListState)
                    ) {
                        leadingContent?.invoke(this)
                        itemsIndexed(
                            songRows.rows,
                            key = { _, row -> row.key },
                            contentType = { _, _ -> Groove.Kind.SONG }
                        ) { _, row ->
                            val i = row.index
                            context.core.groove.song.get(row.songId)?.let { song ->
                                DraggableSongRow(
                                    dragState,
                                    songRows,
                                    row,
                                    enabled = canReorder,
                                    onDrop = { _, _ ->
                                        val order = songRows.rows.map { it.songId }
                                        onReorder?.invoke(if (sortReverse) order.reversed() else order)
                                    },
                                ) {
                                SongCard(
                                    context,
                                    song = song,
                                    thumbnailLabel = cardThumbnailLabel?.let {
                                        { it(i, song) }
                                    },
                                    thumbnailLabelStyle = cardThumbnailLabelStyle,
                                    disableHeartIcon = disableHeartIcon,
                                    trailingOptionsContent = trailingOptionsContent?.let {
                                        { onDismissRequest -> it(i, song, onDismissRequest) }
                                    },
                                ) {
                                    context.core.radio.shorty.playSong(
                                        sortedSongIds,
                                        i,
                                    )
                                }
                                }
                            }
                        }
                        trailingContent?.invoke(this)
                    }
                }
            }
        }
    )
}

fun SongRepository.SortBy.label(context: ViewContext) = when (this) {
    SongRepository.SortBy.CUSTOM -> context.core.t.Custom
    SongRepository.SortBy.TITLE -> context.core.t.Title
    SongRepository.SortBy.ARTIST -> context.core.t.Artist
    SongRepository.SortBy.ALBUM -> context.core.t.Album
    SongRepository.SortBy.DURATION -> context.core.t.Duration
    SongRepository.SortBy.DATE_MODIFIED -> context.core.t.LastModified
    SongRepository.SortBy.COMPOSER -> context.core.t.Composer
    SongRepository.SortBy.ALBUM_ARTIST -> context.core.t.AlbumArtist
    SongRepository.SortBy.YEAR -> context.core.t.Year
    SongRepository.SortBy.FILENAME -> context.core.t.Filename
    SongRepository.SortBy.TRACK_NUMBER -> context.core.t.TrackNumber
}

fun SongListType.getLastUsedSortBy(context: ViewContext) = when (this) {
    SongListType.Default -> context.core.settings.lastUsedSongsSortBy
    SongListType.Album -> context.core.settings.lastUsedAlbumSongsSortBy
    SongListType.Playlist -> context.core.settings.lastUsedPlaylistSongsSortBy
}

fun SongListType.setLastUsedSortBy(context: ViewContext, sort: SongRepository.SortBy) =
    when (this) {
        SongListType.Default -> context.core.settings.lastUsedSongsSortBy.setValue(sort)
        SongListType.Playlist -> context.core.settings.lastUsedPlaylistSongsSortBy.setValue(sort)
        SongListType.Album -> context.core.settings.lastUsedAlbumSongsSortBy.setValue(sort)
    }

fun SongListType.getLastUsedSortReverse(context: ViewContext) = when (this) {
    SongListType.Default -> context.core.settings.lastUsedSongsSortReverse
    SongListType.Playlist -> context.core.settings.lastUsedPlaylistSongsSortReverse
    SongListType.Album -> context.core.settings.lastUsedAlbumSongsSortReverse
}

fun SongListType.setLastUsedSortReverse(context: ViewContext, reverse: Boolean) = when (this) {
    SongListType.Default -> context.core.settings.lastUsedSongsSortReverse.setValue(reverse)
    SongListType.Playlist -> context.core.settings.lastUsedPlaylistSongsSortReverse.setValue(
        reverse
    )

    SongListType.Album -> context.core.settings.lastUsedAlbumSongsSortReverse.setValue(reverse)
}
