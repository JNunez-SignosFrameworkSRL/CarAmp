package com.junior0310.caramp.ui.view.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.junior0310.caramp.ui.components.ArtistGrid
import com.junior0310.caramp.ui.components.LoaderScaffold
import com.junior0310.caramp.ui.helpers.ViewContext

@Composable
fun ArtistsView(context: ViewContext) {
    val isUpdating by context.core.groove.artist.isUpdating.collectAsState()
    val artistNames by context.core.groove.artist.all.collectAsState()
    val artistsCount by context.core.groove.artist.count.collectAsState()

    LoaderScaffold(context, isLoading = isUpdating) {
        ArtistGrid(
            context,
            artistName = artistNames,
            artistsCount = artistsCount,
        )
    }
}
