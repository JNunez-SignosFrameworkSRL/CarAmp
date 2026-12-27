package com.junior0310.caramp.ui.components

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.ui.helpers.ViewContext
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

// BigCar: a drag starting this close to the level grabs it and moves it at once.
private const val DRAG_GRAB_RANGE = 0.08f
private const val GLIDE_MAX_FRAME_SECONDS = 0.05f

/** BigCar: the volume change in progress: where it is going and how fast (volume per second). */
private class VolumeGlide {
    var job: Job? = null
    var goal = 0f
    var speed = 0f
}

/**
 * BigCar: vertical volume bar controlling the app's OWN software volume (radio.setAppVolume).
 * This attenuates our audio directly, so it works even on head units where the hardware/stream
 * volume doesn't respond. Drag or tap to set; shows a % label.
 */
@Composable
fun VerticalVolumeBar(
    context: ViewContext,
    modifier: Modifier = Modifier,
    awake: () -> Float = { 1f },
) {
    // BigCar: while this phone controls a TV box, the bar shows and sets the TV's volume.
    val localRatio by context.core.settings.appVolume.flow.collectAsState()
    val casting by context.core.remoteClient.casting.collectAsState()
    val boxState by context.core.remoteClient.state.collectAsState()
    val ratio = if (casting) boxState?.volume ?: localRatio else localRatio
    val percent = (ratio.coerceIn(0f, 1f) * 100).roundToInt()

    // BigCar: a tap glides to the new level (Settings.volumeTapDuration) instead of jumping, so a tap
    // far up or down the bar doesn't blast or cut the sound. A drag that starts away from the level
    // glides to the finger too (a tap that slips a little counts as a drag, and used to jump); one
    // that starts on the level, or has caught up with the finger, follows it at once.
    val scope = rememberCoroutineScope()
    val glide = remember { VolumeGlide() }

    fun ratioAt(y: Float, heightPx: Float) = (1f - (y / heightPx)).coerceIn(0f, 1f)

    fun setNow(target: Float) {
        glide.job?.cancel()
        context.core.radio.setAppVolume(target)
    }

    fun glideTo(target: Float) {
        val seconds = context.core.settings.volumeTapDuration.value
        // Controller mode: each step would be a network command to the TV; set it at once.
        if (seconds <= 0f || context.core.remoteClient.casting.value) {
            setNow(target)
            return
        }
        glide.job?.cancel()
        glide.goal = target
        glide.speed = abs(target - context.core.radio.appVolume) / seconds
        glide.job = scope.launch {
            var level = context.core.radio.appVolume
            var last = withFrameNanos { it }
            while (level != glide.goal) {
                val now = withFrameNanos { it }
                // A late frame must not turn into a jump.
                val elapsed = ((now - last) / 1_000_000_000f).coerceAtMost(GLIDE_MAX_FRAME_SECONDS)
                last = now
                val step = glide.speed * elapsed
                val left = glide.goal - level
                level = if (abs(left) <= step) glide.goal else level + sign(left) * step
                context.core.radio.setAppVolume(level)
            }
        }
    }

    fun dragStart(target: Float) {
        if (abs(target - context.core.radio.appVolume) <= DRAG_GRAB_RANGE) setNow(target)
        else glideTo(target)
    }

    fun dragTo(target: Float) {
        if (glide.job?.isActive != true) {
            setNow(target)
            return
        }
        // Still on its way: head for the finger, never taking longer than a tap would.
        val seconds = context.core.settings.volumeTapDuration.value.coerceAtLeast(0.1f)
        glide.goal = target
        glide.speed = maxOf(
            glide.speed,
            abs(target - context.core.radio.appVolume) / seconds,
        )
    }

    // BigCar: keep everything translucent over the spectrum/video — the whole track is faint,
    // the filled part is only slightly stronger, and the actual level reads as a thin marker line.
    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
    val fillColor = MaterialTheme.colorScheme.primary
    val levelFillColor = fillColor.copy(alpha = 0.25f)
    val markerColor = fillColor.copy(alpha = 0.85f)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            if (percent == 0) FaIcons.VolumeMute
            else FaIcons.VolumeUp,
            contentDescription = null,
            tint = fillColor,
            modifier = Modifier
                .idleAlpha(EDGE_BARS_IDLE_LABELS, awake)
                .size(22.dp),
        )
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .width(40.dp),
            contentAlignment = Alignment.Center,
        ) {
            val barHeight = maxHeight
            val heightPx = with(LocalDensity.current) { barHeight.toPx() }
            val clamped = ratio.coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(heightPx) {
                        detectTapGestures { offset -> glideTo(ratioAt(offset.y, heightPx)) }
                    }
                    .pointerInput(heightPx) {
                        detectVerticalDragGestures(
                            onDragStart = { offset -> dragStart(ratioAt(offset.y, heightPx)) },
                        ) { change, _ ->
                            change.consume()
                            dragTo(ratioAt(change.position.y, heightPx))
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                // Translucent full-height track.
                Box(
                    modifier = Modifier
                        .idleAlpha(EDGE_BARS_IDLE_TRACK, awake)
                        .width(8.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(trackColor),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    // Very faint fill up to the current level (subtle, not bright).
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(clamped)
                            .clip(RoundedCornerShape(4.dp))
                            .background(levelFillColor),
                    )
                }
                // Actual level: a thin horizontal marker line at the level height.
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = barHeight * (1f - clamped) - 2.dp)
                        .idleAlpha(EDGE_BARS_IDLE_MARKER, awake)
                        .width(30.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(markerColor),
                )
            }
        }
        Text(
            "$percent%",
            modifier = Modifier.idleAlpha(EDGE_BARS_IDLE_LABELS, awake),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        )
    }
}
