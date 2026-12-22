package com.junior0310.caramp.services

import com.junior0310.caramp.Core
import com.junior0310.caramp.ui.components.BrightnessMode
import com.junior0310.caramp.ui.components.writeSystemBrightness
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/**
 * BigCar: automatic brightness by time of day (night driving). The user sets times with a level
 * (default 07:00 -> 100%, 16:00 -> 70%, 19:00 -> 30%); at each time the brightness is set once, the
 * same way the brightness bar does (App mode: the app's own level; Screen mode: the unit's system
 * brightness, if the WRITE_SETTINGS grant exists). In between, the user can still move it by hand:
 * that stays until the next time.
 *
 * "Once" survives restarts: the last applied occurrence (date + time + level) is saved, so opening
 * the app does not undo a manual change. The clock is checked every [CHECK_MS] (a delay() alone
 * stops while the device sleeps), so a missed time is applied as soon as the app runs again.
 *
 * [target] is the level the schedule wants right now (null when it is off): the brightness bar shows
 * an "Auto" button when the user moved away from it, and [applyNow] goes back to it.
 */
class BrightnessSchedule(private val core: Core) {
    data class Slot(val minutes: Int, val level: Int) {
        val label: String get() = "%02d:%02d".format(minutes / 60, minutes % 60)
    }

    private val settings get() = core.settings

    private val _target = MutableStateFlow<Int?>(null)
    val target: StateFlow<Int?> = _target.asStateFlow()

    /** The schedule, sorted by time; the default one when the user never edited it. */
    fun slots(): List<Slot> = parse(settings.brightnessScheduleSlots.value)

    val slotsFlow get() = settings.brightnessScheduleSlots.flow.map { parse(it) }

    fun setSlots(slots: List<Slot>) {
        settings.brightnessScheduleSlots.setValue(serialize(slots))
    }

    /** Turning it on (or editing it) applies the current level right away. */
    fun setEnabled(on: Boolean) {
        settings.brightnessScheduleApplied.setValue(null)
        settings.brightnessSchedule.setValue(on)
    }

    fun start(scope: CoroutineScope) {
        scope.launch {
            combine(settings.brightnessSchedule.flow, settings.brightnessScheduleSlots.flow) { on, raw ->
                on to parse(raw)
            }.collectLatest { (on, slots) ->
                if (!on || slots.isEmpty()) {
                    _target.value = null
                    return@collectLatest
                }
                while (true) {
                    tick(slots, LocalDateTime.now())
                    delay(CHECK_MS)
                }
            }
        }
    }

    /**
     * BigCar: the "Auto" button. Sets the brightness the schedule wants now, even after a manual
     * change. False when it could not (off, or Screen mode without the WRITE_SETTINGS grant).
     */
    fun applyNow(): Boolean {
        if (!settings.brightnessSchedule.value) return false
        return tick(slots(), LocalDateTime.now(), force = true)
    }

    private fun tick(slots: List<Slot>, now: LocalDateTime, force: Boolean = false): Boolean {
        val (slot, at) = current(slots, now) ?: return false
        _target.value = slot.level
        // Date + time + level: a new day, another time or an edited level apply again.
        val key = "$at@${slot.level}"
        if (!force && settings.brightnessScheduleApplied.value == key) return false
        val ratio = slot.level / 100f
        val applied = when (settings.brightnessMode.value) {
            BrightnessMode.App -> {
                settings.appBrightness.setValue(ratio)
                true
            }
            BrightnessMode.Screen -> writeSystemBrightness(core.applicationContext, ratio)
        }
        if (applied) settings.brightnessScheduleApplied.setValue(key)
        return applied
    }

    companion object {
        private const val CHECK_MS = 30_000L

        val DEFAULT = listOf(Slot(7 * 60, 100), Slot(16 * 60, 70), Slot(19 * 60, 30))

        /** The slot in force at [now] and when it started (the last one of yesterday before the first). */
        fun current(slots: List<Slot>, now: LocalDateTime): Pair<Slot, LocalDateTime>? {
            if (slots.isEmpty()) return null
            val minutes = now.hour * 60 + now.minute
            val today = slots.lastOrNull { it.minutes <= minutes }
            val date: LocalDate
            val slot = if (today != null) {
                date = now.toLocalDate()
                today
            } else {
                date = now.toLocalDate().minusDays(1)
                slots.last()
            }
            return slot to LocalDateTime.of(date, LocalTime.of(slot.minutes / 60, slot.minutes % 60))
        }

        /** `07:00=100,16:00=70,19:00=30`; null (never edited) = [DEFAULT]. */
        fun parse(raw: String?): List<Slot> {
            if (raw == null) return DEFAULT
            return raw.split(',').mapNotNull { part ->
                val (time, level) = part.split('=').takeIf { it.size == 2 } ?: return@mapNotNull null
                val (h, m) = time.split(':').mapNotNull { it.trim().toIntOrNull() }
                    .takeIf { it.size == 2 } ?: return@mapNotNull null
                val lv = level.trim().toIntOrNull() ?: return@mapNotNull null
                if (h !in 0..23 || m !in 0..59) return@mapNotNull null
                Slot(h * 60 + m, lv.coerceIn(0, 100))
            }.distinctBy { it.minutes }.sortedBy { it.minutes }
        }

        fun serialize(slots: List<Slot>): String = slots
            .distinctBy { it.minutes }
            .sortedBy { it.minutes }
            .joinToString(",") { "${it.label}=${it.level}" }
    }
}
