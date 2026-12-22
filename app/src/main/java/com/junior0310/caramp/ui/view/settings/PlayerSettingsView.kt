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
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.junior0310.caramp.ui.components.IconButtonPlaceholder
import com.junior0310.caramp.ui.components.TopAppBarMinimalTitle
import com.junior0310.caramp.ui.components.settings.ConsiderContributingTile
import com.junior0310.caramp.ui.components.settings.SettingsSideHeading
import com.junior0310.caramp.ui.components.settings.SettingsSliderTile
import com.junior0310.caramp.ui.components.settings.SettingsSwitchTile
import com.junior0310.caramp.ui.helpers.ViewContext
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
object PlayerSettingsViewRoute

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PlayerSettingsView(context: ViewContext) {
    val scrollState = rememberScrollState()
    val fadePlayback by context.core.settings.fadePlayback.flow.collectAsState()
    val fadePlaybackDuration by context.core.settings.fadePlaybackDuration.flow.collectAsState()
    val startVolumeEnabled by context.core.settings.startVolumeEnabled.flow.collectAsState()
    val volumeTapDuration by context.core.settings.volumeTapDuration.flow.collectAsState()
    val startVolume by context.core.settings.startVolume.flow.collectAsState()
    val requireAudioFocus by context.core.settings.requireAudioFocus.flow.collectAsState()
    val ignoreAudioFocusLoss by context.core.settings.ignoreAudioFocusLoss.flow.collectAsState()
    val playOnHeadphonesConnect by context.core.settings.playOnHeadphonesConnect.flow.collectAsState()
    val pauseOnHeadphonesDisconnect by context.core.settings.pauseOnHeadphonesDisconnect.flow.collectAsState()
    val seekBackDuration by context.core.settings.seekBackDuration.flow.collectAsState()
    val seekForwardDuration by context.core.settings.seekForwardDuration.flow.collectAsState()
    val gaplessPlayback by context.core.settings.gaplessPlayback.flow.collectAsState()
    val floatingControls by context.core.settings.floatingControls.flow.collectAsState()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    TopAppBarMinimalTitle {
                        Text("${context.core.t.Settings} - ${context.core.t.Player}")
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
                    val seekDurationRange = 3f..60f

                    ConsiderContributingTile(context)
                    SettingsSideHeading(context.core.t.Player)
                    // BigCar: floating controls over other apps. Turning it on asks for the
                    // "display over other apps" permission when it is missing.
                    val overlayAllowed = context.core.floatingControls.canDrawOverlays()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.OpenApp, null)
                        },
                        title = {
                            Column {
                                Text(context.core.t.FloatingControls)
                                Text(
                                    when {
                                        floatingControls && !overlayAllowed ->
                                            context.core.t.FloatingControlsPermission

                                        else -> context.core.t.FloatingControlsDesc
                                    },
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = when {
                                            floatingControls && !overlayAllowed ->
                                                MaterialTheme.colorScheme.error

                                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                    ),
                                )
                            }
                        },
                        value = floatingControls,
                        onChange = { value ->
                            context.core.settings.floatingControls.setValue(value)
                            if (value && !context.core.floatingControls.canDrawOverlays()) {
                                context.activity.startActivity(
                                    context.core.floatingControls.permissionIntent()
                                )
                            }
                        }
                    )
                    HorizontalDivider()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.GraphicEq, null)
                        },
                        title = {
                            Text(context.core.t.FadePlaybackInOut)
                        },
                        value = fadePlayback,
                        onChange = { value ->
                            context.core.settings.fadePlayback.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    SettingsSliderTile(
                        context,
                        icon = {
                            Icon(FaIcons.GraphicEq, null)
                        },
                        title = {
                            Text(context.core.t.FadePlaybackInOut)
                        },
                        label = { value ->
                            Text(context.core.t.XSecs(value.toString()))
                        },
                        range = 0.5f..6f,
                        initialValue = fadePlaybackDuration,
                        onValue = { value ->
                            value.times(2).roundToInt().toFloat().div(2)
                        },
                        onChange = { value ->
                            context.core.settings.fadePlaybackDuration.setValue(value)
                        },
                        onReset = {
                            context.core.settings.fadePlaybackDuration.setValue(
                                context.core.settings.fadePlaybackDuration.defaultValue,
                            )
                        },
                    )
                    // BigCar: how slowly a tap on the volume bar changes the volume.
                    HorizontalDivider()
                    SettingsSliderTile(
                        context,
                        icon = {
                            Icon(FaIcons.VolumeUp, null)
                        },
                        title = {
                            Text(context.core.t.VolumeTapDuration)
                        },
                        label = { value ->
                            Text(context.core.t.XSecs(value.toString()))
                        },
                        range = 0f..5f,
                        initialValue = volumeTapDuration,
                        onValue = { value ->
                            value.times(2).roundToInt().toFloat().div(2)
                        },
                        onChange = { value ->
                            context.core.settings.volumeTapDuration.setValue(value)
                        },
                        onReset = {
                            context.core.settings.volumeTapDuration.setValue(
                                context.core.settings.volumeTapDuration.defaultValue,
                            )
                        },
                    )
                    // BigCar: start at a low volume (services/StartVolume.kt).
                    HorizontalDivider()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.VolumeUp, null)
                        },
                        title = {
                            Column {
                                Text(context.core.t.StartVolume)
                                Text(
                                    context.core.t.StartVolumeDesc,
                                    style = MaterialTheme.typography.bodySmall.copy(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    ),
                                )
                            }
                        },
                        value = startVolumeEnabled,
                        onChange = { value ->
                            context.core.settings.startVolumeEnabled.setValue(value)
                        }
                    )
                    if (startVolumeEnabled) {
                        HorizontalDivider()
                        SettingsSliderTile(
                            context,
                            icon = {
                                Icon(FaIcons.VolumeUp, null)
                            },
                            title = {
                                Text(context.core.t.StartVolume)
                            },
                            label = { value ->
                                Text("${(value * 100).roundToInt()}%")
                            },
                            range = 0.05f..1f,
                            initialValue = startVolume,
                            onValue = { value ->
                                (value * 20).roundToInt() / 20f // 5% steps
                            },
                            onChange = { value ->
                                context.core.settings.startVolume.setValue(value)
                            },
                            onReset = {
                                context.core.settings.startVolume.setValue(
                                    context.core.settings.startVolume.defaultValue,
                                )
                            },
                        )
                    }
                    HorizontalDivider()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.CenterFocusWeak, null)
                        },
                        title = {
                            Text(context.core.t.RequireAudioFocus)
                        },
                        value = requireAudioFocus,
                        onChange = { value ->
                            context.core.settings.requireAudioFocus.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.CenterFocusWeak, null)
                        },
                        title = {
                            Text(context.core.t.IgnoreAudioFocusLoss)
                        },
                        value = ignoreAudioFocusLoss,
                        onChange = { value ->
                            context.core.settings.ignoreAudioFocusLoss.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.Headset, null)
                        },
                        title = {
                            Text(context.core.t.PlayOnHeadphonesConnect)
                        },
                        value = playOnHeadphonesConnect,
                        onChange = { value ->
                            context.core.settings.playOnHeadphonesConnect.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.HeadsetOff, null)
                        },
                        title = {
                            Text(context.core.t.PauseOnHeadphonesDisconnect)
                        },
                        value = pauseOnHeadphonesDisconnect,
                        onChange = { value ->
                            context.core.settings.pauseOnHeadphonesDisconnect.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    SettingsSliderTile(
                        context,
                        icon = {
                            Icon(FaIcons.FastRewind, null)
                        },
                        title = {
                            Text(context.core.t.FastRewindDuration)
                        },
                        label = { value ->
                            Text(context.core.t.XSecs(value.toString()))
                        },
                        range = seekDurationRange,
                        initialValue = seekBackDuration.toFloat(),
                        onValue = { value ->
                            value.roundToInt().toFloat()
                        },
                        onChange = { value ->
                            context.core.settings.seekBackDuration.setValue(value.toInt())
                        },
                        onReset = {
                            context.core.settings.seekBackDuration.setValue(
                                context.core.settings.seekBackDuration.defaultValue,
                            )
                        },
                    )
                    HorizontalDivider()
                    SettingsSliderTile(
                        context,
                        icon = {
                            Icon(FaIcons.FastForward, null)
                        },
                        title = {
                            Text(context.core.t.FastForwardDuration)
                        },
                        label = { value ->
                            Text(context.core.t.XSecs(value.toString()))
                        },
                        range = seekDurationRange,
                        initialValue = seekForwardDuration.toFloat(),
                        onValue = { value ->
                            value.roundToInt().toFloat()
                        },
                        onChange = { value ->
                            context.core.settings.seekForwardDuration.setValue(value.toInt())
                        },
                        onReset = {
                            context.core.settings.seekForwardDuration.setValue(
                                context.core.settings.seekForwardDuration.defaultValue,
                            )
                        },
                    )
                    HorizontalDivider()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.PlayArrow, null)
                        },
                        title = {
                            Text(context.core.t.GaplessPlayback)
                        },
                        value = gaplessPlayback,
                        onChange = { value ->
                            context.core.settings.gaplessPlayback.setValue(value)
                        },
                    )
                }
            }
        }
    )
}
