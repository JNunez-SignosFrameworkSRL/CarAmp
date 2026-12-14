package com.junior0310.caramp.ui.view.nowPlaying

import com.junior0310.caramp.services.stations.Stations
import com.junior0310.caramp.services.youtube.YouTube
import com.junior0310.caramp.ui.icons.FaIcons

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.launch
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.radio.RadioQueue
import com.junior0310.caramp.ui.components.SPECTRUM_STYLE_COUNT
import com.junior0310.caramp.ui.components.currentSpectrumShape
import com.junior0310.caramp.ui.components.label
import com.junior0310.caramp.ui.components.spectrumStyleLabel
import com.junior0310.caramp.ui.components.BrightnessMode
import com.junior0310.caramp.ui.components.SongDropdownMenu
import com.junior0310.caramp.ui.components.SpectrumFullscreen
import com.junior0310.caramp.ui.components.SpectrumStyleDialog
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.view.LyricsViewRoute
import com.junior0310.caramp.ui.view.NowPlayingData
import com.junior0310.caramp.ui.view.NowPlayingDefaults
import com.junior0310.caramp.ui.view.NowPlayingLyricsLayout
import com.junior0310.caramp.ui.view.NowPlayingStates
import com.junior0310.caramp.ui.theme.ProvideScaledDensity
import com.junior0310.caramp.ui.view.NowPlayingView
import com.junior0310.caramp.ui.view.QueueViewRoute
import com.junior0310.caramp.ui.view.SettingsViewRoute
import com.junior0310.caramp.utils.Logger
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingBodyBottomBar(
    context: ViewContext,
    data: NowPlayingData,
    states: NowPlayingStates,
) {
    val coroutineScope = rememberCoroutineScope()
    val equalizerActivity = rememberLauncherForActivityResult(
        context.core.radio.session.createEqualizerActivityContract()
    ) {}

    val sleepTimer by context.core.radio.observatory.sleepTimer.collectAsState()
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    var showSpeedDialog by remember { mutableStateOf(false) }
    var showPitchDialog by remember { mutableStateOf(false) }
    // BigCar: options menu is now triggered from the top-right app-bar kebab (shared flag).
    var showExtraOptions by NowPlayingMenu.show
    var showSpectrumStyleDialog by remember { mutableStateOf(false) }

    data.run {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 8.dp,
                    end = 8.dp,
                    bottom = 4.dp,
                ),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // BigCar: weighted slot so the label ellipsizes instead of pushing the right-side
            // icons (incl. the relocated heart + song menu) off the screen edge.
            Box(modifier = Modifier.weight(1f)) {
                TextButton(
                    onClick = {
                        context.navController.navigate(QueueViewRoute)
                    }
                ) {
                    Icon(
                        FaIcons.Sort,
                        null,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    // BigCar: compact "1/N" (was the translated "Playing X of Y") — the row is
                    // crowded since the heart + song menu moved here.
                    Text(
                        "${currentSongIndex + 1}/$queueSize",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            states.showLyrics.let { showLyricsState ->
                val showLyrics by showLyricsState.collectAsState()

                IconButton(
                    onClick = {
                        when (lyricsLayout) {
                            NowPlayingLyricsLayout.ReplaceArtwork -> {
                                val nShowLyrics = !showLyricsState.value
                                showLyricsState.value = nShowLyrics
                                NowPlayingDefaults.showLyrics = nShowLyrics
                            }

                            NowPlayingLyricsLayout.SeparatePage -> {
                                context.navController.navigate(LyricsViewRoute)
                            }
                        }
                    }
                ) {
                    Icon(
                        FaIcons.Article,
                        null,
                        tint = when {
                            showLyrics -> MaterialTheme.colorScheme.primary
                            else -> LocalContentColor.current
                        }
                    )
                }
            }
            IconButton(
                onClick = {
                    context.core.radio.queue.toggleLoopMode()
                }
            ) {
                Icon(
                    when (currentLoopMode) {
                        RadioQueue.LoopMode.Song -> FaIcons.RepeatOne
                        else -> FaIcons.Repeat
                    },
                    null,
                    tint = when (currentLoopMode) {
                        RadioQueue.LoopMode.None -> LocalContentColor.current
                        else -> MaterialTheme.colorScheme.primary
                    }
                )
            }
            IconButton(
                onClick = {
                    context.core.radio.queue.toggleShuffleMode()
                }
            ) {
                Icon(
                    FaIcons.Shuffle,
                    null,
                    tint = when {
                        currentShuffleMode -> MaterialTheme.colorScheme.primary
                        else -> LocalContentColor.current
                    },
                )
            }
            // BigCar: heart + song menu moved here from the title row — the right-edge brightness
            // bar overlapped them there; this bottom row sits below both edge bars.
            val favoriteSongIds by context.core.groove.playlist.favorites.collectAsState()
            val isFavorite by remember(data) {
                derivedStateOf { favoriteSongIds.contains(song.id) }
            }
            // BigCar: a YouTube video is not in the library, so its star adds it to the YouTube
            // source's Favorites tab (was a bookmark / "Saved"; now a star like songs and radio).
            // BigCar: a radio station gets a star (favorite stations, radio Favorites tab).
            if (Stations.isStation(song)) {
                val favoriteStations by context.core.stations.favorites.collectAsState()
                val isSaved = song.id in favoriteStations
                IconButton(onClick = { context.core.stations.toggleFavorite(song.id) }) {
                    when {
                        isSaved -> Icon(
                            FaIcons.StarFilled,
                            context.core.t.RadioFavorites,
                            tint = MaterialTheme.colorScheme.primary,
                        )

                        else -> Icon(FaIcons.Star, context.core.t.RadioFavorites)
                    }
                }
            } else if (context.core.newPipeSourceOf(song.id) != null) {
                // BigCar: YouTube or SoundCloud: the star goes to that source's Favorites tab.
                val online = context.core.newPipeSourceOf(song.id)!!
                val savedIds by online.saved.collectAsState()
                val isSaved = song.id in savedIds
                IconButton(onClick = { online.toggleSaved(song.id) }) {
                    when {
                        isSaved -> Icon(
                            FaIcons.StarFilled,
                            context.core.t.YouTubeFavorites,
                            tint = MaterialTheme.colorScheme.primary,
                        )

                        else -> Icon(FaIcons.Star, context.core.t.YouTubeFavorites)
                    }
                }
            } else IconButton(
                onClick = {
                    context.core.groove.playlist.run {
                        when {
                            isFavorite -> unfavorite(song.id)
                            else -> favorite(song.id)
                        }
                    }
                }
            ) {
                when {
                    isFavorite -> Icon(
                        FaIcons.Favorite,
                        null,
                        tint = MaterialTheme.colorScheme.primary,
                    )

                    else -> Icon(FaIcons.FavoriteBorder, null)
                }
            }
            var showSongOptionsMenu by remember { mutableStateOf(false) }
            IconButton(
                onClick = {
                    showSongOptionsMenu = !showSongOptionsMenu
                }
            ) {
                Icon(FaIcons.MoreVert, null)
                SongDropdownMenu(
                    context,
                    song,
                    isFavorite = isFavorite,
                    expanded = showSongOptionsMenu,
                    onDismissRequest = {
                        showSongOptionsMenu = false
                    }
                )
            }
        }

        if (showSleepTimerDialog) {
            sleepTimer?.let {
                NowPlayingSleepTimerDialog(
                    context,
                    sleepTimer = it,
                    onDismissRequest = {
                        showSleepTimerDialog = false
                    }
                )
            } ?: run {
                NowPlayingSleepTimerSetDialog(
                    context,
                    onDismissRequest = {
                        showSleepTimerDialog = false
                    }
                )
            }
        }

        if (showSpeedDialog) {
            NowPlayingSpeedDialog(
                context,
                currentSpeed = data.currentSpeed,
                persistedSpeed = data.persistedSpeed,
                onDismissRequest = {
                    showSpeedDialog = false
                }
            )
        }

        if (showPitchDialog) {
            NowPlayingPitchDialog(
                context,
                currentPitch = data.currentPitch,
                persistedPitch = data.persistedPitch,
                onDismissRequest = {
                    showPitchDialog = false
                }
            )
        }

        if (showExtraOptions) {
            val sheetState = rememberModalBottomSheetState()
            val closeBottomSheet = {
                showExtraOptions = false
                coroutineScope.launch {
                    sheetState.hide()
                }
            }

            ModalBottomSheet(
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface,
                onDismissRequest = {
                    showExtraOptions = false
                },
            ) {
              ProvideScaledDensity {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    // BigCar: jump straight to app settings (UI scale, folders to scan, theme, etc.).
                    ListItem(
                        modifier = Modifier.clickable {
                            closeBottomSheet()
                            context.navController.navigate(SettingsViewRoute())
                        },
                        leadingContent = {
                            Icon(FaIcons.Tune, null)
                        },
                        headlineContent = {
                            Text(context.core.t.Settings)
                        },
                        supportingContent = {
                            Text("Scale, theme, folders to scan…")
                        },
                    )
                    // BigCar: cycle the now-playing view (Album art / Image + spectrum / Only spectrum).
                    val currentView by context.core.settings.nowPlayingView.flow.collectAsState()
                    ListItem(
                        modifier = Modifier.clickable {
                            val next = when (currentView) {
                                NowPlayingView.Normal -> NowPlayingView.ImageSpectrum
                                NowPlayingView.ImageSpectrum -> NowPlayingView.OnlySpectrum
                                NowPlayingView.OnlySpectrum -> NowPlayingView.Normal
                            }
                            closeBottomSheet()
                            context.core.settings.nowPlayingView.setValue(next)
                        },
                        leadingContent = {
                            Icon(FaIcons.Dashboard, null)
                        },
                        headlineContent = {
                            Text("View")
                        },
                        supportingContent = {
                            Text(
                                when (currentView) {
                                    NowPlayingView.Normal -> "Normal"
                                    NowPlayingView.ImageSpectrum -> "Image + spectrum (fullscreen)"
                                    NowPlayingView.OnlySpectrum -> "Only spectrum (fullscreen)"
                                }
                            )
                        },
                    )
                    // BigCar: toggle the now-playing spectrum visualizer.
                    val spectrumOn by context.core.settings.nowPlayingSpectrum.flow.collectAsState()
                    val spectrumStyleIndex by context.core.settings.spectrumStyle.flow.collectAsState()
                    ListItem(
                        modifier = Modifier.clickable {
                            context.core.settings.nowPlayingSpectrum.setValue(!spectrumOn)
                        },
                        leadingContent = {
                            Icon(
                                FaIcons.GraphicEq,
                                null,
                                tint = when {
                                    spectrumOn -> MaterialTheme.colorScheme.primary
                                    else -> LocalContentColor.current
                                },
                            )
                        },
                        headlineContent = {
                            Text("Spectrum visualizer")
                        },
                        supportingContent = {
                            Text(
                                if (spectrumOn) context.core.t.Enabled
                                else context.core.t.Disabled
                            )
                        },
                    )
                    // BigCar: pick spectrum color style + cycle mode.
                    ListItem(
                        modifier = Modifier.clickable {
                            closeBottomSheet()
                            showSpectrumStyleDialog = true
                        },
                        leadingContent = {
                            Icon(FaIcons.Palette, null)
                        },
                        headlineContent = {
                            Text(context.core.t.SpectrumStyleTitle)
                        },
                        supportingContent = {
                            // BigCar: shape and colors, e.g. "Neon glow · Fire".
                            val shapeSetting by context.core.settings.spectrumShape.flow.collectAsState()
                            val legacyWave by context.core.settings.spectrumWave.flow.collectAsState()
                            Text(
                                currentSpectrumShape(shapeSetting, legacyWave).label(context) +
                                    " · " + spectrumStyleLabel(context, spectrumStyleIndex)
                            )
                        },
                    )
                    // BigCar: toggle the left-edge volume bar.
                    val volumeBarOn by context.core.settings.nowPlayingVolumeBar.flow.collectAsState()
                    ListItem(
                        modifier = Modifier.clickable {
                            context.core.settings.nowPlayingVolumeBar.setValue(!volumeBarOn)
                        },
                        leadingContent = {
                            Icon(
                                FaIcons.VolumeUp,
                                null,
                                tint = when {
                                    volumeBarOn -> MaterialTheme.colorScheme.primary
                                    else -> LocalContentColor.current
                                },
                            )
                        },
                        headlineContent = {
                            Text("Volume bar")
                        },
                        supportingContent = {
                            Text(
                                if (volumeBarOn) context.core.t.Enabled
                                else context.core.t.Disabled
                            )
                        },
                    )
                    // BigCar: toggle the right-edge brightness bar.
                    val brightnessBarOn by context.core.settings.nowPlayingBrightnessBar.flow.collectAsState()
                    ListItem(
                        modifier = Modifier.clickable {
                            context.core.settings.nowPlayingBrightnessBar.setValue(!brightnessBarOn)
                        },
                        leadingContent = {
                            Icon(
                                FaIcons.Sun,
                                null,
                                tint = when {
                                    brightnessBarOn -> MaterialTheme.colorScheme.primary
                                    else -> LocalContentColor.current
                                },
                            )
                        },
                        headlineContent = {
                            Text(context.core.t.BrightnessBar)
                        },
                        supportingContent = {
                            Text(
                                if (brightnessBarOn) context.core.t.Enabled
                                else context.core.t.Disabled
                            )
                        },
                    )
                    // BigCar: what the brightness bar controls — App-only dim or the unit's screen.
                    val brightnessMode by context.core.settings.brightnessMode.flow.collectAsState()
                    ListItem(
                        modifier = Modifier.clickable {
                            context.core.settings.brightnessMode.setValue(
                                when (brightnessMode) {
                                    BrightnessMode.App -> BrightnessMode.Screen
                                    BrightnessMode.Screen -> BrightnessMode.App
                                }
                            )
                        },
                        leadingContent = {
                            Icon(FaIcons.Moon, null)
                        },
                        headlineContent = {
                            Text(context.core.t.BrightnessControl)
                        },
                        supportingContent = {
                            Text(
                                when (brightnessMode) {
                                    BrightnessMode.App -> context.core.t.AppBrightness
                                    BrightnessMode.Screen -> context.core.t.ScreenBrightness
                                }
                            )
                        },
                    )
                    ListItem(
                        modifier = Modifier.clickable {
                            closeBottomSheet()
                            try {
                                equalizerActivity.launch()
                            } catch (err: Exception) {
                                Logger.error(
                                    "NowPlayingBottomBar",
                                    "launching equalizer failed",
                                    err
                                )
                                Toast.makeText(
                                    context.activity,
                                    context.core.t.LaunchingEqualizerFailedX(
                                        err.localizedMessage ?: err.toString()
                                    ),
                                    Toast.LENGTH_SHORT,
                                ).show()
                            }
                        },
                        leadingContent = {
                            Icon(FaIcons.GraphicEq, null)
                        },
                        headlineContent = {
                            Text(context.core.t.Equalizer)
                        },
                    )
                    // BigCar: bass boost slider (0..1000 strength).
                    val bass by context.core.settings.bassBoost.flow.collectAsState()
                    Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        Text(
                            if (bass > 0) "Bass boost — ${bass / 10}%" else "Bass boost — off",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Slider(
                            value = bass.coerceIn(0, 1000).toFloat(),
                            onValueChange = { context.core.radio.setBassBoost(it.toInt()) },
                            valueRange = 0f..1000f,
                        )
                    }
                    // BigCar: crossfade toggle + duration.
                    val crossfadeOn by context.core.settings.crossfade.flow.collectAsState()
                    val crossfadeDur by context.core.settings.crossfadeDuration.flow.collectAsState()
                    ListItem(
                        modifier = Modifier.clickable {
                            context.core.settings.crossfade.setValue(!crossfadeOn)
                        },
                        leadingContent = {
                            Icon(
                                FaIcons.SwapHoriz,
                                null,
                                tint = if (crossfadeOn) MaterialTheme.colorScheme.primary
                                else LocalContentColor.current,
                            )
                        },
                        headlineContent = { Text("Crossfade") },
                        supportingContent = {
                            Text(if (crossfadeOn) "${crossfadeDur}s" else context.core.t.Disabled)
                        },
                    )
                    if (crossfadeOn) {
                        Slider(
                            value = crossfadeDur.coerceIn(1, 12).toFloat(),
                            onValueChange = {
                                context.core.settings.crossfadeDuration.setValue(it.toInt())
                            },
                            valueRange = 1f..12f,
                            modifier = Modifier.padding(horizontal = 16.dp),
                        )
                    }
                    // BigCar: skip leading/trailing silence in songs (works with or without crossfade).
                    val skipSilenceOn by context.core.settings.skipSilence.flow.collectAsState()
                    ListItem(
                        modifier = Modifier.clickable {
                            context.core.settings.skipSilence.setValue(!skipSilenceOn)
                        },
                        leadingContent = {
                            Icon(
                                FaIcons.ContentCut,
                                null,
                                tint = if (skipSilenceOn) MaterialTheme.colorScheme.primary
                                else LocalContentColor.current,
                            )
                        },
                        headlineContent = { Text("Skip silence") },
                        supportingContent = {
                            Text(if (skipSilenceOn) "Trim start/end silence" else context.core.t.Disabled)
                        },
                    )
                    // BigCar: video visualization toggle (renders video files' picture).
                    val videoOn by context.core.settings.showVideo.flow.collectAsState()
                    ListItem(
                        modifier = Modifier.clickable {
                            context.core.settings.showVideo.setValue(!videoOn)
                        },
                        leadingContent = {
                            Icon(
                                FaIcons.Movie,
                                null,
                                tint = if (videoOn) MaterialTheme.colorScheme.primary
                                else LocalContentColor.current,
                            )
                        },
                        headlineContent = { Text("Video visualization") },
                        supportingContent = {
                            Text(if (videoOn) context.core.t.Enabled else context.core.t.Disabled)
                        },
                    )
                    ListItem(
                        modifier = Modifier.clickable {
                            closeBottomSheet()
                            context.core.radio.setPauseOnCurrentSongEnd(!pauseOnCurrentSongEnd)
                        },
                        leadingContent = {
                            Icon(
                                FaIcons.MotionPhotosPaused,
                                null,
                                tint = when {
                                    pauseOnCurrentSongEnd -> MaterialTheme.colorScheme.primary
                                    else -> LocalContentColor.current
                                }
                            )
                        },
                        headlineContent = {
                            Text(context.core.t.PauseOnCurrentSongEnd)
                        },
                        supportingContent = {
                            Text(
                                if (pauseOnCurrentSongEnd) context.core.t.Enabled
                                else context.core.t.Disabled
                            )
                        },
                    )
                    ListItem(
                        modifier = Modifier.clickable {
                            closeBottomSheet()
                            showSleepTimerDialog = !showSleepTimerDialog
                        },
                        leadingContent = {
                            Icon(
                                FaIcons.Timer,
                                null,
                                tint = when {
                                    hasSleepTimer -> MaterialTheme.colorScheme.primary
                                    else -> LocalContentColor.current
                                }
                            )
                        },
                        headlineContent = {
                            Text(context.core.t.SleepTimer)
                        },
                        supportingContent = {
                            Text(
                                if (hasSleepTimer) context.core.t.Enabled
                                else context.core.t.Disabled
                            )
                        },
                    )
                    ListItem(
                        modifier = Modifier.clickable {
                            closeBottomSheet()
                            showSpeedDialog = !showSpeedDialog
                        },
                        leadingContent = {
                            Icon(FaIcons.Speed, null)
                        },
                        headlineContent = {
                            Text(context.core.t.Speed)
                        },
                        supportingContent = {
                            Text("x${data.currentSpeed}")
                        },
                    )
                    ListItem(
                        modifier = Modifier.clickable {
                            closeBottomSheet()
                            showPitchDialog = !showPitchDialog
                        },
                        leadingContent = {
                            Icon(FaIcons.Speed, null)
                        },
                        headlineContent = {
                            Text(context.core.t.Pitch)
                        },
                        supportingContent = {
                            Text("x${data.currentPitch}")
                        },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                }
              }
            }
        }

        if (showSpectrumStyleDialog) {
            SpectrumStyleDialog(context) { showSpectrumStyleDialog = false }
        }
    }
}
