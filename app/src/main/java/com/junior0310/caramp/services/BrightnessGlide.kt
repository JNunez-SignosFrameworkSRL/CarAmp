package com.junior0310.caramp.services

import android.os.SystemClock
import android.provider.Settings
import androidx.lifecycle.viewModelScope
import com.junior0310.caramp.Core
import com.junior0310.caramp.ui.components.BrightnessMode
import com.junior0310.caramp.ui.components.readSystemBrightnessRatio
import com.junior0310.caramp.ui.components.writeSystemBrightness
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/**
 * BigCar: gradual brightness changes, like the volume bar's: a tap, the "Auto" button and the schedule
 * reach the new level in Settings.volumeTapDuration seconds (0 = at once). Works on the brightness of
 * the current mode (the app's own or the unit's). Main thread only.
 */
class BrightnessGlide(private val core: Core) {
    private var job: Job? = null
    private var speed = 0f

    // Where a change in progress is going; null = nothing moving.
    private val _goal = MutableStateFlow<Float?>(null)
    val goal = _goal.asStateFlow()

    private val mode get() = core.settings.brightnessMode.value
    private val seconds get() = core.settings.volumeTapDuration.value

    private fun level() = when (mode) {
        BrightnessMode.App -> core.settings.appBrightness.value
        BrightnessMode.Screen -> readSystemBrightnessRatio(core.applicationContext)
    }

    private fun write(ratio: Float) {
        when (mode) {
            BrightnessMode.App -> core.settings.appBrightness.setValue(ratio)
            BrightnessMode.Screen -> writeSystemBrightness(core.applicationContext, ratio)
        }
    }

    /** False in Screen mode without the one-time WRITE_SETTINGS grant. */
    fun canSet() = mode == BrightnessMode.App || Settings.System.canWrite(core.applicationContext)

    private fun setNow(target: Float) {
        job?.cancel()
        _goal.value = null
        write(target)
    }

    fun glideTo(value: Float): Boolean {
        if (!canSet()) return false
        val target = value.coerceIn(0f, 1f)
        if (seconds <= 0f) {
            setNow(target)
            return true
        }
        job?.cancel()
        var level = level()
        speed = abs(target - level) / seconds
        _goal.value = target
        val startMode = mode
        job = core.viewModelScope.launch {
            var last = SystemClock.elapsedRealtime()
            var written = -1
            while (mode == startMode) {
                val end = _goal.value ?: break
                val now = SystemClock.elapsedRealtime()
                // A late step must not turn into a jump.
                val step = speed * (now - last).coerceAtMost(MAX_STEP_MS) / 1000f
                last = now
                val left = end - level
                level = if (abs(left) <= step) end else level + sign(left) * step
                // Screen mode only has 255 levels: skip the writes that change nothing.
                val rounded = (level * 255).roundToInt()
                if (startMode == BrightnessMode.App || rounded != written || level == end) write(level)
                written = rounded
                if (level == end) break
                delay(STEP_MS)
            }
            _goal.value = null
        }
        return true
    }

    /** A drag that starts on the level moves it at once; one that starts away glides to the finger. */
    fun dragStart(target: Float) {
        if (!canSet()) return
        if (abs(target - level()) <= DRAG_GRAB_RANGE) setNow(target) else glideTo(target)
    }

    fun dragTo(target: Float) {
        if (!canSet()) return
        if (_goal.value == null) {
            setNow(target)
            return
        }
        // Still on its way: head for the finger, never taking longer than a tap would.
        speed = maxOf(speed, abs(target - level()) / seconds.coerceAtLeast(0.1f))
        _goal.value = target
    }

    companion object {
        private const val STEP_MS = 33L
        private const val MAX_STEP_MS = 100L

        // Same as the volume bar's.
        private const val DRAG_GRAB_RANGE = 0.08f
    }
}
