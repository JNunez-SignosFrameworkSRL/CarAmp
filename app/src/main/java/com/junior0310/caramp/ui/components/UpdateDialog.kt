package com.junior0310.caramp.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.Updater
import com.junior0310.caramp.ui.helpers.ViewContext

/**
 * BigCar: "New version available" dialog over the whole app, shown when the updater finds a newer
 * release in the Nextcloud folder (on startup or on request). Title: the heading and, centered under
 * it, only the new version; body: the installed version, then what changed in every version newer
 * than it (from `version.txt`), then the download progress or the error.
 */
@Composable
fun UpdateDialog(context: ViewContext) {
    val updater = context.core.updater
    val prompt by updater.prompt.collectAsState()
    val state by updater.state.collectAsState()
    val history by updater.history.collectAsState()
    val update = prompt ?: return
    val t = context.core.t
    val downloading = state as? Updater.State.Downloading
    val installed = Updater.parseVersion(updater.currentVersion)
    val newer = (history as? Updater.History.Loaded)?.releases?.filter { release ->
        val version = Updater.parseVersion(release.version) ?: return@filter false
        installed == null || Updater.compareVersions(version, installed) > 0
    }.orEmpty()

    ScaffoldDialog(
        wide = true, // BigCar: the notes of every missed version can be long
        onDismissRequest = { if (downloading == null) updater.dismiss() },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(t.UpdateAvailable)
                // Same size as the title line (the dialog's title style), in the accent color.
                Text(update.version, color = MaterialTheme.colorScheme.primary)
            }
        },
        content = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .padding(16.dp, 12.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Text(t.UpdateCurrentX(updater.currentVersion))
                if (newer.isNotEmpty()) {
                    Text(
                        t.UpdateWhatsNew,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    )
                    ReleaseNotesList(context, newer, updater.currentVersion)
                }
                when (val current = state) {
                    is Updater.State.Downloading -> {
                        LinearProgressIndicator(
                            progress = { current.percent / 100f },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Text(t.UpdateDownloadingX("${current.percent}%"))
                    }

                    is Updater.State.Failed -> Text(
                        updateFailureText(context, current.reason),
                        color = MaterialTheme.colorScheme.error,
                    )

                    else -> {}
                }
            }
        },
        actions = {
            TextButton(onClick = { updater.dismiss() }) {
                Text(t.UpdateLater)
            }
            TextButton(
                enabled = downloading == null,
                onClick = { updater.install(context.activity, update) },
            ) {
                Text(t.UpdateNow)
            }
        },
    )
}

fun updateFailureText(context: ViewContext, reason: Updater.Reason) = when (reason) {
    Updater.Reason.Network -> context.core.t.UpdateFailedNetwork
    Updater.Reason.Signature -> context.core.t.UpdateFailedSignature
}
