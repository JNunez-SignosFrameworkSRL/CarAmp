package com.junior0310.caramp.services.radio

import android.media.audiofx.BassBoost
import android.net.Uri
import com.junior0310.caramp.Core
import com.junior0310.caramp.utils.Logger
import kotlinx.coroutines.launch
import java.util.Timer
import java.util.concurrent.atomic.AtomicBoolean

typealias RadioPlayerOnPreparedListener = () -> Unit
typealias RadioPlayerOnPlaybackPositionListener = (RadioPlayer.PlaybackPosition) -> Unit
typealias RadioPlayerOnFinishListener = () -> Unit
typealias RadioPlayerOnErrorListener = (Int, Int) -> Unit

class RadioPlayer(val core: Core, val id: String, val uri: Uri) {
    // BigCar: [buffered] = how far a streamed song is buffered (ms), -1 when it does not apply.
    data class PlaybackPosition(val played: Long, val total: Long, val buffered: Long = -1L) {
        val ratio: Float
            get() = (played.toFloat() / total).takeIf { it.isFinite() } ?: 0f

        /** The buffered part as a ratio of the length, or null when there is none to show. */
        val bufferedRatio: Float?
            get() = if (buffered < 0 || total <= 0) null
            else (buffered.toFloat() / total).coerceIn(0f, 1f)

        companion object {
            val zero = PlaybackPosition(0L, 0L)
        }
    }

    enum class State {
        Unprepared,
        Preparing,
        Prepared,
        Finished,
        Destroyed,
    }

    // BigCar: MediaPlayer for local files, ExoPlayer for YouTube (see RadioEngine).
    private val unsafeMediaPlayer: RadioEngine
    private val mediaPlayer: RadioEngine? get() = if (usable) unsafeMediaPlayer else null
    private var onPrepared: RadioPlayerOnPreparedListener? = null
    private var onPlaybackPosition: RadioPlayerOnPlaybackPositionListener? = null
    private var onFinish: RadioPlayerOnFinishListener? = null
    private var onError: RadioPlayerOnErrorListener? = null
    private var fader: RadioEffects.Fader? = null
    private var playbackPositionUpdater: Timer? = null
    private var bassBoost: BassBoost? = null
    private var onVideoSizeChanged: ((Int, Int) -> Unit)? = null
    private val released = AtomicBoolean(false)

    var state = State.Unprepared
        private set
    var hasPlayedOnce = false
        private set
    var volume = MAX_VOLUME
        private set
    var speed = DEFAULT_SPEED
        private set
    var pitch = DEFAULT_PITCH
        private set

    val usable get() = state == State.Prepared
    val audioSessionId get() = mediaPlayer?.audioSessionId
    val isPlaying get() = mediaPlayer?.isPlaying == true

    // BigCar: audio is really coming out (only meaningful while playing): not buffering, not at zero.
    val isSounding get() = volume > MIN_VOLUME && mediaPlayer?.isSounding == true

    // BigCar: video visualization — render the (video-file) picture to a surface.
    val videoWidth get() = try { mediaPlayer?.videoWidth ?: 0 } catch (_: Throwable) { 0 }
    val videoHeight get() = try { mediaPlayer?.videoHeight ?: 0 } catch (_: Throwable) { 0 }
    fun setVideoSurface(surface: android.view.Surface?) {
        try {
            unsafeMediaPlayer.setSurface(surface)
        } catch (_: Throwable) {
        }
    }

    fun setOnVideoSizeChangedListener(listener: (Int, Int) -> Unit) {
        onVideoSizeChanged = listener
    }

    val playbackPosition
        get() = mediaPlayer?.let {
            try {
                PlaybackPosition(
                    played = it.currentPosition.toLong(),
                    total = it.duration.toLong(),
                    buffered = it.bufferedPosition.toLong(),
                )
            } catch (_: IllegalStateException) {
                null
            }
        }

    init {
        val fallbackDuration = core.groove.song.get(id)?.duration ?: 0L
        unsafeMediaPlayer = RadioEngine.create(core, uri, fallbackDuration).also { ump ->
            ump.onPrepared = {
                state = State.Prepared
                createDurationTimer()
                applyBassBoost()
                onPrepared?.invoke()
            }
            ump.onCompletion = {
                state = State.Finished
                onFinish?.invoke()
            }
            ump.onError = { what, extra ->
                state = State.Destroyed
                onError?.invoke(what, extra)
            }
            ump.onVideoSizeChanged = { w, h ->
                onVideoSizeChanged?.invoke(w, h)
            }
        }
    }

    fun prepare() {
        when (state) {
            State.Unprepared -> {
                unsafeMediaPlayer.prepareAsync()
                state = State.Preparing
            }

            State.Prepared -> onPrepared?.invoke()
            else -> {}
        }
    }

    fun stop() = destroy()

    fun destroy() {
        // BigCar: release exactly once. destroy() can be called more than once (stop + queue change,
        // crossfade/gapless swapping players) and stop() after release() throws.
        if (!released.compareAndSet(false, true)) {
            return
        }
        // BigCar: stop() is only legal once prepared (Prepared/Started/Paused/Completed). The
        // pre-prepared next player is often destroyed while still Unprepared/Preparing, and after
        // onError the MediaPlayer is in the Error state — calling stop() there threw
        // IllegalStateException on a background thread and crashed the app.
        val canStop = state == State.Prepared || state == State.Finished
        state = State.Destroyed
        destroyDurationTimer()
        try {
            bassBoost?.release()
        } catch (_: Throwable) {
        }
        bassBoost = null
        core.groove.coroutineScope.launch {
            if (canStop) {
                try {
                    unsafeMediaPlayer.stop()
                } catch (err: IllegalStateException) {
                    Logger.warn("RadioPlayer", "stop() failed while destroying", err)
                }
            }
            try {
                unsafeMediaPlayer.release()
            } catch (err: Throwable) {
                Logger.warn("RadioPlayer", "release() failed while destroying", err)
            }
        }
    }

    fun start() = mediaPlayer?.let {
        it.start()
        createDurationTimer()
        if (!hasPlayedOnce) {
            hasPlayedOnce = true
            changeSpeed(speed)
            changePitch(pitch)
        }
    }

    fun pause() = mediaPlayer?.let {
        it.pause()
        destroyDurationTimer()
    }

    fun seek(to: Int) = mediaPlayer?.let {
        it.seekTo(to)
        emitPlaybackPosition()
    }

    // BigCar: set the volume now, dropping any fade in progress (which would undo it).
    fun setVolumeNow(to: Float) {
        fader?.stop()
        fader = null
        changeVolumeInstant(to)
    }

    // BigCar: the user moved the volume: a fade in progress ends at the new level instead.
    fun setVolumeCeiling(to: Float) {
        val fading = fader
        if (fading == null) {
            changeVolumeInstant(to)
            return
        }
        fading.retarget(to)
        if (volume > to) changeVolumeInstant(to)
    }

    fun changeVolumeInstant(to: Float) {
        volume = to
        mediaPlayer?.setVolume(to)
    }

    // BigCar: fade to [to] over an explicit duration (crossfade, play / pause, duck). [onFinish]
    // gets false when something else took over the volume before it ended.
    fun changeVolumeOver(to: Float, durationMs: Int, onFinish: (Boolean) -> Unit = {}) {
        fader?.stop()
        if (to == volume || durationMs <= 0) {
            changeVolumeInstant(to)
            onFinish(true)
            return
        }
        fader = RadioEffects.Fader(
            RadioEffects.Fader.Options(volume, to, durationMs),
            onUpdate = { changeVolumeInstant(it) },
            onFinish = {
                fader = null
                onFinish(it)
            },
        )
        fader?.start()
    }

    // BigCar: apply the current bass-boost strength (0..1000) to this player's session.
    fun applyBassBoost() {
        val strength = core.settings.bassBoost.value.coerceIn(0, 1000)
        try {
            if (bassBoost == null) {
                bassBoost = BassBoost(0, unsafeMediaPlayer.audioSessionId)
            }
            bassBoost?.let {
                it.setStrength(strength.toShort())
                it.enabled = strength > 0
            }
        } catch (err: Throwable) {
            Logger.error("RadioPlayer", "bass boost failed", err)
        }
    }

    fun changeSpeed(to: Float) {
        if (!hasPlayedOnce) {
            speed = to
            return
        }
        mediaPlayer?.let {
            val isPlaying = it.isPlaying
            try {
                it.setSpeed(to)
                speed = to
            } catch (err: Exception) {
                Logger.error("RadioPlayer", "changing speed failed", err)
            }
            if (!isPlaying) {
                it.pause()
            }
        }
    }

    fun changePitch(to: Float) {
        if (!hasPlayedOnce) {
            pitch = to
            return
        }
        mediaPlayer?.let {
            val isPlaying = it.isPlaying
            try {
                it.setPitch(to)
                pitch = to
            } catch (err: Exception) {
                Logger.error("RadioPlayer", "changing pitch failed", err)
            }
            if (!isPlaying) {
                it.pause()
            }
        }
    }

    fun setOnPreparedListener(listener: RadioPlayerOnPreparedListener?) {
        onPrepared = listener
    }

    fun setOnPlaybackPositionListener(listener: RadioPlayerOnPlaybackPositionListener?) {
        onPlaybackPosition = listener
    }

    fun setOnFinishListener(listener: RadioPlayerOnFinishListener?) {
        onFinish = listener
    }

    fun setOnErrorListener(listener: RadioPlayerOnErrorListener?) {
        onError = listener
    }

    private fun createDurationTimer() {
        playbackPositionUpdater = kotlin.concurrent.timer(period = 100L) {
            emitPlaybackPosition()
        }
    }

    private fun emitPlaybackPosition() {
        playbackPosition?.let {
            onPlaybackPosition?.invoke(it)
        }
    }

    private fun destroyDurationTimer() {
        playbackPositionUpdater?.cancel()
        playbackPositionUpdater = null
    }

    companion object {
        const val MIN_VOLUME = 0f
        const val MAX_VOLUME = 1f
        const val DUCK_VOLUME = 0.2f
        const val DEFAULT_SPEED = 1f
        const val DEFAULT_PITCH = 1f
    }
}
