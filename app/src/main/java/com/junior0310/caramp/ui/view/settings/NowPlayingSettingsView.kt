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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.junior0310.caramp.ui.components.BrightnessMode
import com.junior0310.caramp.ui.components.BrightnessScheduleTiles
import com.junior0310.caramp.ui.components.IconButtonPlaceholder
import com.junior0310.caramp.ui.components.TopAppBarMinimalTitle
import com.junior0310.caramp.ui.components.settings.ConsiderContributingTile
import com.junior0310.caramp.ui.components.settings.SettingsOptionTile
import com.junior0310.caramp.ui.components.settings.SettingsSideHeading
import com.junior0310.caramp.ui.components.settings.SettingsSliderTile
import com.junior0310.caramp.ui.components.settings.SettingsSwitchTile
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.view.NowPlayingButtonShape
import com.junior0310.caramp.ui.view.NowPlayingControlsLayout
import com.junior0310.caramp.ui.view.NowPlayingLyricsLayout
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
object NowPlayingSettingsViewRoute

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSettingsView(context: ViewContext) {
    val scrollState = rememberScrollState()
    val nowPlayingControlsLayout by context.core.settings.nowPlayingControlsLayout.flow.collectAsState()
    val nowPlayingButtonShape by context.core.settings.nowPlayingButtonShape.flow.collectAsState()
    val nowPlayingTitleScale by context.core.settings.nowPlayingTitleScale.flow.collectAsState()
    val nowPlayingAdditionalInfo by context.core.settings.nowPlayingAdditionalInfo.flow.collectAsState()
    val nowPlayingSeekControls by context.core.settings.nowPlayingSeekControls.flow.collectAsState()
    val nowPlayingLyricsLayout by context.core.settings.nowPlayingLyricsLayout.flow.collectAsState()
    val lyricsKeepScreenAwake by context.core.settings.lyricsKeepScreenAwake.flow.collectAsState()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    TopAppBarMinimalTitle {
                        Text("${context.core.t.Settings} - ${context.core.t.NowPlaying}")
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
                    ConsiderContributingTile(context)
                    SettingsSideHeading(context.core.t.NowPlaying)
                    SettingsOptionTile(
                        icon = {
                            Icon(FaIcons.Dashboard, null)
                        },
                        title = {
                            Text(context.core.t.ControlsLayout)
                        },
                        value = nowPlayingControlsLayout,
                        values = NowPlayingControlsLayout.entries
                            .associateWith { it.label(context) },
                        onChange = { value ->
                            context.core.settings.nowPlayingControlsLayout.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    // BigCar: circles or rounded rectangles for the 5 main playback buttons.
                    SettingsOptionTile(
                        icon = {
                            Icon(FaIcons.PlayCircle, null)
                        },
                        title = {
                            Text(context.core.t.ButtonShape)
                        },
                        value = nowPlayingButtonShape,
                        values = NowPlayingButtonShape.entries
                            .associateWith { it.label(context) },
                        onChange = { value ->
                            context.core.settings.nowPlayingButtonShape.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    // BigCar: song title size, also here (where it is looked for), not only in
                    // Appearance > Text & UI sizes. Same setting; long titles still shrink to fit.
                    SettingsSliderTile(
                        context,
                        icon = {
                            Icon(FaIcons.FormatSize, null)
                        },
                        title = {
                            Text(context.core.t.SizeNowPlayingTitle)
                        },
                        label = { value ->
                            Text("×${"%.2f".format(value)}")
                        },
                        range = 0.5f..3f,
                        initialValue = nowPlayingTitleScale,
                        onValue = { value ->
                            (value * 20).roundToInt() / 20f // 0.05 steps
                        },
                        onChange = { value ->
                            context.core.settings.nowPlayingTitleScale.setValue(value)
                        },
                        onReset = {
                            context.core.settings.nowPlayingTitleScale.setValue(1f)
                        },
                    )
                    HorizontalDivider()
                    SettingsOptionTile(
                        icon = {
                            Icon(FaIcons.Article, null)
                        },
                        title = {
                            Text(context.core.t.LyricsLayout)
                        },
                        value = nowPlayingLyricsLayout,
                        values = NowPlayingLyricsLayout.entries
                            .associateWith { it.label(context) },
                        onChange = { value ->
                            context.core.settings.nowPlayingLyricsLayout.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    // BigCar: open the player (with restored song + position) on app launch.
                    val openPlayerOnStartup by context.core.settings.openPlayerOnStartup.flow.collectAsState()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.PlayCircle, null)
                        },
                        title = {
                            Text("Open player on startup")
                        },
                        value = openPlayerOnStartup,
                        onChange = { value ->
                            context.core.settings.openPlayerOnStartup.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    // BigCar: resume playing the last song from its position on startup.
                    val resumeOnStartup by context.core.settings.resumeOnStartup.flow.collectAsState()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.PlayArrow, null)
                        },
                        title = {
                            Text("Resume playback on startup")
                        },
                        value = resumeOnStartup,
                        onChange = { value ->
                            context.core.settings.resumeOnStartup.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    // BigCar: right-edge brightness bar + what it dims (app only vs the unit's screen).
                    val brightnessBarOn by context.core.settings.nowPlayingBrightnessBar.flow.collectAsState()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.Sun, null)
                        },
                        title = {
                            Text(context.core.t.BrightnessBar)
                        },
                        value = brightnessBarOn,
                        onChange = { value ->
                            context.core.settings.nowPlayingBrightnessBar.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    val brightnessMode by context.core.settings.brightnessMode.flow.collectAsState()
                    SettingsOptionTile(
                        icon = {
                            Icon(FaIcons.Moon, null)
                        },
                        title = {
                            Text(context.core.t.BrightnessControl)
                        },
                        value = brightnessMode,
                        values = mapOf(
                            BrightnessMode.App to context.core.t.AppBrightness,
                            BrightnessMode.Screen to context.core.t.ScreenBrightness,
                        ),
                        onChange = { value ->
                            context.core.settings.brightnessMode.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    // BigCar: automatic brightness by time of day (e.g. 16:00 -> 70%, 19:00 -> 30%).
                    BrightnessScheduleTiles(context)
                    HorizontalDivider()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.Wysiwyg, null)
                        },
                        title = {
                            Text(context.core.t.ShowAudioInformation)
                        },
                        value = nowPlayingAdditionalInfo,
                        onChange = { value ->
                            context.core.settings.nowPlayingAdditionalInfo.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.Forward30, null)
                        },
                        title = {
                            Text(context.core.t.ShowSeekControls)
                        },
                        value = nowPlayingSeekControls,
                        onChange = { value ->
                            context.core.settings.nowPlayingSeekControls.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.Lyrics, null)
                        },
                        title = {
                            Text(context.core.t.KeepScreenAwakeOnLyrics)
                        },
                        value = lyricsKeepScreenAwake,
                        onChange = { value ->
                            context.core.settings.lyricsKeepScreenAwake.setValue(value)
                        }
                    )
                }
            }
        }
    )
}

fun NowPlayingControlsLayout.label(context: ViewContext) = when (this) {
    NowPlayingControlsLayout.CompactLeft -> context.core.t.CompactLeft
    NowPlayingControlsLayout.CompactRight -> context.core.t.CompactRight
    NowPlayingControlsLayout.Traditional -> context.core.t.Traditional
}

fun NowPlayingButtonShape.label(context: ViewContext) = when (this) {
    NowPlayingButtonShape.Circle -> context.core.t.ButtonShapeCircle
    NowPlayingButtonShape.RoundedRect -> context.core.t.ButtonShapeRoundedRect
}

fun NowPlayingLyricsLayout.label(context: ViewContext) = when (this) {
    NowPlayingLyricsLayout.ReplaceArtwork -> context.core.t.ReplaceArtwork
    NowPlayingLyricsLayout.SeparatePage -> context.core.t.SeparatePage
}
