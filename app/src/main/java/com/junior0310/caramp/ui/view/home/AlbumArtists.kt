package com.junior0310.caramp.ui.view.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.junior0310.caramp.ui.components.AlbumArtistGrid
import com.junior0310.caramp.ui.components.LoaderScaffold
import com.junior0310.caramp.ui.helpers.ViewContext

@Composable
fun AlbumArtistsView(context: ViewContext) {
    val isUpdating by context.core.groove.albumArtist.isUpdating.collectAsState()
    val albumArtistNames by context.core.groove.albumArtist.all.collectAsState()
    val albumArtistsCount by context.core.groove.albumArtist.count.collectAsState()

    LoaderScaffold(context, isLoading = isUpdating) {
        AlbumArtistGrid(
            context,
            albumArtistNames = albumArtistNames,
            albumArtistsCount = albumArtistsCount,
        )
    }
}
