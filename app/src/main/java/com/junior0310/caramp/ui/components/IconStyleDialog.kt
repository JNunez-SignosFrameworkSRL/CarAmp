package com.junior0310.caramp.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons
import com.junior0310.caramp.ui.icons.FaStyle

// BigCar: picker for the global FontAwesome icon style. Each row previews sample glyphs rendered
// in that style; tapping applies instantly app-wide (FaIcons getters are Compose-state-backed),
// so the whole app behind the dialog is the live preview.
private val sampleIcons = listOf(
    "PlayArrow", "Shuffle", "FolderOpen", "Favorite", "MusicNote", "Settings",
)

@Composable
fun IconStyleDialog(context: ViewContext, onDismissRequest: () -> Unit) {
    val current by context.core.settings.iconStyle.flow.collectAsState()

    ScaffoldDialog(
        title = { Text(context.core.t.IconStyle) },
        content = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                FaStyle.entries.forEach { style ->
                    val selected = style == current
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.15f)
                                else Color.Transparent
                            )
                            .clickable { context.core.settings.iconStyle.setValue(style) }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = selected,
                            onClick = { context.core.settings.iconStyle.setValue(style) },
                        )
                        Column {
                            Text(style.label, style = MaterialTheme.typography.bodyLarge)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.padding(top = 6.dp),
                            ) {
                                sampleIcons.forEach { name ->
                                    Icon(
                                        FaIcons.vector(style, name),
                                        null,
                                        modifier = Modifier.size(24.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        actions = {
            TextButton(onClick = onDismissRequest) {
                Text(context.core.t.Done)
            }
        },
        onDismissRequest = onDismissRequest,
    )
}
