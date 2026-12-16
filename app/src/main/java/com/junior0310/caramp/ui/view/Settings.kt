package com.junior0310.caramp.ui.view

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.material3.ListItem
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import com.junior0310.caramp.ui.components.settings.SettingsTileDefaults
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import com.junior0310.caramp.ui.icons.FaIcons

import android.net.Uri
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.junior0310.caramp.R
import com.junior0310.caramp.services.AppMeta
import com.junior0310.caramp.ui.components.IconButtonPlaceholder
import com.junior0310.caramp.ui.components.TopAppBarMinimalTitle
import com.junior0310.caramp.ui.components.settings.ConsiderContributingTile
import com.junior0310.caramp.ui.components.settings.SettingsSimpleTile
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.view.settings.AppearanceSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.GrooveSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.HomePageSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.KeyboardSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.RemoteSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.NavigationSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.MiniPlayerSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.NowPlayingSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.PlayerSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.UpdateSettingsViewRoute
import com.junior0310.caramp.utils.ActivityUtils
import kotlinx.serialization.Serializable

@Serializable
data class SettingsViewRoute(val initialElement: String? = null) {
    companion object {
        const val ELEMENT_MEDIA_FOLDERS = "media_folders"
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsView(context: ViewContext, route: SettingsViewRoute) {
    val configuration = LocalConfiguration.current
    val scrollState = rememberScrollState()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    TopAppBarMinimalTitle {
                        Text(context.core.t.Settings)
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
                    // BigCar: removed Core branding, "consider contributing" tile and social links.
                    // BigCar: Home first (most-used: tabs / Suggested / Favorites config).
                    SettingsSimpleTile(
                        icon = {
                            Icon(FaIcons.Home, null)
                        },
                        title = {
                            Text(context.core.t.Home)
                        },
                        onClick = {
                            context.navController.navigate(HomePageSettingsViewRoute)
                        },
                    )
                    HorizontalDivider()
                    SettingsSimpleTile(
                        icon = {
                            Icon(FaIcons.LibraryMusic, null)
                        },
                        title = {
                            Text(context.core.t.Groove)
                        },
                        onClick = {
                            context.navController.navigate(
                                GrooveSettingsViewRoute(route.initialElement)
                            )
                        },
                    )
                    HorizontalDivider()
                    SettingsSimpleTile(
                        icon = {
                            Icon(FaIcons.Radio, null)
                        },
                        title = {
                            Text(context.core.t.Player)
                        },
                        onClick = {
                            context.navController.navigate(PlayerSettingsViewRoute)
                        },
                    )
                    HorizontalDivider()
                    SettingsSimpleTile(
                        icon = {
                            Icon(FaIcons.Palette, null)
                        },
                        title = {
                            Text(context.core.t.Appearance)
                        },
                        onClick = {
                            context.navController.navigate(AppearanceSettingsViewRoute)
                        },
                    )
                    HorizontalDivider()
                    SettingsSimpleTile(
                        icon = {
                            Icon(FaIcons.MusicNote, null)
                        },
                        title = {
                            Text(context.core.t.MiniPlayer)
                        },
                        onClick = {
                            context.navController.navigate(MiniPlayerSettingsViewRoute)
                        },
                    )
                    HorizontalDivider()
                    SettingsSimpleTile(
                        icon = {
                            Icon(FaIcons.MusicNote, null)
                        },
                        title = {
                            Text(context.core.t.NowPlaying)
                        },
                        onClick = {
                            context.navController.navigate(NowPlayingSettingsViewRoute)
                        },
                    )
                    HorizontalDivider()
                    // BigCar: CarAmp keyboard (IME).
                    SettingsSimpleTile(
                        icon = {
                            Icon(FaIcons.Keyboard, null)
                        },
                        title = {
                            Text(context.core.t.Keyboard)
                        },
                        onClick = {
                            context.navController.navigate(KeyboardSettingsViewRoute)
                        },
                    )
                    HorizontalDivider()
                    // BigCar: phone remote control of a CarAmp TV box.
                    SettingsSimpleTile(
                        icon = {
                            Icon(FaIcons.Tv, null)
                        },
                        title = {
                            Text(context.core.t.RemoteControl)
                        },
                        onClick = {
                            context.navController.navigate(RemoteSettingsViewRoute)
                        },
                    )
                    HorizontalDivider()
                    // BigCar: rail "Nav" button (show / hide, Waze / Google Maps / both).
                    SettingsSimpleTile(
                        icon = {
                            Icon(FaIcons.Navigation, null)
                        },
                        title = {
                            Text(context.core.t.Navigation)
                        },
                        onClick = {
                            context.navController.navigate(NavigationSettingsViewRoute)
                        },
                    )
                    HorizontalDivider()
                    // BigCar: updates from the Nextcloud release folder (check, history). Holding
                    // it for 5 s opens the hidden "Arreglos pendientes" list instead.
                    UpdatesTile(context)
                }
            }
        }
    )
}

/**
 * BigCar: Settings -> "Actualizaciones". A tap opens the updates page; holding it for
 * [PENDING_FIXES_HOLD_MS] opens the hidden pending-fixes list (nothing shows while holding; a short
 * vibration when it opens), and the release that follows is not taken as a tap.
 */
@Composable
private fun UpdatesTile(context: ViewContext) {
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    var held by remember { mutableStateOf(false) }

    Box(
        modifier = Modifier.pointerInput(Unit) {
            detectTapGestures(
                onPress = {
                    held = false
                    val job = scope.launch {
                        delay(PENDING_FIXES_HOLD_MS)
                        held = true
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        context.navController.navigate(PendingFixesViewRoute)
                    }
                    tryAwaitRelease()
                    job.cancel()
                },
                onTap = {
                    if (!held) context.navController.navigate(UpdateSettingsViewRoute)
                    held = false
                },
            )
        },
    ) {
        ListItem(
            colors = SettingsTileDefaults.listItemColors(),
            leadingContent = { Icon(FaIcons.CheckUpdates, null) },
            headlineContent = { Text(context.core.t.Updates) },
        )
    }
}

private const val PENDING_FIXES_HOLD_MS = 5000L

@Composable
private fun LinkChip(context: ViewContext, icon: ImageVector? = null, label: String, url: String) {
    Row(
        modifier = Modifier
            .border(
                1.dp,
                MaterialTheme.colorScheme.outlineVariant,
                RoundedCornerShape(4.dp),
            )
            .clip(RoundedCornerShape(4.dp))
            .clickable {
                ActivityUtils.startBrowserActivity(context.activity, Uri.parse(url))
            }
            .padding(6.dp, 4.dp),
    ) {
        icon?.let {
            Icon(
                it,
                null,
                modifier = Modifier.size(16.dp),
                tint = MaterialTheme.colorScheme.primary,
            )
            Spacer(modifier = Modifier.width(4.dp))
        }
        Text(label, style = MaterialTheme.typography.labelLarge)
    }
}
