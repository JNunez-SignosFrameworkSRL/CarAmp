package com.junior0310.caramp.ui.view.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.junior0310.caramp.ui.components.LoaderScaffold
import com.junior0310.caramp.ui.components.SongList
import com.junior0310.caramp.ui.helpers.ViewContext

// BigCar: home tab listing only the songs favorited via the now-playing heart button
// (the built-in "Favorites" playlist).
@Composable
fun FavoritesView(context: ViewContext) {
    val isUpdating by context.core.groove.playlist.isUpdating.collectAsState()
    val songIds by context.core.groove.playlist.favorites.collectAsState()

    LoaderScaffold(context, isLoading = isUpdating) {
        SongList(
            context,
            songIds = songIds,
            songsCount = songIds.size,
        )
    }
}
