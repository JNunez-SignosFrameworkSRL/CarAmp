package com.junior0310.caramp.services.youtube

import android.net.Uri
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.Settings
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
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.StreamingService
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
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * BigCar: an online source played through NewPipeExtractor (no ads, no account): YouTube and
 * SoundCloud. Was the YouTube class; the parts that differ per service ([service], how an item maps
 * to a key, which streams to play) are abstract, everything else (search with paging, playlists,
 * suggestions, History, Favorites) is shared.
 *
 * Results become transient [Song]s with id `<idPrefix><key>`. They are NOT part of the local
 * library (Groove): [com.junior0310.caramp.services.groove.repositories.SongRepository.get] falls
 * back to [getSong], so the queue, Now Playing, the notification and the media session handle them
 * like any song, while library lists, folder jumps and the saved queue never see them.
 *
 * The real stream URLs expire, so they are resolved at play time ([resolve]) by
 * [com.junior0310.caramp.services.radio.NewPipeEngine].
 */
abstract class NewPipeSource(protected val core: Core) {
    /** The streams to play. [videoUrl] is null when only audio is available; [hls] = HLS playlist. */
    data class Streams(
        val videoUrl: String?,
        val audioUrl: String,
        val expiresAt: Long,
        val hls: Boolean = false,
        // BigCar: the audio container's file suffix ("m4a", "webm", "mp3", "opus"), for downloads.
        val audioSuffix: String? = null,
    )

    /** BigCar: what a download needs: fresh streams plus the title, uploader and cover to tag. */
    data class DownloadInfo(
        val streams: Streams,
        val title: String,
        val uploader: String?,
        val thumbnailUrl: String?,
    )

    /** What the History and Favorites tabs persist about an item: enough to list and replay it. */
    @Serializable
    data class StoredVideo(
        val id: String,
        val title: String,
        val channel: String? = null,
        val durationMs: Long = 0,
        val thumbnail: String? = null,
    )

    // BigCar: what a search looks for. The names are persisted (per-source setting); each source
    // offers only the kinds in [kinds].
    enum class SearchKind {
        Videos, Songs, Playlists, Albums;

        /** Results are lists (playlists / albums) that open into their items. */
        val isCollection get() = this == Playlists || this == Albums
    }

    /** BigCar: a playlist or album found by a search. [count] is -1 when the service doesn't say. */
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
        // BigCar: [hasMore] = the service has another page; [loadingMore] = that page is being
        // fetched. Videos / Songs fill [songIds]; Playlists / Albums fill [collections].
        data class Done(
            val songIds: List<String>,
            val collections: List<Collection> = emptyList(),
            val hasMore: Boolean = false,
            val loadingMore: Boolean = false,
        ) : SearchState()
        data class Failed(val message: String?) : SearchState()
    }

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

    // ---- What differs per service ----

    protected abstract val tag: String
    abstract val idPrefix: String
    protected abstract val service: StreamingService
    /** Prefix of the History / Favorites / suggestions files in filesDir. */
    protected abstract val filePrefix: String
    /** The search kinds this service offers, in chip order. */
    abstract val kinds: List<SearchKind>
    /** The setting that remembers the last search kind. */
    abstract val searchKindSetting: Settings.EnumEntry<SearchKind>
    /** Thumbnail shape in the lists: 16:9 for videos, 1 for square cover art. */
    abstract val thumbnailAspect: Float
    protected open val fallbackSuggestionsQuery = "music"

    protected abstract fun filterOf(kind: SearchKind): String
    /** The service's page URL for [key]. */
    protected abstract fun urlOf(key: String): String
    /** The key (song id without prefix) of a search / playlist item, or null to skip it. */
    protected abstract fun keyOf(item: StreamInfoItem): String?
    protected abstract fun uriOf(key: String): Uri
    /** Picks the streams to play from a resolved [info]. Throws when nothing is playable. */
    protected abstract fun pickStreams(key: String, info: StreamInfo): Streams
    /** Whether a search / playlist / suggestion item is listed at all. */
    protected open fun accepts(item: StreamInfoItem) = true

    /** BigCar: the streams to download; by default the ones played. */
    protected open fun pickDownload(key: String, info: StreamInfo): Streams = pickStreams(key, info)

    /** BigCar: fresh (uncached) streams and tags for a download. Blocking (network). */
    fun resolveDownload(key: String): DownloadInfo {
        kotlinx.coroutines.runBlocking { ensureInitialized() }
        val info = StreamInfo.getInfo(service, urlOf(key))
        return DownloadInfo(
            streams = pickDownload(key, info),
            title = info.name,
            uploader = info.uploaderName?.takeIf { it.isNotBlank() },
            thumbnailUrl = info.thumbnails.maxByOrNull { it.width * it.height }?.url,
        )
    }

    // ---- Shared ----

    private val songs = ConcurrentHashMap<String, Song>()
    private val thumbnails = ConcurrentHashMap<String, String>()
    private val streams = ConcurrentHashMap<String, Streams>()

    // BigCar: kept here (not in the view) so query + results survive going to Now Playing and back.
    // BigCar: the search text is Core.musicQuery, shared with the other music sources.
    private val _query get() = core.musicQuery
    val query: StateFlow<String> get() = core.musicQuery

    // BigCar: the terms this source last searched (null: none / cleared), to know whether the
    // shared text changed in another tab since.
    @Volatile
    private var lastSearched: String? = null

    /**
     * BigCar: called when this source's search opens: if the shared text was changed in another tab,
     * search it here too (or go back to the suggestions when it was cleared).
     */
    fun followSharedQuery() {
        val terms = _query.value.trim()
        when {
            terms.isEmpty() -> if (_searchState.value != SearchState.Idle) cancelSearch()
            terms != lastSearched -> search(terms)
        }
    }
    private val _searchState = MutableStateFlow<SearchState>(SearchState.Idle)
    val searchState = _searchState.asStateFlow()

    // BigCar: only one search at a time. A new search (or Cancel) cancels the running one, and a
    // result that arrives after it was replaced is dropped ([searchGeneration]), so a slow request
    // can never block or overwrite a newer search.
    private var searchJob: Job? = null
    private var searchGeneration = 0

    // BigCar: searches come back in pages. The query handler and the next page token of the
    // current search are kept so scrolling to the end fetches the next page (infinite list).
    private var searchHandler: SearchQueryHandler? = null
    private var searchNextPage: Page? = null
    private var moreJob: Job? = null

    private val _openList = MutableStateFlow<ListState?>(null)
    val openList = _openList.asStateFlow()
    private var listJob: Job? = null
    private var listGeneration = 0
    private var listNextPage: Page? = null

    // BigCar: suggestions shown in the Search tab before searching: items related to the last one
    // played (captured for free while resolving its streams), else the service's chart, else a
    // plain "music" search. Persisted so they show instantly, even offline, on the next start.
    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions = _suggestions.asStateFlow()
    private val _suggestionsLoading = MutableStateFlow(false)
    val suggestionsLoading = _suggestionsLoading.asStateFlow()
    private var suggestionsJob: Job? = null
    // BigCar: endless suggestions, like the search results. Near the end of the list, the related
    // items of the next suggestion not yet expanded (in list order) are appended, the way YouTube's
    // autoplay chains; [expandedSeeds] are the ones already used. A new list (something played)
    // starts over.
    private val _suggestionsLoadingMore = MutableStateFlow(false)
    val suggestionsLoadingMore = _suggestionsLoadingMore.asStateFlow()
    private val _suggestionsHasMore = MutableStateFlow(true)
    val suggestionsHasMore = _suggestionsHasMore.asStateFlow()
    private val expandedSeeds = mutableSetOf<String>()
    private var suggestionsGeneration = 0
    private var moreSuggestionsJob: Job? = null

    // BigCar: History (played items, newest first) and Favorites (starred in Now Playing; persisted
    // as "saved"). JSON in filesDir, loaded at start ([loadStored]), so the songs also resolve for a
    // queue restored at startup. [stored] holds the metadata of every item in either list.
    private val stored = ConcurrentHashMap<String, StoredVideo>()
    private val _history = MutableStateFlow<List<String>>(emptyList())
    val history = _history.asStateFlow()
    private val _saved = MutableStateFlow<List<String>>(emptyList())
    val saved = _saved.asStateFlow()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val fileLock = Any()

    private val historyFile get() = "${filePrefix}_history.json"
    private val savedFile get() = "${filePrefix}_saved.json"
    private val suggestionsFile get() = "${filePrefix}_suggestions.json"
    private val keptFile get() = "${filePrefix}_kept.json"
    private val queueFile get() = "${filePrefix}_queue.json"
    private var queueIds: List<String> = emptyList()

    // BigCar: songs added to a user list (Playlist): their title, artist and cover are kept here so
    // the list still shows them after a restart (only History / Favorites were stored before).
    @Volatile
    private var kept: List<String> = emptyList()

    /** Loads History, Favorites and suggestions. Called from the subclass init (abstract members). */
    protected fun loadStored() {
        _history.value = load(historyFile)
        _saved.value = load(savedFile)
        _suggestions.value = load(suggestionsFile)
        kept = load(keptFile)
        load(queueFile)
    }

    /** BigCar: remembers the queue's songs of this source, so it can be restored after a restart. */
    fun keepQueue(songIds: List<String>) {
        val ids = songIds.filter { owns(it) }.distinct()
        if (ids == queueIds) return
        queueIds = ids
        ids.forEach { id -> snapshot(id)?.let { stored.putIfAbsent(id, it) } }
        persist(queueFile, ids)
    }

    /** BigCar: remembers [songId]'s details because a user list now holds it. */
    @Synchronized
    fun keep(songId: String) {
        if (songId in kept) return
        val video = snapshot(songId) ?: return
        stored[songId] = video
        kept = kept + songId
        persist(keptFile, kept)
    }

    /** BigCar: the song id a list path ("youtube/<key>", see [Song.path]) stands for, or null. */
    fun songIdOfPath(path: String): String? =
        path.takeIf { it.startsWith("$filePrefix/") }?.let { idPrefix + it.removePrefix("$filePrefix/") }

    fun owns(songId: String) = songId.startsWith(idPrefix)

    fun setQuery(value: String) {
        _query.value = value
    }

    // BigCar: related items of songs resolved before their turn; see [resolve].
    private val relatedAhead = ConcurrentHashMap<String, List<String>>()

    fun recordPlayed(songId: String) {
        relatedAhead.remove(songId)?.let { setSuggestions(it) }
        val video = snapshot(songId) ?: return
        stored[songId] = video
        _history.value = (listOf(songId) + _history.value.filter { it != songId }).take(MAX_HISTORY)
        persist(historyFile, _history.value)
    }

    fun clearHistory() {
        _history.value = emptyList()
        persist(historyFile, emptyList())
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
        persist(savedFile, _saved.value)
    }

    private fun snapshot(songId: String): StoredVideo? {
        if (!owns(songId)) return null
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
                    songOf(video.id.removePrefix(idPrefix), video.title, video.channel, video.durationMs),
                )
                video.thumbnail?.let { thumbnails.putIfAbsent(video.id, it) }
                video.id
            }
        }
    } catch (err: Exception) {
        Logger.error(tag, "could not load $name", err)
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
                Logger.error(tag, "could not save $name", err)
            }
        }
    }

    // BigCar: phone remote control. The phone sends the items of its queue as StoredVideo; the box
    // registers them here so they play and resolve like any search result.
    fun storedVideoOf(songId: String): StoredVideo? = snapshot(songId)

    fun adopt(video: StoredVideo): String? {
        if (!owns(video.id)) return null
        stored.putIfAbsent(video.id, video)
        songs.putIfAbsent(
            video.id,
            songOf(video.id.removePrefix(idPrefix), video.title, video.channel, video.durationMs),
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
        lastSearched = terms
        searchJob?.cancel()
        moreJob?.cancel()
        closeList()
        val kind = currentKind()
        val generation = ++searchGeneration
        searchHandler = null
        searchNextPage = null
        _searchState.value = SearchState.Loading
        searchJob = ioScope.launch {
            val result = try {
                val first = withTimeout(SEARCH_TIMEOUT_MS) { searchBlocking(terms, kind) }
                synchronized(this@NewPipeSource) {
                    if (generation == searchGeneration) {
                        searchHandler = first.handler
                        searchNextPage = first.nextPage
                    }
                }
                SearchState.Done(first.ids, first.collections, hasMore = first.nextPage != null)
            } catch (err: TimeoutCancellationException) {
                Logger.error(tag, "search timed out", err)
                SearchState.Failed(err.message)
            } catch (err: kotlinx.coroutines.CancellationException) {
                throw err
            } catch (err: Throwable) {
                // BigCar: Throwable, not Exception: on old Android a JDK method missing for NewPipe
                // is a NoSuchMethodError (an Error); it must fail the search, not crash the app.
                Logger.error(tag, "search failed", err)
                SearchState.Failed(err.message)
            }
            synchronized(this@NewPipeSource) {
                if (generation == searchGeneration) _searchState.value = result
            }
        }
    }

    /** The persisted search kind, or the first this service offers if it doesn't offer that one. */
    fun currentKind(): SearchKind = searchKindSetting.value.takeIf { it in kinds } ?: kinds.first()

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
                Logger.error(tag, "more results failed", err)
                null
            }
            synchronized(this@NewPipeSource) {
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
        if (currentKind() == kind) return
        searchKindSetting.setValue(kind)
        val terms = _query.value
        if (terms.isNotBlank() && _searchState.value != SearchState.Idle) search(terms)
    }

    /** BigCar: opens a playlist / album from the results and loads its first page of items. */
    @Synchronized
    fun openList(collection: Collection) {
        listJob?.cancel()
        val generation = ++listGeneration
        listNextPage = null
        _openList.value = ListState.Loading(collection)
        listJob = ioScope.launch {
            val result = try {
                val first = withTimeout(SEARCH_TIMEOUT_MS) { listBlocking(collection.url) }
                synchronized(this@NewPipeSource) {
                    if (generation == listGeneration) listNextPage = first.nextPage
                }
                ListState.Done(collection, first.ids, hasMore = first.nextPage != null)
            } catch (err: kotlinx.coroutines.CancellationException) {
                if (err !is TimeoutCancellationException) throw err
                Logger.error(tag, "list timed out", err)
                ListState.Failed(collection)
            } catch (err: Throwable) {
                Logger.error(tag, "list failed", err)
                ListState.Failed(collection)
            }
            synchronized(this@NewPipeSource) {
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
                Logger.error(tag, "more list items failed", err)
                null
            }
            synchronized(this@NewPipeSource) {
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
        lastSearched = null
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
                    Logger.error(tag, "suggestions timed out", err)
                } else {
                    throw err
                }
            } catch (err: Throwable) {
                Logger.error(tag, "could not load suggestions", err)
            } finally {
                _suggestionsLoading.value = false
            }
        }
    }

    private suspend fun fetchSuggestions(): List<String> {
        ensureInitialized()
        // 1. Related to the last played item.
        _history.value.firstOrNull()?.let { last ->
            val ids = tryOrEmpty("related") {
                val info = runInterruptible {
                    StreamInfo.getInfo(service, urlOf(last.removePrefix(idPrefix)))
                }
                registerAll(info.relatedItems)
            }
            if (ids.isNotEmpty()) return ids
        }
        // 2. The music chart (or the service's default kiosk).
        val chart = tryOrEmpty("kiosk") {
            runInterruptible {
                val kiosks = service.kioskList
                val id = kiosks.availableKiosks.firstOrNull { it.contains("music", ignoreCase = true) }
                    ?: kiosks.defaultKioskId
                val extractor = kiosks.getExtractorById(id, null)
                extractor.fetchPage()
                registerAll(KioskInfo.getInfo(extractor).relatedItems)
            }
        }
        if (chart.isNotEmpty()) return chart
        // 3. A plain search.
        return searchBlocking(fallbackSuggestionsQuery, kinds.first { !it.isCollection }).ids
    }

    private inline fun tryOrEmpty(what: String, block: () -> List<String>): List<String> = try {
        block()
    } catch (err: kotlinx.coroutines.CancellationException) {
        throw err
    } catch (err: Throwable) {
        Logger.warn(tag, "suggestions from $what failed", err)
        emptyList()
    }

    // Related items come with every stream resolve, so playing something refreshes the suggestions.
    private fun setSuggestions(ids: List<String>) {
        val unique = ids.distinct().take(MAX_SUGGESTIONS)
        unique.forEach { id -> snapshot(id)?.let { stored[id] = it } }
        synchronized(this) {
            suggestionsGeneration++
            moreSuggestionsJob?.cancel()
            moreSuggestionsJob = null
            expandedSeeds.clear()
            _suggestionsLoadingMore.value = false
            _suggestionsHasMore.value = true
            _suggestions.value = unique
        }
        persist(suggestionsFile, unique)
    }

    /** BigCar: appends more suggestions (related items of the next suggestion not yet expanded). */
    @Synchronized
    fun loadMoreSuggestions() {
        if (!_suggestionsHasMore.value || moreSuggestionsJob?.isActive == true) return
        if (_suggestions.value.isEmpty()) return
        val generation = suggestionsGeneration
        _suggestionsLoadingMore.value = true
        moreSuggestionsJob = ioScope.launch {
            var added = emptyList<String>()
            var exhausted = false
            try {
                ensureInitialized()
                // A seed whose related items are all known already adds nothing: try the next one.
                repeat(MORE_PAGES_PER_LOAD) {
                    if (added.isNotEmpty()) return@repeat
                    val known = _suggestions.value
                    val seed = synchronized(this@NewPipeSource) {
                        known.firstOrNull { it !in expandedSeeds }?.also { expandedSeeds += it }
                    }
                    if (seed == null) {
                        exhausted = true
                        return@repeat
                    }
                    val related = withTimeout(SEARCH_TIMEOUT_MS) {
                        runInterruptible {
                            registerAll(StreamInfo.getInfo(service, urlOf(seed.removePrefix(idPrefix))).relatedItems)
                        }
                    }
                    val knownSet = known.toHashSet()
                    added = related.distinct().filter { it !in knownSet }
                }
            } catch (err: kotlinx.coroutines.CancellationException) {
                if (err !is TimeoutCancellationException) throw err
                Logger.error(tag, "more suggestions timed out", err)
            } catch (err: Throwable) {
                // Failed: keep what there is; scrolling to the end again retries (with the next seed).
                Logger.error(tag, "more suggestions failed", err)
            }
            synchronized(this@NewPipeSource) {
                if (generation != suggestionsGeneration) return@synchronized
                val list = (_suggestions.value + added).take(MAX_SUGGESTIONS_TOTAL)
                _suggestions.value = list
                _suggestionsHasMore.value = !exhausted && list.size < MAX_SUGGESTIONS_TOTAL
                _suggestionsLoadingMore.value = false
            }
        }
    }

    private fun registerAll(items: List<org.schabi.newpipe.extractor.InfoItem>) = items
        .filterIsInstance<StreamInfoItem>()
        .filter { it.streamType == StreamType.VIDEO_STREAM || it.streamType == StreamType.AUDIO_STREAM }
        // BigCar: YouTube playlists keep removed entries as "[Private video]" / "[Deleted video]".
        .filterNot { it.name in UNAVAILABLE_TITLES }
        .filter { accepts(it) }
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

    private class SearchPage(
        val ids: List<String>,
        val collections: List<Collection>,
        val nextPage: Page?,
        val handler: SearchQueryHandler,
    )

    private class ListPage(val ids: List<String>, val nextPage: Page?)

    private suspend fun searchBlocking(terms: String, kind: SearchKind): SearchPage {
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
            val info = PlaylistInfo.getInfo(service, url)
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
                val result = PlaylistInfo.getMoreItems(service, url, next)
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
        val album = kinds.contains(SearchKind.Albums) &&
            handler.contentFilters.firstOrNull() == filterOf(SearchKind.Albums)
        var next: Page? = page
        val ids = mutableListOf<String>()
        val collections = mutableListOf<Collection>()
        var fetched = 0
        while (next != null && ids.isEmpty() && collections.isEmpty() && fetched < MORE_PAGES_PER_LOAD) {
            val result = SearchInfo.getMoreItems(service, handler, next)
            fetched++
            ids += registerAll(result.items).filter { it !in knownIds && it !in ids }
            collections += collectionsOf(result.items, album).filter { c ->
                c.url !in knownUrls && collections.none { it.url == c.url }
            }
            next = result.nextPage?.takeIf { Page.isValid(it) }
        }
        return SearchPage(ids, collections, next, handler)
    }

    private fun searchNow(terms: String, kind: SearchKind): SearchPage {
        val handler = service.searchQHFactory.fromQuery(terms, listOf(filterOf(kind)), "")
        // Live streams have no fixed length and use HLS (registerAll keeps plain videos / tracks).
        val info = SearchInfo.getInfo(service, handler)
        return SearchPage(
            registerAll(info.relatedItems).distinct(),
            collectionsOf(info.relatedItems, kind == SearchKind.Albums).distinctBy { it.url },
            info.nextPage?.takeIf { Page.isValid(it) },
            handler,
        )
    }

    private fun register(item: StreamInfoItem): String? {
        val key = try {
            keyOf(item)
        } catch (err: Exception) {
            Logger.warn(tag, "no key for ${item.url}", err)
            null
        } ?: return null
        val id = idPrefix + key
        songs[id] = songOf(key, item.name, item.uploaderName, item.duration.coerceAtLeast(0) * 1000L)
        item.thumbnails.maxByOrNull { it.width * it.height }?.url?.let { thumbnails[id] = it }
        return id
    }

    private fun songOf(key: String, title: String, channel: String?, durationMs: Long) = Song(
        id = idPrefix + key,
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
        uri = uriOf(key),
        path = "$filePrefix/$key",
    )

    /**
     * Finds the streams to play for [key]. Blocking (network): call off the main thread. Results are
     * cached until shortly before the URLs expire.
     */
    fun resolve(key: String): Streams {
        streams[key]?.takeIf { it.expiresAt > System.currentTimeMillis() }?.let { return it }
        kotlinx.coroutines.runBlocking { ensureInitialized() }
        val info = StreamInfo.getInfo(service, urlOf(key))
        // BigCar: what the service suggests next for this item becomes the Search tab's suggestions.
        try {
            registerAll(info.relatedItems).takeIf { it.isNotEmpty() }?.let {
                // Only for what plays: the next song is resolved ahead (also when one is added to the
                // queue), and the list changed under the user's finger. Its turn comes when it plays.
                val songId = idPrefix + key
                if (core.radio.queue.currentSongId == songId) setSuggestions(it) else relatedAhead[songId] = it
            }
        } catch (err: Throwable) {
            Logger.warn(tag, "no related items for $key", err)
        }
        val result = pickStreams(key, info)
        streams[key] = result
        return result
    }

    /** Drops the cached streams of [key] (after a playback error) so the next play re-resolves. */
    fun invalidate(key: String) {
        streams.remove(key)
    }

    /**
     * BigCar: the service refused a stream link (HTTP 403). After a while the extractor's cached
     * session (player code, client version) can go stale and every new link is refused until the
     * app restarts; this does what the restart did: forget it all so the next resolve starts fresh.
     */
    open fun resetSession() {
        streams.clear()
    }

    companion object {
        private const val MAX_HISTORY = 100
        private const val MAX_SUGGESTIONS = 30
        // BigCar: how long the endless suggestions may grow (only the first MAX_SUGGESTIONS are saved).
        private const val MAX_SUGGESTIONS_TOTAL = 500
        private const val SEARCH_TIMEOUT_MS = 30_000L
        private const val MORE_PAGES_PER_LOAD = 3
        private val UNAVAILABLE_TITLES = setOf("[Private video]", "[Deleted video]")

        // Same desktop user agent NewPipe uses for its requests and stream downloads.
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:153.0) Gecko/20100101 Firefox/153.0"

        // NewPipe is initialized once for the whole app (it is a global), by whichever source
        // needs it first.
        private val initLock = Mutex()

        @Volatile
        private var initialized = false

        suspend fun ensureInitialized() {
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
}
