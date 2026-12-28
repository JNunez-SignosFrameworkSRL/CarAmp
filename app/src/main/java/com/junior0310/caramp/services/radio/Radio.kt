package com.junior0310.caramp.services.radio

import kotlinx.coroutines.delay
import kotlinx.coroutines.Job
import androidx.lifecycle.viewModelScope
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.remote.RemoteCommand
import com.junior0310.caramp.services.remote.remoteItemOf
import com.junior0310.caramp.services.stations.Stations
import com.junior0310.caramp.services.youtube.YouTube
import com.junior0310.caramp.utils.Eventer
import com.junior0310.caramp.utils.Logger
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.time.Instant
import java.util.Date
import java.util.Timer

class Radio(private val core: Core) : Core.Hooks {
    sealed class Events {
        sealed class Player : Events() {
            object Staged : Player()
            object Started : Player()
            object Stopped : Player()
            object Paused : Player()
            object Resumed : Player()
            object Seeked : Player()
            object Ended : Player()
        }

        sealed class Queue : Events() {
            object Modified : Queue()
            object IndexChanged : Queue()
            object Cleared : Queue()
        }

        sealed class QueueOption : Events() {
            object LoopModeChanged : QueueOption()
            object ShuffleModeChanged : QueueOption()
            object SleepTimerChanged : QueueOption()
            object SpeedChanged : QueueOption()
            object PitchChanged : QueueOption()
            object PauseOnCurrentSongEndChanged : QueueOption()
        }
    }

    data class SleepTimer(
        val duration: Long,
        val endsAt: Long,
        val timer: Timer,
        var quitOnEnd: Boolean,
    )

    val onUpdate = Eventer<Events>()
    val queue = RadioQueue(core)
    val shorty = RadioShorty(core)
    val session = RadioSession(core)
    var observatory = RadioObservatory(core)

    private val focus = RadioFocus(core)
    private val nativeReceiver = RadioNativeReceiver(core)
    private var player: RadioPlayer? = null
    private var nextPlayer: RadioPlayer? = null
    // BigCar: crossfade state.
    private var crossfading = false

    // BigCar: nothing was sounding before the next start (paused, stopped or just opened): it fades in.
    private var silent = true

    // BigCar: fading out after a pause; it already counts as paused.
    @Volatile
    private var pausing = false
    private var afterPause: (() -> Unit)? = null
    private val fadeMs get() = (core.settings.fadePlaybackDuration.value * 1000).toInt()

    // BigCar: silence-trim bounds for the CURRENT song (null = unknown / no trim yet).
    private var currentBounds: SilenceScanner.Bounds? = null
    private val skipSilence get() = core.settings.skipSilence.value

    // BigCar: while this phone controls a TV box (RemoteClient controller mode) nothing plays here:
    // these read the box, and play / pause / seek / volume / jumps below go to it.
    private val remote get() = core.remoteClient
    private val casting get() = remote.isCasting
    val hasPlayer get() = if (casting) remote.boxLoaded else player?.usable == true
    val isPlaying get() = if (casting) remote.boxPlaying else !pausing && player?.isPlaying == true

    /** BigCar: false when playing but silent (stream waiting for data, app volume at 0). */
    val isSounding get() = !casting && player?.isSounding == true
    val currentPlaybackPosition get() = if (casting) remote.boxPosition() else player?.playbackPosition
    val currentSpeed get() = player?.speed ?: RadioPlayer.DEFAULT_SPEED
    val currentPitch get() = player?.pitch ?: RadioPlayer.DEFAULT_PITCH
    val audioSessionId get() = if (casting) null else player?.audioSessionId
    val onPlaybackPositionUpdate = Eventer<RadioPlayer.PlaybackPosition>()

    var persistedSpeed = RadioPlayer.DEFAULT_SPEED
    var persistedPitch = RadioPlayer.DEFAULT_PITCH
    var sleepTimer: SleepTimer? = null
    var pauseOnCurrentSongEnd = false

    init {
        nativeReceiver.start()
        onUpdate.subscribe(this::watchQueueUpdates)
    }

    fun ready() {
        attachGrooveListener()
        session.start()
        observatory.start()
    }

    fun destroy() {
        stop()
        observatory.destroy()
        session.destroy()
        nativeReceiver.destroy()
    }

    data class PlayOptions(
        val index: Int = 0,
        val autostart: Boolean = true,
        val startPosition: Long? = null,
    )

    fun play(options: PlayOptions) {
        if (core.cleared) return
        if (casting) {
            castPlay(options)
            return
        }
        stopCurrentSong()
        crossfading = false
        currentBounds = null
        _videoSize.value = 0 to 0
        val song = queue.getSongIdAt(options.index)?.let { core.groove.song.get(it) }
        if (song == null) {
            onSongFinish(SongFinishSource.Exception)
            return
        }
        // BigCar: use a cached silence scan if we have one; otherwise scan in the background so the
        // trailing-silence trim kicks in once it's ready (and it's cached for next time).
        currentBounds = SilenceScanner.cached(song.id)
        scanSilenceAsync(song.id, song.uri, song.duration) { bounds ->
            if (queue.currentSongId == song.id) currentBounds = bounds
        }
        try {
            queue.currentSongIndex = options.index
            player = nextPlayer?.takeIf {
                when {
                    it.id == song.id -> true
                    else -> {
                        it.destroy()
                        false
                    }
                }
            } ?: RadioPlayer(core, song.id, song.uri)
            nextPlayer = null
            player!!.setOnPreparedListener {
                // BigCar: skip leading silence when we already know where audio starts.
                val leadSkip = if (skipSilence) currentBounds?.startMs ?: 0L else 0L
                val startAt = maxOf(options.startPosition ?: 0L, leadSkip)
                if (startAt > 0L) {
                    seek(startAt)
                }
                setSpeed(persistedSpeed, true)
                setPitch(persistedPitch, true)
                // BigCar: attach the video surface so video files render their picture.
                player?.setVideoSurface(videoSurface)
                if (options.autostart) {
                    start()
                } else {
                    silent = true
                }
            }
            attachPlaybackListeners(player!!)
            player!!.prepare()
            prepareNextPlayer()
            onUpdate.dispatch(Events.Player.Staged)
        } catch (err: Exception) {
            Logger.warn(
                "Radio",
                "skipping song ${queue.currentSongId} (${queue.currentSongIndex})",
                err,
            )
            queue.remove(queue.currentSongIndex)
        }
    }

    private fun prepareNextPlayer() {
        // BigCar: controller mode: the TV box plays the next song; nothing is pre-opened here.
        if (casting) return
        // BigCar: prepare the next player when EITHER gapless OR crossfade is enabled. Crossfade
        // needs an already-prepared next player to overlap with; without this it never triggers and
        // the track ends into a silent gap while the next song loads from scratch.
        if (!core.settings.gaplessPlayback.value && !core.settings.crossfade.value) {
            return
        }
        val (nextSongIndex) = getNextSong(SongFinishSource.Finish)
        val song = queue.getSongIdAt(nextSongIndex)?.let { core.groove.song.get(it) } ?: return
        if (song.id == nextPlayer?.id) {
            return
        }
        // BigCar: never pre-open a radio station: it would stream (and use data) in the background
        // for nothing, since a live station has no end to cross into.
        if (com.junior0310.caramp.services.stations.Stations.isStation(song)) {
            nextPlayer?.destroy()
            nextPlayer = null
            return
        }
        // BigCar: pre-scan the next song's silence bounds so leading-silence trim is ready in time.
        scanSilenceAsync(song.id, song.uri, song.duration)
        try {
            nextPlayer?.destroy()
            nextPlayer = RadioPlayer(core, song.id, song.uri).also {
                it.prepare()
            }
        } catch (err: Exception) {
            Logger.warn(
                "Radio",
                "unable to prepare next player ${song.id} (${nextSongIndex})",
                err,
            )
        }
    }

    // BigCar: controller mode. The song at [options.index] plays on the TV box, never here; a local
    // file can't travel and is refused (the queue stays where it was).
    private fun castPlay(options: PlayOptions) {
        releaseLocalPlayer()
        val songId = queue.getSongIdAt(options.index) ?: return
        if (core.remoteItemOf(songId) == null) {
            remote.notifyLocalBlocked()
            return
        }
        queue.currentSongIndex = options.index
        // Restored at start without autostart: only point at it; play sends it.
        if (options.autostart) {
            val at = if (Stations.isStationId(songId)) 0L else options.startPosition ?: 0L
            remote.castQueue(options.index, at)
        }
        onUpdate.dispatch(Events.Player.Staged)
    }

    /** BigCar: drops the local player (and its video / spectrum) but keeps the queue. */
    fun releaseLocalPlayer() {
        stopCurrentSong()
        nextPlayer?.destroy()
        nextPlayer = null
        crossfading = false
        currentBounds = null
        _videoSize.value = 0 to 0
        focus.abandonFocus()
        silent = true
    }

    fun resume() {
        if (!casting) return start()
        when {
            remote.boxLoaded -> remote.castCommand(RemoteCommand.PLAY)
            !queue.isEmpty() -> play(PlayOptions(index = queue.currentSongIndex.coerceAtLeast(0)))
        }
    }

    private fun start() {
        player?.let {
            val hasFocus = focus.requestFocus()
            if (core.settings.requireAudioFocus.value && !hasFocus) {
                return
            }
            // BigCar: fade in only when nothing was sounding (not between songs), up to the user's app
            // volume. Play during the fade-out of a pause turns it around from where it is.
            val resuming = pausing
            pausing = false
            afterPause = null
            if (core.settings.fadePlayback.value && (silent || resuming)) {
                if (!resuming) it.setVolumeNow(RadioPlayer.MIN_VOLUME)
                it.changeVolumeOver(appVolume, fadeMs)
            } else {
                it.setVolumeNow(appVolume)
            }
            silent = false
            if (resuming && it.isPlaying) {
                onUpdate.dispatch(Events.Player.Resumed)
                return
            }
            // BigCar: read before start(), which sets hasPlayedOnce; checked after it, Started was
            // never dispatched (every start looked like a resume).
            val firstStart = !it.hasPlayedOnce
            it.start()
            onUpdate.dispatch(
                when {
                    firstStart -> Events.Player.Started
                    else -> Events.Player.Resumed
                }
            )
        }
    }

    fun pause() = pause {}

    // BigCar: no fade: another app took the sound (a call), it must not play over it.
    fun pauseForFocusLoss() = pause(fade = false) {}

    // BigCar: with the fade the song keeps sounding for a moment, but it counts as paused right away
    // (buttons, notification, spectrum); finishPause() stops it for real.
    private fun pause(
        fade: Boolean = core.settings.fadePlayback.value,
        onFinish: () -> Unit,
    ) {
        if (casting) {
            remote.castCommand(RemoteCommand.PAUSE)
            onFinish()
            return
        }
        player?.let {
            if (!it.isPlaying) {
                return@let
            }
            val previous = afterPause
            afterPause = {
                previous?.invoke()
                onFinish()
            }
            if (pausing && fade) return@let
            pausing = true
            if (!fade) {
                it.setVolumeNow(RadioPlayer.MIN_VOLUME)
                finishPause(it)
                return@let
            }
            onUpdate.dispatch(Events.Player.Paused)
            it.changeVolumeOver(RadioPlayer.MIN_VOLUME, fadeMs) { completed ->
                // On the main thread, like play / resume: whichever comes first wins.
                if (completed) core.viewModelScope.launch { finishPause(it) }
            }
        }
    }

    private fun finishPause(p: RadioPlayer) {
        if (player !== p || !pausing) return
        p.pause()
        pausing = false
        silent = true
        focus.abandonFocus()
        val then = afterPause
        afterPause = null
        then?.invoke()
        onUpdate.dispatch(Events.Player.Paused)
    }

    fun pauseInstant() {
        if (casting) {
            remote.castCommand(RemoteCommand.PAUSE)
            return
        }
        player?.let {
            it.setVolumeNow(RadioPlayer.MIN_VOLUME)
            it.pause()
            pausing = false
            afterPause = null
            silent = true
            onUpdate.dispatch(Events.Player.Paused)
        }
    }

    fun stop(ended: Boolean = true) {
        // BigCar: controller mode: a new queue is coming (playQueue stops first); the next play casts.
        if (casting) remote.forgetBoxLoaded()
        stopCurrentSong()
        if (ended) silent = true
        queue.reset()
        clearSleepTimer()
        persistedSpeed = RadioPlayer.DEFAULT_SPEED
        persistedPitch = RadioPlayer.DEFAULT_PITCH
        if (ended) onUpdate.dispatch(Events.Player.Ended)
    }

    fun jumpTo(index: Int) = play(PlayOptions(index = index))
    fun jumpToPrevious() = jumpTo(queue.currentSongIndex - 1)
    fun jumpToNext() = jumpTo(queue.currentSongIndex + 1)
    fun canJumpToPrevious() = queue.hasSongAt(queue.currentSongIndex - 1)
    fun canJumpToNext() = queue.hasSongAt(queue.currentSongIndex + 1)

    // BigCar: Poweramp-style category jump — play the previous/next FOLDER in the whole library
    // (works regardless of the current queue; wraps around at the ends).
    private fun currentSongFolder(): String? =
        queue.currentSongId?.let { core.groove.song.get(it)?.path?.substringBeforeLast('/') }

    private fun sortedLibraryFolders(): List<String> =
        core.groove.song.values()
            .map { it.path.substringBeforeLast('/') }
            .distinct()
            .sorted()

    private fun jumpToLibraryFolder(forward: Boolean) {
        val folders = sortedLibraryFolders()
        if (folders.isEmpty()) return
        val curIdx = folders.indexOf(currentSongFolder())
        val targetIdx = when {
            curIdx < 0 -> if (forward) 0 else folders.size - 1
            forward -> (curIdx + 1) % folders.size
            else -> (curIdx - 1 + folders.size) % folders.size
        }
        val target = folders[targetIdx]
        val songIds = core.groove.song.values()
            .filter { it.path.substringBeforeLast('/') == target }
            .sortedBy { it.path }
            .map { it.id }
        if (songIds.isNotEmpty()) {
            shorty.playQueue(songIds)
        }
    }

    // BigCar: folder jump follows the source that is playing, never forcing local music:
    // local song (or nothing) -> library folder; radio station -> previous / next genre
    // (Stations.jumpGenre); YouTube video / SoundCloud track -> nothing (no folders; the buttons dim).
    fun folderJumpSupported(songId: String? = queue.currentSongId) =
        songId == null || core.newPipeSourceOf(songId) == null

    private fun jumpToFolder(forward: Boolean) {
        val songId = queue.currentSongId
        when {
            !folderJumpSupported(songId) -> {}
            songId != null && Stations.isStationId(songId) -> core.stations.jumpGenre(songId, forward)
            else -> jumpToLibraryFolder(forward)
        }
    }

    private fun canJumpToFolder(): Boolean {
        val songId = queue.currentSongId
        return when {
            !folderJumpSupported(songId) -> false
            // BigCar: controller mode: library folders are local files; only radio genres travel.
            casting -> songId != null && Stations.isStationId(songId)
            songId != null && Stations.isStationId(songId) -> true
            else -> sortedLibraryFolders().size > 1
        }
    }

    fun canJumpToPreviousFolder() = canJumpToFolder()
    fun canJumpToNextFolder() = canJumpToFolder()
    fun jumpToPreviousFolder() = jumpToFolder(forward = false)
    fun jumpToNextFolder() = jumpToFolder(forward = true)

    fun seek(position: Long) {
        if (casting) {
            remote.castCommand(RemoteCommand.SEEK, position.toDouble())
            return
        }
        player?.let {
            it.seek(position.toInt())
            onUpdate.dispatch(Events.Player.Seeked)
        }
    }

    fun duck() {
        player?.let {
            it.changeVolumeOver(minOf(RadioPlayer.DUCK_VOLUME, appVolume), DUCK_FADE_MS)
        }
    }

    fun restoreVolume() {
        player?.let {
            it.changeVolumeOver(appVolume, DUCK_FADE_MS)
        }
    }

    // BigCar: app software volume (0..1). Persisted; used as the fade-in / focus-restore ceiling.
    val appVolume get() = core.settings.appVolume.value.coerceIn(0f, 1f)

    fun setAppVolume(to: Float) {
        val v = to.coerceIn(0f, 1f)
        // BigCar: controller mode: the volume bar sets the TV's volume, the phone's stays as it is.
        if (casting) {
            remote.castVolume(v)
            return
        }
        core.settings.appVolume.setValue(v)
        // Not while a pause fades out: it would bring the sound back.
        if (!pausing) player?.setVolumeCeiling(v)
    }

    // BigCar: bass boost strength (0..1000), persisted + applied to the current session.
    fun setBassBoost(strength: Int) {
        core.settings.bassBoost.setValue(strength.coerceIn(0, 1000))
        player?.applyBassBoost()
    }

    // BigCar: video visualization surface (re-applied to each new player) + reactive video size.
    private var videoSurface: android.view.Surface? = null
    private val _videoSize = MutableStateFlow(0 to 0)
    val videoSize = _videoSize.asStateFlow()
    val hasVideo get() = _videoSize.value.first > 0 && _videoSize.value.second > 0

    // BigCar: every surface still on screen, newest last. When the active one goes away the video
    // moves to the newest one left instead of to nowhere: the Now Playing cover and the fullscreen
    // video can come and go in either order (on the TV the cover's surface came up after the
    // fullscreen one, took the video, then left and cleared it: the fullscreen froze on one frame).
    private val liveVideoSurfaces = mutableListOf<android.view.Surface>()

    fun setVideoSurface(surface: android.view.Surface?) {
        if (surface != null) {
            liveVideoSurfaces.remove(surface)
            liveVideoSurfaces.add(surface)
        }
        videoSurface = surface
        player?.setVideoSurface(surface)
    }

    // Clear only if the given surface is still the active one — avoids a race when the video surface
    // is handed off between the now-playing view and the fullscreen view.
    fun clearVideoSurface(surface: android.view.Surface?) {
        liveVideoSurfaces.remove(surface)
        if (videoSurface === surface) {
            val next = liveVideoSurfaces.lastOrNull { it.isValid }
            videoSurface = next
            player?.setVideoSurface(next)
        }
    }

    // BigCar: kick off a background silence scan; [onDone] runs on completion (main-safe caller check).
    private fun scanSilenceAsync(
        songId: String,
        uri: android.net.Uri,
        durationMs: Long,
        onDone: (SilenceScanner.Bounds) -> Unit = {},
    ) {
        if (!skipSilence) return
        // BigCar: YouTube streams are remote; scanning would download and decode the whole file.
        if (com.junior0310.caramp.services.youtube.YouTube.isYouTube(uri)) return
        if (com.junior0310.caramp.services.soundcloud.SoundCloud.isSoundCloud(uri)) return
        // BigCar: radio stations are endless live streams: nothing to scan.
        if (com.junior0310.caramp.services.stations.Stations.isStation(uri)) return
        if (SilenceScanner.cached(songId) != null) {
            onDone(SilenceScanner.cached(songId)!!)
            return
        }
        core.groove.coroutineScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            val bounds = SilenceScanner.scan(core.applicationContext, songId, uri, durationMs)
            onDone(bounds)
        }
    }

    // BigCar: effective end of the current track — trims trailing silence when known + enabled.
    private fun effectiveEndMs(total: Long): Long {
        val end = currentBounds?.endMs ?: return total
        return if (skipSilence) end.coerceIn(0, total) else total
    }

    // BigCar: when playback reaches the last real audio (trailing silence begins), advance early.
    // Crossfade handles its own trailing trim via effectiveEndMs, so skip when crossfade is active.
    private fun maybeSkipTrailingSilence(pos: RadioPlayer.PlaybackPosition) {
        if (crossfading || pausing) return
        if (!skipSilence) return
        if (core.settings.crossfade.value) return
        if (queue.currentLoopMode == RadioQueue.LoopMode.Song) return
        if (player?.isPlaying != true) return
        val end = effectiveEndMs(pos.total)
        if (end >= pos.total) return
        if (pos.played >= end) {
            onSongFinish(SongFinishSource.Finish)
        }
    }

    // Common listeners for whichever RadioPlayer is currently the active one.
    private fun attachPlaybackListeners(p: RadioPlayer) {
        p.setOnPlaybackPositionListener {
            onPlaybackPositionUpdate.dispatch(it)
            maybeCrossfade(it)
            maybeSkipTrailingSilence(it)
        }
        p.setOnFinishListener {
            onSongFinish(SongFinishSource.Finish)
        }
        p.setOnErrorListener { what, extra ->
            Logger.warn(
                "Radio",
                "skipping song ${queue.currentSongId} (${queue.currentSongIndex}) due to $what + $extra"
            )
            when {
                // happens when change playback params fail, we skip it since its non-critical
                what == 1 && extra == -22 -> onSongFinish(SongFinishSource.Finish)
                else -> {
                    queue.remove(queue.currentSongIndex)
                    onSongFinish(SongFinishSource.Exception)
                }
            }
        }
        p.setOnVideoSizeChangedListener { w, h ->
            _videoSize.value = w to h
        }
    }

    // BigCar: when the current track nears its end, PROMOTE the already-prepared next player to be
    // the current one and overlap their volumes. The old player is detached (its natural end no
    // longer re-enters play()) and fades out, then self-destroys. This makes the hand-off seamless —
    // the blended next track just keeps playing instead of stopping and reloading from scratch.
    private fun maybeCrossfade(pos: RadioPlayer.PlaybackPosition) {
        if (crossfading || pausing) return
        if (!core.settings.crossfade.value) return
        if (queue.currentLoopMode == RadioQueue.LoopMode.Song) return
        val old = player ?: return
        if (!old.isPlaying) return
        val np = nextPlayer?.takeIf { it.usable } ?: return
        val durMs = core.settings.crossfadeDuration.value.coerceIn(1, 12) * 1000
        // Trim trailing silence: crossfade relative to where the real audio ends, not the file end.
        val end = effectiveEndMs(pos.total)
        val remaining = end - pos.played
        if (end <= durMs || remaining !in 1..durMs.toLong()) return

        val (nextIndex, autostart) = getNextSong(SongFinishSource.Finish)
        if (!autostart || !queue.hasSongAt(nextIndex)) return

        crossfading = true
        val target = appVolume

        // Detach the OLD player so it can't re-trigger the finish flow; fade it out then destroy.
        old.setOnFinishListener { }
        old.setOnPlaybackPositionListener { }
        old.setOnErrorListener { _, _ -> }
        // BigCar: hand the video surface over — two decoders can not render into the same surface
        // (ExoPlayer fails the incoming YouTube video if the outgoing player still holds it).
        old.setVideoSurface(null)
        old.changeVolumeOver(0f, durMs) { old.destroy() }

        // Promote the next player to current and start it under a rising fade.
        _videoSize.value = 0 to 0
        player = np
        nextPlayer = null
        attachPlaybackListeners(np)
        np.setVideoSurface(videoSurface)
        np.changeSpeed(persistedSpeed)
        np.changePitch(persistedPitch)
        // BigCar: apply the promoted song's silence bounds — leading seek now, trailing trim later.
        val nextBounds = SilenceScanner.cached(np.id)
        currentBounds = nextBounds
        scanSilenceAsync(np.id, np.uri, core.groove.song.get(np.id)?.duration ?: 0L) {
            if (queue.currentSongId == np.id) currentBounds = it
        }
        if (skipSilence) {
            val lead = nextBounds?.startMs ?: 0L
            if (lead > 0L) np.seek(lead.toInt())
        }
        np.changeVolumeInstant(0f)
        np.start()
        np.changeVolumeOver(target, durMs)

        // Advance the queue (updates now-playing UI + spectrum session) and stage the following one.
        queue.currentSongIndex = nextIndex
        crossfading = false
        onUpdate.dispatch(Events.Player.Staged)
        onUpdate.dispatch(Events.Player.Started)
        prepareNextPlayer()
    }

    fun setSpeed(speed: Float, persist: Boolean) {
        player?.let {
            it.changeSpeed(speed)
            if (persist) {
                persistedSpeed = speed
            }
            onUpdate.dispatch(Events.QueueOption.SpeedChanged)
        }
    }

    fun setPitch(pitch: Float, persist: Boolean) {
        player?.let {
            it.changePitch(pitch)
            if (persist) {
                persistedPitch = pitch
            }
            onUpdate.dispatch(Events.QueueOption.PitchChanged)
        }
    }

    fun setSleepTimer(
        duration: Long,
        quitOnEnd: Boolean,
    ) {
        val endsAt = System.currentTimeMillis() + duration
        val timer = Timer()
        timer.schedule(
            kotlin.concurrent.timerTask {
                val shouldQuit = sleepTimer?.quitOnEnd ?: quitOnEnd
                clearSleepTimer()
                pause(fade = true) {
                    if (shouldQuit) {
                        core.closeApp?.invoke()
                    }
                }
            },
            Date.from(Instant.ofEpochMilli(endsAt)),
        )
        clearSleepTimer()
        sleepTimer = SleepTimer(
            duration = duration,
            endsAt = endsAt,
            timer = timer,
            quitOnEnd = quitOnEnd,
        )
        onUpdate.dispatch(Events.QueueOption.SleepTimerChanged)
    }

    fun clearSleepTimer() {
        sleepTimer?.timer?.cancel()
        sleepTimer = null
        onUpdate.dispatch(Events.QueueOption.SleepTimerChanged)
    }

    @JvmName("setPauseOnCurrentSongEndTo")
    fun setPauseOnCurrentSongEnd(value: Boolean) {
        pauseOnCurrentSongEnd = value
        onUpdate.dispatch(Events.QueueOption.PauseOnCurrentSongEndChanged)
    }

    private fun stopCurrentSong() {
        if (pausing) silent = true
        pausing = false
        afterPause = null
        player?.let {
            player = null
            it.setOnPlaybackPositionListener {}
            // BigCar: release the video surface right away so the next player can take it while
            // this one fades out (see maybeCrossfade).
            it.setVideoSurface(null)
            // BigCar: at once: the play / pause fade is not for changing songs.
            it.setVolumeNow(RadioPlayer.MIN_VOLUME)
            it.stop()
            onUpdate.dispatch(Events.Player.Stopped)
        }
    }

    private enum class SongFinishSource {
        Finish,
        Exception,
    }

    private fun onSongFinish(source: SongFinishSource) {
        // BigCar: the song ended while a pause was fading out: stay paused on the next one.
        val paused = pausing
        val then = afterPause
        stopCurrentSong()
        if (queue.isEmpty()) {
            silent = true
            queue.currentSongIndex = -1
            return
        }
        var (nextSongIndex, autostart) = getNextSong(source)
        if (pauseOnCurrentSongEnd) {
            autostart = false
            setPauseOnCurrentSongEnd(false)
        }
        play(PlayOptions(nextSongIndex, autostart = autostart && !paused))
        if (paused) then?.invoke()
    }

    private fun getNextSong(source: SongFinishSource): Pair<Int, Boolean> {
        if (queue.isEmpty()) {
            return -1 to false
        }
        var autostart: Boolean
        var nextSongIndex: Int
        when (queue.currentLoopMode) {
            RadioQueue.LoopMode.Song -> {
                nextSongIndex = queue.currentSongIndex
                autostart = source == SongFinishSource.Finish
                if (!queue.hasSongAt(nextSongIndex)) {
                    nextSongIndex = 0
                    autostart = false
                }
            }

            else -> {
                nextSongIndex = when (source) {
                    SongFinishSource.Finish -> queue.currentSongIndex + 1
                    SongFinishSource.Exception -> queue.currentSongIndex
                }
                autostart = true
                if (!queue.hasSongAt(nextSongIndex)) {
                    nextSongIndex = 0
                    autostart = queue.currentLoopMode == RadioQueue.LoopMode.Queue
                }
            }
        }
        return nextSongIndex to autostart
    }

    private fun attachGrooveListener() {
        core.groove.coroutineScope.launch {
            core.groove.readyDeferred.await()
            restorePreviousQueue()
        }
    }

    private fun restorePreviousQueue() {
        if (core.cleared || !queue.isEmpty()) {
            return
        }
        core.settings.previousSongQueue.value?.let { previous ->
            var currentSongIndex = previous.currentSongIndex
            var playedDuration = previous.playedDuration
            val originalQueue = mutableListOf<String>()
            val currentQueue = mutableListOf<String>()
            previous.originalQueue.forEach { songId ->
                if (core.groove.song.get(songId) != null) {
                    originalQueue.add(songId)
                }
            }
            previous.currentQueue.forEachIndexed { i, songId ->
                if (core.groove.song.get(songId) != null) {
                    currentQueue.add(songId)
                } else {
                    if (i < currentSongIndex) currentSongIndex--
                }
            }
            Logger.warn("Radio", "restoring queue: ${originalQueue.size} of ${previous.originalQueue.size} songs known (first: ${previous.originalQueue.firstOrNull()})")
            if (originalQueue.isEmpty() || hasPlayer) {
                return@let
            }
            if (currentSongIndex >= originalQueue.size) {
                currentSongIndex = 0
                playedDuration = 0
            }
            queue.restore(
                RadioQueue.Serialized(
                    currentSongIndex = currentSongIndex,
                    playedDuration = playedDuration,
                    originalQueue = originalQueue,
                    currentQueue = currentQueue,
                    shuffled = previous.shuffled,
                    // BigCar: unknown when some songs are gone from the queue.
                    queued = previous.queued.takeIf { currentQueue.size == previous.currentQueue.size } ?: 0,
                )
            )
        }
    }

    internal fun watchQueueUpdates(event: Events) {
        if (event !is Events.Queue) {
            return
        }
        prepareNextPlayer()
        saveQueueSoon()
    }

    // BigCar: the queue is also saved when it changes, not only when the app goes to the background:
    // songs change while the screen is off, and the car can cut the power at any time.
    private var saveQueueJob: Job? = null

    private fun saveQueueSoon() {
        saveQueueJob?.cancel()
        saveQueueJob = core.viewModelScope.launch {
            delay(SAVE_QUEUE_DELAY_MS)
            saveCurrentQueue()
        }
    }

    override fun onCoreReady() {
        ready()
    }

    override fun onCoreDestroy() {
        saveCurrentQueue()
        destroy()
    }

    override fun onCoreActivityPause() {
        saveCurrentQueue()
    }

    override fun onCoreActivityDestroy() {
        saveCurrentQueue()
    }

    private fun saveCurrentQueue() {
        if (queue.isEmpty()) {
            return
        }
        val songIds = queue.originalQueue.toList()
        core.youtube.keepQueue(songIds)
        core.soundcloud.keepQueue(songIds)
        core.stations.keepQueue(songIds)
        core.settings.previousSongQueue.setValue(
            RadioQueue.Serialized.create(
                queue = queue,
                playbackPosition = currentPlaybackPosition ?: RadioPlayer.PlaybackPosition.zero
            )
        )
    }
}

private const val SAVE_QUEUE_DELAY_MS = 1000L
private const val DUCK_FADE_MS = 300
