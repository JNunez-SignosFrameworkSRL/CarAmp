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
import com.junior0310.caramp.services.groove.repositories.ArtistRepository
import com.junior0310.caramp.ui.helpers.ViewContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArtistGrid(
    context: ViewContext,
    artistName: List<String>,
    artistsCount: Int? = null,
) {
    val sortBy by context.core.settings.lastUsedArtistsSortBy.flow.collectAsState()
    val sortReverse by context.core.settings.lastUsedArtistsSortReverse.flow.collectAsState()
    val sortedArtistNames by remember(artistName, sortBy, sortReverse) {
        derivedStateOf {
            context.core.groove.artist.sort(artistName, sortBy, sortReverse)
        }
    }
    val horizontalGridColumns by context.core.settings.lastUsedArtistsHorizontalGridColumns.flow.collectAsState()
    val verticalGridColumns by context.core.settings.lastUsedArtistsVerticalGridColumns.flow.collectAsState()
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
                    context.core.settings.lastUsedArtistsSortReverse.setValue(it)
                },
                sort = sortBy,
                sorts = ArtistRepository.SortBy.entries
                    .associateWith { x -> ViewContext.parameterizedFn { x.label(it) } },
                onSortChange = {
                    context.core.settings.lastUsedArtistsSortBy.setValue(it)
                },
                label = {
                    Text(context.core.t.XArtists((artistsCount ?: artistName.size).toString()))
                },
                onShowModifyLayout = {
                    showModifyLayoutSheet = true
                },
            )
        },
        content = {
            when {
                artistName.isEmpty() -> IconTextBody(
                    icon = { modifier ->
                        Icon(
                            FaIcons.Person,
                            null,
                            modifier = modifier,
                        )
                    },
                    content = { Text(context.core.t.DamnThisIsSoEmpty) }
                )

                else -> ResponsiveGrid(gridColumns) {
                    itemsIndexed(
                        sortedArtistNames,
                        key = { i, x -> "$i-$x" },
                        contentType = { _, _ -> Groove.Kind.ARTIST }
                    ) { _, artistName ->
                        context.core.groove.artist.get(artistName)?.let { artist ->
                            ArtistTile(context, artist)
                        }
                    }
                }
            }

            if (showModifyLayoutSheet) {
                ResponsiveGridSizeAdjustBottomSheet(
                    context,
                    columns = gridColumns,
                    onColumnsChange = {
                        context.core.settings.lastUsedArtistsHorizontalGridColumns.setValue(
                            it.horizontal
                        )
                        context.core.settings.lastUsedArtistsVerticalGridColumns.setValue(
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

private fun ArtistRepository.SortBy.label(context: ViewContext) = when (this) {
    ArtistRepository.SortBy.CUSTOM -> context.core.t.Custom
    ArtistRepository.SortBy.ARTIST_NAME -> context.core.t.Artist
    ArtistRepository.SortBy.ALBUMS_COUNT -> context.core.t.AlbumCount
    ArtistRepository.SortBy.TRACKS_COUNT -> context.core.t.TrackCount
}
