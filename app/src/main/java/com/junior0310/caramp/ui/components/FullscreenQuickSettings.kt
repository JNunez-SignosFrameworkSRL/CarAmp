package com.junior0310.caramp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.view.NowPlayingView

/**
 * BigCar: translucent quick-settings drawer of the fullscreen spectrum: shape, colors, bar count,
 * sensitivity, options and cycle mode, all editable without leaving fullscreen.
 *
 * Laid out vertically: every group wraps into rows (no sideways scrolling), so all the options are
 * visible by scrolling the drawer up and down. Its drags are consumed here, so moving a slider no
 * longer reaches the fullscreen swipe that changes the song.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FullscreenQuickSettings(
    context: ViewContext,
    modifier: Modifier = Modifier,
    onInteract: () -> Unit = {},
) {
    val t = context.core.t
    val accent = MaterialTheme.colorScheme.primary
    val styleSetting by context.core.settings.spectrumStyle.flow.collectAsState()
    val cycle by context.core.settings.spectrumCycle.flow.collectAsState()
    val barCount by context.core.settings.spectrumBarCount.flow.collectAsState()
    val rounded by context.core.settings.spectrumBarsRounded.flow.collectAsState()
    val gain by context.core.settings.spectrumGain.flow.collectAsState()
    val bottomGap by context.core.settings.fullscreenBottomGap.flow.collectAsState()
    val peakHold by context.core.settings.spectrumPeakHold.flow.collectAsState()
    val mirror by context.core.settings.spectrumMirror.flow.collectAsState()
    val mirrorH by context.core.settings.spectrumMirrorH.flow.collectAsState()
    val random by context.core.settings.spectrumRandom.flow.collectAsState()
    val shapeSetting by context.core.settings.spectrumShape.flow.collectAsState()
    val legacyWave by context.core.settings.spectrumWave.flow.collectAsState()
    val shape = currentSpectrumShape(shapeSetting, legacyWave)
    val nowPlayingView by context.core.settings.nowPlayingView.flow.collectAsState()
    val sliderColors = SliderDefaults.colors(
        thumbColor = Color.White.copy(alpha = 0.5f),
        activeTrackColor = Color.White.copy(alpha = 0.25f),
        inactiveTrackColor = Color.White.copy(alpha = 0.12f),
    )
    val chipColors = FilterChipDefaults.filterChipColors(
        labelColor = Color.White.copy(alpha = 0.75f),
        selectedContainerColor = accent,
        selectedLabelColor = Color.White,
    )
    val label: @Composable (String) -> Unit = {
        Text(it, style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.6f))
    }

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(Color.Black.copy(alpha = 0.6f))
            // Any pointer activity on the pane (down, drag-move, up) counts as interaction, so the
            // auto-hide timer always restarts from the LATEST touch — even mid-slider-drag.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        awaitPointerEvent(PointerEventPass.Initial)
                        onInteract()
                    }
                }
            }
            // Consume taps so tapping the pane doesn't exit fullscreen.
            .pointerInput(Unit) { detectTapGestures {} }
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Shape.
        label(t.SpectrumShapeTitle)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SpectrumShape.entries.forEach { s ->
                FilterChip(
                    selected = !random && shape == s,
                    onClick = {
                        selectSpectrumShape(context, s)
                        context.core.settings.spectrumRandom.setValue(false)
                    },
                    label = { Text(s.label(context)) },
                    colors = chipColors,
                )
            }
        }

        // Colors: swatches wrap into rows.
        label(t.SpectrumColorsTitle)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            SPECTRUM_STYLE_NAMES.indices.forEach { index ->
                val selected = styleSetting.mod(SPECTRUM_STYLE_COUNT) == index
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .border(
                            if (selected) 2.dp else 1.dp,
                            if (selected) Color.White else Color.White.copy(alpha = 0.25f),
                            RoundedCornerShape(4.dp),
                        )
                        .clickable {
                            context.core.settings.spectrumStyle.setValue(index)
                            context.core.settings.spectrumCycle.setValue(SpectrumCycle.Off)
                        }
                        .width(54.dp)
                        .height(26.dp),
                ) {
                    val cells = 8
                    for (b in 0 until cells) {
                        val frac = b.toFloat() / (cells - 1)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight()
                                .background(spectrumBarColor(index, frac, accent)),
                        )
                    }
                }
            }
        }

        // Bar count (density for the other shapes).
        label(t.SpectrumBarsX(barCount.coerceIn(8, 96).toString()))
        Slider(
            value = barCount.coerceIn(8, 96).toFloat(),
            onValueChange = { context.core.settings.spectrumBarCount.setValue(it.toInt()) },
            valueRange = 8f..96f,
            colors = sliderColors,
            modifier = Modifier.fillMaxWidth(),
        )

        // Sensitivity / gain.
        label(t.SpectrumSensitivityX("%.1f".format(gain.coerceIn(0.5f, 3f))))
        Slider(
            value = gain.coerceIn(0.5f, 3f),
            onValueChange = { context.core.settings.spectrumGain.setValue(it) },
            valueRange = 0.5f..3f,
            colors = sliderColors,
            modifier = Modifier.fillMaxWidth(),
        )

        // Options.
        label(t.SpectrumOptionsTitle)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Image on/off: switches image+spectrum vs spectrum-only.
            FilterChip(
                selected = nowPlayingView == NowPlayingView.ImageSpectrum,
                onClick = {
                    context.core.settings.nowPlayingView.setValue(
                        if (nowPlayingView == NowPlayingView.ImageSpectrum) NowPlayingView.OnlySpectrum
                        else NowPlayingView.ImageSpectrum
                    )
                },
                label = { Text(t.SpectrumImage) },
                colors = chipColors,
            )
            FilterChip(
                selected = rounded,
                onClick = { context.core.settings.spectrumBarsRounded.setValue(true) },
                label = { Text(t.SpectrumRounded) },
                colors = chipColors,
            )
            FilterChip(
                selected = !rounded,
                onClick = { context.core.settings.spectrumBarsRounded.setValue(false) },
                label = { Text(t.SpectrumSquare) },
                colors = chipColors,
            )
            FilterChip(
                selected = peakHold,
                onClick = { context.core.settings.spectrumPeakHold.setValue(!peakHold) },
                label = { Text(t.SpectrumPeak) },
                colors = chipColors,
            )
            FilterChip(
                selected = mirror,
                onClick = { context.core.settings.spectrumMirror.setValue(!mirror) },
                label = { Text(t.SpectrumMirrorV) },
                colors = chipColors,
            )
            FilterChip(
                selected = mirrorH,
                onClick = { context.core.settings.spectrumMirrorH.setValue(!mirrorH) },
                label = { Text(t.SpectrumMirrorH) },
                colors = chipColors,
            )
            FilterChip(
                selected = random,
                onClick = { context.core.settings.spectrumRandom.setValue(!random) },
                label = { Text(t.SpectrumRandom) },
                colors = chipColors,
            )
        }

        // Cycle.
        label(t.SpectrumCycleTitle)
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            SpectrumCycle.entries.forEach { c ->
                FilterChip(
                    selected = cycle == c,
                    onClick = { context.core.settings.spectrumCycle.setValue(c) },
                    label = { Text(c.label(context)) },
                    colors = chipColors,
                )
            }
        }

        // When cycling "Per time", let the interval be set right here.
        if (cycle == SpectrumCycle.PerTime) {
            val seconds by context.core.settings.spectrumCycleSeconds.flow.collectAsState()
            label(t.SpectrumChangeEveryX(formatInterval(seconds)))
            Slider(
                value = seconds.coerceIn(5, 120).toFloat(),
                onValueChange = {
                    context.core.settings.spectrumCycleSeconds.setValue(it.toInt())
                },
                valueRange = 5f..120f,
                steps = 22, // 5s increments (5..120)
                colors = sliderColors,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        // Bottom gap — reserves space at the bottom of the spectrum so it stops above the car's
        // bottom OS control strip. Live preview: the spectrum lifts as you drag. Kept last.
        label(t.SpectrumBottomGapX(bottomGap.coerceIn(0, 400).toString()))
        Slider(
            value = bottomGap.coerceIn(0, 400).toFloat(),
            onValueChange = { context.core.settings.fullscreenBottomGap.setValue(it.toInt()) },
            valueRange = 0f..400f,
            colors = sliderColors,
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp),
        )
    }
}
