package com.junior0310.caramp.services.groove

import android.net.Uri
import com.junior0310.caramp.Core
import com.junior0310.caramp.utils.ActivityUtils
import com.junior0310.caramp.utils.ConcurrentSet
import com.junior0310.caramp.utils.DocumentFileX
import com.junior0310.caramp.utils.Logger
import com.junior0310.caramp.utils.SimpleFileSystem
import com.junior0310.caramp.utils.SimplePath
import com.junior0310.caramp.utils.concurrentSetOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

class MediaExposer(private val core: Core) {
    internal val uris = ConcurrentHashMap<String, Uri>()
    var explorer = SimpleFileSystem.Folder()
    private val _isUpdating = MutableStateFlow(false)
    val isUpdating = _isUpdating.asStateFlow()

    private fun emitUpdate(value: Boolean) = _isUpdating.update {
        value
    }

    private data class ScanCycle(
        val songCache: ConcurrentHashMap<String, Song>,
        val songCacheUnused: ConcurrentSet<String>,
        val artworkCacheUnused: ConcurrentSet<String>,
        val lyricsCacheUnused: ConcurrentSet<String>,
        val filter: MediaFilter,
        val songParseOptions: Song.ParseOptions,
    ) {
        companion object {
            suspend fun create(core: Core): ScanCycle {
                val songCache = ConcurrentHashMap(core.database.songCache.entriesPathMapped())
                val songCacheUnused = concurrentSetOf(songCache.map { it.value.id })
                val artworkCacheUnused = concurrentSetOf(core.database.artworkCache.all())
                val lyricsCacheUnused = concurrentSetOf(core.database.lyricsCache.keys())
                val filter = MediaFilter(
                    core.settings.songsFilterPattern.value,
                    core.settings.blacklistFolders.value.toSortedSet(),
                    core.settings.whitelistFolders.value.toSortedSet()
                )
                return ScanCycle(
                    songCache = songCache,
                    songCacheUnused = songCacheUnused,
                    artworkCacheUnused = artworkCacheUnused,
                    lyricsCacheUnused = lyricsCacheUnused,
                    filter = filter,
                    songParseOptions = Song.ParseOptions.create(core),
                )
            }
        }
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun fetch() {
        emitUpdate(true)
        try {
            val context = core.applicationContext
            val folderUris = core.settings.mediaFolders.value
            val cycle = ScanCycle.create(core)
            folderUris.map { x ->
                ActivityUtils.makePersistableReadableUri(context, x)
                DocumentFileX.fromTreeUri(context, x)?.let {
                    val path = SimplePath(DocumentFileX.getParentPathOfTreeUri(x) ?: it.name)
                    with(Dispatchers.IO) {
                        scanMediaTree(cycle, path, it)
                    }
                }
            }
            trimCache(cycle)
        } catch (err: Exception) {
            Logger.error("MediaExposer", "fetch failed", err)
        }
        emitUpdate(false)
        emitFinish()
    }

    // BigCar: populate the library INSTANTLY from the persistent Room cache without traversing the
    // filesystem (which is slow over SAF on car head units). Returns how many songs were loaded, so
    // the caller can fall back to a full scan when the cache is empty (first launch). Emitting twice
    // would duplicate ids in the repositories, so this is used INSTEAD of fetch(), never alongside it.
    suspend fun fetchFromCache(): Int {
        emitUpdate(true)
        var count = 0
        try {
            val cached = core.database.songCache.entriesPathMapped()
            withContext(Dispatchers.Main) {
                cached.forEach { (pathString, song) ->
                    uris[pathString] = song.uri
                    explorer.addChildFile(SimplePath(pathString))
                    emitSong(song)
                    count++
                }
            }
        } catch (err: Exception) {
            Logger.error("MediaExposer", "cache load failed", err)
        }
        emitUpdate(false)
        emitFinish()
        return count
    }

    /**
     * BigCar: adds one new file (a finished download) to the library without a full scan. Its path
     * is its document id ("primary:Music/Descargas/x.m4a"), the same form a scan builds from the
     * tree id plus the names below it, so the next full scan keeps it as the same song.
     */
    suspend fun addFile(uri: Uri) {
        val file = DocumentFileX.fromSingleUri(core.applicationContext, uri) ?: return
        val path = SimplePath(DocumentFileX.getParentPathOfSingleUri(uri) ?: return)
        val cycle = ScanCycle.create(core)
        withContext(Dispatchers.IO) {
            scanMediaFile(cycle, path, file)
        }
        emitFinish()
    }

    private suspend fun scanMediaTree(cycle: ScanCycle, path: SimplePath, file: DocumentFileX) {
        try {
            if (!cycle.filter.isWhitelisted(path.pathString)) {
                return
            }
            coroutineScope {
                file.list().map {
                    val childPath = path.join(it.name)
                    async {
                        when {
                            it.isDirectory -> scanMediaTree(cycle, childPath, it)
                            else -> scanMediaFile(cycle, childPath, it)
                        }
                    }
                }.awaitAll()
            }
        } catch (err: Exception) {
            Logger.error("MediaExposer", "scan media tree failed", err)
        }
    }

    private suspend fun scanMediaFile(cycle: ScanCycle, path: SimplePath, file: DocumentFileX) {
        try {
            when {
                path.extension == "lrc" -> scanLrcFile(cycle, path, file)
                file.mimeType == MIMETYPE_M3U -> scanM3UFile(cycle, path, file)
                file.mimeType.startsWith("audio/") -> scanAudioFile(cycle, path, file)
                // BigCar: also index video files so their audio can be played (with video visualization).
                file.mimeType.startsWith("video/") -> scanAudioFile(cycle, path, file)
            }
        } catch (err: Exception) {
            Logger.error("MediaExposer", "scan media file failed", err)
        }
    }

    private suspend fun scanAudioFile(cycle: ScanCycle, path: SimplePath, file: DocumentFileX) {
        val pathString = path.pathString
        uris[pathString] = file.uri
        val lastModified = file.lastModified
        val cached = cycle.songCache[pathString]
        val cacheHit = cached != null
                && cached.dateModified == lastModified
                && (cached.coverFile?.let { cycle.artworkCacheUnused.contains(it) } != false)
        val song = when {
            cacheHit -> cached
            else -> Song.parse(path, file, cycle.songParseOptions)
        }
        if (song.duration.milliseconds < core.settings.minSongDuration.value.seconds) {
            return
        }
        if (!cacheHit) {
            core.database.songCache.insert(song)
            cached?.coverFile?.let {
                if (core.database.artworkCache.get(it).delete()) {
                    cycle.artworkCacheUnused.remove(it)
                }
            }
        }
        cycle.songCacheUnused.remove(song.id)
        song.coverFile?.let {
            cycle.artworkCacheUnused.remove(it)
        }
        cycle.lyricsCacheUnused.remove(song.id)
        explorer.addChildFile(path)
        withContext(Dispatchers.Main) {
            emitSong(song)
        }
    }

    private fun scanLrcFile(
        @Suppress("Unused") cycle: ScanCycle,
        path: SimplePath,
        file: DocumentFileX,
    ) {
        uris[path.pathString] = file.uri
        explorer.addChildFile(path)
    }

    private fun scanM3UFile(
        @Suppress("Unused") cycle: ScanCycle,
        path: SimplePath,
        file: DocumentFileX,
    ) {
        uris[path.pathString] = file.uri
        explorer.addChildFile(path)
    }

    private suspend fun trimCache(cycle: ScanCycle) {
        try {
            core.database.songCache.delete(cycle.songCacheUnused)
        } catch (err: Exception) {
            Logger.warn("MediaExposer", "trim song cache failed", err)
        }
        for (x in cycle.artworkCacheUnused) {
            try {
                core.database.artworkCache.get(x).delete()
            } catch (err: Exception) {
                Logger.warn("MediaExposer", "delete artwork cache file failed", err)
            }
        }
        try {
            core.database.lyricsCache.delete(cycle.lyricsCacheUnused)
        } catch (err: Exception) {
            Logger.warn("MediaExposer", "trim lyrics cache failed", err)
        }
    }

    suspend fun reset() {
        emitUpdate(true)
        uris.clear()
        explorer = SimpleFileSystem.Folder()
        core.database.songCache.clear()
        emitUpdate(false)
    }

    private fun emitSong(song: Song) {
        core.groove.albumArtist.onSong(song)
        core.groove.album.onSong(song)
        core.groove.artist.onSong(song)
        core.groove.genre.onSong(song)
        core.groove.song.onSong(song)
    }

    private fun emitFinish() {
        core.groove.playlist.onScanFinish()
    }

    private class MediaFilter(
        pattern: String?,
        private val blacklisted: Set<String>,
        private val whitelisted: Set<String>,
    ) {
        private val regex = pattern?.let { Regex(it, RegexOption.IGNORE_CASE) }

        fun isWhitelisted(path: String): Boolean {
            regex?.let {
                if (!it.containsMatchIn(path)) {
                    return false
                }
            }
            val bFilter = blacklisted.findLast {
                path.startsWith(it)
            }
            if (bFilter == null) {
                return true
            }
            val wFilter = whitelisted.findLast {
                it.startsWith(bFilter) && path.startsWith(it)
            }
            return wFilter != null
        }
    }

    companion object {
        const val MIMETYPE_M3U = "audio/x-mpegurl"
    }
}
