package com.junior0310.caramp.services.groove.repositories

import com.junior0310.caramp.Core
import com.junior0310.caramp.services.groove.Genre
import com.junior0310.caramp.services.groove.Song
import com.junior0310.caramp.utils.ConcurrentSet
import com.junior0310.caramp.utils.FuzzySearchOption
import com.junior0310.caramp.utils.FuzzySearcher
import com.junior0310.caramp.utils.concurrentSetOf
import com.junior0310.caramp.utils.withCase
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.util.concurrent.ConcurrentHashMap

class GenreRepository(private val core: Core) {
    enum class SortBy {
        CUSTOM,
        GENRE,
        TRACKS_COUNT,
    }

    private val cache = ConcurrentHashMap<String, Genre>()
    private val songIdsCache = ConcurrentHashMap<String, ConcurrentSet<String>>()
    private val searcher = FuzzySearcher<String>(
        options = listOf(FuzzySearchOption({ v -> get(v)?.name?.let { compareString(it) } }))
    )

    val isUpdating get() = core.groove.exposer.isUpdating
    private val _all = MutableStateFlow<List<String>>(emptyList())
    val all = _all.asStateFlow()
    private val _count = MutableStateFlow(0)
    val count = _count.asStateFlow()

    private fun emitCount() = _count.update {
        cache.size
    }

    internal fun onSong(song: Song) {
        song.genres.forEach { genre ->
            songIdsCache.compute(genre) { _, value ->
                value?.apply { add(song.id) } ?: concurrentSetOf(song.id)
            }
            cache.compute(genre) { _, value ->
                value?.apply {
                    numberOfTracks++
                } ?: run {
                    _all.update {
                        it + genre
                    }
                    emitCount()
                    Genre(
                        name = genre,
                        numberOfTracks = 1,
                    )
                }
            }
        }
    }

    fun reset() {
        cache.clear()
        songIdsCache.clear()
        _all.update {
            emptyList()
        }
        emitCount()
    }

    fun search(genreNames: List<String>, terms: String, limit: Int = 7) = searcher
        .search(terms, genreNames, maxLength = limit)

    fun sort(genreNames: List<String>, by: SortBy, reverse: Boolean): List<String> {
        val sensitive = core.settings.caseSensitiveSorting.value
        val sorted = when (by) {
            SortBy.CUSTOM -> genreNames
            SortBy.GENRE -> genreNames.sortedBy { get(it)?.name?.withCase(sensitive) }
            SortBy.TRACKS_COUNT -> genreNames.sortedBy { get(it)?.numberOfTracks }
        }
        return if (reverse) sorted.reversed() else sorted
    }

    fun count() = cache.size
    fun ids() = cache.keys.toList()
    fun values() = cache.values.toList()

    fun get(id: String) = cache[id]
    fun getSongIds(genre: String) = songIdsCache[genre]?.toList() ?: emptyList()
}
