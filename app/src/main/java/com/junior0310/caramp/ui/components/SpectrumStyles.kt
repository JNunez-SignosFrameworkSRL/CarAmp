package com.junior0310.caramp.ui.components

import androidx.compose.ui.graphics.Color

/** BigCar: Poweramp-style spectrum color library + how the style is chosen over time. */

enum class SpectrumCycle {
    Off,      // always the chosen style
    PerSong,  // advance one style each track
    PerTime,  // advance one style every ~20s
}

/** Ordered so index 0 == "Accent" (follows the app color). Names shown in the picker. */
val SPECTRUM_STYLE_NAMES = listOf(
    "Accent",
    "Fire",
    "Ice",
    "Neon",
    "Sunset",
    "Aurora",
    "Ocean",
    "Mono",
    "Hot",
    "Candy",
    "Lime",
    "Emerald",
    "Sky",
    "Indigo",
    "Violet",
    "Magenta",
    "Coral",
    "Gold",
    "Slate",
    "Pastel",
)

val SPECTRUM_STYLE_COUNT = SPECTRUM_STYLE_NAMES.size

private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t

/**
 * Color for one bar. [frac] is the bar's position across the spectrum (0=low freq .. 1=high freq),
 * [accent] is the app's primary color (used by the "Accent" style).
 */
fun spectrumBarColor(style: Int, frac: Float, accent: Color): Color {
    val f = frac.coerceIn(0f, 1f)
    return when (style.mod(SPECTRUM_STYLE_COUNT)) {
        0 -> accent                                        // Accent
        1 -> Color.hsv(lerp(0f, 55f, f), 0.95f, 1f)        // Fire (red -> yellow)
        2 -> Color.hsv(lerp(185f, 225f, f), 0.75f, 1f)     // Ice (cyan -> blue)
        3 -> Color.hsv(lerp(300f, 180f, f), 1f, 1f)        // Neon (magenta -> cyan)
        4 -> Color.hsv(lerp(285f, 25f, f), 0.9f, 1f)       // Sunset (purple -> orange)
        5 -> Color.hsv(lerp(120f, 275f, f), 0.8f, 1f)      // Aurora (green -> purple)
        6 -> Color.hsv(lerp(160f, 230f, f), 0.85f, 1f)     // Ocean (teal -> blue)
        7 -> Color.White                                   // Mono
        8 -> Color.hsv(lerp(0f, 40f, f), 1f, 1f)           // Hot (red -> orange)
        9 -> Color.hsv(lerp(330f, 270f, f), 0.85f, 1f)     // Candy (pink -> violet)
        10 -> Color.hsv(lerp(75f, 150f, f), 0.85f, 1f)     // Lime
        11 -> Color.hsv(lerp(140f, 175f, f), 0.9f, 0.95f)  // Emerald
        12 -> Color.hsv(lerp(195f, 215f, f), 0.7f, 1f)     // Sky
        13 -> Color.hsv(lerp(220f, 255f, f), 0.85f, 1f)    // Indigo
        14 -> Color.hsv(lerp(260f, 290f, f), 0.8f, 1f)     // Violet
        15 -> Color.hsv(lerp(300f, 330f, f), 0.9f, 1f)     // Magenta
        16 -> Color.hsv(lerp(0f, 25f, f), 0.8f, 1f)        // Coral
        17 -> Color.hsv(lerp(38f, 55f, f), 0.95f, 1f)      // Gold
        18 -> Color.hsv(lerp(210f, 230f, f), 0.35f, 0.85f) // Slate
        else -> Color.hsv(lerp(0f, 300f, f), 0.35f, 1f)    // Pastel (soft multi)
    }
}
