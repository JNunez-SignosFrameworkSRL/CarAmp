package com.junior0310.caramp.ui.view.nowPlaying

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.ui.components.ScaffoldDialog
import com.junior0310.caramp.ui.components.Slider
import com.junior0310.caramp.ui.helpers.ViewContext
import kotlin.math.roundToInt

@Composable
fun NowPlayingPitchDialog(
    context: ViewContext,
    currentPitch: Float,
    persistedPitch: Float,
    onDismissRequest: () -> Unit,
) {
    val allowedPitches = listOf(0.5f, 1f, 1.5f, 2f, 3f)
    val allowedPitchRange = allowedPitches.first()..allowedPitches.last()
    var persistent by remember {
        mutableStateOf(currentPitch == persistedPitch)
    }

    ScaffoldDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text(context.core.t.Pitch)
        },
        content = {
            Column(modifier = Modifier.padding(0.dp, 8.dp)) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(
                        4.dp,
                        Alignment.CenterHorizontally
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                ) {
                    allowedPitches.forEach { pitch ->
                        val onClick = {
                            context.core.radio.setPitch(pitch, persistent)
                        }
                        val shape = RoundedCornerShape(4.dp)

                        Text(
                            "x$pitch",
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier
                                .background(
                                    MaterialTheme.colorScheme.surfaceVariant,
                                    shape,
                                )
                                .clip(shape)
                                .clickable(onClick = onClick)
                                .padding(8.dp, 4.dp)
                        )
                    }
                }
                Slider(
                    value = currentPitch,
                    onChange = { value ->
                        val pitch = (value * 10).roundToInt().toFloat() / 10
                        context.core.radio.setPitch(pitch, persistent)
                    },
                    range = allowedPitchRange,
                    label = { value ->
                        Text("x$value")
                    },
                    modifier = Modifier
                        .padding(top = 24.dp, bottom = 8.dp)
                )

                Row(
                    modifier = Modifier.padding(12.dp, 0.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(
                        checked = persistent,
                        onCheckedChange = {
                            persistent = !persistent
                            context.core.radio.setPitch(currentPitch, persistent)
                        }
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(context.core.t.PersistUntilQueueEnd)
                }
            }
        },
        actions = {
            TextButton(
                onClick = {
                    context.core.radio.setPitch(1f, persistent)
                    onDismissRequest()
                }
            ) {
                Text(context.core.t.Reset)
            }
            TextButton(
                onClick = onDismissRequest
            ) {
                Text(context.core.t.Done)
            }
        },
    )
}
