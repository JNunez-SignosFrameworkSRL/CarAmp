package com.junior0310.caramp.services.radio

import android.content.Context
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.stations.Stations
import com.junior0310.caramp.services.youtube.ChunkedDataSource
import com.junior0310.caramp.services.youtube.YouTube
import com.junior0310.caramp.services.youtube.NewPipeSource
import com.junior0310.caramp.services.soundcloud.SoundCloud
import androidx.media3.exoplayer.hls.HlsMediaSource
import com.junior0310.caramp.utils.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/**
 * BigCar: the low-level player behind a [RadioPlayer]. Local files use [MediaPlayerEngine] (the
 * original MediaPlayer path, unchanged); YouTube and SoundCloud use [NewPipeEngine], because YouTube only serves
 * separate video and audio streams and MediaPlayer can't play two streams in sync; internet radio
 * uses [StreamEngine] (live streams, ICY titles, reconnects).
 *
 * Listeners are invoked on the main thread. Methods may be called from any thread.
 */
interface RadioEngine {
    var onPrepared: (() -> Unit)?
    var onCompletion: (() -> Unit)?
    var onError: ((Int, Int) -> Unit)?
    var onVideoSizeChanged: ((Int, Int) -> Unit)?

    val audioSessionId: Int
    val isPlaying: Boolean

    /** BigCar: false while playing but waiting for data (streams): nothing sounds. Cheap to read. */
    val isSounding: Boolean get() = true
    val currentPosition: Int
    val duration: Int

    /** BigCar: how far a streamed song is buffered (ms), or -1 when it does not apply (local, live). */
    val bufferedPosition: Int get() = -1
    val videoWidth: Int
    val videoHeight: Int

    fun prepareAsync()
    fun start()
    fun pause()
    fun seekTo(ms: Int)
    fun setVolume(volume: Float)
    fun setSurface(surface: Surface?)

    /** Throws if the change is not supported. */
    fun setSpeed(speed: Float)

    /** Throws if the change is not supported. */
    fun setPitch(pitch: Float)
    fun stop()
    fun release()

    companion object {
        fun create(core: Core, uri: Uri, fallbackDurationMs: Long): RadioEngine = when {
            YouTube.isYouTube(uri) ->
                NewPipeEngine(core, core.youtube, YouTube.videoIdOf(uri), fallbackDurationMs)
            // BigCar: SoundCloud plays through the same engine (audio only).
            SoundCloud.isSoundCloud(uri) ->
                NewPipeEngine(core, core.soundcloud, SoundCloud.keyOf(uri), fallbackDurationMs)
            // BigCar: internet radio stations (live streams).
            Stations.isStation(uri) -> StreamEngine(core, Stations.ID_PREFIX + uri.host)
            else -> MediaPlayerEngine(core.applicationContext, uri)
        }
    }
}

class MediaPlayerEngine(context: Context, uri: Uri) : RadioEngine {
    private val mp = MediaPlayer()

    override var onPrepared: (() -> Unit)? = null
    override var onCompletion: (() -> Unit)? = null
    override var onError: ((Int, Int) -> Unit)? = null
    override var onVideoSizeChanged: ((Int, Int) -> Unit)? = null

    init {
        mp.setOnPreparedListener {
            mp.playbackParams.setAudioFallbackMode(PlaybackParams.AUDIO_FALLBACK_MODE_DEFAULT)
            onPrepared?.invoke()
        }
        mp.setOnCompletionListener { onCompletion?.invoke() }
        mp.setOnErrorListener { _, what, extra ->
            onError?.invoke(what, extra)
            true
        }
        mp.setOnVideoSizeChangedListener { _, w, h -> onVideoSizeChanged?.invoke(w, h) }
        mp.setDataSource(context, uri)
    }

    override val audioSessionId get() = mp.audioSessionId
    override val isPlaying get() = mp.isPlaying
    override val currentPosition get() = mp.currentPosition
    override val duration get() = mp.duration
    override val videoWidth get() = mp.videoWidth
    override val videoHeight get() = mp.videoHeight

    override fun prepareAsync() = mp.prepareAsync()
    override fun start() = mp.start()
    override fun pause() = mp.pause()
    override fun seekTo(ms: Int) = mp.seekTo(ms)
    override fun setVolume(volume: Float) = mp.setVolume(volume, volume)
    override fun setSurface(surface: Surface?) = mp.setSurface(surface)

    override fun setSpeed(speed: Float) {
        mp.playbackParams = mp.playbackParams.setSpeed(speed)
    }

    override fun setPitch(pitch: Float) {
        mp.playbackParams = mp.playbackParams.setPitch(pitch)
    }

    override fun stop() = mp.stop()
    override fun release() = mp.release()
}

/**
 * BigCar: plays a YouTube video by merging its video-only and audio-only streams with ExoPlayer,
 * or a SoundCloud track (one audio stream, progressive or HLS).
 *
 * ExoPlayer may only be touched from its own (main) looper, while RadioPlayer is driven from timer
 * and coroutine threads. So every command is posted to the main thread, and the getters return
 * values cached there (refreshed every 100 ms). The audio session id is generated up front so the
 * spectrum visualizer and bass boost can attach before playback starts, exactly as with MediaPlayer.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class NewPipeEngine(
    private val core: Core,
    // BigCar: YouTube or SoundCloud (was YouTube only); videoId is the source's key.
    private val source: NewPipeSource,
    private val videoId: String,
    private val fallbackDurationMs: Long,
) : RadioEngine {
    private val main = Handler(Looper.getMainLooper())
    private var exo: ExoPlayer? = null

    @Volatile
    private var released = false

    @Volatile
    private var preparedFired = false

    @Volatile
    private var wantsPlay = false

    @Volatile
    private var ended = false

    @Volatile
    private var position = 0

    // BigCar: the player's buffered position (ms), cached like [position]; shown on the seek bar.
    @Volatile
    private var buffered = -1

    @Volatile
    private var durationMs = fallbackDurationMs.toInt()

    @Volatile
    private var width = 0

    @Volatile
    private var height = 0

    @Volatile
    private var volume = 1f

    @Volatile
    private var surface: Surface? = null

    @Volatile
    private var parameters = PlaybackParameters.DEFAULT

    // BigCar: a network error mid-song (typically YouTube answering 403 to one range of a stream
    // that worked seconds before) re-resolves the streams and resumes at the same position, up to
    // MAX_RECOVERIES times per song, instead of failing the song (which also emptied a 1-song queue).
    @Volatile
    private var recoveries = 0

    // BigCar: with the video off (Settings.showVideo) only the audio stream is downloaded, to save
    // mobile data. Turning it off mid-song disables the video track (ExoPlayer stops loading that
    // stream, the audio goes on uninterrupted); turning it on reloads the song with the video
    // stream at the same position when it was started audio-only (a short rebuffer).
    @Volatile
    private var hasVideoSource = false

    // BigCar: whether the resolved streams have a video at all (never for SoundCloud), so turning
    // the video on doesn't reload an audio-only song for nothing.
    @Volatile
    private var videoAvailable = false
    private var videoSettingJob: Job? = null

    override var onPrepared: (() -> Unit)? = null
    override var onCompletion: (() -> Unit)? = null
    override var onError: ((Int, Int) -> Unit)? = null
    override var onVideoSizeChanged: ((Int, Int) -> Unit)? = null

    override val audioSessionId: Int =
        (core.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
            .generateAudioSessionId()

    // Same meaning as MediaPlayer.isPlaying: started and not paused, even while buffering.
    override val isPlaying get() = wantsPlay && !ended

    @Volatile
    override var isSounding = false
        private set
    override val currentPosition get() = position
    override val bufferedPosition get() = buffered
    override val duration get() = durationMs
    override val videoWidth get() = width
    override val videoHeight get() = height

    private val poller = object : Runnable {
        override fun run() {
            refresh()
            if (!released) main.postDelayed(this, POLL_MS)
        }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            isSounding = isPlaying
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            refresh()
            when (playbackState) {
                Player.STATE_READY -> if (!preparedFired) {
                    preparedFired = true
                    onPrepared?.invoke()
                }

                Player.STATE_ENDED -> if (!ended) {
                    ended = true
                    onCompletion?.invoke()
                }

                else -> {}
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            val w = (videoSize.width * videoSize.pixelWidthHeightRatio).toInt()
            width = w
            height = videoSize.height
            onVideoSizeChanged?.invoke(w, videoSize.height)
        }

        override fun onPlayerError(error: PlaybackException) {
            Logger.error(TAG, "playback failed for $videoId (${error.errorCodeName})", error)
            // The stream URL may have expired or been rejected; resolve it again next time.
            // BigCar: a refused link (403) usually means the whole session went stale (only an app
            // restart used to fix it): reset it, and retry even a song that never started.
            val refused = isRefused(error)
            if (refused) source.resetSession() else source.invalidate(videoId)
            if ((preparedFired || refused) && isNetworkError(error) && recoveries < MAX_RECOVERIES) {
                recoveries++
                Logger.warn(TAG, "recovering $videoId at ${position} ms (attempt $recoveries)")
                load(resumeAtMs = if (preparedFired) position.toLong() else null)
                return
            }
            onError?.invoke(ERROR_WHAT, error.errorCode)
        }
    }

    init {
        onMain {
            val player = ExoPlayer.Builder(core.applicationContext)
                .setLooper(Looper.getMainLooper())
                // BigCar: buffer far ahead (15 min: in practice the whole song for audio) so signal
                // drops (tunnels, dead zones) do not stall playback in the car. The byte cap keeps a
                // 1080p video from using too much memory (it then buffers a few minutes).
                .setLoadControl(
                    DefaultLoadControl.Builder()
                        .setBufferDurationsMs(
                            MIN_BUFFER_MS,
                            MAX_BUFFER_MS,
                            DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_MS,
                            DefaultLoadControl.DEFAULT_BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS,
                        )
                        .setTargetBufferBytes(TARGET_BUFFER_BYTES)
                        .setPrioritizeTimeOverSizeThresholds(false)
                        .build()
                )
                .build()
            // Radio handles audio focus itself, like it does for MediaPlayer.
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                false,
            )
            player.audioSessionId = audioSessionId
            player.playWhenReady = false
            player.volume = volume
            player.addListener(listener)
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !core.settings.showVideo.value)
                .build()
            exo = player
            main.postDelayed(poller, POLL_MS)
        }
        videoSettingJob = core.groove.coroutineScope.launch {
            core.settings.showVideo.flow.drop(1).collect { on -> onMain { applyShowVideo(on) } }
        }
    }

    private fun applyShowVideo(on: Boolean) {
        val player = exo ?: return
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, !on)
            .build()
        if (on && videoAvailable && !hasVideoSource && preparedFired && !ended) {
            Logger.warn(TAG, "video turned on: reloading $videoId with the video stream")
            load(resumeAtMs = player.currentPosition.coerceAtLeast(0))
        }
    }

    private fun refresh() {
        val player = exo ?: return
        position = player.currentPosition.toInt().coerceAtLeast(0)
        buffered = player.bufferedPosition.toInt().coerceAtLeast(0)
        val d = player.duration
        if (d != C.TIME_UNSET && d > 0) durationMs = d.toInt()
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (!released) block()
        } else {
            main.post { if (!released) block() }
        }
    }

    override fun prepareAsync() = load(resumeAtMs = null)

    /**
     * BigCar: the same stream as [refused] (one of [streams]) with a newly resolved link, or null
     * when the new resolve picked another format (the byte offsets would not match). Blocking.
     */
    private fun freshLink(streams: NewPipeSource.Streams, refused: Uri): Uri? {
        val wasVideo = refused.toString() == streams.videoUrl
        if (!wasVideo && refused.toString() != streams.audioUrl) return null
        source.resetSession()
        val fresh = source.resolve(videoId)
        val link = Uri.parse((if (wasVideo) fresh.videoUrl else fresh.audioUrl) ?: return null)
        val same = listOf("itag", "clen").all { link.getQueryParameter(it) == refused.getQueryParameter(it) }
        if (!same) {
            Logger.warn(TAG, "fresh link for $videoId is another format; not swapped")
            return null
        }
        return link
    }

    private fun isRefused(error: PlaybackException): Boolean =
        generateSequence<Throwable>(error) { it.cause }.take(8)
            .any { it is HttpDataSource.InvalidResponseCodeException && it.responseCode == 403 }

    private fun isNetworkError(error: PlaybackException) =
        error.errorCode in PlaybackException.ERROR_CODE_IO_UNSPECIFIED until
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED

    // Resolves the streams and hands them to ExoPlayer. resumeAtMs is set when recovering from an
    // error: the player then seeks back there and keeps the play/pause state the user had.
    private fun load(resumeAtMs: Long?) {
        core.groove.coroutineScope.launch(Dispatchers.IO) {
            val streams = try {
                source.resolve(videoId)
            } catch (err: Throwable) { // BigCar: also Errors (missing JDK method on old Android)
                Logger.error(TAG, "could not resolve streams for $videoId", err)
                onMain { onError?.invoke(ERROR_WHAT, ERROR_RESOLVE) }
                return@launch
            }
            onMain {
                val player = exo ?: return@onMain
                val dataSource = DefaultHttpDataSource.Factory()
                    .setUserAgent(NewPipeSource.USER_AGENT)
                    .setAllowCrossProtocolRedirects(true)
                    .setConnectTimeoutMs(15_000)
                    .setReadTimeoutMs(30_000)
                // BigCar: fetch in 1 MB ranges; one long download is throttled by YouTube. A range
                // refused mid-song (new IP after the connection came back) gets a fresh link of the
                // same stream, so buffering resumes instead of waiting for the buffer to run out.
                val refresher = ChunkedDataSource.LinkRefresher { refused -> freshLink(streams, refused) }
                val factory = ProgressiveMediaSource.Factory(
                    ChunkedDataSource.Factory(dataSource, refresher = refresher)
                )
                // BigCar: SoundCloud mostly serves HLS playlists (no ranges to chunk).
                val audio = if (streams.hls) {
                    HlsMediaSource.Factory(dataSource).createMediaSource(MediaItem.fromUri(streams.audioUrl))
                } else {
                    factory.createMediaSource(MediaItem.fromUri(streams.audioUrl))
                }
                videoAvailable = streams.videoUrl != null
                // BigCar: no video stream at all while the video is off (see hasVideoSource).
                val videoUrl = streams.videoUrl?.takeIf { core.settings.showVideo.value }
                hasVideoSource = videoUrl != null
                val source = videoUrl?.let {
                    MergingMediaSource(true, factory.createMediaSource(MediaItem.fromUri(it)), audio)
                } ?: audio
                player.setMediaSource(source)
                surface?.let { player.setVideoSurface(it) }
                player.playbackParameters = parameters
                if (resumeAtMs != null) {
                    player.seekTo(resumeAtMs)
                    player.playWhenReady = wantsPlay
                }
                player.prepare()
            }
        }
    }

    override fun start() {
        wantsPlay = true
        onMain { exo?.play() }
    }

    override fun pause() {
        wantsPlay = false
        onMain { exo?.pause() }
    }

    override fun seekTo(ms: Int) {
        position = ms
        ended = false
        onMain { exo?.seekTo(ms.toLong()) }
    }

    override fun setVolume(volume: Float) {
        this.volume = volume
        onMain { exo?.volume = volume }
    }

    override fun setSurface(surface: Surface?) {
        this.surface = surface
        onMain { exo?.setVideoSurface(surface) }
    }

    override fun setSpeed(speed: Float) {
        parameters = PlaybackParameters(speed, parameters.pitch)
        val p = parameters
        onMain { exo?.playbackParameters = p }
    }

    override fun setPitch(pitch: Float) {
        parameters = PlaybackParameters(parameters.speed, pitch)
        val p = parameters
        onMain { exo?.playbackParameters = p }
    }

    override fun stop() {
        wantsPlay = false
        onMain { exo?.stop() }
    }

    override fun release() {
        // Mark first so queued commands are skipped, then release on the main thread. (Not via
        // onMain: that skips blocks once released is set.)
        released = true
        videoSettingJob?.cancel()
        val doRelease = {
            main.removeCallbacks(poller)
            exo?.removeListener(listener)
            exo?.release()
            exo = null
        }
        if (Looper.myLooper() == Looper.getMainLooper()) doRelease() else main.post(doRelease)
    }

    companion object {
        private const val TAG = "NewPipeEngine"
        private const val POLL_MS = 100L
        private const val MIN_BUFFER_MS = 900_000
        private const val MAX_BUFFER_MS = 900_000
        private const val TARGET_BUFFER_BYTES = 64 * 1024 * 1024
        private const val ERROR_WHAT = 1
        private const val ERROR_RESOLVE = -1
        private const val MAX_RECOVERIES = 2
    }
}

/**
 * BigCar: plays an internet radio station (a live stream: MP3 / AAC / Ogg, or HLS when the
 * directory says so) with ExoPlayer, which also reads the ICY "StreamTitle" the station sends and
 * reports it as what is playing now ([Stations.setNowPlaying]).
 *
 * Live streams have no length (duration 0, so crossfade / silence trim never trigger) and never
 * "end": when the connection drops (tunnel, dead zone) or the server closes the stream, it
 * reconnects with a growing delay, up to [MAX_RECONNECTS] times in a row without getting back to
 * playing; only then does it fail like any song. Same main-thread rules as [NewPipeEngine].
 */
@androidx.annotation.OptIn(UnstableApi::class)
class StreamEngine(
    private val core: Core,
    private val songId: String,
) : RadioEngine {
    private val main = Handler(Looper.getMainLooper())
    private var exo: ExoPlayer? = null

    @Volatile
    private var released = false

    @Volatile
    private var preparedFired = false

    @Volatile
    private var wantsPlay = false

    @Volatile
    private var position = 0

    @Volatile
    private var volume = 1f

    @Volatile
    private var parameters = PlaybackParameters.DEFAULT

    // Consecutive reconnects without reaching READY again; reset once the stream plays.
    @Volatile
    private var reconnects = 0

    // BigCar: url_resolved can carry a short-lived token (e.g. zeno.fm -> surfernetwork, ~60 s),
    // so a saved station may fail on it; the raw url redirects to a fresh one. The raw url can
    // also be a .pls/.m3u playlist ExoPlayer can't open, so resolved goes first and the raw url
    // is the fallback. Each retry moves to the next candidate.
    private var urlIndex = 0
    private var fallbackTried = false

    override var onPrepared: (() -> Unit)? = null
    override var onCompletion: (() -> Unit)? = null
    override var onError: ((Int, Int) -> Unit)? = null
    override var onVideoSizeChanged: ((Int, Int) -> Unit)? = null

    override val audioSessionId: Int =
        (core.applicationContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager)
            .generateAudioSessionId()

    override val isPlaying get() = wantsPlay

    @Volatile
    override var isSounding = false
        private set
    override val currentPosition get() = position
    override val duration get() = 0
    override val videoWidth get() = 0
    override val videoHeight get() = 0

    private val poller = object : Runnable {
        override fun run() {
            exo?.let { position = it.currentPosition.toInt().coerceAtLeast(0) }
            if (!released) main.postDelayed(this, POLL_MS)
        }
    }

    private val listener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            isSounding = isPlaying
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            when (playbackState) {
                Player.STATE_READY -> {
                    reconnects = 0
                    if (!preparedFired) {
                        preparedFired = true
                        onPrepared?.invoke()
                    }
                }

                // A live stream ending means the server closed it: reconnect.
                Player.STATE_ENDED -> reconnectOrFail(null)
                else -> {}
            }
        }

        override fun onMetadata(metadata: androidx.media3.common.Metadata) {
            for (i in 0 until metadata.length()) {
                val entry = metadata.get(i)
                if (entry is androidx.media3.extractor.metadata.icy.IcyInfo) {
                    core.stations.setNowPlaying(songId, entry.title)
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            Logger.error(TAG, "stream failed for $songId (${error.errorCodeName})", error)
            reconnectOrFail(error)
        }
    }

    init {
        onMain {
            val player = ExoPlayer.Builder(core.applicationContext)
                .setLooper(Looper.getMainLooper())
                .build()
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                false,
            )
            player.audioSessionId = audioSessionId
            player.playWhenReady = false
            player.volume = volume
            player.addListener(listener)
            exo = player
            main.postDelayed(poller, POLL_MS)
        }
    }

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            if (!released) block()
        } else {
            main.post { if (!released) block() }
        }
    }

    // Before the first READY a failure is final (dead station); after it, reconnect.
    private fun reconnectOrFail(error: PlaybackException?) {
        if (!preparedFired && !fallbackTried && streamUrls().size > 1) {
            fallbackTried = true
            urlIndex++
            Logger.warn(TAG, "retrying $songId with its fallback url")
            main.post { if (!released) load() }
            return
        }
        if (!preparedFired || reconnects >= MAX_RECONNECTS) {
            core.stations.setNowPlaying(songId, null)
            if (preparedFired && error == null) {
                onCompletion?.invoke()
            } else {
                onError?.invoke(ERROR_WHAT, error?.errorCode ?: ERROR_ENDED)
            }
            return
        }
        reconnects++
        urlIndex++
        val delayMs = RECONNECT_DELAY_MS * reconnects
        Logger.warn(TAG, "reconnecting $songId in $delayMs ms (attempt $reconnects)")
        main.postDelayed({ if (!released) load() }, delayMs)
    }

    override fun prepareAsync() = load()

    private fun streamUrls(): List<String> {
        val station = core.stations.getStation(songId) ?: return emptyList()
        return listOf(station.url, station.rawUrl).filter { it.startsWith("http") }.distinct()
    }

    private fun load() {
        val station = core.stations.getStation(songId)
        if (station == null) {
            onMain { onError?.invoke(ERROR_WHAT, ERROR_UNKNOWN_STATION) }
            return
        }
        val urls = streamUrls()
        if (urls.isEmpty()) {
            onMain { onError?.invoke(ERROR_WHAT, ERROR_UNKNOWN_STATION) }
            return
        }
        val url = urls[urlIndex % urls.size]
        onMain {
            val player = exo ?: return@onMain
            val dataSource = DefaultHttpDataSource.Factory()
                .setUserAgent(STREAM_USER_AGENT)
                // Many stations redirect http <-> https or to a load-balanced host.
                .setAllowCrossProtocolRedirects(true)
                .setConnectTimeoutMs(15_000)
                .setReadTimeoutMs(30_000)
            val item = MediaItem.Builder()
                .setUri(url)
                .apply { if (station.hls == 1 && url == station.url) setMimeType(androidx.media3.common.MimeTypes.APPLICATION_M3U8) }
                .build()
            val source = androidx.media3.exoplayer.source.DefaultMediaSourceFactory(dataSource)
                .createMediaSource(item)
            player.setMediaSource(source)
            player.playbackParameters = parameters
            player.playWhenReady = wantsPlay
            player.prepare()
        }
    }

    override fun start() {
        wantsPlay = true
        onMain { exo?.play() }
    }

    override fun pause() {
        wantsPlay = false
        onMain { exo?.pause() }
    }

    // Live: nothing to seek to.
    override fun seekTo(ms: Int) {}

    override fun setVolume(volume: Float) {
        this.volume = volume
        onMain { exo?.volume = volume }
    }

    override fun setSurface(surface: Surface?) {}

    override fun setSpeed(speed: Float) {
        parameters = PlaybackParameters(speed, parameters.pitch)
        val p = parameters
        onMain { exo?.playbackParameters = p }
    }

    override fun setPitch(pitch: Float) {
        parameters = PlaybackParameters(parameters.speed, pitch)
        val p = parameters
        onMain { exo?.playbackParameters = p }
    }

    override fun stop() {
        wantsPlay = false
        onMain { exo?.stop() }
    }

    override fun release() {
        released = true
        core.stations.setNowPlaying(songId, null)
        val doRelease = {
            main.removeCallbacksAndMessages(null)
            exo?.removeListener(listener)
            exo?.release()
            exo = null
        }
        if (Looper.myLooper() == Looper.getMainLooper()) doRelease() else main.post(doRelease)
    }

    companion object {
        private const val TAG = "StreamEngine"
        private const val POLL_MS = 250L
        private const val ERROR_WHAT = 1
        private const val ERROR_ENDED = -2
        private const val ERROR_UNKNOWN_STATION = -3
        private const val MAX_RECONNECTS = 5
        private const val RECONNECT_DELAY_MS = 2_000L
        private const val STREAM_USER_AGENT = "CarAmp/1.0"
    }
}
