package com.junior0310.caramp.ui.view

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.junior0310.caramp.services.groove.Song
import com.junior0310.caramp.services.radio.RadioQueue
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.view.nowPlaying.NothingPlaying
import com.junior0310.caramp.ui.view.nowPlaying.NowPlayingBody
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.serialization.Serializable

@Immutable
data class NowPlayingData(
    val song: Song,
    val isPlaying: Boolean,
    val currentSongIndex: Int,
    val queueSize: Int,
    val currentLoopMode: RadioQueue.LoopMode,
    val currentShuffleMode: Boolean,
    val currentSpeed: Float,
    val currentPitch: Float,
    val persistedSpeed: Float,
    val persistedPitch: Float,
    val hasSleepTimer: Boolean,
    val pauseOnCurrentSongEnd: Boolean,
    val showSongAdditionalInfo: Boolean,
    val enableSeekControls: Boolean,
    val seekBackDuration: Int,
    val seekForwardDuration: Int,
    val controlsLayout: NowPlayingControlsLayout,
    val lyricsLayout: NowPlayingLyricsLayout,
)

data class NowPlayingStates(
    val showLyrics: MutableStateFlow<Boolean>,
)

object NowPlayingDefaults {
    var showLyrics = false
}

enum class NowPlayingControlsLayout {
    CompactLeft,
    CompactRight,
    Traditional,
}

// BigCar: shape of the 5 main playback buttons (rounded rectangles are shorter, so the artwork /
// video above them gets more height).
enum class NowPlayingButtonShape {
    Circle,
    RoundedRect,
}

enum class NowPlayingLyricsLayout {
    ReplaceArtwork,
    SeparatePage,
}

// BigCar: how the now-playing artwork area is composed.
enum class NowPlayingView {
    Normal,          // album art with a small spectrum overlay (current look)
    ImageSpectrum,   // album art on top, a large spectrum panel below
    OnlySpectrum,    // spectrum fills the whole area, no artwork
}

@Serializable
object NowPlayingViewRoute

// BigCar: how long the empty "Nothing is being played" state may last before returning to Home.
private const val NOTHING_PLAYING_LEAVE_DELAY_MS = 1200L

@Composable
fun NowPlayingView(context: ViewContext) {
    NowPlayingObserver(context) { data ->
        when {
            data != null -> NowPlayingBody(context, data = data)
            else -> {
                NothingPlaying(context)
                // BigCar: never leave the user stranded on an empty player. This happens at car
                // start-up when the restored last song can't be played (e.g. storage not mounted
                // yet) and the queue empties. After a short grace period (queue swaps briefly pass
                // through "empty"), go back to Home so the user can browse/search. The effect is
                // cancelled automatically if a song appears within the grace period.
                LaunchedEffect(Unit) {
                    delay(NOTHING_PLAYING_LEAVE_DELAY_MS)
                    val nav = context.navController
                    if (!nav.popBackStack()) {
                        nav.navigate(HomeViewRoute) {
                            popUpTo(0)
                            launchSingleTop = true
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun NowPlayingObserver(
    context: ViewContext,
    content: @Composable (NowPlayingData?) -> Unit,
) {
    val queue by context.core.radio.observatory.queue.collectAsState()
    val queueIndex by context.core.radio.observatory.queueIndex.collectAsState()
    val song by remember(queue, queueIndex) {
        derivedStateOf {
            queue.getOrNull(queueIndex)?.let { context.core.groove.song.get(it) }
        }
    }
    val isViable by remember(song) {
        derivedStateOf { song != null }
    }

    val isPlaying by context.core.radio.observatory.isPlaying.collectAsState()
    val currentLoopMode by context.core.radio.observatory.loopMode.collectAsState()
    val currentShuffleMode by context.core.radio.observatory.shuffleMode.collectAsState()
    val currentSpeed by context.core.radio.observatory.speed.collectAsState()
    val currentPitch by context.core.radio.observatory.pitch.collectAsState()
    val persistedSpeed by context.core.radio.observatory.persistedSpeed.collectAsState()
    val persistedPitch by context.core.radio.observatory.persistedPitch.collectAsState()
    val sleepTimer by context.core.radio.observatory.sleepTimer.collectAsState()
    val pauseOnCurrentSongEnd by context.core.radio.observatory.pauseOnCurrentSongEnd.collectAsState()
    val showSongAdditionalInfo by context.core.settings.nowPlayingAdditionalInfo.flow.collectAsState()
    val enableSeekControls by context.core.settings.nowPlayingSeekControls.flow.collectAsState()
    val seekBackDuration by context.core.settings.seekBackDuration.flow.collectAsState()
    val seekForwardDuration by context.core.settings.seekForwardDuration.flow.collectAsState()
    val controlsLayout by context.core.settings.nowPlayingControlsLayout.flow.collectAsState()
    val lyricsLayout by context.core.settings.nowPlayingLyricsLayout.flow.collectAsState()

    val data = when {
        isViable -> NowPlayingData(
            song = song!!,
            isPlaying = isPlaying,
            currentSongIndex = queueIndex,
            queueSize = queue.size,
            currentLoopMode = currentLoopMode,
            currentShuffleMode = currentShuffleMode,
            currentSpeed = currentSpeed,
            currentPitch = currentPitch,
            persistedSpeed = persistedSpeed,
            persistedPitch = persistedPitch,
            hasSleepTimer = sleepTimer != null,
            pauseOnCurrentSongEnd = pauseOnCurrentSongEnd,
            showSongAdditionalInfo = showSongAdditionalInfo,
            enableSeekControls = enableSeekControls,
            seekBackDuration = seekBackDuration,
            seekForwardDuration = seekForwardDuration,
            controlsLayout = controlsLayout,
            lyricsLayout = lyricsLayout,
        )

        else -> null
    }
    content(data)
}
