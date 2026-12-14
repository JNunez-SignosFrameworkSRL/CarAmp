package com.junior0310.caramp.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.groove.Song
import com.junior0310.caramp.services.remote.RemoteServer
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons
import com.junior0310.caramp.utils.DurationUtils
import kotlinx.coroutines.delay

/** BigCar: how the fullscreen video uses the screen. */
enum class VideoScale { Fit, Fill }

/** BigCar: whether the fullscreen video is up, so the Now Playing cover releases the surface. */
object VideoFullscreen {
    val active = mutableStateOf(false)
}

private const val CONTROLS_HIDE_MS = 4000L

/**
 * BigCar: fullscreen video as an IN-WINDOW overlay (not a Dialog), like [FullscreenSpectrum], so
 * the car's bottom control panel stays visible; the picture also stops above the configured bottom
 * gap. Tap shows/hides the controls (they hide by themselves after 4 s). Back or the compress
 * button returns to Now Playing. Fit letterboxes; Fill crops to the screen (saved setting).
 */
@Composable
fun FullscreenVideo(context: ViewContext, song: Song, onDismiss: () -> Unit) {
    val radio = context.core.radio
    val scale by context.core.settings.videoScale.flow.collectAsState()
    val isPlaying by radio.observatory.isPlaying.collectAsState()
    val position by radio.observatory.playbackPosition.collectAsState()
    val bottomGap by context.core.settings.fullscreenBottomGap.flow.collectAsState()
    // BigCar: while a phone drives this TV (remote control) only the picture shows; the controls
    // still come up when the screen is touched / a key is pressed.
    val remoteDriven by context.core.remoteServer.presenting.collectAsState()
    var showControls by remember { mutableStateOf(!remoteDriven) }
    // BigCar: a TV box plays the video through a SurfaceView (see VideoSurface `direct`).
    val isTelevision = remember { RemoteServer.isTelevision(context.activity) }
    var interaction by remember { mutableIntStateOf(0) }

    BackHandler(onBack = onDismiss)
    LaunchedEffect(showControls, interaction, isPlaying) {
        // Stay visible while paused, so the play button is right there.
        if (showControls && isPlaying) {
            delay(CONTROLS_HIDE_MS)
            showControls = false
        }
    }
    // A new song: show its title and controls for a moment.
    LaunchedEffect(song.id) {
        if (remoteDriven) return@LaunchedEffect
        showControls = true
        interaction++
    }

    fun touched() {
        interaction++
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(Unit) {
                detectTapGestures {
                    showControls = !showControls
                    interaction++
                }
            },
    ) {
        VideoSurface(
            context = context,
            fill = scale == VideoScale.Fill,
            direct = isTelevision,
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .padding(bottom = bottomGap.coerceIn(0, 400).dp),
        )

        AnimatedVisibility(
            visible = showControls,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize(),
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top: exit, title, Fit/Fill.
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.75f), Color.Transparent)
                            )
                        )
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(modifier = Modifier.size(64.dp), onClick = onDismiss) {
                        Icon(
                            FaIcons.FullscreenExit,
                            null,
                            tint = Color.White,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            song.title,
                            style = MaterialTheme.typography.titleLarge.copy(
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                            ),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        song.artists.firstOrNull()?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    color = Color.White.copy(alpha = 0.75f),
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                    // BigCar: switch to the fullscreen spectrum (its last style).
                    IconButton(
                        modifier = Modifier.size(64.dp),
                        onClick = {
                            VideoFullscreen.active.value = false
                            context.core.settings.nowPlayingView.setValue(
                                context.core.settings.lastFullscreenView.value
                            )
                        },
                    ) {
                        Icon(
                            FaIcons.GraphicEq,
                            null,
                            tint = Color.White,
                            modifier = Modifier.size(30.dp),
                        )
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    FilledTonalButton(
                        modifier = Modifier.height(56.dp),
                        onClick = {
                            touched()
                            context.core.settings.videoScale.setValue(
                                if (scale == VideoScale.Fit) VideoScale.Fill else VideoScale.Fit
                            )
                        },
                    ) {
                        // Shows the mode a tap switches to.
                        val next = if (scale == VideoScale.Fit) VideoScale.Fill else VideoScale.Fit
                        Icon(
                            if (next == VideoScale.Fill) FaIcons.AspectFill else FaIcons.AspectFit,
                            null,
                            modifier = Modifier.size(24.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            if (next == VideoScale.Fill) context.core.t.VideoFill
                            else context.core.t.VideoFit,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }

                // Center: previous, play/pause, next. Sized from the width so the row always fits
                // (a narrow phone in portrait cut the side buttons off).
                BoxWithConstraints(modifier = Modifier.align(Alignment.Center).fillMaxWidth()) {
                    val side = minOf(80.dp, maxWidth * 0.2f)
                    val middle = minOf(104.dp, maxWidth * 0.26f)
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(minOf(40.dp, maxWidth * 0.06f)),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        VideoControlButton(FaIcons.SkipPrevious, side) {
                            touched()
                            if (radio.canJumpToPrevious()) radio.jumpToPrevious()
                        }
                        VideoControlButton(
                            if (isPlaying) FaIcons.Pause else FaIcons.PlayArrow,
                            middle,
                        ) {
                            touched()
                            radio.shorty.playPause()
                        }
                        VideoControlButton(FaIcons.SkipNext, side) {
                            touched()
                            if (radio.canJumpToNext()) radio.jumpToNext()
                        }
                    }
                }

                // Bottom (above the gap): progress and times.
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(bottom = bottomGap.coerceIn(0, 400).dp)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))
                            )
                        )
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                ) {
                    // Plain bar: Material's split indicator looked full with the orange track.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.White.copy(alpha = 0.3f)),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(position.ratio.coerceIn(0f, 1f))
                                .fillMaxHeight()
                                .background(MaterialTheme.colorScheme.primary),
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            DurationUtils.formatMs(position.played),
                            style = MaterialTheme.typography.titleMedium.copy(color = Color.White),
                        )
                        Spacer(modifier = Modifier.weight(1f))
                        Text(
                            DurationUtils.formatMs(position.total),
                            style = MaterialTheme.typography.titleMedium.copy(color = Color.White),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun VideoControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    size: Dp,
    onClick: () -> Unit,
) {
    IconButton(
        modifier = Modifier
            .size(size)
            .background(Color.Black.copy(alpha = 0.45f), CircleShape),
        onClick = onClick,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.42f))
    }
}

