package com.junior0310.caramp.ui.components

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.junior0310.caramp.services.groove.Song
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.view.NowPlayingView
import kotlinx.coroutines.delay

/** BigCar: while true, the small now-playing overlay spectrum stands down so only one Visualizer runs. */
object SpectrumFullscreen {
    val active = mutableStateOf(false)
    // Bumped to ask the visualizer to reshuffle the random look (fullscreen tap while Random is on).
    val reshuffle = mutableStateOf(0)
}

/**
 * BigCar: fullscreen spectrum rendered as an IN-WINDOW overlay (not a Dialog), so it never extends
 * past the app's window — the car head unit's bottom control panel stays visible.
 * Single tap = next effect (or reshuffle if Random); long press = back to normal.
 */
@Composable
fun FullscreenSpectrum(
    context: ViewContext,
    song: Song?,
    withImage: Boolean,
    onDismiss: () -> Unit,
) {
    DisposableEffect(Unit) {
        SpectrumFullscreen.active.value = true
        onDispose { SpectrumFullscreen.active.value = false }
    }

    val random by context.core.settings.spectrumRandom.flow.collectAsState()
    // BigCar: bottom boundary for the spectrum content so it stops above the car's bottom OS strip.
    val bottomGap by context.core.settings.fullscreenBottomGap.flow.collectAsState()
    val bottomGapDp = bottomGap.coerceIn(0, 400).dp
    // BigCar: only show the image half when the CURRENT song actually has something to show —
    // a real cover, or a video file (whose picture we render). A plain song without artwork
    // auto-falls back to spectrum-only; the next song WITH a cover shows image+spectrum again.
    val showVideoSetting by context.core.settings.showVideo.flow.collectAsState()
    // BigCar: a YouTube video (or SoundCloud track) has its thumbnail (cover art) as artwork.
    val hasVisual = song?.coverFile != null ||
        song?.let { context.core.newPipeSourceOf(it.id)?.getThumbnailUri(it.id) } != null ||
        (showVideoSetting && song?.isVideo == true)
    val effectiveWithImage = withImage && hasVisual
    // Feature 3: vertical-drag zoom of the fullscreen image (may overflow its bounds).
    var imageZoom by remember { mutableStateOf(1f) }
    var showPane by remember { mutableStateOf(false) }
    var interaction by remember { mutableStateOf(0) }
    // #8: auto-hide the settings pane after a few seconds of no interaction.
    LaunchedEffect(showPane, interaction) {
        if (showPane) {
            delay(8000)
            showPane = false
        }
    }
    // #3: flash the song title over the spectrum when the track changes.
    var showTitle by remember { mutableStateOf(false) }
    LaunchedEffect(song?.id) {
        if (song != null) {
            showTitle = true
            delay(4500)
            showTitle = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(random) {
                detectTapGestures(
                    // Single tap: next effect (sequential), or reshuffle when Random is on.
                    onTap = {
                        if (random) {
                            SpectrumFullscreen.reshuffle.value++
                        } else {
                            val next = (context.core.settings.spectrumStyle.value + 1)
                                .mod(SPECTRUM_STYLE_COUNT)
                            context.core.settings.spectrumStyle.setValue(next)
                            context.core.settings.spectrumCycle.setValue(SpectrumCycle.Off)
                        }
                    },
                    // Long press: back to the normal now-playing view.
                    onLongPress = { onDismiss() },
                )
            }
            // BigCar: background swipes. Horizontal = prev/next SONG (two fingers = FOLDER, kept);
            // vertical = FOLDER (up = next, down = previous). A gesture that a child already used
            // (a settings slider, the drawer's scroll, the image zoom) is ignored: before, moving
            // a slider in the settings drawer also changed the song.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val startX = down.position.x
                        val startY = down.position.y
                        var lastX = startX
                        var lastY = startY
                        var maxPointers = 1
                        var usedByChild = down.isConsumed
                        while (true) {
                            val event = awaitPointerEvent()
                            if (event.changes.any { it.isConsumed }) usedByChild = true
                            val pressedCount = event.changes.count { it.pressed }
                            if (pressedCount == 0) break
                            maxPointers = maxOf(maxPointers, pressedCount)
                            val active = event.changes.firstOrNull { it.id == down.id && it.pressed }
                                ?: event.changes.firstOrNull { it.pressed }
                            if (active != null) {
                                lastX = active.position.x
                                lastY = active.position.y
                            }
                            val primary = event.changes.firstOrNull { it.id == down.id }
                            if (primary != null && !primary.pressed) break
                        }
                        val dx = lastX - startX
                        val dy = lastY - startY
                        val radio = context.core.radio
                        if (usedByChild) continue
                        if (kotlin.math.abs(dy) >= SWIPE_MIN_PX && kotlin.math.abs(dy) > kotlin.math.abs(dx) * 1.3f) {
                            if (dy < 0f) {
                                if (radio.canJumpToNextFolder()) radio.jumpToNextFolder()
                            } else {
                                if (radio.canJumpToPreviousFolder()) radio.jumpToPreviousFolder()
                            }
                            continue
                        }
                        if (kotlin.math.abs(dx) >= SWIPE_MIN_PX && kotlin.math.abs(dx) > kotlin.math.abs(dy)) {
                            val forward = dx <= 0f
                            if (maxPointers >= 2) {
                                if (forward) {
                                    if (radio.canJumpToNextFolder()) radio.jumpToNextFolder()
                                } else {
                                    if (radio.canJumpToPreviousFolder()) radio.jumpToPreviousFolder()
                                }
                            } else {
                                if (forward) {
                                    if (radio.canJumpToNext()) radio.jumpToNext()
                                } else {
                                    if (radio.canJumpToPrevious()) radio.jumpToPrevious()
                                }
                            }
                        }
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        if (effectiveWithImage && song != null) {
            val showVideo = context.core.settings.showVideo.value
            val playbackPos by context.core.radio.observatory.playbackPosition.collectAsState()
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    // Start just below the OS status bar (no more solid top bar).
                    .statusBarsPadding()
                    .padding(top = 8.dp),
            ) {
                // Image/video area. Tap = play/pause, long-press = exit, vertical drag = zoom
                // (Feature 3: the image may overflow its bounds; the spectrum below draws on top).
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .graphicsLayer {
                            scaleX = imageZoom
                            scaleY = imageZoom
                        }
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = {
                                    val radio = context.core.radio
                                    if (radio.isPlaying) radio.pause() else radio.resume()
                                },
                                onLongPress = { onDismiss() },
                            )
                        }
                        .pointerInput(Unit) {
                            detectVerticalDragGestures { change, amount ->
                                change.consume()
                                // Drag up grows the image, down shrinks it.
                                imageZoom = (imageZoom - amount / 700f).coerceIn(0.6f, 3f)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    // Feature 4: random-motion transition when the track changes.
                    val variant = remember(song.id) { kotlin.random.Random.nextInt(6) }
                    AnimatedContent(
                        targetState = song,
                        transitionSpec = { randomArtTransition(variant) },
                        label = "fullscreen-art",
                    ) { s ->
                        if (showVideo && s.isVideo) {
                            // BigCar: for video files, render the video picture instead of album art.
                            VideoSurface(
                                context = context,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(12.dp),
                            )
                        } else {
                            AsyncImage(
                                s.createArtworkImageRequest(context.core).build(),
                                null,
                                contentScale = ContentScale.Fit,
                                filterQuality = FilterQuality.High,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(12.dp),
                            )
                        }
                    }
                }
                // Feature 1: subtle progress bar under the image (position within the track).
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 5.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(Color.White.copy(alpha = 0.15f)),
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(playbackPos.ratio.coerceIn(0f, 1f))
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(2.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.8f)),
                    )
                }
                // Only the spectrum honors the bottom gap; the image/video above stays full sized.
                SpectrumVisualizer(
                    context = context,
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 6.dp)
                        .padding(top = 12.dp, bottom = 12.dp + bottomGapDp),
                )
            }
        } else {
            SpectrumVisualizer(
                context = context,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 6.dp)
                    .padding(top = 16.dp, bottom = 16.dp + bottomGapDp),
            )
        }

        // BigCar: the volume bar is rendered by the root BrightnessHost (same size/position as
        // the brightness bar on every view).

        // BigCar #3: song-title flash on track change. Just below the OS status bar.
        AnimatedVisibility(
            visible = showTitle,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 10.dp, start = 24.dp, end = 72.dp),
            enter = fadeIn(),
            exit = fadeOut(),
        ) {
            song?.let {
                Text(
                    it.title,
                    color = Color.White.copy(alpha = 0.92f),
                    // BigCar: ~50% smaller than before so long titles don't dominate the screen.
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = MaterialTheme.typography.headlineSmall.fontSize * 0.5f,
                    ),
                    textAlign = TextAlign.Center,
                )
            }
        }

        // BigCar: while a phone is presenting on this screen (remote control), the TV shows only the
        // picture: no floating buttons.
        val presenting by context.core.remoteServer.presenting.collectAsState()

        // BigCar: single FLOATING circular settings button (no solid top bar, so the spectrum gets
        // the full height). The image on/off toggle now lives inside the drawer.
        if (!presenting) IconButton(
            onClick = {
                showPane = !showPane
                interaction++
            },
            modifier = Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(8.dp)
                .size(48.dp)
                .background(
                    Color.Black.copy(alpha = if (showPane) 0.55f else 0.35f),
                    CircleShape,
                ),
        ) {
            Icon(
                FaIcons.Tune,
                null,
                tint = Color.White.copy(alpha = if (showPane) 0.95f else 0.7f),
                modifier = Modifier.size(28.dp),
            )
        }

        // BigCar: for a video, a second floating button switches to the fullscreen video (the
        // video's own top bar has the way back here), so the two fullscreen views swap in one tap.
        if (!presenting && showVideoSetting && song?.isVideo == true) {
            IconButton(
                onClick = {
                    VideoFullscreen.active.value = true
                    onDismiss()
                },
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 8.dp, bottom = 8.dp, end = 64.dp)
                    .size(48.dp)
                    .background(Color.Black.copy(alpha = 0.35f), CircleShape),
            ) {
                Icon(
                    FaIcons.Movie,
                    null,
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(26.dp),
                )
            }
        }

        // BigCar: quick-settings as a RIGHT-SIDE DRAWER, pinned in the middle vertical band —
        // below the top control bar and above the car's bottom OS control strip — so it can never
        // overlap either. Slides in from the right when the gear is tapped.
        AnimatedVisibility(
            visible = showPane,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
        ) {
            FullscreenQuickSettings(
                context = context,
                onInteract = { interaction++ },
                modifier = Modifier
                    .statusBarsPadding()
                    .padding(top = 62.dp, bottom = 140.dp, end = 8.dp)
                    .width(320.dp)
                    .fillMaxHeight(),
            )
        }
    }
}

// BigCar: how far a finger must travel on the fullscreen background to count as a swipe.
private const val SWIPE_MIN_PX = 120f

// Feature 4: a randomly-chosen motion transition for the fullscreen artwork on track change.
private fun randomArtTransition(variant: Int): ContentTransform {
    val d = 520
    return when (variant) {
        0 -> (slideInHorizontally(tween(d)) { it } + fadeIn(tween(d))) togetherWith
                (slideOutHorizontally(tween(d)) { -it } + fadeOut(tween(d)))

        1 -> (slideInHorizontally(tween(d)) { -it } + fadeIn(tween(d))) togetherWith
                (slideOutHorizontally(tween(d)) { it } + fadeOut(tween(d)))

        2 -> (slideInVertically(tween(d)) { it } + fadeIn(tween(d))) togetherWith
                (slideOutVertically(tween(d)) { -it } + fadeOut(tween(d)))

        3 -> (slideInVertically(tween(d)) { -it } + fadeIn(tween(d))) togetherWith
                (slideOutVertically(tween(d)) { it } + fadeOut(tween(d)))

        4 -> (scaleIn(tween(d), initialScale = 0.7f) + fadeIn(tween(d))) togetherWith
                (scaleOut(tween(d), targetScale = 1.25f) + fadeOut(tween(d)))

        else -> fadeIn(tween(d)) togetherWith fadeOut(tween(d))
    }
}
