package com.junior0310.caramp.ui.view.settings

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.ui.components.IconButtonPlaceholder
import com.junior0310.caramp.ui.components.TopAppBarMinimalTitle
import com.junior0310.caramp.ui.components.settings.SettingsSideHeading
import com.junior0310.caramp.ui.components.settings.SettingsSimpleTile
import com.junior0310.caramp.ui.components.settings.SettingsSwitchTile
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons
import com.junior0310.caramp.ui.view.NavApps
import kotlinx.serialization.Serializable

// BigCar: Settings -> Navegación. Shows / hides the rail's "Nav" button and picks which installed
// navigation apps it offers: with one, Nav opens it directly; with both, it asks which (menu).

@Serializable
object NavigationSettingsViewRoute

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NavigationSettingsView(context: ViewContext) {
    val t = context.core.t
    val settings = context.core.settings
    val showButton by settings.navButton.flow.collectAsState()
    val chosen by settings.navApps.flow.collectAsState()
    val androidContext = LocalContext.current
    val installed = remember { NavApps.installed(androidContext) }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    TopAppBarMinimalTitle {
                        Text("${t.Settings} - ${t.Navigation}")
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
                SettingsSideHeading(t.Navigation)
                SettingsSwitchTile(
                    icon = { Icon(FaIcons.Navigation, null) },
                    title = { Text(t.NavShowButton) },
                    value = showButton,
                    onChange = { settings.navButton.setValue(it) },
                )
                HorizontalDivider()
                if (showButton) {
                    SettingsSideHeading(t.NavApps)
                    if (installed.isEmpty()) {
                        SettingsSimpleTile(
                            icon = { Icon(FaIcons.Navigation, null) },
                            title = { Text(t.NavNoneInstalled) },
                        )
                    } else {
                        SettingsSimpleTile(
                            icon = { Icon(FaIcons.Navigation, null) },
                            title = { Text(t.NavAppsHint) },
                        )
                        installed.forEach { app ->
                            HorizontalDivider()
                            val appIcon = remember(app) { NavApps.icon(androidContext, app) }
                            // The installed apps checked here; at least one stays on (else Nav
                            // would have nothing to open: turn the button off for that instead).
                            val enabledHere = installed.filter { it in chosen }
                            SettingsSwitchTile(
                                icon = {
                                    appIcon?.let { Image(it, null, modifier = Modifier.size(28.dp)) }
                                        ?: Icon(FaIcons.Navigation, null)
                                },
                                title = { Text(app.label(context)) },
                                value = app in chosen,
                                onChange = { on ->
                                    when {
                                        on -> settings.navApps.setValue(chosen + app)
                                        enabledHere.size > 1 -> settings.navApps.setValue(chosen - app)
                                    }
                                },
                            )
                        }
                    }
                }
            }
        },
    )
}
