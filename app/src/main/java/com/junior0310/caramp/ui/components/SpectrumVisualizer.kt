package com.junior0310.caramp.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.media.audiofx.Visualizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.junior0310.caramp.ui.helpers.ViewContext
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.roundToInt

const val SPECTRUM_BAR_COUNT_DEFAULT = 48
const val SPECTRUM_BAR_COUNT_MIN = 8
const val SPECTRUM_BAR_COUNT_MAX = 96

// BigCar: a capture older than this is old sound: some devices stop sending them, others repeat the last.
private const val CAPTURE_STALE_NANOS = 400_000_000L

// BigCar: peak level (millibels; 0 = full scale) under which it counts as silence. The FFT is scaled up to
// use its whole range, so without this near-silence draws tall bars.
private const val SILENCE_PEAK_MB = -6500

/** BigCar: true once this device has reported a real level; one that never does is not trusted. */
private var levelMeterWorks = false

/**
 * BigCar: real-time output-mix spectrum, Poweramp-style. Taps the global audio session (0) with
 * [Visualizer], reduces the FFT to [BAR_COUNT] log-spaced bars, and draws them on a [Canvas] with
 * fast-attack / slow-decay smoothing. Requires RECORD_AUDIO (gated behind an in-place prompt).
 */
@Composable
fun SpectrumVisualizer(
    context: ViewContext,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.primary,
) {
    val isPlaying by context.core.radio.observatory.isPlaying.collectAsState()

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                context.activity,
                Manifest.permission.RECORD_AUDIO,
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> hasPermission = granted }

    // Re-attach when the track changes (each song gets a fresh MediaPlayer + session id).
    val queueIndex by context.core.radio.observatory.queueIndex.collectAsState()

    // BigCar: "Random" show randomizes style, bar count and mirror. Reshuffle timing follows the
    // cycle mode (Fixed = once, Song = per track, Time = every interval) — wired up below.
    val random by context.core.settings.spectrumRandom.flow.collectAsState()
    // The mix lives in SpectrumLook, shared with the fullscreen spectrum.

    // BigCar: number of bars is user-configurable (fewer bars = wider bars).
    val userBarCount by context.core.settings.spectrumBarCount.flow.collectAsState()
    val barCount = (if (random) SpectrumLook.bars else userBarCount)
        .coerceIn(SPECTRUM_BAR_COUNT_MIN, SPECTRUM_BAR_COUNT_MAX)

    // BigCar: shape. An old "Wave" switch still shows as the Wave shape until a shape is picked.
    val shapeSetting by context.core.settings.spectrumShape.flow.collectAsState()
    val legacyWave by context.core.settings.spectrumWave.flow.collectAsState()
    val userShape = if (legacyWave && shapeSetting == SpectrumShape.Bars) SpectrumShape.Wave else shapeSetting
    val drawShape = if (random) SpectrumLook.shape else userShape
    // Bars / Wave draw one value per bar; the other shapes sample a fixed-resolution spectrum and
    // use the bar count only as their density.
    val dataCount = if (drawShape.usesBarCount) barCount else SPECTRUM_SHAPE_RESOLUTION
    val startNanos = remember { System.nanoTime() }

    // Latest raw FFT bytes, written by the (background) capture callback. Kept independent of barCount
    // so changing the bar count does NOT re-attach the Visualizer (which caused flicker).
    val fftHolder = remember { arrayOfNulls<ByteArray>(1) }
    // When that capture arrived (System.nanoTime).
    val fftAt = remember { LongArray(1) }
    // Smoothed bar heights we actually draw (re-sized only when barCount changes).
    var bars by remember(dataCount) { mutableStateOf(FloatArray(dataCount)) }

    // Single Visualizer handle. Attaching is RETRIED because it can briefly fail while another
    // instance (now-playing overlay vs. fullscreen) is still releasing the same audio session.
    val holder = remember { arrayOfNulls<Visualizer>(1) }

    fun release() {
        try {
            holder[0]?.enabled = false
            holder[0]?.release()
        } catch (_: Throwable) {
        }
        holder[0] = null
        fftHolder[0] = null
    }

    LaunchedEffect(isPlaying, hasPermission, queueIndex) {
        release()
        // Attach to OUR player's session (not the global mix 0, which stays IDLE on Samsung).
        val sessionId = context.core.radio.audioSessionId
        if (isPlaying && hasPermission && sessionId != null && sessionId != 0) {
            var attempt = 0
            while (attempt < 6 && holder[0] == null) {
                try {
                    val v = Visualizer(sessionId)
                    try {
                        v.captureSize = Visualizer.getCaptureSizeRange()[1]
                        val metered = v.setMeasurementMode(Visualizer.MEASUREMENT_MODE_PEAK_RMS) ==
                            Visualizer.SUCCESS
                        val level = Visualizer.MeasurementPeakRms()
                        fun isSilence(vz: Visualizer): Boolean {
                            if (!metered) return false
                            return try {
                                if (vz.getMeasurementPeakRms(level) != Visualizer.SUCCESS) return false
                                val silent = level.mPeak < SILENCE_PEAK_MB
                                if (!silent) levelMeterWorks = true
                                silent && levelMeterWorks
                            } catch (_: Throwable) {
                                false
                            }
                        }
                        v.setDataCaptureListener(
                            object : Visualizer.OnDataCaptureListener {
                                override fun onWaveFormDataCapture(
                                    vz: Visualizer?, waveform: ByteArray?, samplingRate: Int,
                                ) = Unit

                                override fun onFftDataCapture(
                                    vz: Visualizer?, fft: ByteArray?, samplingRate: Int,
                                ) {
                                    if (vz == null || fft == null) return
                                    fftHolder[0] = if (isSilence(vz)) null else fft.copyOf()
                                    fftAt[0] = System.nanoTime()
                                }
                            },
                            Visualizer.getMaxCaptureRate(),
                            false, // waveform
                            true,  // fft
                        )
                        v.enabled = true
                        holder[0] = v
                    } catch (err: Throwable) {
                        try {
                            v.release()
                        } catch (_: Throwable) {
                        }
                        throw err
                    }
                } catch (err: Throwable) {
                    attempt++
                    delay(150)
                }
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose { release() }
    }

    // Peak-hold caps (slow-falling), re-sized with barCount.
    var peakBars by remember(dataCount) { mutableStateOf(FloatArray(dataCount)) }

    // Frame loop: bucket the latest FFT into barCount bars, apply gain, ease toward it, track peaks.
    LaunchedEffect(isPlaying, hasPermission, dataCount) {
        val target = FloatArray(dataCount)
        val peaks = FloatArray(dataCount)
        val peakHoldFrames = IntArray(dataCount) // frames left to hold each peak line before it falls
        while (true) {
            withFrameNanos {
                val gain = context.core.settings.spectrumGain.value.coerceIn(0.25f, 4f)
                // BigCar: only what is sounding now: old captures and streams waiting for data draw nothing.
                val fft = fftHolder[0]?.takeIf {
                    System.nanoTime() - fftAt[0] < CAPTURE_STALE_NANOS && context.core.radio.isSounding
                }
                if (isPlaying && hasPermission && fft != null) {
                    computeBars(fft, target)
                } else {
                    java.util.Arrays.fill(target, 0f)
                }
                val cur = bars
                if (cur.size == dataCount) {
                    val next = FloatArray(dataCount)
                    for (i in 0 until dataCount) {
                        val t = (target[i] * gain).coerceIn(0f, 1f)
                        next[i] = if (t > cur[i]) t else cur[i] * 0.86f + t * 0.14f
                        // Peak line: jump up to a new max, HOLD for ~1.2s, then fall slowly.
                        when {
                            next[i] >= peaks[i] -> {
                                peaks[i] = next[i]
                                peakHoldFrames[i] = 72
                            }
                            peakHoldFrames[i] > 0 -> peakHoldFrames[i]--
                            else -> peaks[i] = (peaks[i] * 0.95f - 0.003f).coerceAtLeast(0f)
                        }
                    }
                    bars = next
                    peakBars = peaks.copyOf()
                }
            }
        }
    }

    // BigCar: color style + how it cycles (fixed / per song / per time).
    val styleSetting by context.core.settings.spectrumStyle.flow.collectAsState()
    val cycle by context.core.settings.spectrumCycle.flow.collectAsState()
    val cycleSeconds by context.core.settings.spectrumCycleSeconds.flow.collectAsState()
    // BigCar: paused music also pauses the timed changes; the wait starts over on resume.
    LaunchedEffect(cycle, cycleSeconds, isPlaying) {
        if (isPlaying && cycle == SpectrumCycle.PerTime) {
            while (true) {
                delay(cycleSeconds.coerceAtLeast(1) * 1000L)
                SpectrumLook.timeTick++
            }
        }
    }
    val effectiveStyle = when (cycle) {
        SpectrumCycle.Off -> styleSetting
        SpectrumCycle.PerSong -> styleSetting + queueIndex.coerceAtLeast(0)
        SpectrumCycle.PerTime -> styleSetting + SpectrumLook.timeTick
    }

    // Random reshuffle timing follows the cycle mode: Fixed = pick once, Song = per track, Time = per interval.
    LaunchedEffect(random, if (cycle == SpectrumCycle.PerSong) queueIndex else 0) {
        SpectrumLook.shuffleFor(
            when {
                !random -> null
                cycle == SpectrumCycle.PerSong -> queueIndex
                else -> 0
            }
        )
    }
    LaunchedEffect(random, cycle, cycleSeconds, isPlaying) {
        if (isPlaying && random && cycle == SpectrumCycle.PerTime) {
            while (true) {
                delay(cycleSeconds.coerceAtLeast(1) * 1000L)
                SpectrumLook.shuffle()
            }
        }
    }
    val barsRounded by context.core.settings.spectrumBarsRounded.flow.collectAsState()
    val peakHold by context.core.settings.spectrumPeakHold.flow.collectAsState()
    val mirror by context.core.settings.spectrumMirror.flow.collectAsState()
    val mirrorH by context.core.settings.spectrumMirrorH.flow.collectAsState()
    // Random show overrides ALL visual features (shape, style, mirrorV/H, rounded, peak).
    val drawStyle = if (random) SpectrumLook.style else effectiveStyle
    val effectiveMirror = if (random) SpectrumLook.mirror else mirror
    val effectiveMirrorH = if (random) SpectrumLook.mirrorH else mirrorH
    val effectiveWave = drawShape == SpectrumShape.Wave
    val effectiveRounded = if (random) SpectrumLook.rounded else barsRounded
    val effectivePeak = if (random) SpectrumLook.peak else peakHold

    Box(modifier = modifier, contentAlignment = Alignment.BottomCenter) {
        if (!hasPermission) {
            Text(
                text = "◈ " + context.core.t.SpectrumTapToEnable,
                style = MaterialTheme.typography.labelMedium,
                color = color,
                modifier = Modifier
                    .padding(8.dp)
                    .clickable {
                        permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                    },
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val n = bars.size
                val gap = size.width * 0.02f / n
                val barWidth = (size.width - gap * (n + 1)) / n

                // MirrorH: reflect left/right along the frequency axis. Each x-position pulls its
                // data from a folded index so bass sits in the CENTER and treble at both outer edges.
                // Without it, positions map straight through.
                val centerI = (n - 1) / 2f
                fun dataIndex(i: Int): Int {
                    if (!effectiveMirrorH || n < 2) return i
                    val distFrac = if (centerI > 0f) abs(i - centerI) / centerI else 0f
                    return (distFrac * (n - 1)).roundToInt().coerceIn(0, n - 1)
                }

                if (!drawShape.usesBarCount) {
                    // MirrorH puts the bass in the middle for the linear shapes.
                    val data = if (effectiveMirrorH && !drawShape.isRing) mirrorCenter(bars) else bars
                    val peaks = if (effectiveMirrorH && !drawShape.isRing) mirrorCenter(peakBars) else peakBars
                    drawSpectrumShape(
                        drawShape,
                        SpectrumFrame(
                            data = data,
                            peaks = peaks,
                            density = barCount,
                            time = ((System.nanoTime() - startNanos) / 1_000_000_000.0).toFloat(),
                            showPeaks = effectivePeak,
                            palette = { frac, alpha ->
                                spectrumBarColor(drawStyle, frac, color).copy(alpha = alpha)
                            },
                        ),
                    )
                    return@Canvas
                }

                if (effectiveWave) {
                    // Wave line: connect the tops of the (would-be) bars into a smooth stroked line,
                    // colored by the selected palette. Center mode draws a symmetric top+bottom wave.
                    val strokePx = (size.height * 0.014f).coerceIn(3f, 9f)
                    val brush = Brush.horizontalGradient(
                        listOf(
                            spectrumBarColor(drawStyle, 0f, color),
                            spectrumBarColor(drawStyle, 0.5f, color),
                            spectrumBarColor(drawStyle, 1f, color),
                        )
                    )
                    val strokeStyle = Stroke(
                        width = strokePx,
                        cap = StrokeCap.Round,
                        join = StrokeJoin.Round,
                    )
                    fun buildPath(dir: Int): Path {
                        val p = Path()
                        for (i in 0 until n) {
                            val cx = gap + barWidth / 2f + i * (barWidth + gap)
                            val amp = bars[dataIndex(i)].coerceIn(0f, 1f) * size.height *
                                    if (effectiveMirror) 0.5f else 1f
                            val baseY = if (effectiveMirror) size.height / 2f else size.height
                            val y = baseY - dir * amp
                            if (i == 0) p.moveTo(cx, y) else p.lineTo(cx, y)
                        }
                        return p
                    }
                    drawPath(buildPath(1), brush, style = strokeStyle)
                    if (effectiveMirror) drawPath(buildPath(-1), brush, style = strokeStyle)
                    return@Canvas
                }

                val radius =
                    if (effectiveRounded) CornerRadius(barWidth / 2, barWidth / 2) else CornerRadius.Zero
                val capThickness = (size.height * 0.012f).coerceIn(2f, 8f)
                val peaksLocal = peakBars
                var x = gap
                for (i in 0 until n) {
                    val di = dataIndex(i)
                    val frac = if (n > 1) di.toFloat() / (n - 1) else 0f
                    val barColor = spectrumBarColor(drawStyle, frac, color)
                    val h = (bars[di].coerceIn(0f, 1f)) * size.height
                    if (h > 1f) {
                        // Center/mirror mode grows the bar from the middle; otherwise from the bottom.
                        val top = if (effectiveMirror) (size.height - h) / 2f else size.height - h
                        drawRoundRect(
                            color = barColor,
                            topLeft = Offset(x, top),
                            size = Size(barWidth, h),
                            cornerRadius = radius,
                        )
                    }
                    if (effectivePeak && peaksLocal.size == n) {
                        val ph = peaksLocal[di].coerceIn(0f, 1f) * size.height
                        if (ph > 1f) {
                            val capTop = if (effectiveMirror) (size.height - ph) / 2f else size.height - ph
                            drawRoundRect(
                                color = barColor,
                                topLeft = Offset(x, (capTop - capThickness).coerceAtLeast(0f)),
                                size = Size(barWidth, capThickness),
                                cornerRadius = radius,
                            )
                        }
                    }
                    x += barWidth + gap
                }
            }
        }
    }
}

/** Copy of [src] laid out with index 0 (bass) in the middle and the top end at both edges. */
private fun mirrorCenter(src: FloatArray): FloatArray {
    val n = src.size
    if (n < 2) return src
    val center = (n - 1) / 2f
    return FloatArray(n) { i -> src[((abs(i - center) / center) * (n - 1)).roundToInt().coerceIn(0, n - 1)] }
}

/** Reduce a Visualizer FFT byte buffer to [out].size log-spaced, log-scaled bar magnitudes (0..1). */
private fun computeBars(fft: ByteArray, out: FloatArray) {
    val bins = fft.size / 2
    if (bins < 2) return
    val barCount = out.size
    for (i in 0 until barCount) {
        // Log-spaced bin range so low frequencies (where music energy lives) get more bars.
        val startBin = bins.toDouble().pow(i.toDouble() / barCount).toInt().coerceIn(1, bins - 1)
        val endBin = bins.toDouble().pow((i + 1.0) / barCount).toInt().coerceIn(startBin + 1, bins)
        var peak = 0f
        for (k in startBin until endBin) {
            val re = fft[2 * k].toFloat()
            val im = fft[2 * k + 1].toFloat()
            val mag = hypot(re, im)
            if (mag > peak) peak = mag
        }
        // Perceptual (log) scaling; ln(1+180) ~= 5.2 maps a full-scale bin to ~1.0.
        out[i] = (ln(1f + peak) / 5.2f).coerceIn(0f, 1f)
    }
}
