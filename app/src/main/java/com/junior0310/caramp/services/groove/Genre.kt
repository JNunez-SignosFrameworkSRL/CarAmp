package com.junior0310.caramp.services.groove

import androidx.compose.runtime.Immutable
import com.junior0310.caramp.Core

@Immutable
data class Genre(
    val name: String,
    var numberOfTracks: Int,
) {
    fun getSongIds(core: Core) = core.groove.genre.getSongIds(name)
    fun getSortedSongIds(core: Core) = core.groove.song.sort(
        getSongIds(core),
        core.settings.lastUsedSongsSortBy.value,
        core.settings.lastUsedSongsSortReverse.value,
    )
}
