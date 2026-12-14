package com.junior0310.caramp.services.groove

import androidx.compose.runtime.Immutable
import com.junior0310.caramp.Core
import kotlin.time.Duration

@Immutable
data class Album(
    val id: String,
    val name: String,
    val artists: MutableSet<String>,
    var startYear: Int?,
    var endYear: Int?,
    var numberOfTracks: Int,
    var duration: Duration,
) {
    fun createArtworkImageRequest(core: Core) =
        core.groove.album.createArtworkImageRequest(id)

    fun getSongIds(core: Core) = core.groove.album.getSongIds(id)
    fun getSortedSongIds(core: Core) = core.groove.song.sort(
        getSongIds(core),
        core.settings.lastUsedAlbumSongsSortBy.value,
        core.settings.lastUsedAlbumSongsSortReverse.value,
    )
}
