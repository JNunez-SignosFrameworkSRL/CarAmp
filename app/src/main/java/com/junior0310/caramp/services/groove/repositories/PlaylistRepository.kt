package com.junior0310.caramp.services.groove.repositories

import android.net.Uri
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.groove.Playlist
import com.junior0310.caramp.services.youtube.NewPipeSource
import com.junior0310.caramp.utils.ActivityUtils
import com.junior0310.caramp.utils.FuzzySearchOption
import com.junior0310.caramp.utils.FuzzySearcher
import com.junior0310.caramp.utils.KeyGenerator
import com.junior0310.caramp.utils.Logger
import com.junior0310.caramp.utils.mutate
import com.junior0310.caramp.utils.withCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.FileNotFoundException
import java.util.concurrent.ConcurrentHashMap

class PlaylistRepository(private val core: Core) {
    enum class SortBy {
        CUSTOM,
        TITLE,
        TRACKS_COUNT,
    }

    private val cache = ConcurrentHashMap<String, Playlist>()
    internal val idGenerator = KeyGenerator.TimeIncremental()
    private val searcher = FuzzySearcher<String>(
        options = listOf(FuzzySearchOption({ v -> get(v)?.title?.let { compareString(it) } }))
    )

    private val _isUpdating = MutableStateFlow(false)
    val isUpdating = _isUpdating.asStateFlow()
    private val _updateId = MutableStateFlow(0L)
    val updateId = _updateId.asStateFlow()
    private val _all = MutableStateFlow<List<String>>(emptyList())
    val all = _all.asStateFlow()
    private val _count = MutableStateFlow(0)
    val count = _count.asStateFlow()
    private val _favorites = MutableStateFlow<List<String>>(emptyList())
    val favorites = _favorites.asStateFlow()

    private fun emitUpdate(value: Boolean) = _isUpdating.update {
        value
    }

    private fun emitUpdateId() = _updateId.update {
        System.currentTimeMillis()
    }

    private fun emitCount() = _count.update {
        cache.size
    }

    suspend fun fetch() {
        emitUpdate(true)
        try {
            val context = core.applicationContext
            val playlists = core.database.playlists.entries()
            playlists.values.flatMap { splitBySource(it) }.map { x ->
                val playlist = when {
                    x.isLocal -> {
                        ActivityUtils.makePersistableReadableUri(context, x.uri!!)
                        Playlist.parse(core, x.id, x.uri)
                    }

                    else -> x
                }
                cache[playlist.id] = playlist
                _all.update {
                    it + playlist.id
                }
                emitUpdateId()
                emitCount()
            }
            if (!cache.containsKey(FAVORITE_PLAYLIST)) {
                add(getFavorites())
            }
        } catch (_: FileNotFoundException) {
        } catch (err: Exception) {
            Logger.error("PlaylistRepository", "fetch failed", err)
        }
        _favorites.update {
            getFavorites().getSongIds(core)
        }
        emitUpdateId()
        emitUpdate(false)
    }

    /**
     * BigCar: lists made before each source had its own could hold online songs in a local list.
     * Moves those songs to a list of the same name in their source; the local one goes if left empty.
     */
    private suspend fun splitBySource(playlist: Playlist): List<Playlist> {
        if (playlist.isLocal || isBuiltInPlaylist(playlist)) return listOf(playlist)
        if (core.newPipeSourceOf(playlist.id) != null) return listOf(playlist)
        val groups = playlist.songPaths.groupBy { path ->
            core.onlineSongIdOfPath(path)?.let { core.newPipeSourceOf(it) }
        }
        if (groups.keys.all { it == null }) return listOf(playlist)
        val moved = groups.mapNotNull { (source, paths) ->
            source?.let { playlist.copy(id = it.idPrefix + playlist.id, songPaths = paths.distinct()) }
        }
        moved.forEach { core.database.playlists.insert(it) }
        val rest = groups[null]?.let { playlist.copy(songPaths = it) }
        if (rest != null) core.database.playlists.update(rest)
        else core.database.playlists.delete(playlist.id)
        return listOfNotNull(rest) + moved
    }

    fun reset() {
        emitUpdate(true)
        cache.clear()
        _all.update {
            emptyList()
        }
        emitCount()
        _favorites.update {
            emptyList()
        }
        emitUpdateId()
        emitUpdate(false)
    }

    fun search(playlistIds: List<String>, terms: String, limit: Int = 7) = searcher
        .search(terms, playlistIds, maxLength = limit)

    fun sort(playlistIds: List<String>, by: SortBy, reverse: Boolean): List<String> {
        val sensitive = core.settings.caseSensitiveSorting.value
        val sorted = when (by) {
            SortBy.CUSTOM -> {
                val prefix = listOf(FAVORITE_PLAYLIST).filter { it in playlistIds }
                val others = playlistIds.toMutableList()
                prefix.forEach { others.remove(it) }
                prefix + others
            }

            SortBy.TITLE -> playlistIds.sortedBy { get(it)?.title?.withCase(sensitive) }
            SortBy.TRACKS_COUNT -> playlistIds.sortedBy { get(it)?.numberOfTracks }
        }
        return if (reverse) sorted.reversed() else sorted
    }

    fun count() = cache.size
    fun ids() = cache.keys.toList()
    fun values() = cache.values.toList()

    fun get(id: String) = cache[id]
    fun get(ids: List<String>) = ids.mapNotNull { get(it) }

    fun getFavorites() = cache[FAVORITE_PLAYLIST]
        ?: create(FAVORITE_PLAYLIST, "Favorites", emptyList())

    // BigCar: a list belongs to one source (null: local), kept as its id's prefix.
    internal fun nextId(source: NewPipeSource?) = source?.idPrefix.orEmpty() + idGenerator.next()

    fun create(title: String, songIds: List<String>, source: NewPipeSource? = null) =
        create(nextId(source), title, songIds)

    private fun create(id: String, title: String, songIds: List<String>) = Playlist(
        id = id,
        title = title,
        songPaths = pathsFor(id, songIds),
        uri = null,
        path = null,
    )

    // BigCar: what list [id] stores for [songIds]: only songs of its own source, each one once.
    // YouTube / SoundCloud songs also keep their details (NewPipeSource.keep).
    private fun pathsFor(id: String, songIds: List<String>): List<String> {
        val source = core.newPipeSourceOf(id)
        return songIds.filter { core.newPipeSourceOf(it) == source }
            .onEach { source?.keep(it) }
            .mapNotNull { core.groove.song.get(it)?.path }
            .distinct()
    }

    fun add(playlist: Playlist) {
        cache[playlist.id] = playlist
        _all.update {
            it + playlist.id
        }
        emitUpdateId()
        emitCount()
        core.groove.coroutineScope.launch {
            core.database.playlists.insert(playlist)
        }
    }

    fun delete(id: String) {
        Logger.error(
            "PlaylistRepository",
            "cache ${cache.containsKey(id)}"
        )
        cache.remove(id)?.uri?.let {
            runCatching {
                ActivityUtils.makePersistableReadableUri(core.applicationContext, it)
            }
        }
        _all.update {
            it - id
        }
        emitUpdateId()
        emitCount()
        core.groove.coroutineScope.launch {
            core.database.playlists.delete(id)
        }
    }

    fun update(id: String, songIds: List<String>) {
        val playlist = get(id) ?: return
        val updated = Playlist(
            id = id,
            title = playlist.title,
            songPaths = pathsFor(id, songIds),
            uri = playlist.uri,
            path = playlist.path,
        )
        cache[id] = updated
        emitUpdateId()
        emitCount()
        if (id == FAVORITE_PLAYLIST) {
            _favorites.update {
                songIds
            }
        }
        core.groove.coroutineScope.launch {
            core.database.playlists.update(updated)
        }
    }

    // NOTE: maybe we shouldn't use groove's coroutine scope?
    fun favorite(songId: String) {
        val favorites = getFavorites()
        val songIds = favorites.getSongIds(core)
        if (songIds.contains(songId)) {
            return
        }
        update(favorites.id, songIds.mutate { add(songId) })
    }

    fun unfavorite(songId: String) {
        val favorites = getFavorites()
        val songIds = favorites.getSongIds(core)
        if (!songIds.contains(songId)) {
            return
        }
        update(favorites.id, songIds.mutate { remove(songId) })
    }

    fun isFavoritesPlaylist(playlist: Playlist) = playlist.id == FAVORITE_PLAYLIST
    fun isBuiltInPlaylist(playlist: Playlist) = isFavoritesPlaylist(playlist)

    fun savePlaylistToUri(playlist: Playlist, uri: Uri) {
        val outputStream = core.applicationContext.contentResolver.openOutputStream(uri, "w")
        outputStream?.use {
            val content = playlist.songPaths.joinToString("\n")
            it.write(content.toByteArray())
        }
    }

    fun renamePlaylist(playlist: Playlist, title: String) {
        val renamed = playlist.withTitle(title)
        cache[playlist.id] = renamed
        emitUpdateId()
        core.groove.coroutineScope.launch {
            core.database.playlists.update(renamed)
        }
    }

    internal fun onScanFinish() {
        _favorites.update {
            getFavorites().getSongIds(core)
        }
        emitUpdateId()
    }

    companion object {
        private const val FAVORITE_PLAYLIST = "favorites"
    }
}
