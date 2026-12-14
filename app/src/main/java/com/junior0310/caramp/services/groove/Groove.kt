package com.junior0310.caramp.services.groove

import com.junior0310.caramp.Core
import com.junior0310.caramp.services.groove.repositories.AlbumArtistRepository
import com.junior0310.caramp.services.groove.repositories.AlbumRepository
import com.junior0310.caramp.services.groove.repositories.ArtistRepository
import com.junior0310.caramp.services.groove.repositories.GenreRepository
import com.junior0310.caramp.services.groove.repositories.PlaylistRepository
import com.junior0310.caramp.services.groove.repositories.SongRepository
import com.junior0310.caramp.utils.Logger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch

class Groove(private val core: Core) : Core.Hooks {
    enum class Kind {
        SONG,
        ALBUM,
        ARTIST,
        ALBUM_ARTIST,
        GENRE,
        PLAYLIST,
    }

    // BigCar: shared background scope for library + playback work. SupervisorJob so one failing
    // task doesn't cancel the whole scope; the handler logs uncaught errors instead of letting them
    // reach the default uncaught-exception handler, which killed the app (red error screen) mid-drive.
    val coroutineScope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, err ->
            Logger.error("Groove", "uncaught background error", err)
        }
    )
    var readyDeferred = CompletableDeferred<Boolean>()

    val exposer = MediaExposer(core)
    val song = SongRepository(core)
    val album = AlbumRepository(core)
    val artist = ArtistRepository(core)
    val albumArtist = AlbumArtistRepository(core)
    val genre = GenreRepository(core)
    val playlist = PlaylistRepository(core)

    private suspend fun fetch() {
        coroutineScope.launch {
            awaitAll(
                async { exposer.fetch() },
                async { playlist.fetch() },
            )
        }.join()
    }

    // BigCar: fast startup — load the library from the persistent cache instead of re-scanning the
    // filesystem every launch (the pain point on car head units). Falls back to a full scan only if
    // the cache is empty (first launch).
    private suspend fun fetchFromCache() {
        coroutineScope.launch {
            awaitAll(
                async {
                    val loaded = exposer.fetchFromCache()
                    if (loaded == 0) exposer.fetch()
                },
                async { playlist.fetch() },
            )
        }.join()
    }

    private suspend fun reset() {
        coroutineScope.launch {
            awaitAll(
                async { exposer.reset() },
                async { albumArtist.reset() },
                async { album.reset() },
                async { artist.reset() },
                async { genre.reset() },
                async { playlist.reset() },
                async { song.reset() },
            )
        }.join()
    }

    private suspend fun clearCache() {
        core.database.songCache.clear()
        core.database.artworkCache.clear()
        core.database.lyricsCache.clear()
    }

    data class FetchOptions(
        val resetInMemoryCache: Boolean = false,
        val resetPersistentCache: Boolean = false,
    )

    fun fetch(options: FetchOptions) {
        coroutineScope.launch {
            if (options.resetInMemoryCache) {
                reset()
            }
            if (options.resetPersistentCache) {
                clearCache()
            }
            fetch()
        }
    }

    override fun onCoreReady() {
        coroutineScope.launch {
            if (core.settings.scanOnStartup.value) {
                fetch()
            } else {
                fetchFromCache()
            }
            readyDeferred.complete(true)
        }
    }
}
