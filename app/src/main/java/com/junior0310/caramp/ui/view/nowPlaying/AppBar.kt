package com.junior0310.caramp.ui.view.nowPlaying

import com.junior0310.caramp.ui.components.ScaledDropdownMenu
import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.groove.Song
import com.junior0310.caramp.ui.components.MarqueeText
import com.junior0310.caramp.ui.components.TopAppBarMinimalTitle
import com.junior0310.caramp.ui.components.VideoFullscreen
import com.junior0310.caramp.ui.components.isVideo
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.view.RemoteViewRoute
import com.junior0310.caramp.ui.view.SettingsViewRoute

// BigCar: shared flag so the top-right kebab opens the options sheet rendered by NowPlayingBodyBottomBar.
object NowPlayingMenu {
    val show = mutableStateOf(false)
}


// BigCar: fullscreen button in the app bar, which is visible in every layout (the 50/50 split-screen
// layout has no artwork, so no spectrum long-press or video expand button there). A video opens the
// fullscreen video; anything else the last fullscreen spectrum. It lived in the bottom row first, but
// there it squeezed the queue counter to a dot.
@Composable
private fun NowPlayingFullscreenButton(context: ViewContext, song: Song) {
    val videoOn by context.core.settings.showVideo.flow.collectAsState()
    val spectrumOnly = currentVisualization(context, song) == NowPlayingVisualization.SpectrumOnly
    IconButton(
        onClick = {
            // BigCar: with only the spectrum showing, fullscreen is the spectrum's too.
            if (videoOn && song.isVideo && !spectrumOnly) {
                VideoFullscreen.active.value = true
            } else {
                context.core.settings.nowPlayingView.setValue(
                    context.core.settings.lastFullscreenView.value
                )
            }
        }
    ) {
        Icon(FaIcons.Fullscreen, null)
    }
}

// BigCar: what the artwork area shows. Video = the video picture, Spectrum = the cover with the
// spectrum overlay, Both = video + spectrum, SpectrumOnly = the spectrum alone over the whole area,
// None = only the cover (YouTube: the thumbnail). It is the settings showVideo + nowPlayingSpectrum +
// nowPlayingSpectrumOnly seen as one choice. A song that is not a video has no Video / Both
// (showVideo does nothing for it and is left as it is).
enum class NowPlayingVisualization(
    val video: Boolean,
    val spectrum: Boolean,
    val only: Boolean = false,
) {
    Video(true, false),
    Spectrum(false, true),
    Both(true, true),
    SpectrumOnly(false, true, only = true),
    None(false, false);

    fun label(context: ViewContext) = when (this) {
        Video -> context.core.t.VisualizationVideo
        Spectrum -> context.core.t.VisualizationSpectrum
        Both -> context.core.t.VisualizationBoth
        SpectrumOnly -> context.core.t.VisualizationSpectrumOnly
        None -> context.core.t.VisualizationNone
    }

    companion object {
        fun available(song: Song) = if (song.isVideo) entries.toList() else listOf(Spectrum, SpectrumOnly, None)

        fun of(song: Song, video: Boolean, spectrum: Boolean, only: Boolean) = when {
            spectrum && only -> SpectrumOnly
            !song.isVideo -> if (spectrum) Spectrum else None
            else -> entries.first { it.video == video && it.spectrum == spectrum && !it.only }
        }

        fun apply(context: ViewContext, song: Song, mode: NowPlayingVisualization) {
            if (song.isVideo) context.core.settings.showVideo.setValue(mode.video)
            context.core.settings.nowPlayingSpectrum.setValue(mode.spectrum)
            context.core.settings.nowPlayingSpectrumOnly.setValue(mode.only)
        }
    }
}

@Composable
private fun currentVisualization(context: ViewContext, song: Song): NowPlayingVisualization {
    val video by context.core.settings.showVideo.flow.collectAsState()
    val spectrum by context.core.settings.nowPlayingSpectrum.flow.collectAsState()
    val only by context.core.settings.nowPlayingSpectrumOnly.flow.collectAsState()
    return NowPlayingVisualization.of(song, video, spectrum, only)
}

@Composable
private fun NowPlayingVisualizationIcon(mode: NowPlayingVisualization, tint: Color) {
    when (mode) {
        NowPlayingVisualization.Video -> Icon(FaIcons.Movie, null, tint = tint)
        NowPlayingVisualization.SpectrumOnly -> Icon(FaIcons.GraphicEq, null, tint = tint)
        NowPlayingVisualization.None -> Icon(FaIcons.Image, null, tint = tint)
        // Picture or film with a small spectrum badge in the corner.
        NowPlayingVisualization.Spectrum, NowPlayingVisualization.Both -> Box {
            Icon(
                if (mode == NowPlayingVisualization.Both) FaIcons.Movie else FaIcons.Image,
                null,
                tint = tint,
            )
            Icon(
                FaIcons.GraphicEq,
                null,
                tint = tint,
                modifier = Modifier
                    .size(14.dp)
                    .align(Alignment.BottomEnd)
                    .offset(x = 6.dp, y = 4.dp)
                    .background(MaterialTheme.colorScheme.surface, CircleShape)
                    .padding(1.dp),
            )
        }
    }
}

// BigCar: one tap steps through the visualization modes (was a video on/off button). The audio keeps
// playing in every mode.
@Composable
private fun NowPlayingVisualizationButton(context: ViewContext, song: Song) {
    val mode = currentVisualization(context, song)
    IconButton(
        onClick = {
            val modes = NowPlayingVisualization.available(song)
            val next = modes[(modes.indexOf(mode) + 1) % modes.size]
            NowPlayingVisualization.apply(context, song, next)
        }
    ) {
        NowPlayingVisualizationIcon(
            mode,
            if (mode == NowPlayingVisualization.None) LocalContentColor.current
            else MaterialTheme.colorScheme.primary,
        )
    }
}

// BigCar: the top-right kebab is now a pull-down: play on TV (moved out of the top bar, it is used
// rarely), the visualization modes by name, the full options sheet and Settings. Tinted while linked
// to a TV box, so it is still clear that plays go to the TV.
@Composable
private fun NowPlayingMoreMenu(context: ViewContext, song: Song?) {
    var open by remember { mutableStateOf(false) }
    val linked by context.core.remoteClient.connected.collectAsState()
    // BigCar: "Reproducir en TV" only while remote control is on (Settings -> Control remoto).
    val remoteOn by context.core.settings.remoteControl.flow.collectAsState()
    val accent = MaterialTheme.colorScheme.primary
    Box {
        IconButton(onClick = { open = true }) {
            Icon(
                FaIcons.MoreVert,
                null,
                tint = if (linked != null) accent else LocalContentColor.current,
            )
        }
        // BigCar: scaled like the rest of the UI (a popup is its own window and missed the app scale).
        ScaledDropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            if (remoteOn) {
                DropdownMenuItem(
                    text = { Text(context.core.t.PlayOnTv) },
                    leadingIcon = {
                        Icon(FaIcons.Tv, null, tint = if (linked != null) accent else LocalContentColor.current)
                    },
                    onClick = {
                        open = false
                        context.navController.navigate(RemoteViewRoute)
                    },
                )
            }
            val casting by context.core.remoteClient.casting.collectAsState()
            if (song != null && !casting) {
                if (remoteOn) HorizontalDivider()
                Text(
                    context.core.t.Visualization,
                    style = MaterialTheme.typography.labelLarge,
                    color = LocalContentColor.current.copy(alpha = 0.7f),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                )
                val current = currentVisualization(context, song)
                NowPlayingVisualization.available(song).forEach { mode ->
                    val selected = mode == current
                    DropdownMenuItem(
                        text = { Text(mode.label(context)) },
                        leadingIcon = {
                            NowPlayingVisualizationIcon(
                                mode,
                                if (selected) accent else LocalContentColor.current,
                            )
                        },
                        trailingIcon = if (selected) {
                            { Icon(FaIcons.Check, null, tint = accent) }
                        } else null,
                        onClick = {
                            open = false
                            NowPlayingVisualization.apply(context, song, mode)
                        },
                    )
                }
            }
            HorizontalDivider()
            DropdownMenuItem(
                text = { Text(context.core.t.MoreOptions) },
                leadingIcon = { Icon(FaIcons.Tune, null) },
                onClick = {
                    open = false
                    NowPlayingMenu.show.value = true
                },
            )
            DropdownMenuItem(
                text = { Text(context.core.t.Settings) },
                leadingIcon = { Icon(FaIcons.Settings, null) },
                onClick = {
                    open = false
                    context.navController.navigate(SettingsViewRoute())
                },
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingAppBar(context: ViewContext, song: Song? = null) {
    CenterAlignedTopAppBar(
        title = {
            TopAppBarMinimalTitle {
                // BigCar: one line that scrolls when the action icons leave too little room (it
                // used to break mid-word: "Reproduci / endo ahora").
                // BigCar: while this phone controls a TV box, the title says where it plays.
                val box by context.core.remoteClient.connected.collectAsState()
                val casting by context.core.remoteClient.casting.collectAsState()
                val onBox = box?.takeIf { casting }
                MarqueeText(
                    onBox?.let { context.core.t.RemoteOnTvX(it.name) } ?: context.core.t.NowPlaying,
                    style = onBox?.let { LocalTextStyle.current.copy(color = MaterialTheme.colorScheme.primary) }
                        ?: LocalTextStyle.current,
                )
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
                Icon(
                    FaIcons.ExpandMore,
                    null,
                    modifier = Modifier.size(32.dp)
                )
            }
        },
        actions = {
            // BigCar: picture and spectrum belong to the TV while this phone controls it.
            val casting by context.core.remoteClient.casting.collectAsState()
            if (!casting) {
                song?.let { NowPlayingVisualizationButton(context, it) }
                song?.let { NowPlayingFullscreenButton(context, it) }
            }
            NowPlayingMoreMenu(context, song)
        },
    )
}

@Composable
fun NowPlayingLandscapeAppBar(context: ViewContext, song: Song) {
    Row(
        modifier = Modifier.padding(defaultHorizontalPadding, 4.dp, 12.dp, 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TopAppBarMinimalTitle(
            modifier = Modifier.weight(1f),
            fillMaxWidth = false,
        ) {
            Text(context.core.t.NowPlaying)
        }
        val casting by context.core.remoteClient.casting.collectAsState()
        if (!casting) {
            NowPlayingVisualizationButton(context, song)
            NowPlayingFullscreenButton(context, song)
        }
        NowPlayingMoreMenu(context, song)
        IconButton(
            onClick = {
                context.navController.popBackStack()
            }
        ) {
            Icon(
                FaIcons.ExpandMore,
                null,
                modifier = Modifier.size(32.dp)
            )
        }
    }
}
