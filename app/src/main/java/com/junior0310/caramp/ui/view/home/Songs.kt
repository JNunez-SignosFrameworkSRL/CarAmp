package com.junior0310.caramp.ui.view.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.junior0310.caramp.ui.components.LoaderScaffold
import com.junior0310.caramp.ui.components.SongList
import com.junior0310.caramp.ui.helpers.ViewContext

@Composable
fun SongsView(context: ViewContext) {
    val isUpdating by context.core.groove.song.isUpdating.collectAsState()
    val songIds by context.core.groove.song.all.collectAsState()
    val songsCount by context.core.groove.song.count.collectAsState()

    LoaderScaffold(context, isLoading = isUpdating) {
        SongList(
            context,
            songIds = songIds,
            songsCount = songsCount,
            enableAddMediaFoldersHint = true,
        )
    }
}
