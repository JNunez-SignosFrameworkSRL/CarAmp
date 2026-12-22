package com.junior0310.caramp.ui.view.nowPlaying

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.FilterQuality
import com.junior0310.caramp.ui.components.VideoFullscreen
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import coil.compose.AsyncImage
import com.junior0310.caramp.services.remote.RemoteServer
import com.junior0310.caramp.services.youtube.YouTube
import com.junior0310.caramp.services.groove.Song
import com.junior0310.caramp.ui.components.EDGE_BAR_CLEARANCE
import com.junior0310.caramp.ui.components.KeepScreenAwake
import com.junior0310.caramp.ui.components.LyricsText
import com.junior0310.caramp.ui.components.nextSpectrumLook
import com.junior0310.caramp.ui.components.SpectrumFullscreen
import com.junior0310.caramp.ui.components.SpectrumVisualizer
import com.junior0310.caramp.ui.components.VideoSurface
import com.junior0310.caramp.ui.components.isVideo
import com.junior0310.caramp.ui.components.TimedContentTextStyle
import com.junior0310.caramp.ui.components.swipeable
import com.junior0310.caramp.ui.helpers.FadeTransition
import com.junior0310.caramp.ui.helpers.ScreenOrientation
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.view.AlbumViewRoute
import com.junior0310.caramp.ui.view.NowPlayingData
import com.junior0310.caramp.ui.view.NowPlayingStates
import com.junior0310.caramp.ui.view.NowPlayingView

@Composable
fun NowPlayingBodyCover(
    context: ViewContext,
    data: NowPlayingData,
    states: NowPlayingStates,
    orientation: ScreenOrientation,
) {
    val showLyrics by states.showLyrics.collectAsState()

    // BigCar: the side padding is each content's own: the spectrum alone goes edge to edge.
    Box {
        AnimatedContent(
            label = "now-playing-body-cover",
            targetState = showLyrics,
            contentAlignment = Alignment.Center,
            transitionSpec = {
                val from = FadeTransition.enterTransition()
                val to = FadeTransition.exitTransition()
                from togetherWith to
            },
        ) { targetStateShowLyrics ->
            if (targetStateShowLyrics) {
                NowPlayingBodyCoverLyrics(context, orientation)
            } else {
                NowPlayingBodyCoverArtwork(context, data.song)
            }
        }
    }
}

@Composable
private fun NowPlayingBodyCoverLyrics(context: ViewContext, orientation: ScreenOrientation) {
    val keepScreenAwake by context.core.settings.lyricsKeepScreenAwake.flow.collectAsState()

    if (keepScreenAwake) {
        KeepScreenAwake()
    }
    
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(
                defaultHorizontalPadding,
                if (orientation == ScreenOrientation.LANDSCAPE) 0.dp else 8.dp
            )
            .background(
                MaterialTheme.colorScheme.surfaceContainer,
                RoundedCornerShape(12.dp),
            ),
        contentAlignment = Alignment.Center,
    ) {
        LyricsText(
            context,
            padding = PaddingValues(
                horizontal = 12.dp,
                vertical = 8.dp,
            ),
            style = TimedContentTextStyle.defaultStyle(
                textStyle = LocalTextStyle.current,
                contentColor = LocalContentColor.current,
            ),
        )
    }
}

// BigCar: aspect used until the player reports the real video size.
private const val DEFAULT_VIDEO_ASPECT = 16f / 9f

// BigCar: a full-width video lines up with the title and buttons: EDGE_BAR_CLEARANCE from the
// screen edge, minus the defaultHorizontalPadding the cover already has.
private val VIDEO_EDGE_BAR_INSET = EDGE_BAR_CLEARANCE - defaultHorizontalPadding

// BigCar: size of the cover, relative to its square, while this phone controls a TV.
private const val CASTING_COVER_SCALE = 0.5f

@Composable
private fun NowPlayingBodyCoverArtwork(context: ViewContext, song: Song) {
    val showSpectrum by context.core.settings.nowPlayingSpectrum.flow.collectAsState()
    // BigCar: while this phone controls a TV box the picture and the spectrum are the TV's: here
    // only the cover shows.
    val casting by context.core.remoteClient.casting.collectAsState()
    // BigCar: while a phone drives this TV the fullscreen picture covers Now Playing: the cover
    // makes no video surface of its own (it would take the video from the fullscreen one) and runs
    // no spectrum behind it.
    val presenting by context.core.remoteServer.presenting.collectAsState()

    // Normal now-playing: square art with a small spectrum overlay across the lower third.
    // (Image+Spectrum / Only-Spectrum are fullscreen presentations handled in Body.kt.)
    val showVideo by context.core.settings.showVideo.flow.collectAsState()
    val videoSize by context.core.radio.videoSize.collectAsState()
    val volumeBarOn by context.core.settings.nowPlayingVolumeBar.flow.collectAsState()
    val brightnessBarOn by context.core.settings.nowPlayingBrightnessBar.flow.collectAsState()
    val videoShown = showVideo && song.isVideo && !SpectrumFullscreen.active.value &&
        !VideoFullscreen.active.value && !casting && !presenting
    // Spectrum stands down while the fullscreen spectrum is up (only one Visualizer per session).
    // BigCar: on a TV it is never drawn over a video either: the picture is the point there, and
    // redrawing the spectrum on top of every video frame is too much for the box (laggy video).
    val isTelevision = remember { RemoteServer.isTelevision(context.activity) }
    val spectrumOn = showSpectrum && !SpectrumFullscreen.active.value && !casting && !presenting &&
        !(isTelevision && videoShown)

    // BigCar: only the spectrum, over the whole area and up to both screen edges. The volume and
    // brightness bars are drawn by the root BrightnessHost, so they stay on top of it.
    val spectrumOnly by context.core.settings.nowPlayingSpectrumOnly.flow.collectAsState()
    if (showSpectrum && spectrumOnly && !casting && !presenting) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (!SpectrumFullscreen.active.value) {
                NowPlayingSpectrumPanel(
                    context,
                    Modifier
                        .fillMaxSize()
                        .clipToBounds()
                        .songSwipes(context),
                )
            }
        }
        return
    }

    BoxWithConstraints(modifier = Modifier.padding(horizontal = defaultHorizontalPadding)) {
        val dimension = min(this@BoxWithConstraints.maxHeight, this@BoxWithConstraints.maxWidth)
        // BigCar: a video used to be letterboxed inside the square, so on the tall car screen a
        // 16:9 picture only got the square's width (~55% of the screen). It now gets a box of its
        // own aspect ratio across the full width (minus the edge bars), capped by the height.
        val boxModifier = if (videoShown) {
            val (vw, vh) = videoSize
            val aspect = if (vw > 0 && vh > 0) vw.toFloat() / vh else DEFAULT_VIDEO_ASPECT
            val inset = if (volumeBarOn || brightnessBarOn) VIDEO_EDGE_BAR_INSET else 0.dp
            val width = (this@BoxWithConstraints.maxWidth - inset * 2).coerceAtLeast(0.dp)
            Modifier.size(width, min(this@BoxWithConstraints.maxHeight, width / aspect))
        } else {
            Modifier.size(dimension)
        }
        // BigCar: in controller mode the picture is only a reminder of what plays on the TV: it
        // shows at CASTING_COVER_SCALE, centered in the same square, so nothing else moves.
        Box(modifier = boxModifier, contentAlignment = Alignment.Center) {
            NowPlayingArtworkImage(
                context,
                song,
                if (casting) Modifier.fillMaxSize(CASTING_COVER_SCALE) else Modifier.fillMaxSize(),
            )
            if (spectrumOn) {
                NowPlayingSpectrumPanel(
                    context,
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .fillMaxHeight(0.30f)
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                )
            }
        }
    }
}

@Composable
private fun NowPlayingArtworkImage(context: ViewContext, song: Song, modifier: Modifier) {
    val showVideo by context.core.settings.showVideo.flow.collectAsState()
    val casting by context.core.remoteClient.casting.collectAsState()
    // BigCar: a phone driving this TV = the fullscreen video owns the surface (see the artwork above).
    val presenting by context.core.remoteServer.presenting.collectAsState()
    // BigCar: for video files, render the video picture instead of album art
    // (only when this now-playing artwork is actually visible, to avoid two surfaces at once).
    // BigCar: the fullscreen video takes the surface over while it is up (one surface at a time).
    if (showVideo && song.isVideo && !SpectrumFullscreen.active.value &&
        !VideoFullscreen.active.value && !casting && !presenting
    ) {
        // BigCar: no expand button on the picture any more; the top bar's fullscreen button
        // already opens the fullscreen video (it was shown twice).
        VideoSurface(
            context = context,
            modifier = modifier.clip(RoundedCornerShape(12.dp)),
        )
        return
    }

    AnimatedContent(
        label = "now-playing-body-cover-artwork",
        modifier = modifier,
        targetState = song,
        transitionSpec = {
            FadeTransition.enterTransition()
                .togetherWith(FadeTransition.exitTransition())
        },
    ) { targetStateSong ->
        AsyncImage(
            targetStateSong
                .createArtworkImageRequest(context.core)
                .build(),
            null,
            // BigCar: a YouTube thumbnail is 16:9; Crop cut the sides off in the square. Fit shows
            // all of it (video off = still image, like a local song's cover).
            contentScale = if (YouTube.isYouTube(targetStateSong)) ContentScale.Fit
            else ContentScale.Crop,
            filterQuality = FilterQuality.High,
            modifier = Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(12.dp))
                .songSwipes(context)
                .pointerInput(Unit) {
                    detectTapGestures { _ ->
                        context.core.groove.album
                            .getIdFromSong(song)
                            ?.let {
                                context.navController.navigate(AlbumViewRoute(it))
                            }
                    }
                }
        )
    }
}

// BigCar: swipe left / right = next / previous song; up / down = next / previous folder, like the
// fullscreen spectrum background. Shared by the cover and the spectrum alone.
private fun Modifier.songSwipes(context: ViewContext) = swipeable(
    minimumDragAmount = 100f,
    onSwipeLeft = {
        if (context.core.radio.canJumpToNext()) context.core.radio.jumpToNext()
    },
    onSwipeRight = {
        if (context.core.radio.canJumpToPrevious()) context.core.radio.jumpToPrevious()
    },
    onSwipeUp = {
        if (context.core.radio.canJumpToNextFolder()) context.core.radio.jumpToNextFolder()
    },
    onSwipeDown = {
        if (context.core.radio.canJumpToPreviousFolder()) context.core.radio.jumpToPreviousFolder()
    },
)

@Composable
private fun NowPlayingSpectrumPanel(context: ViewContext, modifier: Modifier) {
    SpectrumVisualizer(
        context = context,
        // BigCar: tap the spectrum to change it (next color, or a new Random mix); long-press to go fullscreen.
        modifier = modifier.pointerInput(Unit) {
            detectTapGestures(
                onTap = { nextSpectrumLook(context) },
                onLongPress = {
                    context.core.settings.nowPlayingView.setValue(
                        context.core.settings.lastFullscreenView.value
                    )
                },
            )
        },
    )
}
