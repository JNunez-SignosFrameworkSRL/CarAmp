package com.junior0310.caramp.ui.view.nowPlaying

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.stations.Stations
import com.junior0310.caramp.ui.components.EdgeBarsAnchor
import com.junior0310.caramp.ui.components.MarqueeText
import com.junior0310.caramp.ui.components.SongDropdownMenu
import com.junior0310.caramp.ui.components.scaledBy
import com.junior0310.caramp.ui.helpers.FadeTransition
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.view.ArtistViewRoute
import com.junior0310.caramp.ui.view.NowPlayingButtonShape
import com.junior0310.caramp.ui.view.NowPlayingControlsLayout
import com.junior0310.caramp.ui.view.NowPlayingData
import com.junior0310.caramp.utils.DurationUtils

// BigCar: extra scale factor for the 5 main playback buttons (on top of the global content scale).
// BigCar: the live (radio) row keeps the seek bar's height so nothing below jumps.
private val LIVE_ROW_MIN_HEIGHT = 32.dp

// BigCar: pause before the Now Playing artists line scrolls (matches MarqueeText).
private const val MARQUEE_DELAY_MS = 1500

private val LocalControlsScale = androidx.compose.runtime.staticCompositionLocalOf { 1f }

// BigCar: "Button shape" = rounded rectangles. Each button keeps its circle's proportions (play >
// prev/next > folder) but is RECT_HEIGHT_RATIO as tall, and in the Traditional row they share the
// full width by the same proportions. The shorter play button leaves more height to the artwork.
private val LocalControlsRect = androidx.compose.runtime.staticCompositionLocalOf { false }
private const val RECT_HEIGHT_RATIO = 0.7f
private const val RECT_MIN_WIDTH_RATIO = 1.4f // width >= height x this when not stretched
private const val RECT_CORNER_PERCENT = 30
private const val RECT_ICON_MAX_RATIO = 0.7f // icon <= button height x this
private val RectControlsGap = 10.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun NowPlayingBodyContent(context: ViewContext, data: NowPlayingData) {
    val controlsScale by context.core.settings.controlsScale.flow.collectAsState()
    val titleScale by context.core.settings.nowPlayingTitleScale.flow.collectAsState()
    val buttonShape by context.core.settings.nowPlayingButtonShape.flow.collectAsState()

    androidx.compose.runtime.CompositionLocalProvider(
        LocalControlsScale provides controlsScale.coerceIn(0.5f, 3f),
        LocalControlsRect provides (buttonShape == NowPlayingButtonShape.RoundedRect),
    ) {
    data.run {
        Column {
            Row {
                AnimatedContent(
                    label = "now-playing-body-content",
                    modifier = Modifier.weight(1f),
                    targetState = song,
                    transitionSpec = {
                        FadeTransition.enterTransition()
                            .togetherWith(FadeTransition.exitTransition())
                    },
                ) { targetStateSong ->
                    // BigCar: side insets clear the volume / brightness edge bars.
                    val sideInsets = LocalNowPlayingSideInsets.current
                    Column(
                        modifier = Modifier.padding(start = sideInsets.start, end = sideInsets.end),
                    ) {
                        // BigCar: title on one line at the user's size; when it is wider than the
                        // slot it scrolls (same MarqueeText as the song lists).
                        val titleStyle = MaterialTheme.typography.headlineSmall
                            .copy(fontWeight = FontWeight.Bold)
                        MarqueeText(
                            targetStateSong.title,
                            style = titleStyle.scaledBy(titleScale.coerceIn(0.5f, 3f)),
                        )
                        if (targetStateSong.artists.isNotEmpty()) {
                            // BigCar: artists on one scrolling line too; each name stays tappable.
                            Row(modifier = Modifier.basicMarquee(
                                iterations = Int.MAX_VALUE,
                                initialDelayMillis = MARQUEE_DELAY_MS,
                                repeatDelayMillis = MARQUEE_DELAY_MS,
                            )) {
                                targetStateSong.artists.forEachIndexed { i, it ->
                                    Text(
                                        it,
                                        maxLines = 1,
                                        softWrap = false,
                                        modifier = Modifier.pointerInput(Unit) {
                                            detectTapGestures { _ ->
                                                context.navController.navigate(ArtistViewRoute(it))
                                            }
                                        },
                                    )
                                    if (i != targetStateSong.artists.size - 1) {
                                        Text(", ")
                                    }
                                }
                            }
                        }
                        // BigCar: a radio station shows the song it is playing (ICY title).
                        if (Stations.isStation(targetStateSong)) {
                            val stationNowPlaying by context.core.stations.nowPlaying.collectAsState()
                            stationNowPlaying[targetStateSong.id]?.let { onAir ->
                                Row(
                                    modifier = Modifier.padding(top = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        FaIcons.MusicNote,
                                        null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    MarqueeText(
                                        onAir,
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            color = MaterialTheme.colorScheme.primary,
                                        ),
                                    )
                                }
                            }
                        }
                        if (data.showSongAdditionalInfo) {
                            targetStateSong.toSamplingInfoString(context.core)?.let {
                                val localContentColor = LocalContentColor.current
                                Text(
                                    it,
                                    style = MaterialTheme.typography.labelSmall
                                        .copy(color = localContentColor.copy(alpha = 0.7f)),
                                    modifier = Modifier.padding(top = 4.dp),
                                )
                            }
                        }
                    }
                }
                // BigCar: the heart + song menu moved to the "Playing X of Y" bottom row — the
                // right-edge brightness bar overlapped them here. Title now gets the full width.
            }
            Spacer(modifier = Modifier.height(defaultHorizontalPadding + 8.dp))
            when (controlsLayout) {
                NowPlayingControlsLayout.CompactLeft -> NowPlayingCompactControls(
                    context,
                    data = data
                )

                NowPlayingControlsLayout.CompactRight -> NowPlayingCompactControls(
                    context,
                    data = data,
                    modifier = Modifier.align(Alignment.End)
                )

                NowPlayingControlsLayout.Traditional -> NowPlayingTraditionalControls(
                    context,
                    data = data,
                )
            }
            Spacer(modifier = Modifier.height(defaultHorizontalPadding + 8.dp))
            NowPlayingSeekBar(context)
            Spacer(modifier = Modifier.height(defaultHorizontalPadding))
        }
    }
    }
}

@Composable
fun NowPlayingCompactControls(
    context: ViewContext,
    data: NowPlayingData,
    modifier: Modifier = Modifier,
) {
    val sideInsets = LocalNowPlayingSideInsets.current
    Row(
        modifier = modifier.padding(start = sideInsets.start, end = sideInsets.end),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        NowPlayingPlayPauseButton(
            context,
            data = data,
            style = NowPlayingControlButtonStyle(
                color = NowPlayingControlButtonColor.Primary,
            ),
        )
        NowPlayingSkipPreviousButton(
            context,
            data = data,
            style = NowPlayingControlButtonStyle(
                color = NowPlayingControlButtonColor.Surface,
            ),
        )
        if (data.enableSeekControls) {
            NowPlayingFastRewindButton(
                context,
                data = data,
                style = NowPlayingControlButtonStyle(
                    color = NowPlayingControlButtonColor.Surface,
                ),
            )
            NowPlayingFastForwardButton(
                context,
                data = data,
                style = NowPlayingControlButtonStyle(
                    color = NowPlayingControlButtonColor.Surface,
                ),
            )
        }
        NowPlayingSkipNextButton(
            context,
            data = data,
            style = NowPlayingControlButtonStyle(
                color = NowPlayingControlButtonColor.Surface,
            ),
        )
    }
}

@Composable
fun NowPlayingTraditionalControls(context: ViewContext, data: NowPlayingData) {
    // BigCar: Poweramp-style Prev - Play/Pause - Next, all circled, play larger + filled accent.
    // SpaceBetween pins the folder buttons to the edges and distributes the rest evenly; because the
    // button set is symmetric, the play button stays centered at any button size.
    val rect = LocalControlsRect.current
    // BigCar: same side insets as the title, so the buttons stay between the edge bars.
    val sideInsets = LocalNowPlayingSideInsets.current
    Row(
        modifier = Modifier
            .padding(start = sideInsets.start, end = sideInsets.end)
            .fillMaxWidth(),
        horizontalArrangement = if (rect) {
            Arrangement.spacedBy(RectControlsGap)
        } else {
            Arrangement.SpaceBetween
        },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // BigCar: rectangles stretch to share the row width in proportion to their circle size.
        fun share(size: NowPlayingControlButtonSize) =
            if (rect) Modifier.weight(size.baseSize.value) else Modifier
        NowPlayingPreviousFolderButton(
            context,
            style = NowPlayingControlButtonStyle(
                color = NowPlayingControlButtonColor.Surface,
                size = NowPlayingControlButtonSize.Small,
            ),
            modifier = share(NowPlayingControlButtonSize.Small),
        )
        NowPlayingSkipPreviousButton(
            context,
            data = data,
            style = NowPlayingControlButtonStyle(
                color = NowPlayingControlButtonColor.Surface,
            ),
            modifier = share(NowPlayingControlButtonSize.Default),
        )
        if (data.enableSeekControls) {
            NowPlayingFastRewindButton(
                context,
                data = data,
                style = NowPlayingControlButtonStyle(
                    color = NowPlayingControlButtonColor.Surface,
                ),
                modifier = share(NowPlayingControlButtonSize.Default),
            )
        }
        NowPlayingPlayPauseButton(
            context,
            data = data,
            style = NowPlayingControlButtonStyle(
                color = NowPlayingControlButtonColor.SurfaceAccent,
                size = NowPlayingControlButtonSize.Large,
            ),
            modifier = share(NowPlayingControlButtonSize.Large),
        )
        if (data.enableSeekControls) {
            NowPlayingFastForwardButton(
                context,
                data = data,
                style = NowPlayingControlButtonStyle(
                    color = NowPlayingControlButtonColor.Surface,
                ),
                modifier = share(NowPlayingControlButtonSize.Default),
            )
        }
        NowPlayingSkipNextButton(
            context,
            data = data,
            style = NowPlayingControlButtonStyle(
                color = NowPlayingControlButtonColor.Surface,
            ),
            modifier = share(NowPlayingControlButtonSize.Default),
        )
        NowPlayingNextFolderButton(
            context,
            style = NowPlayingControlButtonStyle(
                color = NowPlayingControlButtonColor.Surface,
                size = NowPlayingControlButtonSize.Small,
            ),
            modifier = share(NowPlayingControlButtonSize.Small),
        )
    }
}

@Composable
fun NowPlayingSeekBar(context: ViewContext) {
    val playbackPosition by context.core.radio.observatory.playbackPosition.collectAsState()
    val queue by context.core.radio.observatory.queue.collectAsState()
    val queueIndex by context.core.radio.observatory.queueIndex.collectAsState()
    // BigCar: a radio station is live: no length and nothing to seek, so "LIVE" + time listened.
    val live = queue.getOrNull(queueIndex)?.let { Stations.isStationId(it) } == true

    Row(
        modifier = Modifier
            .padding(defaultHorizontalPadding, 0.dp)
            .heightIn(min = LIVE_ROW_MIN_HEIGHT)
            // BigCar: the edge bars end just above the seek bar.
            .onGloballyPositioned { EdgeBarsAnchor.bottom.value = it.positionInWindow().y },
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (live) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(MaterialTheme.colorScheme.primary, CircleShape),
            )
            Text(
                context.core.t.RadioLive,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary,
                ),
            )
            Spacer(modifier = Modifier.weight(1f))
            NowPlayingPlaybackPositionText(playbackPosition.played, Alignment.CenterEnd)
            return@Row
        }
        var seekRatio by remember { mutableStateOf<Float?>(null) }

        NowPlayingPlaybackPositionText(
            seekRatio?.let { it * playbackPosition.total }?.toLong()
                ?: playbackPosition.played,
            Alignment.CenterStart,
        )
        Box(modifier = Modifier.weight(1f)) {
            NowPlayingSeekBar(
                ratio = playbackPosition.ratio,
                bufferedRatio = playbackPosition.bufferedRatio,
                onSeekStart = {
                    seekRatio = 0f
                },
                onSeek = {
                    seekRatio = it
                },
                onSeekEnd = {
                    context.core.radio.seek((it * playbackPosition.total).toLong())
                    seekRatio = null
                },
                onSeekCancel = {
                    seekRatio = null
                },
            )
        }
        NowPlayingPlaybackPositionText(
            playbackPosition.total,
            Alignment.CenterEnd,
        )
    }
}

@Composable
private fun NowPlayingSeekBar(
    ratio: Float,
    bufferedRatio: Float?,
    onSeekStart: () -> Unit,
    onSeek: (Float) -> Unit,
    onSeekEnd: (Float) -> Unit,
    onSeekCancel: () -> Unit,
) {
    val sliderHeight = 12.dp
    val thumbSize = 12.dp
    val thumbSizeHalf = thumbSize.div(2)
    val trackHeight = 4.dp

    var dragging by remember { mutableStateOf(false) }
    var dragRatio by remember { mutableFloatStateOf(0f) }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .height(sliderHeight),
        contentAlignment = Alignment.Center,
    ) {
        val sliderWidth = this@BoxWithConstraints.maxWidth

        Box(
            modifier = Modifier
                .height(sliderHeight)
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectTapGestures(
                        onTap = { offset ->
                            val tapRatio = (offset.x / sliderWidth.toPx()).coerceIn(0f..1f)
                            onSeekEnd(tapRatio)
                        }
                    )
                }
                .pointerInput(Unit) {
                    var offsetX = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            offsetX = offset.x
                            dragging = true
                            onSeekStart()
                        },
                        onDragEnd = {
                            onSeekEnd(dragRatio)
                            offsetX = 0f
                            dragging = false
                            dragRatio = 0f
                        },
                        onDragCancel = {
                            onSeekCancel()
                            offsetX = 0f
                            dragging = false
                            dragRatio = 0f
                        },
                        onHorizontalDrag = { pointer, dragAmount ->
                            pointer.consume()
                            offsetX += dragAmount
                            dragRatio = (offsetX / sliderWidth.toPx()).coerceIn(0f..1f)
                            onSeek(dragRatio)
                        },
                    )
                }
        )
        Box(
            modifier = Modifier
                .padding(thumbSizeHalf, 0.dp)
                .height(trackHeight)
                .fillMaxWidth()
                .background(
                    MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(thumbSizeHalf)
                )
        ) {
            // BigCar: what a YouTube / SoundCloud song has buffered ahead, dimmed under the played part.
            bufferedRatio?.let {
                Box(
                    modifier = Modifier
                        .height(trackHeight)
                        .fillMaxWidth(it)
                        .background(
                            MaterialTheme.colorScheme.primary.copy(alpha = BUFFERED_ALPHA),
                            RoundedCornerShape(thumbSizeHalf)
                        )
                )
            }
            Box(
                modifier = Modifier
                    .height(trackHeight)
                    .fillMaxWidth(if (dragging) dragRatio else ratio)
                    .background(
                        MaterialTheme.colorScheme.primary,
                        RoundedCornerShape(thumbSizeHalf)
                    )
            )
        }
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .size(thumbSize)
                    .offset(
                        sliderWidth
                            .minus(thumbSizeHalf.times(2))
                            .times(if (dragging) dragRatio else ratio),
                        0.dp
                    )
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
            )
        }
    }
}

private const val BUFFERED_ALPHA = 0.35f

@Composable
private fun NowPlayingPlaybackPositionText(
    duration: Long,
    alignment: Alignment,
) {
    val textStyle = MaterialTheme.typography.labelMedium
    val durationFormatted = DurationUtils.formatMs(duration)

    Box(contentAlignment = alignment) {
        Text(
            "0".repeat(durationFormatted.length),
            style = textStyle.copy(color = Color.Transparent),
        )
        Text(
            durationFormatted,
            style = MaterialTheme.typography.labelMedium
        )
    }
}

@Composable
private fun NowPlayingPlayPauseButton(
    context: ViewContext,
    data: NowPlayingData,
    style: NowPlayingControlButtonStyle,
    modifier: Modifier = Modifier,
) {
    data.run {
        NowPlayingControlButton(
            style = style,
            modifier = modifier,
            icon = when {
                !isPlaying -> FaIcons.PlayArrow
                else -> FaIcons.Pause
            },
            onClick = {
                context.core.radio.shorty.playPause()
            }
        )
    }
}

@Composable
private fun NowPlayingSkipPreviousButton(
    context: ViewContext,
    data: NowPlayingData,
    style: NowPlayingControlButtonStyle,
    modifier: Modifier = Modifier,
) {
    data.run {
        NowPlayingControlButton(
            style = style,
            modifier = modifier,
            icon = FaIcons.SkipPrevious,
            onClick = {
                context.core.radio.shorty.previous()
            }
        )
    }
}

@Composable
private fun NowPlayingSkipNextButton(
    context: ViewContext,
    data: NowPlayingData,
    style: NowPlayingControlButtonStyle,
    modifier: Modifier = Modifier,
) {
    data.run {
        NowPlayingControlButton(
            style = style,
            modifier = modifier,
            icon = FaIcons.SkipNext,
            onClick = {
                context.core.radio.shorty.skip()
            }
        )
    }
}

@Composable
private fun NowPlayingFastRewindButton(
    context: ViewContext,
    data: NowPlayingData,
    style: NowPlayingControlButtonStyle,
    modifier: Modifier = Modifier,
) {
    data.run {
        NowPlayingControlButton(
            style = style,
            modifier = modifier,
            icon = FaIcons.FastRewind,
            onClick = {
                context.core.radio.shorty
                    .seekFromCurrent(-seekBackDuration)
            }
        )
    }
}

@Composable
private fun NowPlayingFastForwardButton(
    context: ViewContext,
    data: NowPlayingData,
    style: NowPlayingControlButtonStyle,
    modifier: Modifier = Modifier,
) {
    data.run {
        NowPlayingControlButton(
            style = style,
            modifier = modifier,
            icon = FaIcons.FastForward,
            onClick = {
                context.core.radio.shorty
                    .seekFromCurrent(seekForwardDuration)
            }
        )
    }
}

@Composable
private fun NowPlayingPreviousFolderButton(
    context: ViewContext,
    style: NowPlayingControlButtonStyle,
    modifier: Modifier = Modifier,
) {
    NowPlayingControlButton(
        style = style,
        modifier = modifier,
        icon = FaIcons.KeyboardDoubleArrowLeft,
        enabled = folderJumpEnabled(context),
        onClick = {
            context.core.radio.jumpToPreviousFolder()
        }
    )
}

// BigCar: folder jump follows the playing source (local folder / radio genre); a YouTube video
// has nothing to jump to, so the buttons dim. Recomposes when the current queue item changes.
@Composable
private fun folderJumpEnabled(context: ViewContext): Boolean {
    val queue by context.core.radio.observatory.queue.collectAsState()
    val queueIndex by context.core.radio.observatory.queueIndex.collectAsState()
    return context.core.radio.folderJumpSupported(queue.getOrNull(queueIndex))
}

@Composable
private fun NowPlayingNextFolderButton(
    context: ViewContext,
    style: NowPlayingControlButtonStyle,
    modifier: Modifier = Modifier,
) {
    NowPlayingControlButton(
        style = style,
        modifier = modifier,
        icon = FaIcons.KeyboardDoubleArrowRight,
        enabled = folderJumpEnabled(context),
        onClick = {
            context.core.radio.jumpToNextFolder()
        }
    )
}

private enum class NowPlayingControlButtonColor {
    Primary,
    Surface,
    // BigCar: grey circle (like Surface) but with an accent-tinted icon — used for a subtle play button.
    SurfaceAccent,
    Transparent,
}

// BigCar: base circle diameter per size (before the "Buttons size" scale). Shared by the buttons
// and by nowPlayingControlsMinWidth so the width check never drifts from what is drawn.
private enum class NowPlayingControlButtonSize(val baseSize: Dp) {
    Small(44.dp),
    Default(58.dp),
    Large(82.dp),
}

// BigCar: minimum gap between buttons when the row is squeezed (SpaceBetween can go down to 0).
private val MinControlsGap = 8.dp

// BigCar: the width the main controls row needs to fit without overflowing. NowPlayingBody uses it
// to switch to the compact layout (no artwork) when a split-screen window is too narrow for the
// artwork + controls side by side.
internal fun nowPlayingControlsMinWidth(data: NowPlayingData, controlsScale: Float): Dp {
    val scale = controlsScale.coerceIn(0.5f, 3f)
    val small = NowPlayingControlButtonSize.Small.baseSize
    val default = NowPlayingControlButtonSize.Default.baseSize
    val large = NowPlayingControlButtonSize.Large.baseSize
    val seekButtons = if (data.enableSeekControls) 2 else 0
    val (buttons, gap, count) = when (data.controlsLayout) {
        NowPlayingControlsLayout.Traditional -> Triple(
            small * 2 + default * (2 + seekButtons) + large,
            MinControlsGap,
            5 + seekButtons,
        )

        else -> Triple(default * (3 + seekButtons), 12.dp, 3 + seekButtons)
    }
    return buttons * scale + gap * (count - 1) + defaultHorizontalPadding * 2
}

private data class NowPlayingControlButtonStyle(
    val color: NowPlayingControlButtonColor,
    val size: NowPlayingControlButtonSize = NowPlayingControlButtonSize.Default,
)

@Composable
private fun NowPlayingControlButton(
    style: NowPlayingControlButtonStyle,
    icon: ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    // BigCar: a dimmed, untappable button (folder jump while playing a YouTube video).
    enabled: Boolean = true,
) {
    val enabledModifier = if (enabled) modifier else modifier.alpha(DISABLED_BUTTON_ALPHA)
    val backgroundColor = when (style.color) {
        NowPlayingControlButtonColor.Primary -> MaterialTheme.colorScheme.primary
        // BigCar: translucent light circle so secondary buttons stay visible on the pure-black theme.
        NowPlayingControlButtonColor.Surface -> LocalContentColor.current.copy(alpha = 0.16f)
        NowPlayingControlButtonColor.SurfaceAccent -> LocalContentColor.current.copy(alpha = 0.16f)
        NowPlayingControlButtonColor.Transparent -> Color.Transparent
    }
    val contentColor = when (style.color) {
        NowPlayingControlButtonColor.Primary -> MaterialTheme.colorScheme.onPrimary
        NowPlayingControlButtonColor.SurfaceAccent -> MaterialTheme.colorScheme.primary
        else -> LocalContentColor.current
    }
    // BigCar: 3 circle sizes — Small (folder jump) < Default (prev/next) < Large (play/pause).
    // Scaled by the user's "Buttons size" setting (on top of the global content scale).
    val scale = LocalControlsScale.current
    val buttonSize = style.size.baseSize * scale
    val iconSize = when (style.size) {
        NowPlayingControlButtonSize.Small -> 20.dp
        NowPlayingControlButtonSize.Default -> 28.dp
        NowPlayingControlButtonSize.Large -> 44.dp
    } * scale

    if (LocalControlsRect.current) {
        // BigCar: rounded rectangle, RECT_HEIGHT_RATIO of the circle's height. Width comes from the
        // caller (weight in the Traditional row) or falls back to height x RECT_MIN_WIDTH_RATIO.
        val height = buttonSize * RECT_HEIGHT_RATIO
        val shape = RoundedCornerShape(percent = RECT_CORNER_PERCENT)
        Box(
            modifier = enabledModifier
                .height(height)
                .widthIn(min = height * RECT_MIN_WIDTH_RATIO)
                .clip(shape)
                .background(backgroundColor)
                .clickable(enabled = enabled, onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                null,
                tint = contentColor,
                modifier = Modifier.size(minOf(iconSize, height * RECT_ICON_MAX_RATIO)),
            )
        }
        return
    }

    IconButton(
        modifier = enabledModifier
            .size(buttonSize)
            .background(backgroundColor, CircleShape),
        enabled = enabled,
        onClick = onClick,
    ) {
        Icon(
            icon,
            null,
            tint = contentColor,
            modifier = Modifier.size(iconSize),
        )
    }
}

private const val DISABLED_BUTTON_ALPHA = 0.35f
