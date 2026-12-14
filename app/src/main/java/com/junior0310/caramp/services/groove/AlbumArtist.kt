package com.junior0310.caramp.services.groove

import androidx.compose.runtime.Immutable
import com.junior0310.caramp.Core

@Immutable
data class AlbumArtist(
    val name: String,
    var numberOfAlbums: Int,
    var numberOfTracks: Int,
) {
    fun createArtworkImageRequest(core: Core) =
        core.groove.albumArtist.createArtworkImageRequest(name)

    fun getSongIds(core: Core) = core.groove.albumArtist.getSongIds(name)
    fun getSortedSongIds(core: Core) = core.groove.song.sort(
        getSongIds(core),
        core.settings.lastUsedSongsSortBy.value,
        core.settings.lastUsedSongsSortReverse.value,
    )

    fun getAlbumIds(core: Core) = core.groove.albumArtist.getAlbumIds(name)
}
