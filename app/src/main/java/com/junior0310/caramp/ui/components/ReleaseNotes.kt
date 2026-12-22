package com.junior0310.caramp.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.Updater
import com.junior0310.caramp.ui.helpers.ViewContext

/**
 * BigCar: release notes from `version.txt` in the release folder: each version in bold (the
 * installed one marked) and its changes as bullets. Used by the update dialog (only the versions
 * newer than the installed one) and by "Historial de actualizaciones" (all of them).
 */
@Composable
fun ReleaseNotesList(
    context: ViewContext,
    releases: List<Updater.Release>,
    installedVersion: String,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        releases.forEachIndexed { index, release ->
            if (index > 0) HorizontalDivider()
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                val installed = release.version == installedVersion
                Text(
                    if (installed) "${release.version} · ${context.core.t.VersionInstalled}"
                    else release.version,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = if (installed) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurface,
                )
                release.notes.forEach { note ->
                    Row {
                        Text("•  ", style = MaterialTheme.typography.bodyMedium)
                        Text(note, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

/** BigCar: "Historial de actualizaciones": every published version and what changed in it. */
@Composable
fun UpdateHistoryDialog(context: ViewContext, onDismissRequest: () -> Unit) {
    val t = context.core.t
    val updater = context.core.updater
    val history by updater.history.collectAsState()

    LaunchedEffect(Unit) {
        updater.loadHistory()
    }

    ScaffoldDialog(
        onDismissRequest = onDismissRequest,
        wide = true, // BigCar: long notes use the car / TV screen width
        title = { Text(t.UpdateHistory) },
        content = {
            Column(
                modifier = Modifier
                    .padding(16.dp, 12.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                when (val current = history) {
                    is Updater.History.Loading -> Text(
                        if (updater.enabled) t.UpdateChecking else t.UpdateReleaseOnly
                    )

                    is Updater.History.Failed -> Text(
                        if (updater.enabled) t.UpdateFailedNetwork else t.UpdateReleaseOnly,
                        color = MaterialTheme.colorScheme.error,
                    )

                    is Updater.History.Loaded -> if (current.releases.isEmpty()) {
                        Text(t.UpdateHistoryEmpty)
                    } else {
                        ReleaseNotesList(context, current.releases, updater.currentVersion)
                    }
                }
            }
        },
        actions = {
            TextButton(onClick = onDismissRequest) {
                Text(t.VersionClose)
            }
        },
    )
}
