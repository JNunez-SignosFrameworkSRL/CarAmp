package com.junior0310.caramp.ui.view.settings

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.junior0310.caramp.services.Updater
import com.junior0310.caramp.ui.components.IconButtonPlaceholder
import com.junior0310.caramp.ui.components.TopAppBarMinimalTitle
import com.junior0310.caramp.ui.components.UpdateHistoryDialog
import com.junior0310.caramp.ui.components.settings.SettingsSideHeading
import com.junior0310.caramp.ui.components.settings.SettingsSimpleTile
import com.junior0310.caramp.ui.components.settings.SettingsSwitchTile
import com.junior0310.caramp.ui.components.updateFailureText
import com.junior0310.caramp.ui.helpers.ViewContext
import kotlinx.serialization.Serializable

@Serializable
object UpdateSettingsViewRoute

/**
 * BigCar: Settings -> Actualizaciones (updates from the Nextcloud release folder): check on startup,
 * check now and release history (version information is in the home menu). Replaces Symphony's page (GitHub check,
 * "show update toast" switch and the "consider contributing" tile).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpdateSettingsView(context: ViewContext) {
    val scrollState = rememberScrollState()
    val t = context.core.t
    val updater = context.core.updater
    val checkForUpdates by context.core.settings.checkForUpdates.flow.collectAsState()
    val updateState by updater.state.collectAsState()
    var showHistory by remember { mutableStateOf(false) }

    if (showHistory) {
        UpdateHistoryDialog(context) { showHistory = false }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    TopAppBarMinimalTitle {
                        Text("${t.Settings} - ${t.Updates}")
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            context.navController.popBackStack()
                        }
                    ) {
                        Icon(FaIcons.ArrowBack, null)
                    }
                },
                actions = {
                    IconButtonPlaceholder()
                },
            )
        },
        content = { contentPadding ->
            Box(
                modifier = Modifier
                    .padding(contentPadding)
                    .fillMaxSize()
            ) {
                Column(modifier = Modifier.verticalScroll(scrollState)) {
                    SettingsSideHeading(t.Updates)
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.Update, null)
                        },
                        title = {
                            Text(t.UpdateCheckOnStartup)
                        },
                        value = checkForUpdates,
                        onChange = { value ->
                            context.core.settings.checkForUpdates.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    // A newer release opens the update dialog; otherwise the subtitle (and a toast)
                    // says what happened.
                    SettingsSimpleTile(
                        icon = {
                            Icon(FaIcons.CheckUpdates, null)
                        },
                        title = {
                            Text(t.UpdateCheckNow)
                        },
                        subtitle = {
                            Text(
                                if (!updater.enabled) t.UpdateReleaseOnly
                                else when (val state = updateState) {
                                    is Updater.State.Checking -> t.UpdateChecking
                                    is Updater.State.UpToDate -> t.UpdateUpToDate
                                    is Updater.State.Available -> t.UpdateFoundX(state.version)
                                    is Updater.State.Downloading -> t.UpdateDownloadingX("${state.percent}%")
                                    is Updater.State.Failed -> updateFailureText(context, state.reason)
                                    else -> t.UpdateInstalledX(updater.currentVersion)
                                }
                            )
                        },
                        onClick = { updater.check(manual = true) },
                    )
                    HorizontalDivider()
                    SettingsSimpleTile(
                        icon = {
                            Icon(FaIcons.Update, null)
                        },
                        title = {
                            Text(t.UpdateHistory)
                        },
                        onClick = { showHistory = true },
                    )
                }
            }
        }
    )
}
