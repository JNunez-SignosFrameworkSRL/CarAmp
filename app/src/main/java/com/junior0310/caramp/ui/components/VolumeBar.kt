package com.junior0310.caramp.ui.components

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.ui.helpers.ViewContext
import kotlin.math.roundToInt

/**
 * BigCar: vertical volume bar controlling the app's OWN software volume (radio.setAppVolume).
 * This attenuates our audio directly, so it works even on head units where the hardware/stream
 * volume doesn't respond. Drag or tap to set; shows a % label.
 */
@Composable
fun VerticalVolumeBar(
    context: ViewContext,
    modifier: Modifier = Modifier,
) {
    // BigCar: while this phone controls a TV box, the bar shows and sets the TV's volume.
    val localRatio by context.core.settings.appVolume.flow.collectAsState()
    val casting by context.core.remoteClient.casting.collectAsState()
    val boxState by context.core.remoteClient.state.collectAsState()
    val ratio = if (casting) boxState?.volume ?: localRatio else localRatio
    val percent = (ratio.coerceIn(0f, 1f) * 100).roundToInt()

    // BigCar: a tap glides to the new level (Settings.volumeTapDuration) instead of jumping, so a tap far up
    // or down the bar doesn't blast or cut the sound. Dragging stays immediate (it is already
    // gradual), and a new tap or drag takes over from wherever the glide is.
    val scope = rememberCoroutineScope()
    val ramp = remember { mutableStateOf<Job?>(null) }

    fun ratioAt(y: Float, heightPx: Float) = (1f - (y / heightPx)).coerceIn(0f, 1f)

    fun applyFromY(y: Float, heightPx: Float) {
        ramp.value?.cancel()
        context.core.radio.setAppVolume(ratioAt(y, heightPx))
    }

    fun glideFromY(y: Float, heightPx: Float) {
        ramp.value?.cancel()
        val target = ratioAt(y, heightPx)
        // Controller mode: each step would be a network command to the TV; set it at once.
        if (context.core.remoteClient.casting.value) {
            context.core.radio.setAppVolume(target)
            return
        }
        val durationMs = (context.core.settings.volumeTapDuration.value * 1000).roundToInt()
        if (durationMs <= 0) {
            context.core.radio.setAppVolume(target)
            return
        }
        ramp.value = scope.launch {
            // Linear: an even pace, without the quick middle of the default easing.
            Animatable(context.core.radio.appVolume).animateTo(
                target,
                tween(durationMs, easing = LinearEasing),
            ) {
                context.core.radio.setAppVolume(value)
            }
        }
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
            modifier = Modifier.size(22.dp),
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
                    .pointerInput(Unit) {
                        detectTapGestures { offset -> glideFromY(offset.y, heightPx) }
                    }
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { change, _ ->
                            change.consume()
                            applyFromY(change.position.y, heightPx)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                // Translucent full-height track.
                Box(
                    modifier = Modifier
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
                        .width(30.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(markerColor),
                )
            }
        }
        Text(
            "$percent%",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        )
    }
}
