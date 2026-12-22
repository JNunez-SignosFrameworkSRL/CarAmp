package com.junior0310.caramp.services.stations

import android.content.Context
import android.net.Uri
import android.telephony.TelephonyManager
import android.widget.Toast
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.groove.Song
import com.junior0310.caramp.utils.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * BigCar: internet radio, from the free Radio Browser directory (radio-browser.info: no account, no
 * API key, ~50k stations).
 *
 * Stations become transient [Song]s with id `st:<stationuuid>` and uri `caramp-radio://<uuid>`, the
 * same way YouTube results do: [com.junior0310.caramp.services.groove.repositories.SongRepository.get]
 * falls back to [getSong], so the queue, Now Playing, the notification and the media session handle
 * them like any song. They play through the live-stream engine of
 * [com.junior0310.caramp.services.radio.RadioPlayer], which reports the song the station is playing
 * (ICY metadata) to [setNowPlaying].
 */
class Stations(private val core: Core) {
    /** One station, as the directory returns it (and as Recent / Favorites persist it). */
    @Serializable
    data class Station(
        @SerialName("stationuuid") val uuid: String,
        val name: String,
        @SerialName("url_resolved") val url: String = "",
        @SerialName("url") val rawUrl: String = "",
        val favicon: String = "",
        val tags: String = "",
        @SerialName("countrycode") val countryCode: String = "",
        val codec: String = "",
        val bitrate: Int = 0,
        val hls: Int = 0,
    ) {
        val streamUrl get() = url.ifBlank { rawUrl }
    }

    sealed class SearchState {
        object Idle : SearchState()
        object Loading : SearchState()
        data class Done(val songIds: List<String>) : SearchState()
        data class Failed(val message: String?) : SearchState()
    }

    private val stations = ConcurrentHashMap<String, Station>()
    private val songs = ConcurrentHashMap<String, Song>()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
    private val fileLock = Any()
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .callTimeout(30, TimeUnit.SECONDS)
        .build()

    // BigCar: the directory has several mirrors; the list comes from all.api.radio-browser.info.
    // [server] is the one in use; a failed request moves on to the next one.
    @Volatile
    private var servers: List<String> = emptyList()

    @Volatile
    private var server = 0

    // Search: query + state live here so they survive navigation (same as YouTube).
    private val _query = MutableStateFlow("")
    val query = _query.asStateFlow()
    private val _searchState = MutableStateFlow<SearchState>(SearchState.Idle)
    val searchState = _searchState.asStateFlow()
    private var searchJob: Job? = null
    private var searchGeneration = 0

    // The genre chip that produced the current results (null = a typed search or none).
    private val _genre = MutableStateFlow<String?>(null)
    val genre = _genre.asStateFlow()

    // Most listened stations in the user's country, shown before searching. Persisted so they show
    // instantly (even offline) on the next start.
    private val _top = MutableStateFlow<List<String>>(emptyList())
    val top = _top.asStateFlow()
    private val _topLoading = MutableStateFlow(false)
    val topLoading = _topLoading.asStateFlow()
    private var topJob: Job? = null

    private val _recent = MutableStateFlow<List<String>>(emptyList())
    val recent = _recent.asStateFlow()
    private val _favorites = MutableStateFlow<List<String>>(emptyList())
    val favorites = _favorites.asStateFlow()

    // What the station says it is playing right now (ICY "StreamTitle"), per station song id.
    private val _nowPlaying = MutableStateFlow<Map<String, String>>(emptyMap())
    val nowPlaying = _nowPlaying.asStateFlow()

    // BigCar: countries the directory has stations for (for the country picker), cached on disk.
    @Serializable
    data class Country(
        @SerialName("iso_3166_1") val code: String = "",
        @SerialName("stationcount") val stationCount: Int = 0,
    )

    private val _countries = MutableStateFlow<List<Country>>(emptyList())
    val countries = _countries.asStateFlow()
    private val _countriesLoading = MutableStateFlow(false)
    val countriesLoading = _countriesLoading.asStateFlow()
    private var countriesJob: Job? = null

    /** The country filter as stored: null = automatic, [WORLDWIDE], or an ISO code. */
    val country get() = core.settings.radioCountry.flow

    init {
        _recent.value = load(RECENT_FILE)
        load(QUEUE_FILE)
        _favorites.value = load(FAVORITES_FILE)
        _top.value = load(TOP_FILE)
        _countries.value = loadCountriesFile()
    }

    /** The phone's own country (network, SIM, language region), or null if unknown. */
    fun autoCountry(): String? = countryCode()

    /** The country searches are limited to right now; null = worldwide. */
    fun effectiveCountry(): String? = when (val stored = core.settings.radioCountry.value) {
        null -> countryCode()
        WORLDWIDE -> null
        else -> stored
    }

    /**
     * Changes the country filter (null = automatic, [WORLDWIDE], or an ISO code): reloads the
     * top list and repeats the current search for the new country.
     */
    fun setCountry(code: String?) {
        if (core.settings.radioCountry.value == code) return
        core.settings.radioCountry.setValue(code)
        _top.value = emptyList()
        persist(TOP_FILE, emptyList())
        loadTop(force = true)
        val g = _genre.value
        when {
            g != null -> searchGenre(g)
            _searchState.value != SearchState.Idle && _query.value.isNotBlank() -> search(_query.value)
        }
    }

    /** Loads the directory's country list (once, unless [force]). */
    fun loadCountries(force: Boolean = false) {
        if (countriesJob?.isActive == true) return
        if (!force && _countries.value.isNotEmpty()) return
        _countriesLoading.value = true
        countriesJob = ioScope.launch {
            try {
                val body = withTimeout(REQUEST_TIMEOUT_MS) {
                    get("json/countries") { addQueryParameter("hidebroken", "true") }
                }
                // The directory can list a code more than once (name variants): merge them.
                val list = json.decodeFromString<List<Country>>(body)
                    .filter { it.code.length == 2 && it.stationCount > 0 }
                    .groupBy { it.code.uppercase() }
                    .map { (code, rows) -> Country(code, rows.sumOf { it.stationCount }) }
                if (list.isNotEmpty()) {
                    _countries.value = list
                    synchronized(fileLock) {
                        File(core.applicationContext.filesDir, COUNTRIES_FILE)
                            .writeText(json.encodeToString(list))
                    }
                }
            } catch (err: kotlinx.coroutines.CancellationException) {
                if (err !is TimeoutCancellationException) throw err
                Logger.error(TAG, "country list timed out", err)
            } catch (err: Throwable) {
                Logger.error(TAG, "could not load the country list", err)
            } finally {
                _countriesLoading.value = false
            }
        }
    }

    private fun loadCountriesFile(): List<Country> = try {
        val file = File(core.applicationContext.filesDir, COUNTRIES_FILE)
        if (!file.exists()) emptyList() else json.decodeFromString<List<Country>>(file.readText())
    } catch (err: Exception) {
        Logger.error(TAG, "could not load $COUNTRIES_FILE", err)
        emptyList()
    }

    /** The genre's name in the app's language ([GENRES] tag -> "Salsa", "Clásica"...). */
    fun genreLabel(tag: String): String = when (tag) {
        "salsa" -> core.t.GenreSalsa
        "bachata" -> core.t.GenreBachata
        "merengue" -> core.t.GenreMerengue
        "reggaeton" -> core.t.GenreReggaeton
        "cumbia" -> core.t.GenreCumbia
        "tropical" -> core.t.GenreTropical
        "baladas" -> core.t.GenreBallads
        "pop" -> core.t.GenrePop
        "rock" -> core.t.GenreRock
        "hiphop" -> core.t.GenreHipHop
        "electronic" -> core.t.GenreElectronic
        "jazz" -> core.t.GenreJazz
        "classical" -> core.t.GenreClassical
        "oldies" -> core.t.GenreOldies
        "christian" -> core.t.GenreChristian
        "news" -> core.t.GenreNews
        else -> tag.replaceFirstChar { it.titlecase(Locale.getDefault()) }
    }

    // The genre a station "belongs to" for folder jumps: the genre list it was played from, else
    // the first of its own tags that is one of [GENRES].
    private fun genreOf(songId: String): String? {
        val shown = _genre.value
        val state = _searchState.value
        if (shown != null && state is SearchState.Done && songId in state.songIds) return shown
        val tags = stations[songId]?.tags?.split(',')
            ?.map { it.trim().lowercase(Locale.ROOT).replace(" ", "") }
            ?: return null
        return GENRES.firstOrNull { it in tags }
    }

    private var genreJob: Job? = null

    /**
     * BigCar: folder jump for internet radio: plays the stations of the previous / next genre (in
     * [GENRES] order, wrapping, within the country filter), skipping genres with no stations.
     * The Explore tab shows that genre's list too, and a toast names it.
     */
    fun jumpGenre(songId: String, forward: Boolean) {
        val start = GENRES.indexOf(genreOf(songId))
        val step = if (forward) 1 else -1
        val first = when {
            start >= 0 -> start + step
            forward -> 0
            else -> GENRES.size - 1
        }
        val order = (0 until GENRES.size).map { GENRES[((first + it * step) % GENRES.size + GENRES.size) % GENRES.size] }
        genreJob?.cancel()
        genreJob = ioScope.launch {
            try {
                for (tag in order) {
                    val ids = withTimeout(REQUEST_TIMEOUT_MS) {
                        stationsFrom("json/stations/search") {
                            addQueryParameter("tag", tag)
                            addCountry()
                        }
                    }
                    if (ids.isEmpty()) continue
                    withContext(Dispatchers.Main) {
                        synchronized(this@Stations) {
                            searchJob?.cancel()
                            searchGeneration++
                            _query.value = ""
                            _genre.value = tag
                            _searchState.value = SearchState.Done(ids)
                        }
                        core.radio.shorty.playQueue(ids)
                        Toast.makeText(core.applicationContext, genreLabel(tag), Toast.LENGTH_SHORT).show()
                    }
                    return@launch
                }
            } catch (err: kotlinx.coroutines.CancellationException) {
                if (err !is TimeoutCancellationException) throw err
                Logger.error(TAG, "genre jump timed out", err)
            } catch (err: Throwable) {
                Logger.error(TAG, "genre jump failed", err)
            }
        }
    }

    private fun HttpUrl.Builder.addCountry() {
        effectiveCountry()?.let { addQueryParameter("countrycode", it) }
    }

    fun getSong(id: String): Song? = songs[id]
    // BigCar: phone remote control: the box registers the stations a phone sends it.
    fun adopt(station: Station): String = register(station)
    fun getStation(songId: String): Station? = stations[songId]
    fun getFaviconUri(songId: String): Uri? =
        stations[songId]?.favicon?.takeIf { it.isNotBlank() }?.let { Uri.parse(it) }

    fun setQuery(value: String) {
        _query.value = value
    }

    fun setNowPlaying(songId: String, title: String?) {
        val clean = title?.trim()?.takeIf { it.isNotEmpty() && it != "-" }
        _nowPlaying.value = when (clean) {
            null -> _nowPlaying.value - songId
            else -> _nowPlaying.value + (songId to clean)
        }
    }

    /**
     * Searches stations by name, within the country filter. A new search (or [cancelSearch])
     * replaces a running one.
     */
    fun search(query: String) {
        val terms = query.trim()
        if (terms.isEmpty()) return
        _genre.value = null
        runSearch {
            stationsFrom("json/stations/search") {
                addQueryParameter("name", terms)
                addCountry()
            }
        }
    }

    /** Stations tagged with [tag] (a genre tile) in the country filter, most listened first. */
    fun searchGenre(tag: String) {
        _query.value = ""
        _genre.value = tag
        runSearch {
            stationsFrom("json/stations/search") {
                addQueryParameter("tag", tag)
                addCountry()
            }
        }
    }

    @Synchronized
    private fun runSearch(block: suspend () -> List<String>) {
        searchJob?.cancel()
        val generation = ++searchGeneration
        _searchState.value = SearchState.Loading
        searchJob = ioScope.launch {
            val result = try {
                SearchState.Done(withTimeout(REQUEST_TIMEOUT_MS) { block() })
            } catch (err: TimeoutCancellationException) {
                Logger.error(TAG, "search timed out", err)
                SearchState.Failed(err.message)
            } catch (err: kotlinx.coroutines.CancellationException) {
                throw err
            } catch (err: Throwable) {
                Logger.error(TAG, "search failed", err)
                SearchState.Failed(err.message)
            }
            synchronized(this@Stations) {
                if (generation == searchGeneration) _searchState.value = result
            }
        }
    }

    @Synchronized
    fun cancelSearch() {
        searchJob?.cancel()
        searchGeneration++
        _searchState.value = SearchState.Idle
    }

    fun clearSearch() {
        cancelSearch()
        _query.value = ""
        _genre.value = null
    }

    /**
     * Loads the top stations of the country filter (once, unless [force]). In automatic mode a
     * country with no stations falls back to worldwide.
     */
    fun loadTop(force: Boolean = false) {
        if (force) topJob?.cancel() else if (topJob?.isActive == true) return
        if (!force && _top.value.isNotEmpty()) return
        _topLoading.value = true
        topJob = ioScope.launch {
            try {
                val ids = withTimeout(REQUEST_TIMEOUT_MS) {
                    val automatic = core.settings.radioCountry.value == null
                    val country = effectiveCountry()
                    val found = country?.let {
                        stationsFrom("json/stations/search") { addQueryParameter("countrycode", it) }
                    }
                    when {
                        found == null -> stationsFrom("json/stations/search") {}
                        found.isEmpty() && automatic -> stationsFrom("json/stations/search") {}
                        else -> found
                    }
                }
                if (ids.isNotEmpty()) {
                    _top.value = ids
                    persist(TOP_FILE, ids)
                }
            } catch (err: kotlinx.coroutines.CancellationException) {
                if (err !is TimeoutCancellationException) throw err
                Logger.error(TAG, "top stations timed out", err)
            } catch (err: Throwable) {
                Logger.error(TAG, "could not load top stations", err)
            } finally {
                // A load replaced by a newer one (country changed) must not clear its spinner.
                if (topJob == coroutineContext[Job]) _topLoading.value = false
            }
        }
    }

    fun recordPlayed(songId: String) {
        if (!songId.startsWith(ID_PREFIX) || stations[songId] == null) return
        _recent.value = (listOf(songId) + _recent.value.filter { it != songId }).take(MAX_RECENT)
        persist(RECENT_FILE, _recent.value)
        // The directory asks clients to report each play ("click"); it ranks stations by it.
        stations[songId]?.let { station ->
            ioScope.launch {
                try {
                    get(path = "json/url/${station.uuid}") {}
                } catch (err: Throwable) {
                    Logger.warn(TAG, "click report failed for ${station.uuid}", err)
                }
            }
        }
    }

    // BigCar: remembers the queue's stations, so it can be restored after a restart.
    private var queueIds: List<String> = emptyList()

    fun keepQueue(songIds: List<String>) {
        val ids = songIds.filter { isStationId(it) }.distinct()
        if (ids == queueIds) return
        queueIds = ids
        persist(QUEUE_FILE, ids)
    }

    fun clearRecent() {
        _recent.value = emptyList()
        persist(RECENT_FILE, emptyList())
    }

    fun toggleFavorite(songId: String) {
        if (stations[songId] == null) return
        val current = _favorites.value
        _favorites.value = if (songId in current) current - songId else listOf(songId) + current
        persist(FAVORITES_FILE, _favorites.value)
    }

    private suspend fun stationsFrom(
        path: String,
        params: HttpUrl.Builder.() -> Unit,
    ): List<String> {
        val body = get(path) {
            params()
            addQueryParameter("hidebroken", "true")
            addQueryParameter("order", "clickcount")
            addQueryParameter("reverse", "true")
            addQueryParameter("limit", RESULT_LIMIT.toString())
        }
        return json.decodeFromString<List<Station>>(body)
            .filter { it.streamUrl.startsWith("http") }
            .distinctBy { it.uuid }
            .map { register(it) }
    }

    // GET against the current mirror; on failure, the next mirror (each one once).
    private suspend fun get(path: String, params: HttpUrl.Builder.() -> Unit): String {
        val mirrors = mirrors()
        var lastError: Throwable? = null
        repeat(mirrors.size) { attempt ->
            val index = (server + attempt) % mirrors.size
            val url = "https://${mirrors[index]}/$path".toHttpUrl().newBuilder().apply(params).build()
            try {
                val body = runInterruptible { fetch(url.toString()) }
                server = index
                return body
            } catch (err: IOException) {
                Logger.warn(TAG, "mirror ${mirrors[index]} failed", err)
                lastError = err
            }
        }
        throw lastError ?: IOException("no radio-browser mirror")
    }

    private suspend fun mirrors(): List<String> {
        if (servers.isNotEmpty()) return servers
        servers = try {
            val body = runInterruptible { fetch(SERVERS_URL) }
            json.decodeFromString<List<Mirror>>(body).map { it.name }.distinct().shuffled()
        } catch (err: Throwable) {
            Logger.warn(TAG, "mirror list failed, using defaults", err)
            emptyList()
        }.ifEmpty { FALLBACK_SERVERS }
        return servers
    }

    @Serializable
    private data class Mirror(val name: String)

    private fun fetch(url: String): String {
        val request = Request.Builder().url(url).header("User-Agent", USER_AGENT).build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code} for $url")
            return response.body?.string() ?: throw IOException("empty body for $url")
        }
    }

    private fun register(station: Station): String {
        val id = ID_PREFIX + station.uuid
        stations[id] = station
        songs[id] = songOf(station)
        return id
    }

    private fun songOf(station: Station) = Song(
        id = ID_PREFIX + station.uuid,
        title = station.name.trim(),
        album = null,
        artists = subtitleOf(station)?.let { setOf(it) } ?: emptySet(),
        composers = emptySet(),
        albumArtists = emptySet(),
        genres = emptySet(),
        trackNumber = null,
        trackTotal = null,
        discNumber = null,
        discTotal = null,
        date = null,
        year = null,
        duration = 0L,
        bitrate = station.bitrate.takeIf { it > 0 }?.let { it * 1000L }, // directory gives kbps
        samplingRate = null,
        channels = null,
        encoder = null,
        dateModified = 0L,
        size = 0L,
        coverFile = null,
        uri = Uri.parse("$SCHEME://${station.uuid}"),
        path = "$PATH_PREFIX${station.uuid}",
    )

    // "Salsa, Bachata · DO" — the first tags plus the country code.
    private fun subtitleOf(station: Station): String? {
        val tags = station.tags.split(',')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(MAX_SUBTITLE_TAGS)
            .joinToString(", ") { tag -> tag.replaceFirstChar { it.titlecase(Locale.getDefault()) } }
        return listOf(tags, station.countryCode.uppercase())
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
            .ifEmpty { null }
    }

    // The network country (SIM / cell), else the language region, else none (worldwide top).
    private fun countryCode(): String? {
        val telephony = core.applicationContext
            .getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        val network = try {
            telephony?.networkCountryIso
        } catch (_: Throwable) {
            null
        }
        return listOf(network, telephony?.simCountryIso, Locale.getDefault().country)
            .firstOrNull { !it.isNullOrBlank() && it.length == 2 }
            ?.uppercase()
    }

    private fun load(name: String): List<String> = try {
        val file = File(core.applicationContext.filesDir, name)
        if (!file.exists()) emptyList() else {
            json.decodeFromString<List<Station>>(file.readText()).map { register(it) }
        }
    } catch (err: Exception) {
        Logger.error(TAG, "could not load $name", err)
        emptyList()
    }

    private fun persist(name: String, ids: List<String>) {
        val list = ids.mapNotNull { stations[it] }
        ioScope.launch {
            try {
                synchronized(fileLock) {
                    File(core.applicationContext.filesDir, name).writeText(json.encodeToString(list))
                }
            } catch (err: Exception) {
                Logger.error(TAG, "could not save $name", err)
            }
        }
    }

    companion object {
        private const val TAG = "Stations"
        const val SCHEME = "caramp-radio"
        const val ID_PREFIX = "st:"
        private const val PATH_PREFIX = "radio/"
        private const val SERVERS_URL = "https://all.api.radio-browser.info/json/servers"
        private val FALLBACK_SERVERS = listOf(
            "de1.api.radio-browser.info",
            "de2.api.radio-browser.info",
            "fi1.api.radio-browser.info",
        )
        private const val USER_AGENT = "CarAmp/1.0"
        private const val RESULT_LIMIT = 100
        private const val MAX_RECENT = 50
        private const val MAX_SUBTITLE_TAGS = 2
        private const val REQUEST_TIMEOUT_MS = 30_000L
        private const val RECENT_FILE = "radio_recent.json"
        private const val QUEUE_FILE = "radio_queue.json"
        private const val FAVORITES_FILE = "radio_favorites.json"
        private const val TOP_FILE = "radio_top.json"
        private const val COUNTRIES_FILE = "radio_countries.json"

        /** Stored country filter meaning "no country filter". */
        const val WORLDWIDE = "*"

        /**
         * Genre tiles shown in the Explore tab (Radio Browser tag names; "baladas" and "hiphop"
         * have more stations than "ballads" / "hip hop"). Labels and icons live in the UI.
         */
        val GENRES = listOf(
            "salsa", "bachata", "merengue", "reggaeton", "cumbia", "tropical", "baladas", "pop",
            "rock", "hiphop", "electronic", "jazz", "classical", "oldies", "christian", "news",
        )

        /** The country's flag emoji from its ISO code ("DO" -> regional indicators D + O). */
        fun flagOf(code: String): String {
            if (code.length != 2 || !code.all { it.isLetter() }) return ""
            val base = 0x1F1E6 - 'A'.code
            return code.uppercase().map { String(Character.toChars(base + it.code)) }.joinToString("")
        }

        /** The country's name in [languageTag] ("es" -> "República Dominicana"). */
        fun countryName(code: String, languageTag: String?): String {
            val language = languageTag?.let { Locale.forLanguageTag(it) } ?: Locale.getDefault()
            return Locale("", code).getDisplayCountry(language).ifBlank { code }
        }

        fun isStation(uri: Uri) = uri.scheme == SCHEME
        fun isStation(song: Song) = song.id.startsWith(ID_PREFIX)
        fun isStationId(songId: String) = songId.startsWith(ID_PREFIX)
    }
}
