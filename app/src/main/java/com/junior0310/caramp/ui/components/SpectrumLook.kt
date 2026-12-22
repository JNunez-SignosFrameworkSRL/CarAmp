package com.junior0310.caramp.ui.components

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.random.Random

/**
 * BigCar: the look the spectrum has right now (the Random mix and the "per time" color step). Shared by
 * the Now Playing spectrum and the fullscreen one, so going fullscreen and back keeps the same look:
 * each used to pick its own when it appeared.
 */
object SpectrumLook {
    var shape by mutableStateOf(SpectrumShape.Bars)
        private set
    var style by mutableStateOf(0)
        private set
    var bars by mutableStateOf(SPECTRUM_BAR_COUNT_DEFAULT)
        private set
    var mirror by mutableStateOf(false)
        private set
    var mirrorH by mutableStateOf(false)
        private set
    var rounded by mutableStateOf(true)
        private set
    var peak by mutableStateOf(false)
        private set

    // Color steps taken by the "per time" cycle.
    var timeTick by mutableStateOf(0)

    // What the current mix was made for: the queue position (per song) or 0. Null = Random is off.
    private var mixKey: Int? = null

    fun shuffle() {
        // Never the same shape or color twice in a row: a tap always shows a change.
        shape = SpectrumShape.entries.filter { it != shape }.random()
        style = (style + Random.nextInt(1, SPECTRUM_STYLE_COUNT)).mod(SPECTRUM_STYLE_COUNT)
        bars = Random.nextInt(SPECTRUM_BAR_COUNT_MIN, SPECTRUM_BAR_COUNT_MAX + 1)
        mirror = Random.nextBoolean()
        mirrorH = Random.nextBoolean()
        rounded = Random.nextBoolean()
        peak = Random.nextBoolean()
    }

    /** New mix only if [key] changed: not when a spectrum merely appears (fullscreen and back). */
    fun shuffleFor(key: Int?) {
        if (key == mixKey) return
        mixKey = key
        if (key != null) shuffle()
    }
}
