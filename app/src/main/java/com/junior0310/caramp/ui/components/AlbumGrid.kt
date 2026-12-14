package com.junior0310.caramp.ui.components

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.junior0310.caramp.services.groove.Groove
import com.junior0310.caramp.services.groove.repositories.AlbumRepository
import com.junior0310.caramp.ui.helpers.ViewContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumGrid(
    context: ViewContext,
    albumIds: List<String>,
    albumsCount: Int? = null,
) {
    val sortBy by context.core.settings.lastUsedAlbumsSortBy.flow.collectAsState()
    val sortReverse by context.core.settings.lastUsedAlbumsSortReverse.flow.collectAsState()
    val sortedAlbumIds by remember(albumIds, sortBy, sortReverse) {
        derivedStateOf {
            context.core.groove.album.sort(albumIds, sortBy, sortReverse)
        }
    }
    val horizontalGridColumns by context.core.settings.lastUsedAlbumsHorizontalGridColumns.flow.collectAsState()
    val verticalGridColumns by context.core.settings.lastUsedAlbumsVerticalGridColumns.flow.collectAsState()
    val gridColumns by remember(horizontalGridColumns, verticalGridColumns) {
        derivedStateOf {
            ResponsiveGridColumns(horizontalGridColumns, verticalGridColumns)
        }
    }
    var showModifyLayoutSheet by remember { mutableStateOf(false) }

    MediaSortBarScaffold(
        mediaSortBar = {
            MediaSortBar(
                context,
                reverse = sortReverse,
                onReverseChange = {
                    context.core.settings.lastUsedAlbumsSortReverse.setValue(it)
                },
                sort = sortBy,
                sorts = AlbumRepository.SortBy.entries.associateWith { x ->
                    ViewContext.parameterizedFn { x.label(it) }
                },
                onSortChange = {
                    context.core.settings.lastUsedAlbumsSortBy.setValue(it)
                },
                label = {
                    Text(context.core.t.XAlbums((albumsCount ?: albumIds.size).toString()))
                },
                onShowModifyLayout = {
                    showModifyLayoutSheet = true
                },
            )
        },
        content = {
            when {
                albumIds.isEmpty() -> IconTextBody(
                    icon = { modifier ->
                        Icon(
                            FaIcons.Album,
                            null,
                            modifier = modifier,
                        )
                    },
                    content = { Text(context.core.t.DamnThisIsSoEmpty) }
                )

                else -> ResponsiveGrid(gridColumns) {
                    itemsIndexed(
                        sortedAlbumIds,
                        key = { i, x -> "$i-$x" },
                        contentType = { _, _ -> Groove.Kind.ALBUM }
                    ) { _, albumId ->
                        context.core.groove.album.get(albumId)?.let { album ->
                            AlbumTile(context, album)
                        }
                    }
                }
            }

            if (showModifyLayoutSheet) {
                ResponsiveGridSizeAdjustBottomSheet(
                    context,
                    columns = gridColumns,
                    onColumnsChange = {
                        context.core.settings.lastUsedAlbumsHorizontalGridColumns.setValue(
                            it.horizontal
                        )
                        context.core.settings.lastUsedAlbumsVerticalGridColumns.setValue(
                            it.vertical
                        )
                    },
                    onDismissRequest = {
                        showModifyLayoutSheet = false
                    }
                )
            }
        }
    )
}

private fun AlbumRepository.SortBy.label(context: ViewContext) = when (this) {
    AlbumRepository.SortBy.CUSTOM -> context.core.t.Custom
    AlbumRepository.SortBy.ALBUM_NAME -> context.core.t.Album
    AlbumRepository.SortBy.ARTIST_NAME -> context.core.t.Artist
    AlbumRepository.SortBy.TRACKS_COUNT -> context.core.t.TrackCount
    AlbumRepository.SortBy.YEAR -> context.core.t.Year
}
