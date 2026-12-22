package com.junior0310.caramp.ui.components

import com.junior0310.caramp.ui.helpers.ViewContext

// BigCar: translated names for the spectrum pickers (color palettes, shapes, cycle modes).
// SPECTRUM_STYLE_NAMES keeps the palette order and count; these are what the user sees.

fun spectrumStyleLabel(context: ViewContext, index: Int): String {
    val t = context.core.t
    return when (index.mod(SPECTRUM_STYLE_COUNT)) {
        0 -> t.SpectrumColorAccent
        1 -> t.SpectrumColorFire
        2 -> t.SpectrumColorIce
        3 -> t.SpectrumColorNeon
        4 -> t.SpectrumColorSunset
        5 -> t.SpectrumColorAurora
        6 -> t.SpectrumColorOcean
        7 -> t.SpectrumColorMono
        8 -> t.SpectrumColorHot
        9 -> t.SpectrumColorCandy
        10 -> t.SpectrumColorLime
        11 -> t.SpectrumColorEmerald
        12 -> t.SpectrumColorSky
        13 -> t.SpectrumColorIndigo
        14 -> t.SpectrumColorViolet
        15 -> t.SpectrumColorMagenta
        16 -> t.SpectrumColorCoral
        17 -> t.SpectrumColorGold
        18 -> t.SpectrumColorSlate
        else -> t.SpectrumColorPastel
    }
}

fun SpectrumShape.label(context: ViewContext): String {
    val t = context.core.t
    return when (this) {
        SpectrumShape.Bars -> t.SpectrumShapeBars
        SpectrumShape.Wave -> t.SpectrumShapeWave
        SpectrumShape.Glow -> t.SpectrumShapeGlow
        SpectrumShape.Ribbons -> t.SpectrumShapeRibbons
        SpectrumShape.Needles -> t.SpectrumShapeNeedles
        SpectrumShape.Scope -> t.SpectrumShapeScope
        SpectrumShape.Led -> t.SpectrumShapeLed
        SpectrumShape.Skyline -> t.SpectrumShapeSkyline
        SpectrumShape.RingBars -> t.SpectrumShapeRingBars
        SpectrumShape.RingDots -> t.SpectrumShapeRingDots
        SpectrumShape.Orbit -> t.SpectrumShapeOrbit
        SpectrumShape.Halo -> t.SpectrumShapeHalo
    }
}

fun SpectrumCycle.label(context: ViewContext): String {
    val t = context.core.t
    return when (this) {
        SpectrumCycle.Off -> t.SpectrumCycleFixed
        SpectrumCycle.PerSong -> t.SpectrumCyclePerSong
        SpectrumCycle.PerTime -> t.SpectrumCyclePerTime
    }
}

/** Picks [shape] as the user's shape; also retires the old Wave switch. */
fun selectSpectrumShape(context: ViewContext, shape: SpectrumShape) {
    context.core.settings.spectrumShape.setValue(shape)
    context.core.settings.spectrumWave.setValue(false)
}

/** The shape currently shown when Random is off (an old Wave switch counts as Wave). */
fun currentSpectrumShape(shape: SpectrumShape, legacyWave: Boolean) =
    if (legacyWave && shape == SpectrumShape.Bars) SpectrumShape.Wave else shape

// BigCar: a tap on the spectrum, the same in Now Playing (over the cover, over a video, alone) and in
// fullscreen: a new mix with Random on, otherwise the next color. With Random on, changing only the
// color setting did nothing visible (Random overrides it) and turned the automatic changes off.
fun nextSpectrumLook(context: ViewContext) {
    val settings = context.core.settings
    if (settings.spectrumRandom.value) {
        SpectrumLook.shuffle()
        return
    }
    settings.spectrumStyle.setValue((settings.spectrumStyle.value + 1).mod(SPECTRUM_STYLE_COUNT))
    settings.spectrumCycle.setValue(SpectrumCycle.Off)
}
