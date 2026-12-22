package com.junior0310.caramp.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.BrightnessSchedule
import com.junior0310.caramp.ui.components.settings.SettingsSimpleTile
import com.junior0310.caramp.ui.components.settings.SettingsSwitchTile
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons
import kotlin.math.roundToInt

/**
 * BigCar: Settings -> Now Playing -> "Brillo automático por horario": the switch and, when on, one
 * row per time ("16:00 → 70%", tap to edit or delete) plus "Agregar horario".
 */
@Composable
fun BrightnessScheduleTiles(context: ViewContext) {
    val t = context.core.t
    val schedule = context.core.brightnessSchedule
    val on by context.core.settings.brightnessSchedule.flow.collectAsState()
    val slots by schedule.slotsFlow.collectAsState(initial = schedule.slots())
    // null = closed; index -1 = a new time.
    var editing by remember { mutableStateOf<Int?>(null) }

    SettingsSwitchTile(
        icon = { Icon(FaIcons.Timer, null) },
        title = { Text(t.BrightnessSchedule) },
        value = on,
        onChange = { schedule.setEnabled(it) },
    )
    if (!on) return
    slots.forEachIndexed { index, slot ->
        HorizontalDivider()
        SettingsSimpleTile(
            icon = { Icon(if (slot.level >= 50) FaIcons.Sun else FaIcons.Moon, null) },
            title = { Text("${slot.label}  →  ${slot.level}%") },
            onClick = { editing = index },
        )
    }
    HorizontalDivider()
    SettingsSimpleTile(
        icon = { Icon(FaIcons.Add, null) },
        title = { Text(t.BrightnessScheduleAdd) },
        onClick = { editing = -1 },
    )

    editing?.let { index ->
        val existing = slots.getOrNull(index)
        BrightnessSlotDialog(
            context = context,
            slot = existing ?: BrightnessSchedule.Slot(12 * 60, 100),
            canDelete = existing != null,
            onSave = { updated ->
                val others = slots.filterIndexed { i, _ -> i != index }
                    .filterNot { it.minutes == updated.minutes }
                schedule.setSlots(others + updated)
                editing = null
            },
            onDelete = {
                schedule.setSlots(slots.filterIndexed { i, _ -> i != index })
                editing = null
            },
            onDismiss = { editing = null },
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BrightnessSlotDialog(
    context: ViewContext,
    slot: BrightnessSchedule.Slot,
    canDelete: Boolean,
    onSave: (BrightnessSchedule.Slot) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    val t = context.core.t
    val time = rememberTimePickerState(
        initialHour = slot.minutes / 60,
        initialMinute = slot.minutes % 60,
        is24Hour = true,
    )
    var level by remember { mutableFloatStateOf(slot.level.toFloat()) }

    ScaffoldDialog(
        onDismissRequest = onDismiss,
        title = { Text(t.BrightnessSchedule) },
        content = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .padding(16.dp, 12.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                TimeInput(state = time)
                Text(t.BrightnessScheduleLevelX("${level.roundToInt()}%"))
                Slider(
                    value = level,
                    onValueChange = { level = (it / 5f).roundToInt() * 5f },
                    valueRange = 5f..100f,
                    steps = 18,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        actions = {
            if (canDelete) {
                TextButton(onClick = onDelete) { Text(t.Delete) }
            }
            TextButton(onClick = onDismiss) { Text(t.Cancel) }
            TextButton(onClick = {
                onSave(BrightnessSchedule.Slot(time.hour * 60 + time.minute, level.roundToInt()))
            }) { Text(t.Save) }
        },
    )
}
