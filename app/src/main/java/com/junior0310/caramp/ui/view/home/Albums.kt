package com.junior0310.caramp.ui.view.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.junior0310.caramp.ui.components.AlbumGrid
import com.junior0310.caramp.ui.components.LoaderScaffold
import com.junior0310.caramp.ui.helpers.ViewContext

@Composable
fun AlbumsView(context: ViewContext) {
    val isUpdating by context.core.groove.album.isUpdating.collectAsState()
    val albumIds by context.core.groove.album.all.collectAsState()
    val albumsCount by context.core.groove.album.count.collectAsState()

    LoaderScaffold(context, isLoading = isUpdating) {
        AlbumGrid(
            context,
            albumIds = albumIds,
            albumsCount = albumsCount,
        )
    }
}
