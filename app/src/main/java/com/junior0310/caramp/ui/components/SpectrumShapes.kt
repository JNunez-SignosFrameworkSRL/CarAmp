package com.junior0310.caramp.ui.components

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * BigCar: spectrum shapes (design: caramp-project/design/spectrum-shapes, 2026-12-06). The shape is
 * independent of the color palette: any shape x any palette. Bars and Wave are drawn by
 * [SpectrumVisualizer] itself (they keep the mirror / rounded / peak options); the others are drawn
 * here from the smoothed spectrum, sampled at whatever density each shape needs.
 *
 * Glows are two cheap passes (a wide faint stroke under the core, additive blending), not a real
 * blur, so the car's UNISOC chip stays smooth.
 */
enum class SpectrumShape {
    Bars, Wave, Glow, Ribbons, Needles, Scope, Led, Skyline, RingBars, RingDots, Orbit, Halo;

    /** Ring shapes draw around a center disc instead of along a baseline. */
    val isRing get() = this == RingBars || this == RingDots || this == Orbit || this == Halo

    /** Bars and Wave draw one value per bar, so the spectrum is computed at the bar count. */
    val usesBarCount get() = this == Bars || this == Wave
}

/** Spectrum resolution the non-bar shapes sample from. */
const val SPECTRUM_SHAPE_RESOLUTION = 96

/**
 * One frame for a shape. [data] / [peaks] are 0..1 from low to high frequency; [density] is the
 * user's bar count (8..96), which the bar-like shapes use as their own count; [time] in seconds
 * drives the animated shapes; [palette] returns the color at a position across the spectrum.
 */
class SpectrumFrame(
    val data: FloatArray,
    val peaks: FloatArray,
    val density: Int,
    val time: Float,
    val showPeaks: Boolean,
    val palette: (frac: Float, alpha: Float) -> Color,
)

fun DrawScope.drawSpectrumShape(shape: SpectrumShape, frame: SpectrumFrame) {
    if (frame.data.isEmpty() || size.width <= 0f || size.height <= 0f) return
    when (shape) {
        SpectrumShape.Bars, SpectrumShape.Wave -> Unit
        SpectrumShape.Glow -> drawGlow(frame)
        SpectrumShape.Ribbons -> drawRibbons(frame)
        SpectrumShape.Needles -> drawNeedles(frame)
        SpectrumShape.Scope -> drawScope(frame)
        SpectrumShape.Led -> drawLed(frame)
        SpectrumShape.Skyline -> drawSkyline(frame)
        SpectrumShape.RingBars -> drawRingBars(frame)
        SpectrumShape.RingDots -> drawRingDots(frame)
        SpectrumShape.Orbit -> drawOrbit(frame)
        SpectrumShape.Halo -> drawHalo(frame)
    }
}

// --- helpers ---------------------------------------------------------------------------------

/** Linear interpolation of [arr] at position [f] (0..1). */
private fun sample(arr: FloatArray, f: Float): Float {
    if (arr.isEmpty()) return 0f
    val x = f.coerceIn(0f, 1f) * (arr.size - 1)
    val i = floor(x).toInt()
    val k = x - i
    val a = arr[i].coerceIn(0f, 1f)
    val b = arr[min(arr.size - 1, i + 1)].coerceIn(0f, 1f)
    return a * (1 - k) + b * k
}

/** Position around a ring folded so bass is at the top and treble meets at the bottom. */
private fun fold(k: Int, n: Int): Float {
    val half = n / 2f
    return if (k <= half) k / half else (n - k) / half
}

private fun DrawScope.paletteBrush(frame: SpectrumFrame, alpha: Float) = Brush.horizontalGradient(
    listOf(frame.palette(0f, alpha), frame.palette(0.5f, alpha), frame.palette(1f, alpha)),
    startX = 0f,
    endX = size.width,
)

private class Ring(val cx: Float, val cy: Float, val r: Float, val m: Float)

private fun DrawScope.ring(): Ring {
    val m = min(size.width, size.height) / 2f * 0.96f
    return Ring(size.width / 2f, size.height / 2f, m * 0.36f, m)
}

private fun DrawScope.centerDisc(g: Ring) {
    drawCircle(Color(0xFF0D1017).copy(alpha = 0.85f), g.r, Offset(g.cx, g.cy))
    drawCircle(
        Color.White.copy(alpha = 0.08f), g.r, Offset(g.cx, g.cy),
        style = Stroke(width = 1.dpPx(this)),
    )
}

private fun Float.dpPx(scope: DrawScope) = this * scope.density
private fun Int.dpPx(scope: DrawScope) = this * scope.density

private fun polar(cx: Float, cy: Float, th: Float, r: Float) =
    Offset(cx + cos(th) * r, cy + sin(th) * r)

// --- linear shapes ---------------------------------------------------------------------------

private fun DrawScope.drawGlow(frame: SpectrumFrame) {
    val n = frame.density.coerceIn(16, 96)
    val w = size.width
    val h = size.height
    val cy = h / 2f
    val step = w / n
    val bw = step * 0.5f
    for (i in 0 until n) {
        val f = if (n > 1) i.toFloat() / (n - 1) else 0f
        val v = sample(frame.data, f)
        val a = max(3f, v * h * 0.47f)
        val x = i * step + (step - bw) / 2f
        // Bloom: a wider, fainter copy under the core.
        drawRect(
            Brush.verticalGradient(
                listOf(frame.palette(f, 0f), frame.palette(f, 0.35f), frame.palette(f, 0f)),
                startY = cy - a * 1.15f,
                endY = cy + a * 1.15f,
            ),
            topLeft = Offset(x - bw * 0.5f, cy - a * 1.15f),
            size = Size(bw * 2f, a * 2.3f),
            blendMode = BlendMode.Plus,
        )
        drawRect(
            Brush.verticalGradient(
                listOf(frame.palette(f, 0f), frame.palette(f, 0.95f), frame.palette(f, 0f)),
                startY = cy - a,
                endY = cy + a,
            ),
            topLeft = Offset(x, cy - a),
            size = Size(bw, a * 2f),
            blendMode = BlendMode.Plus,
        )
        drawRect(
            Color.White.copy(alpha = (0.3f + v * 0.6f).coerceIn(0f, 1f)),
            topLeft = Offset(x, cy - 2f.dpPx(this) / 2f),
            size = Size(bw, 2f.dpPx(this)),
        )
    }
}

private fun DrawScope.drawRibbons(frame: SpectrumFrame) {
    val w = size.width
    val h = size.height
    val cy = h / 2f
    val strands = 9
    val brush = paletteBrush(frame, 0.7f)
    val stroke = Stroke(width = 1.4f.dpPx(this), join = StrokeJoin.Round)
    val stepPx = max(3f, w / 240f)
    for (s in 0 until strands) {
        val path = Path()
        var x = 0f
        var first = true
        while (x <= w) {
            val f = x / w
            val env = sin(PI.toFloat() * f).coerceAtLeast(0f).pow(0.6f)
            val amp = (0.15f + sample(frame.data, f)) * h * 0.38f * env
            val y = cy + amp * sin(f * PI.toFloat() * 5f - frame.time * 1.4f + s * 0.16f)
            if (first) path.moveTo(x, y) else path.lineTo(x, y)
            first = false
            x += stepPx
        }
        drawPath(path, brush, style = stroke, blendMode = BlendMode.Plus)
    }
}

private fun DrawScope.drawNeedles(frame: SpectrumFrame) {
    val n = frame.density.coerceIn(24, 96)
    val w = size.width
    val h = size.height
    val cy = h / 2f
    val step = w / n
    val half = step * 0.34f
    drawRect(Color.White.copy(alpha = 0.06f), Offset(0f, cy - 0.5f), Size(w, 1f))
    for (i in 0 until n) {
        val f = if (n > 1) i.toFloat() / (n - 1) else 0f
        val x = (i + 0.5f) * step
        val a = max(half * 1.6f, sample(frame.data, f) * h * 0.46f)
        val path = Path().apply {
            moveTo(x, cy - a)
            lineTo(x + half, cy)
            lineTo(x, cy + a)
            lineTo(x - half, cy)
            close()
        }
        drawPath(path, frame.palette(f, 1f))
    }
}

private fun DrawScope.drawScope(frame: SpectrumFrame) {
    val n = 150
    val w = size.width
    val h = size.height
    val cy = h / 2f
    drawRect(Color.White.copy(alpha = 0.18f), Offset(0f, cy - 0.5f), Size(w, 1f))
    val lineWidth = max(1f, (w / n) * 0.45f)
    for (i in 0 until n) {
        val f = i.toFloat() / (n - 1)
        val env = sin(PI.toFloat() * f).coerceAtLeast(0f).pow(1.2f)
        val jit = 0.45f + 0.55f * abs(sin(i * 1.7f + frame.time * 6f + sin(i * 0.37f) * 3f))
        val a = sample(frame.data, f) * env * jit * h * 0.46f + 1f
        val x = (i + 0.5f) * w / n
        drawLine(frame.palette(f, 0.9f), Offset(x, cy - a), Offset(x, cy + a), lineWidth)
    }
}

private fun DrawScope.drawLed(frame: SpectrumFrame) {
    val n = (frame.density / 2).coerceIn(8, 32)
    val segs = 14
    val w = size.width
    val h = size.height
    val gy = 2f.dpPx(this)
    val gap = (w * 0.3f) / (n + 1)
    val bw = (w - gap * (n + 1)) / n
    val sh = (h - gy * (segs - 1)) / segs
    val unlit = Color.White.copy(alpha = 0.05f)
    for (i in 0 until n) {
        val f = if (n > 1) i.toFloat() / (n - 1) else 0f
        val x = gap + i * (bw + gap)
        val lit = (sample(frame.data, f) * segs).roundToInt()
        val peak = if (frame.showPeaks) min(segs - 1, (sample(frame.peaks, f) * segs).roundToInt()) else -1
        for (s in 0 until segs) {
            val y = h - (s + 1) * sh - s * gy
            val color = when {
                s < lit -> frame.palette((f + s.toFloat() / segs * 0.15f).coerceIn(0f, 1f), 1f)
                s == peak && peak > 0 -> frame.palette(f, 0.9f)
                else -> unlit
            }
            drawRect(color, Offset(x, y), Size(bw, sh))
        }
    }
}

private fun smoothPath(points: List<Offset>): Path {
    val path = Path()
    path.moveTo(points[0].x, points[0].y)
    for (i in 1 until points.size - 1) {
        val p = points[i]
        val next = points[i + 1]
        path.quadraticTo(p.x, p.y, (p.x + next.x) / 2f, (p.y + next.y) / 2f)
    }
    val last = points.last()
    path.lineTo(last.x, last.y)
    return path
}

private fun DrawScope.drawSkyline(frame: SpectrumFrame) {
    val n = 40
    val w = size.width
    val h = size.height
    val base = h * 0.74f
    val height = h * 0.68f
    val points = (0 until n).map { i ->
        val f = i.toFloat() / (n - 1)
        Offset(f * w, base - sample(frame.data, f) * height)
    }
    val brush = paletteBrush(frame, 1f)
    fun filled() = smoothPath(points).apply {
        lineTo(w, base)
        lineTo(0f, base)
        close()
    }
    drawPath(filled(), brush, alpha = 0.3f)
    // Mirror reflection below the baseline.
    scale(scaleX = 1f, scaleY = -1f, pivot = Offset(0f, base)) {
        drawPath(filled(), brush, alpha = 0.1f)
    }
    drawPath(
        smoothPath(points), brush,
        style = Stroke(width = 3f.dpPx(this), join = StrokeJoin.Round, cap = StrokeCap.Round),
    )
}

// --- ring shapes -----------------------------------------------------------------------------

private fun DrawScope.drawRingBars(frame: SpectrumFrame) {
    val g = ring()
    centerDisc(g)
    val n = frame.density.coerceIn(32, 96)
    val r0 = g.r + 4f.dpPx(this)
    val reach = g.m - r0 - 2f
    val core = max(2f, (2f * PI.toFloat() * (g.r + reach * 0.3f) / n) * 0.55f)
    for (k in 0 until n) {
        val th = -PI.toFloat() / 2f + k * 2f * PI.toFloat() / n
        val f = fold(k, n)
        val r1 = r0 + 3f + sample(frame.data, f) * reach
        val a = polar(g.cx, g.cy, th, r0)
        val b = polar(g.cx, g.cy, th, r1)
        drawLine(frame.palette(f, 0.3f), a, b, core * 2.2f, StrokeCap.Round, blendMode = BlendMode.Plus)
        drawLine(frame.palette(f, 1f), a, b, core, StrokeCap.Round, blendMode = BlendMode.Plus)
    }
}

private fun DrawScope.drawRingDots(frame: SpectrumFrame) {
    val g = ring()
    centerDisc(g)
    val n = (frame.density / 2).coerceIn(24, 72)
    val rows = 8
    val r0 = g.r + 5f.dpPx(this)
    val sp = (g.m - r0 - 2f) / rows
    val dr = max(1.2f, sp * 0.34f)
    for (k in 0 until n) {
        val th = -PI.toFloat() / 2f + k * 2f * PI.toFloat() / n
        val f = fold(k, n)
        val count = 1 + (sample(frame.data, f) * (rows - 1)).roundToInt()
        for (j in 0 until count) {
            drawCircle(
                frame.palette(f, 1f - j.toFloat() / (rows + 2)),
                dr,
                polar(g.cx, g.cy, th, r0 + j * sp),
            )
        }
    }
    // Sparks drifting outward.
    val twoPi = 2f * PI.toFloat()
    for (s in 0 until 44) {
        val th = (s * 2.39996f + frame.time * 0.3f).mod(twoPi)
        val ph = (frame.time * 0.6f + s * 0.137f).mod(1f)
        val k = (((th + PI.toFloat() / 2f) / twoPi) * n).toInt().mod(n)
        val f = fold(k, n)
        val r = min(g.m, r0 + sample(frame.data, f) * (g.m - r0) * 0.7f + ph * (g.m - r0) * 0.3f)
        drawCircle(frame.palette(f, (1f - ph) * 0.8f), 1.2f.dpPx(this), polar(g.cx, g.cy, th, r))
    }
}

private fun DrawScope.drawOrbit(frame: SpectrumFrame) {
    val g = ring()
    centerDisc(g)
    val tick = Color.White.copy(alpha = 0.35f)
    val tickWidth = 1.2f.dpPx(this)
    for (k in 0 until 72) {
        val th = k * 2f * PI.toFloat() / 72
        drawLine(
            tick,
            polar(g.cx, g.cy, th, g.r + 3f),
            polar(g.cx, g.cy, th, g.r + 3f + (g.m - g.r) * 0.08f),
            tickWidth,
        )
    }
    val strands = 7
    val points = 180
    val base = g.r + (g.m - g.r) * 0.55f
    val amp = (g.m - g.r) * 0.4f
    val stroke = Stroke(width = 1.4f.dpPx(this), join = StrokeJoin.Round)
    for (s in 0 until strands) {
        val path = Path()
        for (i in 0..points) {
            val th = i.toFloat() / points * 2f * PI.toFloat() - PI.toFloat() / 2f
            val v = sample(frame.data, fold(i, points))
            val r = base + (0.15f + v * 0.85f) * amp * sin(th * 6f + frame.time * 1.3f + s * 0.4f)
            val p = polar(g.cx, g.cy, th, r)
            if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
        }
        path.close()
        drawPath(
            path, frame.palette(s.toFloat() / (strands - 1), 0.7f),
            style = stroke, blendMode = BlendMode.Plus,
        )
    }
}

private fun DrawScope.drawHalo(frame: SpectrumFrame) {
    val g = ring()
    centerDisc(g)
    drawCircle(
        frame.palette(0.5f, 0.6f), g.r + 2f, Offset(g.cx, g.cy),
        style = Stroke(width = 1.5f.dpPx(this)),
    )
    val dotR = g.r + (g.m - g.r) * 0.12f
    for (k in 0 until 48) {
        val th = k * 2f * PI.toFloat() / 48
        drawCircle(frame.palette(fold(k, 48), 0.9f), 1.5f.dpPx(this), polar(g.cx, g.cy, th, dotR))
    }
    val n = (frame.density * 2).coerceIn(48, 128)
    val r0 = g.r + (g.m - g.r) * 0.24f
    val reach = g.m - r0
    val width = 1.6f.dpPx(this)
    for (k in 0 until n) {
        val th = -PI.toFloat() / 2f + k * 2f * PI.toFloat() / n
        val f = fold(k, n)
        drawLine(
            frame.palette(f, 1f),
            polar(g.cx, g.cy, th, r0),
            polar(g.cx, g.cy, th, r0 + 2f + sample(frame.data, f) * (reach - 2f)),
            width,
            StrokeCap.Round,
        )
    }
}
