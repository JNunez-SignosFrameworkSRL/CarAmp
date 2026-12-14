package com.junior0310.caramp.ui.view.nowPlaying

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.ui.components.FullscreenSpectrum
import com.junior0310.caramp.ui.components.FullscreenVideo
import com.junior0310.caramp.ui.components.VideoFullscreen
import com.junior0310.caramp.ui.components.isVideo
import com.junior0310.caramp.ui.components.BrightnessUi
import com.junior0310.caramp.ui.components.EDGE_BAR_CLEARANCE
import com.junior0310.caramp.ui.components.EdgeBarsAnchor
import com.junior0310.caramp.ui.helpers.ScreenOrientation
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.view.NowPlayingData
import com.junior0310.caramp.ui.view.NowPlayingDefaults
import com.junior0310.caramp.ui.view.NowPlayingLyricsLayout
import com.junior0310.caramp.ui.view.NowPlayingStates
import com.junior0310.caramp.ui.view.NowPlayingView
import com.junior0310.caramp.ui.view.SourceRail
import kotlinx.coroutines.flow.MutableStateFlow

internal val defaultHorizontalPadding = 20.dp

// BigCar: side padding of the title and the main buttons. Where an edge bar sits on that side it
// grows to EDGE_BAR_CLEARANCE so the bar never covers them; otherwise defaultHorizontalPadding.
internal data class NowPlayingSideInsets(val start: Dp, val end: Dp)

internal val LocalNowPlayingSideInsets = androidx.compose.runtime.compositionLocalOf {
    NowPlayingSideInsets(defaultHorizontalPadding, defaultHorizontalPadding)
}

@Composable
private fun nowPlayingSideInsets(context: ViewContext, startBar: Boolean): NowPlayingSideInsets {
    val volumeBarOn by context.core.settings.nowPlayingVolumeBar.flow.collectAsState()
    val brightnessBarOn by context.core.settings.nowPlayingBrightnessBar.flow.collectAsState()
    return NowPlayingSideInsets(
        start = if (startBar && volumeBarOn) EDGE_BAR_CLEARANCE else defaultHorizontalPadding,
        end = if (brightnessBarOn) EDGE_BAR_CLEARANCE else defaultHorizontalPadding,
    )
}

// BigCar: width of the root-level volume/brightness edge bars (VolumeBar / BrightnessBar). The right
// one overlays the controls column, so the width check keeps the last button clear of it.
private val EDGE_BAR_WIDTH = 40.dp

// BigCar: landscape controls column (app bar, title, buttons, seek bar, bottom row). The part below
// the app bar scrolls vertically, so on a short split-screen window the bottom row (lyrics, repeat,
// shuffle, favorite, queue position) is never cut off. While everything fits it stays bottom-aligned
// as before.
@Composable
private fun NowPlayingLandscapeControls(
    context: ViewContext,
    data: NowPlayingData,
    states: NowPlayingStates,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        NowPlayingLandscapeAppBar(context, data.song)
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Bottom,
        ) {
            NowPlayingBodyContent(context, data)
            NowPlayingBodyBottomBar(context, data, states)
        }
    }
}

@Composable
fun NowPlayingBody(context: ViewContext, data: NowPlayingData) {
    val states = remember {
        NowPlayingStates(
            showLyrics = MutableStateFlow(
                data.lyricsLayout == NowPlayingLyricsLayout.ReplaceArtwork && NowPlayingDefaults.showLyrics
            ),
        )
    }

    val nowPlayingView by context.core.settings.nowPlayingView.flow.collectAsState()
    val controlsScale by context.core.settings.controlsScale.flow.collectAsState()

    // BigCar: tell the root-level BrightnessHost to show the right-edge brightness bar while the
    // now-playing screen (incl. its fullscreen views) is on screen.
    DisposableEffect(Unit) {
        BrightnessUi.barVisible.value = true
        onDispose {
            BrightnessUi.barVisible.value = false
            EdgeBarsAnchor.clear()
            // BigCar: leaving Now Playing also leaves the fullscreen video.
            VideoFullscreen.active.value = false
        }
    }

    // BigCar: remember the last fullscreen view so re-entering restores it.
    LaunchedEffect(nowPlayingView) {
        if (nowPlayingView != NowPlayingView.Normal) {
            context.core.settings.lastFullscreenView.setValue(nowPlayingView)
        }
    }

    data.run {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val orientation = ScreenOrientation.fromConstraints(this@BoxWithConstraints)

            Scaffold(
                modifier = Modifier.fillMaxSize(),
                topBar = {
                    if (orientation.isPortrait) {
                        NowPlayingAppBar(context, song)
                    }
                },
                bottomBar = {
                    // Feature 2: keep the home tabs reachable from normal now-playing (hidden in
                    // fullscreen), so you can jump straight to browsing tracks. BigCar: it is the
                    // same source rail as Home; picking a tab or source returns to Home on it.
                    if (nowPlayingView == NowPlayingView.Normal) {
                        SourceRail(context, inNowPlaying = true)
                    }
                },
                content = { contentPadding ->
                    Box(modifier = Modifier.padding(contentPadding)) {
                        when (orientation) {
                            ScreenOrientation.PORTRAIT -> CompositionLocalProvider(
                                LocalNowPlayingSideInsets provides
                                    nowPlayingSideInsets(context, startBar = true),
                            ) { Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    // BigCar: the edge bars start right under the top bar.
                                    .onGloballyPositioned {
                                        EdgeBarsAnchor.top.value = it.positionInWindow().y
                                    },
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .padding(bottom = 20.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    // BigCar: the volume bar is rendered by the root BrightnessHost
                                    // so both edge bars always share the same size and position.
                                    NowPlayingBodyCover(context, data, states, orientation)
                                }
                                Column {
                                    NowPlayingBodyContent(context, data)
                                    NowPlayingBodyBottomBar(context, data, states)
                                }
                            } }

                            // BigCar: a 50/50 split screen on the car gives a wide, short window. Side
                            // by side, the controls only get half the width and the buttons overflow
                            // off the right edge. When half the width can't fit them, drop the artwork
                            // and give the controls the full width.
                            ScreenOrientation.LANDSCAPE -> if (
                                this@BoxWithConstraints.maxWidth / 2 <
                                nowPlayingControlsMinWidth(data, controlsScale) + EDGE_BAR_WIDTH
                            ) {
                                // BigCar: full-width controls: clear both edge bars.
                                CompositionLocalProvider(
                                    LocalNowPlayingSideInsets provides
                                        nowPlayingSideInsets(context, startBar = true),
                                ) {
                                    NowPlayingLandscapeControls(
                                        context,
                                        data,
                                        states,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            } else Row(
                                modifier = Modifier.fillMaxSize(),
                                horizontalArrangement = Arrangement.SpaceAround,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .padding(top = 12.dp, bottom = 20.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    NowPlayingBodyCover(context, data, states, orientation)
                                }
                                // BigCar: controls on the right half: only the right bar is near.
                                CompositionLocalProvider(
                                    LocalNowPlayingSideInsets provides
                                        nowPlayingSideInsets(context, startBar = false),
                                ) {
                                    NowPlayingLandscapeControls(
                                        context,
                                        data,
                                        states,
                                        modifier = Modifier.weight(1f).fillMaxHeight(),
                                    )
                                }
                            }
                        }
                    }
                }
            )
            // BigCar: fullscreen spectrum as an IN-WINDOW overlay (inside the app window) so it never
            // covers the car head unit's bottom control panel.
            // BigCar: fullscreen video, same in-window approach; closes when the song is no video.
            val showVideo by context.core.settings.showVideo.flow.collectAsState()
            // BigCar: while this phone controls a TV box, no fullscreen picture or spectrum here (the
            // TV shows them); one that was open closes when the link starts.
            val casting by context.core.remoteClient.casting.collectAsState()
            LaunchedEffect(casting) {
                if (casting) {
                    VideoFullscreen.active.value = false
                    if (context.core.settings.nowPlayingView.value != NowPlayingView.Normal) {
                        context.core.settings.nowPlayingView.setValue(NowPlayingView.Normal)
                    }
                }
            }
            // BigCar: while a phone drives this TV, a video is always fullscreen (no controls): a
            // moment where the flag was reset (song change) must not drop the TV back to the
            // landscape Now Playing with its controls.
            val presenting by context.core.remoteServer.presenting.collectAsState()
            val videoFullscreen = (VideoFullscreen.active.value || presenting) && showVideo &&
                song.isVideo && !casting
            // In step both ways: the cover reads the flag to leave the surface to the fullscreen.
            LaunchedEffect(videoFullscreen) {
                VideoFullscreen.active.value = videoFullscreen
            }
            if (videoFullscreen && nowPlayingView == NowPlayingView.Normal) {
                FullscreenVideo(context, song) {
                    VideoFullscreen.active.value = false
                    // BigCar: leaving fullscreen on the TV ends the phone-driven picture-only mode.
                    context.core.remoteServer.stopPresenting()
                }
            }
            if (nowPlayingView != NowPlayingView.Normal && !casting) {
                FullscreenSpectrum(
                    context = context,
                    song = data.song,
                    withImage = nowPlayingView == NowPlayingView.ImageSpectrum,
                    onDismiss = {
                        context.core.settings.nowPlayingView.setValue(NowPlayingView.Normal)
                        context.core.remoteServer.stopPresenting()
                    },
                )
            }
        }
    }
}
