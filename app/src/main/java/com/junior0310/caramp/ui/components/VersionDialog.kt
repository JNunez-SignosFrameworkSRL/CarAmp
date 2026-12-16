package com.junior0310.caramp.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.BuildConfig
import com.junior0310.caramp.services.Updater
import com.junior0310.caramp.ui.helpers.ViewContext
import java.text.DateFormat
import java.util.Date

/**
 * BigCar: version information (home menu -> "Versión ..."): installed version, build type, package,
 * when it was installed, and where updates come from, plus a button to check for updates now.
 */
@Composable
fun VersionDialog(context: ViewContext, onDismissRequest: () -> Unit) {
    val t = context.core.t
    val updater = context.core.updater
    val state by updater.state.collectAsState()
    val prompt by updater.prompt.collectAsState()
    val installedAt = remember {
        runCatching {
            val info = context.activity.packageManager.getPackageInfo(context.activity.packageName, 0)
            DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                .format(Date(info.lastUpdateTime))
        }.getOrNull()
    }

    // A newer release found from here opens the update dialog; this one gives way to it.
    LaunchedEffect(prompt) {
        if (prompt != null) onDismissRequest()
    }

    ScaffoldDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(t.Version) },
        content = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier
                    .padding(16.dp, 12.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                InformationKeyValue(t.Version) { Text(updater.currentVersion) }
                InformationKeyValue(t.VersionBuildType) { Text(BuildConfig.BUILD_TYPE) }
                InformationKeyValue(t.VersionPackage) { Text(context.activity.packageName) }
                installedAt?.let {
                    InformationKeyValue(t.VersionInstalled) { Text(it) }
                }
                InformationKeyValue(t.Updates) {
                    Text(
                        if (!updater.enabled) t.UpdateReleaseOnly
                        else when (val current = state) {
                            is Updater.State.Checking -> t.UpdateChecking
                            is Updater.State.UpToDate -> t.UpdateUpToDate
                            is Updater.State.Available -> t.UpdateFoundX(current.version)
                            is Updater.State.Downloading -> t.UpdateDownloadingX("${current.percent}%")
                            is Updater.State.Failed -> updateFailureText(context, current.reason)
                            else -> t.VersionUpdatesFromCloud
                        }
                    )
                }
            }
        },
        actions = {
            TextButton(onClick = onDismissRequest) {
                Text(t.VersionClose)
            }
            TextButton(
                enabled = updater.enabled && state !is Updater.State.Checking,
                onClick = { updater.check(manual = true) },
            ) {
                Text(t.CheckForUpdates)
            }
        },
    )
}
