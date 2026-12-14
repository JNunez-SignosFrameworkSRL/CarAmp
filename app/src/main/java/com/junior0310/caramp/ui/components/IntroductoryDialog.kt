package com.junior0310.caramp.ui.components

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.ui.helpers.ViewContext

@Composable
fun IntroductoryDialog(
    context: ViewContext,
    onDismissRequest: () -> Unit,
) {
    val checkForUpdates by context.core.settings.checkForUpdates.flow.collectAsState()
    val showUpdateToast by context.core.settings.showUpdateToast.flow.collectAsState()

    ScaffoldDialog(
        onDismissRequest = onDismissRequest,
        title = {
            Text("\uD83D\uDC4B " + context.core.t.HelloThere)
        },
        content = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    context.core.t.IntroductoryMessage.trim(),
                    modifier = Modifier.padding(16.dp, 12.dp),
                )
                Box(modifier = Modifier.height(8.dp))
                OptInTile(
                    content = { Text(context.core.t.CheckForUpdates) },
                    value = checkForUpdates,
                    onChange = { value ->
                        context.core.settings.checkForUpdates.setValue(value)
                    }
                )
                Box(modifier = Modifier.height(8.dp))
                OptInTile(
                    content = { Text(context.core.t.ShowUpdateToast) },
                    value = showUpdateToast,
                    onChange = { value ->
                        context.core.settings.showUpdateToast.setValue(value)
                    },
                    enabled = checkForUpdates,
                )
                Box(modifier = Modifier.height(8.dp))
            }
        }
    )
}

@Composable
private fun OptInTile(
    content: @Composable () -> Unit,
    value: Boolean,
    onChange: (Boolean) -> Unit,
    enabled: Boolean = true,
) {
    Box(modifier = Modifier.padding(12.dp, 0.dp)) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .run {
                    when {
                        enabled -> clickable { onChange(!value) }
                        else -> alpha(0.7f)
                    }
                }
                .border(
                    1.dp,
                    MaterialTheme.colorScheme.surfaceVariant,
                    RoundedCornerShape(5.dp),
                )
                .padding(16.dp, 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            when {
                value -> Icon(
                    FaIcons.Check,
                    null,
                    tint = when {
                        enabled -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    modifier = Modifier.size(20.dp),
                )

                else -> Icon(
                    FaIcons.Close,
                    null,
                    tint = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            Box(modifier = Modifier.width(8.dp))
            ProvideTextStyle(MaterialTheme.typography.labelLarge) {
                content()
            }
        }
    }
}
