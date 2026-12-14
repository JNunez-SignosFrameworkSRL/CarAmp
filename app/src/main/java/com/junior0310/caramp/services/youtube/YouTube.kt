package com.junior0310.caramp.services.youtube

import android.net.Uri
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.groove.Song
import com.junior0310.caramp.utils.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.kiosk.KioskInfo
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.linkhandler.SearchQueryHandler
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * BigCar: YouTube search and playback, through NewPipeExtractor (no ads, no Google account).
 *
 * Results become transient [Song]s with id `yt:<videoId>` and uri `caramp-yt://<videoId>`. They are
 * NOT part of the local library (Groove): [com.junior0310.caramp.services.groove.repositories.SongRepository.get]
 * falls back to [getSong], so the queue, Now Playing, the notification and the media session handle
 * them like any song, while library lists, folder jumps and the saved queue never see them.
 *
 * The real stream URLs expire after a few hours, so they are resolved at play time ([resolve]) by
 * the YouTube playback engine of [com.junior0310.caramp.services.radio.RadioPlayer].
 */
class YouTube(private val core: Core) {
    /** The streams to play for one video. [videoUrl] is null when only audio is available. */
    data class Streams(
        val videoUrl: String?,
        val audioUrl: String,
        val expiresAt: Long,
    )

    /** What the History and Saved tabs persist about a video: enough to list and replay it. */
    @Serializable
    data class StoredVideo(
        val id: String,
        val title: String,
        val channel: String? = null,
        val durationMs: Long = 0,
        val thumbnail: String? = null,
    )

    // BigCar: what a search looks for. Songs and Albums use YouTube Music's search; every result is
    // still a YouTube video id, so it plays, saves and goes to the TV like any other video.
    enum class SearchKind(val filter: String) {
        Videos(YoutubeSearchQueryHandlerFactory.VIDEOS),
        Songs(YoutubeSearchQueryHandlerFactory.MUSIC_SONGS),
        Playlists(YoutubeSearchQueryHandlerFactory.PLAYLISTS),
        Albums(YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS);

        /** Results are lists (playlists / albums) that open into their videos. */
        val isCollection get() = this == Playlists || this == Albums
    }

    /** BigCar: a playlist or album found by a search. [count] is -1 when YouTube doesn't say. */
    data class Collection(
        val url: String,
        val title: String,
        val uploader: String?,
        val thumbnail: String?,
        val count: Long,
        val album: Boolean,
    )

    sealed class SearchState {
        object Idle : SearchState()
        object Loading : SearchState()
        // BigCar: [hasMore] = YouTube has another page; [loadingMore] = that page is being fetched.
        // Videos / Songs fill [songIds]; Playlists / Albums fill [collections].
        data class Done(
            val songIds: List<String>,
            val collections: List<Collection> = emptyList(),
            val hasMore: Boolean = false,
            val loadingMore: Boolean = false,
        ) : SearchState()
        data class Failed(val message: String?) : SearchState()
    }

    private val songs = ConcurrentHashMap<String, Song>()
    private val thumbnails = ConcurrentHashMap<String, String>()
    private val streams = ConcurrentHashMap<String, Streams>()
    private val initLock = Mutex()
    private var initialized = false

    // BigCar: kept here (not in the view) so query + results survive going to Now Playing and back.
    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()
    private val _searchState = MutableStateFlow<SearchState>(SearchState.Idle)
    val searchState = _searchState.asStateFlow()

    // BigCar: only one search at a time. A new search (or Cancel) cancels the running one, and a
    // result that arrives after it was replaced is dropped ([searchGeneration]), so a slow request
    // can never block or overwrite a newer search.
    private var searchJob: Job? = null
    private var searchGeneration = 0

    // BigCar: YouTube answers a search in pages of ~20. The query handler and the next page token
    // of the current search are kept so scrolling to the end fetches the next page (infinite list).
    private var searchHandler: SearchQueryHandler? = null
    private var searchNextPage: Page? = null
    private var moreJob: Job? = null

    // BigCar: an opened playlist / album (from the Playlists / Albums results), shown over the
    // results. Paged like a search: scrolling near its end loads the next page.
    sealed class ListState {
        abstract val collection: Collection

        data class Loading(override val collection: Collection) : ListState()
        data class Failed(override val collection: Collection) : ListState()
        data class Done(
            override val collection: Collection,
            val songIds: List<String>,
            val hasMore: Boolean = false,
            val loadingMore: Boolean = false,
        ) : ListState()
    }

    private val _openList = MutableStateFlow<ListState?>(null)
    val openList = _openList.asStateFlow()
    private var listJob: Job? = null
    private var listGeneration = 0
    private var listNextPage: Page? = null

    // BigCar: suggestions shown in the Search tab before searching: videos related to the last one
    // played (captured for free while resolving its streams), else the music chart, else a plain
    // "music" search. Persisted so they show instantly, even offline, on the next start.
    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions = _suggestions.asStateFlow()
    private val _suggestionsLoading = MutableStateFlow(false)
    val suggestionsLoading = _suggestionsLoading.asStateFlow()
    private var suggestionsJob: Job? = null

    // BigCar: History (played videos, newest first) and Saved (bookmarked in Now Playing). Persisted as
    // JSON in filesDir and loaded at construction, so the songs also resolve for a queue restored at
    // startup. [stored] holds the metadata of every video in either list.
    private val stored = ConcurrentHashMap<String, StoredVideo>()
    private val _history = MutableStateFlow<List<String>>(emptyList())
    val history = _history.asStateFlow()
    private val _saved = MutableStateFlow<List<String>>(emptyList())
    val saved = _saved.asStateFlow()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val fileLock = Any()

    init {
        _history.value = load(HISTORY_FILE)
        _saved.value = load(SAVED_FILE)
        _suggestions.value = load(SUGGESTIONS_FILE)
    }

    fun setQuery(value: String) {
        _query.value = value
    }

    fun recordPlayed(songId: String) {
        val video = snapshot(songId) ?: return
        stored[songId] = video
        _history.value = (listOf(songId) + _history.value.filter { it != songId }).take(MAX_HISTORY)
        persist(HISTORY_FILE, _history.value)
    }

    fun clearHistory() {
        _history.value = emptyList()
        persist(HISTORY_FILE, emptyList())
    }

    fun toggleSaved(songId: String) {
        val current = _saved.value
        _saved.value = when {
            songId in current -> current - songId
            else -> {
                val video = snapshot(songId) ?: return
                stored[songId] = video
                listOf(songId) + current
            }
        }
        persist(SAVED_FILE, _saved.value)
    }

    private fun snapshot(songId: String): StoredVideo? {
        if (!songId.startsWith(ID_PREFIX)) return null
        stored[songId]?.let { return it }
        val song = songs[songId] ?: return null
        return StoredVideo(
            id = songId,
            title = song.title,
            channel = song.artists.firstOrNull(),
            durationMs = song.duration,
            thumbnail = thumbnails[songId],
        )
    }

    private fun load(name: String): List<String> = try {
        val file = File(core.applicationContext.filesDir, name)
        if (!file.exists()) emptyList() else {
            json.decodeFromString<List<StoredVideo>>(file.readText()).map { video ->
                stored[video.id] = video
                songs.putIfAbsent(
                    video.id,
                    songOf(video.id.removePrefix(ID_PREFIX), video.title, video.channel, video.durationMs),
                )
                video.thumbnail?.let { thumbnails.putIfAbsent(video.id, it) }
                video.id
            }
        }
    } catch (err: Exception) {
        Logger.error(TAG, "could not load $name", err)
        emptyList()
    }

    private fun persist(name: String, ids: List<String>) {
        val videos = ids.mapNotNull { stored[it] }
        ioScope.launch {
            try {
                synchronized(fileLock) {
                    File(core.applicationContext.filesDir, name).writeText(json.encodeToString(videos))
                }
            } catch (err: Exception) {
                Logger.error(TAG, "could not save $name", err)
            }
        }
    }

    // BigCar: phone remote control. The phone sends the videos of its queue as StoredVideo; the box
    // registers them here so they play and resolve like any search result.
    fun storedVideoOf(songId: String): StoredVideo? = snapshot(songId)

    fun adopt(video: StoredVideo): String? {
        if (!video.id.startsWith(ID_PREFIX)) return null
        stored.putIfAbsent(video.id, video)
        songs.putIfAbsent(
            video.id,
            songOf(video.id.removePrefix(ID_PREFIX), video.title, video.channel, video.durationMs),
        )
        video.thumbnail?.let { thumbnails.putIfAbsent(video.id, it) }
        return video.id
    }

    fun getSong(id: String): Song? = songs[id]
    fun getThumbnailUri(songId: String): Uri? = thumbnails[songId]?.let { Uri.parse(it) }

    /** Starts a search for [query], replacing any search still running. */
    @Synchronized
    fun search(query: String) {
        val terms = query.trim()
        if (terms.isEmpty()) return
        searchJob?.cancel()
        moreJob?.cancel()
        closeList()
        val kind = core.settings.youtubeSearchKind.value
        val generation = ++searchGeneration
        searchHandler = null
        searchNextPage = null
        _searchState.value = SearchState.Loading
        searchJob = ioScope.launch {
            val result = try {
                val first = withTimeout(SEARCH_TIMEOUT_MS) { searchBlocking(terms, kind) }
                synchronized(this@YouTube) {
                    if (generation == searchGeneration) {
                        searchHandler = first.handler
                        searchNextPage = first.nextPage
                    }
                }
                SearchState.Done(first.ids, first.collections, hasMore = first.nextPage != null)
            } catch (err: TimeoutCancellationException) {
                Logger.error(TAG, "search timed out", err)
                SearchState.Failed(err.message)
            } catch (err: kotlinx.coroutines.CancellationException) {
                throw err
            } catch (err: Throwable) {
                // BigCar: Throwable, not Exception: on old Android a JDK method missing for NewPipe
                // is a NoSuchMethodError (an Error); it must fail the search, not crash the app.
                Logger.error(TAG, "search failed", err)
                SearchState.Failed(err.message)
            }
            synchronized(this@YouTube) {
                if (generation == searchGeneration) _searchState.value = result
            }
        }
    }

    /**
     * BigCar: fetches the next page of the current search and appends it (the list calls this when
     * it is scrolled near its end). Does nothing while a page is loading or when there is none.
     */
    @Synchronized
    fun loadMoreResults() {
        val done = _searchState.value as? SearchState.Done ?: return
        if (!done.hasMore || done.loadingMore || moreJob?.isActive == true) return
        val handler = searchHandler ?: return
        val page = searchNextPage ?: return
        val generation = searchGeneration
        _searchState.value = done.copy(loadingMore = true)
        moreJob = ioScope.launch {
            val more = try {
                withTimeout(SEARCH_TIMEOUT_MS) {
                    moreBlocking(handler, page, done.songIds.toSet(), done.collections.map { it.url }.toSet())
                }
            } catch (err: kotlinx.coroutines.CancellationException) {
                if (err is TimeoutCancellationException) null else throw err
            } catch (err: Throwable) {
                Logger.error(TAG, "more results failed", err)
                null
            }
            synchronized(this@YouTube) {
                if (generation != searchGeneration) return@synchronized
                val current = _searchState.value as? SearchState.Done ?: return@synchronized
                if (more == null) {
                    // Failed: keep what there is; scrolling to the end again retries.
                    _searchState.value = current.copy(loadingMore = false)
                } else {
                    searchNextPage = more.nextPage
                    _searchState.value = current.copy(
                        songIds = current.songIds + more.ids,
                        collections = current.collections + more.collections,
                        hasMore = more.nextPage != null,
                        loadingMore = false,
                    )
                }
            }
        }
    }

    /** BigCar: picks what searches look for; re-runs the current search with it, if there is one. */
    fun setSearchKind(kind: SearchKind) {
        if (core.settings.youtubeSearchKind.value == kind) return
        core.settings.youtubeSearchKind.setValue(kind)
        val terms = _query.value
        if (terms.isNotBlank() && _searchState.value != SearchState.Idle) search(terms)
    }

    /** BigCar: opens a playlist / album from the results and loads its first page of videos. */
    @Synchronized
    fun openList(collection: Collection) {
        listJob?.cancel()
        val generation = ++listGeneration
        listNextPage = null
        _openList.value = ListState.Loading(collection)
        listJob = ioScope.launch {
            val result = try {
                val first = withTimeout(SEARCH_TIMEOUT_MS) { listBlocking(collection.url) }
                synchronized(this@YouTube) {
                    if (generation == listGeneration) listNextPage = first.nextPage
                }
                ListState.Done(collection, first.ids, hasMore = first.nextPage != null)
            } catch (err: kotlinx.coroutines.CancellationException) {
                if (err !is TimeoutCancellationException) throw err
                Logger.error(TAG, "list timed out", err)
                ListState.Failed(collection)
            } catch (err: Throwable) {
                Logger.error(TAG, "list failed", err)
                ListState.Failed(collection)
            }
            synchronized(this@YouTube) {
                if (generation == listGeneration) _openList.value = result
            }
        }
    }

    /** BigCar: next page of the opened playlist / album (the list calls this near its end). */
    @Synchronized
    fun loadMoreList() {
        val done = _openList.value as? ListState.Done ?: return
        if (!done.hasMore || done.loadingMore || listJob?.isActive == true) return
        val page = listNextPage ?: return
        val generation = listGeneration
        _openList.value = done.copy(loadingMore = true)
        listJob = ioScope.launch {
            val more = try {
                withTimeout(SEARCH_TIMEOUT_MS) { listMoreBlocking(done.collection.url, page, done.songIds.toSet()) }
            } catch (err: kotlinx.coroutines.CancellationException) {
                if (err is TimeoutCancellationException) null else throw err
            } catch (err: Throwable) {
                Logger.error(TAG, "more list items failed", err)
                null
            }
            synchronized(this@YouTube) {
                if (generation != listGeneration) return@synchronized
                val current = _openList.value as? ListState.Done ?: return@synchronized
                _openList.value = if (more == null) {
                    current.copy(loadingMore = false)
                } else {
                    listNextPage = more.nextPage
                    current.copy(
                        songIds = current.songIds + more.ids,
                        hasMore = more.nextPage != null,
                        loadingMore = false,
                    )
                }
            }
        }
    }

    /** BigCar: back from an opened playlist / album to the results. */
    @Synchronized
    fun closeList() {
        listJob?.cancel()
        listJob = null
        listGeneration++
        listNextPage = null
        _openList.value = null
    }

    /** Stops the running search (if any) and goes back to the suggestions. */
    @Synchronized
    fun cancelSearch() {
        searchJob?.cancel()
        searchJob = null
        moreJob?.cancel()
        moreJob = null
        searchHandler = null
        searchNextPage = null
        searchGeneration++
        closeList()
        _searchState.value = SearchState.Idle
    }

    /** Clears the query and the results, back to the suggestions. */
    fun clearSearch() {
        cancelSearch()
        _query.value = ""
    }

    /** Loads suggestions if there are none yet (or always, with [force]). */
    @Synchronized
    fun loadSuggestions(force: Boolean = false) {
        if (suggestionsJob?.isActive == true) return
        if (!force && _suggestions.value.isNotEmpty()) return
        _suggestionsLoading.value = true
        suggestionsJob = ioScope.launch {
            try {
                val ids = withTimeout(SEARCH_TIMEOUT_MS) { fetchSuggestions() }
                if (ids.isNotEmpty()) setSuggestions(ids)
            } catch (err: kotlinx.coroutines.CancellationException) {
                if (err is TimeoutCancellationException) {
                    Logger.error(TAG, "suggestions timed out", err)
                } else {
                    throw err
                }
            } catch (err: Throwable) {
                Logger.error(TAG, "could not load suggestions", err)
            } finally {
                _suggestionsLoading.value = false
            }
        }
    }

    private suspend fun fetchSuggestions(): List<String> {
        ensureInitialized()
        // 1. Related to the last played video.
        _history.value.firstOrNull()?.let { last ->
            val ids = tryOrEmpty("related") {
                val info = runInterruptible {
                    StreamInfo.getInfo(ServiceList.YouTube, watchUrl(last.removePrefix(ID_PREFIX)))
                }
                registerAll(info.relatedItems)
            }
            if (ids.isNotEmpty()) return ids
        }
        // 2. The music chart (or YouTube's default kiosk).
        val chart = tryOrEmpty("kiosk") {
            runInterruptible {
                val kiosks = ServiceList.YouTube.kioskList
                val id = kiosks.availableKiosks.firstOrNull { it.contains("music", ignoreCase = true) }
                    ?: kiosks.defaultKioskId
                val extractor = kiosks.getExtractorById(id, null)
                extractor.fetchPage()
                registerAll(KioskInfo.getInfo(extractor).relatedItems)
            }
        }
        if (chart.isNotEmpty()) return chart
        // 3. A plain search.
        return searchBlocking(FALLBACK_SUGGESTIONS_QUERY).ids
    }

    private inline fun tryOrEmpty(what: String, block: () -> List<String>): List<String> = try {
        block()
    } catch (err: kotlinx.coroutines.CancellationException) {
        throw err
    } catch (err: Throwable) {
        Logger.warn(TAG, "suggestions from $what failed", err)
        emptyList()
    }

    // Related videos come with every stream resolve, so playing a video refreshes the suggestions.
    private fun setSuggestions(ids: List<String>) {
        val unique = ids.distinct().take(MAX_SUGGESTIONS)
        unique.forEach { id -> snapshot(id)?.let { stored[id] = it } }
        _suggestions.value = unique
        persist(SUGGESTIONS_FILE, unique)
    }

    private fun registerAll(items: List<org.schabi.newpipe.extractor.InfoItem>) = items
        .filterIsInstance<StreamInfoItem>()
        .filter { it.streamType == StreamType.VIDEO_STREAM || it.streamType == StreamType.AUDIO_STREAM }
        // BigCar: playlists keep removed entries as "[Private video]" / "[Deleted video]".
        .filterNot { it.name in UNAVAILABLE_TITLES }
        .mapNotNull { register(it) }

    private fun collectionsOf(items: List<org.schabi.newpipe.extractor.InfoItem>, album: Boolean) = items
        .filterIsInstance<PlaylistInfoItem>()
        .map {
            Collection(
                url = it.url,
                title = it.name,
                uploader = it.uploaderName?.takeIf { name -> name.isNotBlank() },
                thumbnail = it.thumbnails.maxByOrNull { image -> image.width * image.height }?.url,
                count = it.streamCount,
                album = album,
            )
        }

    private fun watchUrl(videoId: String) = "https://www.youtube.com/watch?v=$videoId"

    private class SearchPage(
        val ids: List<String>,
        val collections: List<Collection>,
        val nextPage: Page?,
        val handler: SearchQueryHandler,
        val album: Boolean,
    )

    private class ListPage(val ids: List<String>, val nextPage: Page?)

    private suspend fun searchBlocking(terms: String, kind: SearchKind = SearchKind.Videos): SearchPage {
        ensureInitialized()
        return runInterruptible { searchNow(terms, kind) }
    }

    private suspend fun moreBlocking(
        handler: SearchQueryHandler,
        page: Page,
        knownIds: Set<String>,
        knownUrls: Set<String>,
    ): SearchPage {
        ensureInitialized()
        return runInterruptible { moreNow(handler, page, knownIds, knownUrls) }
    }

    private suspend fun listBlocking(url: String): ListPage {
        ensureInitialized()
        return runInterruptible {
            val info = PlaylistInfo.getInfo(ServiceList.YouTube, url)
            ListPage(registerAll(info.relatedItems).distinct(), info.nextPage?.takeIf { Page.isValid(it) })
        }
    }

    private suspend fun listMoreBlocking(url: String, page: Page, known: Set<String>): ListPage {
        ensureInitialized()
        return runInterruptible {
            var next: Page? = page
            val ids = mutableListOf<String>()
            var fetched = 0
            while (next != null && ids.isEmpty() && fetched < MORE_PAGES_PER_LOAD) {
                val result = PlaylistInfo.getMoreItems(ServiceList.YouTube, url, next)
                fetched++
                ids += registerAll(result.items).filter { it !in known && it !in ids }
                next = result.nextPage?.takeIf { Page.isValid(it) }
            }
            ListPage(ids, next)
        }
    }

    // A page can come back with nothing playable (all live streams / channels / repeats); then the
    // following page is fetched too (up to MORE_PAGES_PER_LOAD), so the list never stalls at its end.
    private fun moreNow(
        handler: SearchQueryHandler,
        page: Page,
        knownIds: Set<String>,
        knownUrls: Set<String>,
    ): SearchPage {
        val album = handler.contentFilters.firstOrNull() == SearchKind.Albums.filter
        var next: Page? = page
        val ids = mutableListOf<String>()
        val collections = mutableListOf<Collection>()
        var fetched = 0
        while (next != null && ids.isEmpty() && collections.isEmpty() && fetched < MORE_PAGES_PER_LOAD) {
            val result = SearchInfo.getMoreItems(ServiceList.YouTube, handler, next)
            fetched++
            ids += registerAll(result.items).filter { it !in knownIds && it !in ids }
            collections += collectionsOf(result.items, album).filter { c ->
                c.url !in knownUrls && collections.none { it.url == c.url }
            }
            next = result.nextPage?.takeIf { Page.isValid(it) }
        }
        return SearchPage(ids, collections, next, handler, album)
    }

    private fun searchNow(terms: String, kind: SearchKind): SearchPage {
        val yt = ServiceList.YouTube
        val handler = yt.searchQHFactory.fromQuery(terms, listOf(kind.filter), "")
        // Live streams have no fixed length and use HLS, which this player doesn't load
        // (registerAll keeps plain videos only).
        val info = SearchInfo.getInfo(yt, handler)
        val album = kind == SearchKind.Albums
        return SearchPage(
            registerAll(info.relatedItems).distinct(),
            collectionsOf(info.relatedItems, album).distinctBy { it.url },
            info.nextPage?.takeIf { Page.isValid(it) },
            handler,
            album,
        )
    }

    private fun register(item: StreamInfoItem): String? {
        val videoId = try {
            ServiceList.YouTube.streamLHFactory.getId(item.url)
        } catch (err: Exception) {
            Logger.warn(TAG, "no video id for ${item.url}", err)
            return null
        }
        val id = ID_PREFIX + videoId
        songs[id] = songOf(videoId, item.name, item.uploaderName, item.duration.coerceAtLeast(0) * 1000L)
        item.thumbnails.maxByOrNull { it.width * it.height }?.url?.let { thumbnails[id] = it }
        return id
    }

    private fun songOf(videoId: String, title: String, channel: String?, durationMs: Long) = Song(
        id = ID_PREFIX + videoId,
        title = title,
        album = null,
        artists = channel?.takeIf { it.isNotBlank() }?.let { setOf(it) } ?: emptySet(),
        composers = emptySet(),
        albumArtists = emptySet(),
        genres = emptySet(),
        trackNumber = null,
        trackTotal = null,
        discNumber = null,
        discTotal = null,
        date = null,
        year = null,
        duration = durationMs,
        bitrate = null,
        samplingRate = null,
        channels = null,
        encoder = null,
        dateModified = 0L,
        size = 0L,
        coverFile = null,
        uri = Uri.parse("$SCHEME://$videoId"),
        path = "$PATH_PREFIX$videoId",
    )

    /**
     * Finds the streams to play for [videoId]. Blocking (network): call off the main thread.
     * Picks the best H.264 MP4 video up to 1080p (hardware-decodable on the head unit) plus the best
     * AAC audio of the original track. Results are cached until shortly before the URLs expire.
     */
    fun resolve(videoId: String): Streams {
        streams[videoId]?.takeIf { it.expiresAt > System.currentTimeMillis() }?.let { return it }
        kotlinx.coroutines.runBlocking { ensureInitialized() }
        val info = StreamInfo.getInfo(ServiceList.YouTube, watchUrl(videoId))
        // BigCar: what YouTube suggests next for this video becomes the Search tab's suggestions.
        try {
            registerAll(info.relatedItems).takeIf { it.isNotEmpty() }?.let { setSuggestions(it) }
        } catch (err: Throwable) {
            Logger.warn(TAG, "no related videos for $videoId", err)
        }

        val video = info.videoOnlyStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl }
            .filter { it.format == MediaFormat.MPEG_4 && it.height in 1..MAX_VIDEO_HEIGHT }
            .maxByOrNull { it.height }
        val audioCandidates = info.audioStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl }
        val originalTrack = audioCandidates.filter {
            it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL
        }.ifEmpty { audioCandidates }
        val audio = originalTrack.filter { it.format == MediaFormat.M4A }
            .ifEmpty { originalTrack }
            .maxByOrNull { it.averageBitrate }
            ?: throw IllegalStateException("no playable audio stream for $videoId")

        val result = Streams(
            videoUrl = video?.content,
            audioUrl = audio.content,
            expiresAt = expiryOf(audio.content),
        )
        streams[videoId] = result
        return result
    }

    /** Drops the cached streams of [videoId] (after a playback error) so the next play re-resolves. */
    fun invalidate(videoId: String) {
        streams.remove(videoId)
    }

    private fun expiryOf(url: String): Long {
        val expireSeconds = Uri.parse(url).getQueryParameter("expire")?.toLongOrNull()
        val fallback = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(4)
        val fromUrl = expireSeconds?.let { it * 1000L } ?: return fallback
        // Re-resolve a little before YouTube rejects the URL.
        return fromUrl - TimeUnit.MINUTES.toMillis(15)
    }

    private suspend fun ensureInitialized() {
        if (initialized) return
        initLock.withLock {
            if (initialized) return
            val locale = Locale.getDefault()
            NewPipe.init(
                OkHttpDownloader(),
                Localization.fromLocale(locale),
                ContentCountry(locale.country.ifBlank { "US" }),
            )
            initialized = true
        }
    }

    private class OkHttpDownloader : Downloader() {
        // BigCar: bounded timeouts so a dead connection in the car fails instead of hanging.
        private val client = OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(30, TimeUnit.SECONDS)
            .build()

        override fun execute(request: Request): Response {
            val body = request.dataToSend()?.toRequestBody()
            val builder = okhttp3.Request.Builder()
                .method(request.httpMethod(), body)
                .url(request.url())
                .addHeader("User-Agent", USER_AGENT)
            request.headers().forEach { (name, values) ->
                builder.removeHeader(name)
                values.forEach { builder.addHeader(name, it) }
            }
            client.newCall(builder.build()).execute().use { response ->
                if (response.code == 429) {
                    throw org.schabi.newpipe.extractor.exceptions.ReCaptchaException(
                        "reCaptcha challenge requested",
                        request.url(),
                    )
                }
                return Response(
                    response.code,
                    response.message,
                    response.headers.toMultimap(),
                    response.body?.string(),
                    response.request.url.toString(),
                )
            }
        }
    }

    companion object {
        private const val TAG = "YouTube"
        const val SCHEME = "caramp-yt"
        const val ID_PREFIX = "yt:"
        private const val PATH_PREFIX = "youtube/"
        private const val MAX_VIDEO_HEIGHT = 1080
        private const val MAX_HISTORY = 100
        private const val HISTORY_FILE = "youtube_history.json"
        private const val SAVED_FILE = "youtube_saved.json"
        private const val SUGGESTIONS_FILE = "youtube_suggestions.json"
        private const val MAX_SUGGESTIONS = 30
        private const val SEARCH_TIMEOUT_MS = 30_000L
        private const val MORE_PAGES_PER_LOAD = 3
        private val UNAVAILABLE_TITLES = setOf("[Private video]", "[Deleted video]")
        private const val FALLBACK_SUGGESTIONS_QUERY = "music"

        // Same desktop user agent NewPipe uses for its requests and stream downloads.
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:153.0) Gecko/20100101 Firefox/153.0"

        fun isYouTube(uri: Uri) = uri.scheme == SCHEME
        fun isYouTube(song: Song) = song.id.startsWith(ID_PREFIX)
        fun videoIdOf(uri: Uri): String = uri.host ?: uri.schemeSpecificPart.trimStart('/')
    }
}
