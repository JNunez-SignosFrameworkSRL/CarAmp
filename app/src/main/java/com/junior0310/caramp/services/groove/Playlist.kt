package com.junior0310.caramp.services.groove

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.youtube.NewPipeSource
import com.junior0310.caramp.ui.helpers.Assets
import com.junior0310.caramp.utils.DocumentFileX
import com.junior0310.caramp.utils.SimplePath
import kotlin.io.path.Path
import kotlin.io.path.nameWithoutExtension

@Immutable
@Entity("playlists")
data class Playlist(
    @PrimaryKey
    val id: String,
    val title: String,
    val songPaths: List<String>,
    val uri: Uri?,
    val path: String?,
) {
    val numberOfTracks: Int get() = songPaths.size
    val isLocal get() = uri != null
    val isNotLocal get() = uri == null

    fun createArtworkImageRequest(core: Core) =
        getSongIds(core).firstOrNull()
            ?.let { core.groove.song.get(it)?.createArtworkImageRequest(core) }
            ?: Assets.createPlaceholderImageRequest(core)

    fun getSongIds(core: Core): List<String> {
        val parentPath = path?.let { SimplePath(it) }?.parent
        val primaryPath = SimplePath(PRIMARY_STORAGE)
        // BigCar: each list belongs to one source, told by its id's prefix ("yt:", "sc:", none: local).
        val online = core.newPipeSourceOf(id)
        if (online != null) return songPaths.mapNotNull { online.songIdOfPath(it) }.distinct()
        return songPaths.mapNotNull { x ->
            core.groove.song.pathCache[x]
                ?: x.takeIf { x[0] == '/' }?.let {
                    core.groove.song.pathCache[it.substring(1).replaceFirst("/", ":")]
                }
                ?: parentPath?.let { core.groove.song.pathCache[it.join(x).pathString] }
                ?: core.groove.song.pathCache[primaryPath.join(x).pathString]
        }.distinct() // BigCar: a song is listed once, also in lists saved with repeats.
    }

    fun getSortedSongIds(core: Core) = core.groove.song.sort(
        getSongIds(core),
        core.settings.lastUsedPlaylistSongsSortBy.value,
        core.settings.lastUsedPlaylistSongsSortReverse.value,
    )

    fun withTitle(title: String) = Playlist(
        id = id,
        title = title,
        songPaths = songPaths,
        uri = uri,
        path = path,
    )

    companion object {
        private const val PRIMARY_STORAGE = "primary:"

        fun parse(core: Core, playlistId: String?, uri: Uri, source: NewPipeSource? = null): Playlist {
            val file = DocumentFileX.fromSingleUri(core.applicationContext, uri)!!
            val content = core.applicationContext.contentResolver.openInputStream(uri)
                ?.use { String(it.readBytes()) } ?: ""
            val songPaths = content.lineSequence()
                .map { it.trim() }
                .filter { it.isNotEmpty() && it[0] != '#' }
                .toList()
            val id = playlistId ?: core.groove.playlist.nextId(source)
            val path = DocumentFileX.getParentPathOfSingleUri(file.uri) ?: file.name
            return Playlist(
                id = id,
                title = Path(path).nameWithoutExtension,
                songPaths = songPaths,
                uri = uri,
                path = path,
            )
        }
    }
}
