package com.junior0310.caramp.ui.components

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.ui.helpers.ViewContext

@Composable
fun SpectrumStyleDialog(context: ViewContext, onDismissRequest: () -> Unit) {
    val t = context.core.t
    val style by context.core.settings.spectrumStyle.flow.collectAsState()
    val shapeSetting by context.core.settings.spectrumShape.flow.collectAsState()
    val legacyWave by context.core.settings.spectrumWave.flow.collectAsState()
    val shape = currentSpectrumShape(shapeSetting, legacyWave)
    val cycle by context.core.settings.spectrumCycle.flow.collectAsState()
    val accent = MaterialTheme.colorScheme.primary

    AlertDialog(
        onDismissRequest = onDismissRequest,
        confirmButton = {
            TextButton(onClick = onDismissRequest) { Text(t.Done) }
        },
        title = { Text(t.SpectrumStyleTitle) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                // BigCar: shape (bars, wave, neon glow, rings, ...), one per row.
                Text(
                    t.SpectrumShapeTitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(4.dp))
                SpectrumShape.entries.forEach { s ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { selectSpectrumShape(context, s) }
                            .padding(vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(s.label(context), modifier = Modifier.weight(1f))
                        if (s == shape) {
                            Icon(
                                FaIcons.CheckCircle,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    t.SpectrumCycleTitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    SpectrumCycle.entries.forEach { c ->
                        FilterChip(
                            selected = cycle == c,
                            onClick = { context.core.settings.spectrumCycle.setValue(c) },
                            label = { Text(c.label(context)) },
                        )
                    }
                }
                if (cycle == SpectrumCycle.PerTime) {
                    val seconds by context.core.settings.spectrumCycleSeconds.flow.collectAsState()
                    Spacer(Modifier.height(8.dp))
                    Text(
                        t.SpectrumChangeEveryX(formatInterval(seconds)),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Slider(
                        value = seconds.coerceIn(5, 120).toFloat(),
                        onValueChange = {
                            context.core.settings.spectrumCycleSeconds.setValue(it.toInt())
                        },
                        valueRange = 5f..120f,
                        steps = 22, // 5s increments (5..120)
                    )
                }
                Spacer(Modifier.height(14.dp))
                // BigCar: bar count (fewer = wider bars).
                val barCount by context.core.settings.spectrumBarCount.flow.collectAsState()
                Text(
                    t.SpectrumBarsX(barCount.coerceIn(8, 96).toString()),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Slider(
                    value = barCount.coerceIn(8, 96).toFloat(),
                    onValueChange = {
                        context.core.settings.spectrumBarCount.setValue(it.toInt())
                    },
                    valueRange = 8f..96f,
                )
                // BigCar: bar tops rounded vs squared.
                val rounded by context.core.settings.spectrumBarsRounded.flow.collectAsState()
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = rounded,
                        onClick = { context.core.settings.spectrumBarsRounded.setValue(true) },
                        label = { Text(t.SpectrumRounded) },
                    )
                    FilterChip(
                        selected = !rounded,
                        onClick = { context.core.settings.spectrumBarsRounded.setValue(false) },
                        label = { Text(t.SpectrumSquare) },
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    t.SpectrumColorsTitle,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.height(6.dp))
                SPECTRUM_STYLE_NAMES.indices.forEach { index ->
                    val name = spectrumStyleLabel(context, index)
                    val selected = (style.mod(SPECTRUM_STYLE_COUNT)) == index
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                context.core.settings.spectrumStyle.setValue(index)
                                // Picking a style implies "keep it" unless the user re-enables cycling.
                                context.core.settings.spectrumCycle.setValue(SpectrumCycle.Off)
                            }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        // Color preview: a mini spectrum of this style.
                        Row(
                            modifier = Modifier
                                .width(84.dp)
                                .height(22.dp)
                                .clip(RoundedCornerShape(4.dp)),
                        ) {
                            val n = 10
                            for (b in 0 until n) {
                                val frac = b.toFloat() / (n - 1)
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                        .background(spectrumBarColor(index, frac, accent)),
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Text(name, modifier = Modifier.weight(1f))
                        if (selected) {
                            Icon(
                                FaIcons.CheckCircle,
                                null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                }
            }
        },
    )
}

internal fun formatInterval(seconds: Int): String {
    val s = seconds.coerceAtLeast(1)
    return when {
        s < 60 -> "${s}s"
        s % 60 == 0 -> "${s / 60}m"
        else -> "${s / 60}m ${s % 60}s"
    }
}
