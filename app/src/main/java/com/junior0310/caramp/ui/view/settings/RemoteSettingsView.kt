package com.junior0310.caramp.ui.view.settings

import android.widget.Toast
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.junior0310.caramp.services.remote.RemoteProtocol
import com.junior0310.caramp.services.remote.RemoteServer
import com.junior0310.caramp.ui.components.IconButtonPlaceholder
import com.junior0310.caramp.ui.components.TopAppBarMinimalTitle
import com.junior0310.caramp.ui.components.settings.SettingsSideHeading
import com.junior0310.caramp.ui.components.settings.SettingsSimpleTile
import com.junior0310.caramp.ui.components.settings.SettingsSwitchTile
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons
import com.junior0310.caramp.ui.view.RemoteViewRoute
import kotlinx.serialization.Serializable

// BigCar: Settings -> Remote control. On the TV box: allow phones to control it (on by default on a
// TV), show its address for typing it by hand, forget paired phones. On the phone: open the remote.

@Serializable
object RemoteSettingsViewRoute

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteSettingsView(context: ViewContext) {
    val t = context.core.t
    val settings = context.core.settings
    val enabled by settings.remoteControl.flow.collectAsState()
    val serverOn by settings.remoteServer.flow.collectAsState()
    val port by context.core.remoteServer.port.collectAsState()
    val androidContext = LocalContext.current
    val addresses = remember(port) { RemoteServer.localAddresses() }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    TopAppBarMinimalTitle {
                        Text("${t.Settings} - ${t.RemoteControl}")
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent
                ),
                navigationIcon = {
                    IconButton(onClick = { context.navController.popBackStack() }) {
                        Icon(FaIcons.ArrowBack, null)
                    }
                },
                actions = {
                    IconButtonPlaceholder()
                },
            )
        },
        content = { contentPadding ->
            Column(
                modifier = Modifier
                    .padding(contentPadding)
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                SettingsSideHeading(t.RemoteControl)
                // BigCar: main switch; off hides the rest and "Reproducir en TV" in Now Playing.
                SettingsSwitchTile(
                    icon = { Icon(FaIcons.Tv, null) },
                    title = { Text(t.RemoteControlEnable) },
                    value = enabled,
                    onChange = { settings.remoteControl.setValue(it) },
                )
                HorizontalDivider()
                if (!enabled) return@Column
                SettingsSimpleTile(
                    icon = { Icon(FaIcons.Tv, null) },
                    title = { Text(t.RemoteControlOther) },
                    subtitle = { Text(t.RemoteControlOtherHint) },
                    onClick = { context.navController.navigate(RemoteViewRoute) },
                )
                HorizontalDivider()
                SettingsSwitchTile(
                    icon = { Icon(FaIcons.Wifi, null) },
                    title = { Text(t.RemoteAllow) },
                    value = serverOn,
                    onChange = { settings.remoteServer.setValue(it) },
                )
                HorizontalDivider()
                if (serverOn) {
                    val shownPort = port ?: RemoteProtocol.DEFAULT_PORT
                    SettingsSimpleTile(
                        icon = { Icon(FaIcons.TvMusic, null) },
                        title = { Text(context.core.remoteServer.deviceName) },
                        subtitle = {
                            Text(
                                t.RemoteAllowHint + "\n" + t.RemoteThisAddress + ": " +
                                    addresses.joinToString(", ") {
                                        if (shownPort == RemoteProtocol.DEFAULT_PORT) it else "$it:$shownPort"
                                    }.ifEmpty { "-" }
                            )
                        },
                    )
                    HorizontalDivider()
                    SettingsSimpleTile(
                        icon = { Icon(FaIcons.Unlink, null) },
                        title = { Text(t.RemoteForgetPhones) },
                        subtitle = { Text(t.RemoteForgetPhonesHint) },
                        onClick = {
                            context.core.remoteServer.forgetPhones()
                            Toast.makeText(androidContext, t.RemoteForgetPhonesDone, Toast.LENGTH_SHORT).show()
                        },
                    )
                }
            }
        },
    )
}
