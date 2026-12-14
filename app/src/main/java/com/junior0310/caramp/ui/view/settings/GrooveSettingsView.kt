package com.junior0310.caramp.ui.view.settings

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.repeatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.groove.Groove
import com.junior0310.caramp.ui.components.AdaptiveSnackbar
import com.junior0310.caramp.ui.components.IconButtonPlaceholder
import com.junior0310.caramp.ui.components.TopAppBarMinimalTitle
import com.junior0310.caramp.ui.components.settings.ConsiderContributingTile
import com.junior0310.caramp.ui.components.settings.SettingsMultiGrooveFolderTile
import com.junior0310.caramp.ui.components.settings.SettingsMultiSystemFolderTile
import com.junior0310.caramp.ui.components.settings.SettingsMultiTextOptionTile
import com.junior0310.caramp.ui.components.settings.SettingsOptionTile
import com.junior0310.caramp.ui.components.settings.SettingsSideHeading
import com.junior0310.caramp.ui.components.settings.SettingsSimpleTile
import com.junior0310.caramp.ui.components.settings.SettingsSliderTile
import com.junior0310.caramp.ui.components.settings.SettingsSwitchTile
import com.junior0310.caramp.ui.components.settings.SettingsTextInputTile
import com.junior0310.caramp.ui.helpers.TransitionDurations
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.view.SettingsViewRoute
import com.junior0310.caramp.utils.ImagePreserver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

@Serializable
data class GrooveSettingsViewRoute(val initialElement: String? = null)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GrooveSettingsView(context: ViewContext, route: GrooveSettingsViewRoute) {
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollState = rememberScrollState()
    val songsFilterPattern by context.core.settings.songsFilterPattern.flow.collectAsState()
    val minSongDuration by context.core.settings.minSongDuration.flow.collectAsState()
    val blacklistFolders by context.core.settings.blacklistFolders.flow.collectAsState()
    val whitelistFolders by context.core.settings.whitelistFolders.flow.collectAsState()
    val artistTagSeparators by context.core.settings.artistTagSeparators.flow.collectAsState()
    val genreTagSeparators by context.core.settings.genreTagSeparators.flow.collectAsState()
    val mediaFolders by context.core.settings.mediaFolders.flow.collectAsState()
    val artworkQuality by context.core.settings.artworkQuality.flow.collectAsState()
    val caseSensitiveSorting by context.core.settings.caseSensitiveSorting.flow.collectAsState()
    val useMetaphony by context.core.settings.useMetaphony.flow.collectAsState()
    val scanOnStartup by context.core.settings.scanOnStartup.flow.collectAsState()

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        snackbarHost = {
            SnackbarHost(snackbarHostState) {
                AdaptiveSnackbar(it)
            }
        },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    TopAppBarMinimalTitle {
                        Text("${context.core.t.Settings} - ${context.core.t.Groove}")
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent,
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
                    val defaultSongsFilterPattern = ".*"
                    val minSongDurationRange = 0f..60f

                    ConsiderContributingTile(context)
                    SettingsSideHeading(context.core.t.Groove)
                    SpotlightTile(route.initialElement == SettingsViewRoute.ELEMENT_MEDIA_FOLDERS) {
                        SettingsMultiSystemFolderTile(
                            context,
                            icon = {
                                Icon(FaIcons.LibraryMusic, null)
                            },
                            title = {
                                Text(context.core.t.MediaFolders)
                            },
                            initialValues = mediaFolders,
                            onChange = { values ->
                                context.core.settings.mediaFolders.setValue(values)
                                refreshMediaLibrary(context.core)
                            }
                        )
                    }
                    HorizontalDivider()
                    SettingsTextInputTile(
                        context,
                        icon = {
                            Icon(FaIcons.FilterAlt, null)
                        },
                        title = {
                            Text(context.core.t.SongsFilterPattern)
                        },
                        value = songsFilterPattern ?: defaultSongsFilterPattern,
                        onReset = {
                            context.core.settings.songsFilterPattern.setValue(null)
                        },
                        onChange = { value ->
                            context.core.settings.songsFilterPattern.setValue(
                                when (value) {
                                    defaultSongsFilterPattern -> null
                                    else -> value
                                }
                            )
                            refreshMediaLibrary(context.core)
                        }
                    )
                    HorizontalDivider()
                    SettingsSliderTile(
                        context,
                        icon = {
                            Icon(FaIcons.FilterAlt, null)
                        },
                        title = {
                            Text(context.core.t.MinSongDurationFilter)
                        },
                        label = { value ->
                            Text(context.core.t.XSecs(value.toString()))
                        },
                        range = minSongDurationRange,
                        initialValue = minSongDuration.toFloat(),
                        onValue = { value ->
                            value.roundToInt().toFloat()
                        },
                        onChange = { value ->
                            context.core.settings.minSongDuration.setValue(value.toInt())
                        },
                        onReset = {
                            context.core.settings.minSongDuration.setValue(
                                context.core.settings.minSongDuration.defaultValue,
                            )
                        },
                    )
                    HorizontalDivider()
                    SettingsMultiGrooveFolderTile(
                        context,
                        icon = {
                            Icon(FaIcons.RuleFolder, null)
                        },
                        title = {
                            Text(context.core.t.BlacklistFolders)
                        },
                        explorer = context.core.groove.exposer.explorer,
                        initialValues = blacklistFolders,
                        onChange = { values ->
                            context.core.settings.blacklistFolders.setValue(values)
                            refreshMediaLibrary(context.core)
                        }
                    )
                    HorizontalDivider()
                    SettingsMultiGrooveFolderTile(
                        context,
                        icon = {
                            Icon(FaIcons.RuleFolder, null)
                        },
                        title = {
                            Text(context.core.t.WhitelistFolders)
                        },
                        explorer = context.core.groove.exposer.explorer,
                        initialValues = whitelistFolders,
                        onChange = { values ->
                            context.core.settings.whitelistFolders.setValue(values)
                            refreshMediaLibrary(context.core)
                        }
                    )
                    HorizontalDivider()
                    SettingsMultiTextOptionTile(
                        context,
                        icon = {
                            Icon(FaIcons.SpaceBar, null)
                        },
                        title = {
                            Text(context.core.t.ArtistTagValueSeparators)
                        },
                        values = artistTagSeparators.toList(),
                        onChange = {
                            context.core.settings.artistTagSeparators.setValue(it.toSet())
                            refreshMediaLibrary(context.core)
                        },
                    )
                    HorizontalDivider()
                    SettingsMultiTextOptionTile(
                        context,
                        icon = {
                            Icon(FaIcons.SpaceBar, null)
                        },
                        title = {
                            Text(context.core.t.GenreTagValueSeparators)
                        },
                        values = genreTagSeparators.toList(),
                        onChange = {
                            context.core.settings.genreTagSeparators.setValue(it.toSet())
                            refreshMediaLibrary(context.core)
                        },
                    )
                    HorizontalDivider()
                    SettingsOptionTile(
                        icon = {
                            Icon(FaIcons.Image, null)
                        },
                        title = {
                            Text(context.core.t.ArtworkQuality)
                        },
                        value = artworkQuality,
                        values = ImagePreserver.Quality.entries
                            .associateWith { it.label(context) },
                        onChange = { value ->
                            context.core.settings.artworkQuality.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.TextFields, null)
                        },
                        title = {
                            Text(context.core.t.CaseSensitiveSorting)
                        },
                        value = caseSensitiveSorting,
                        onChange = { value ->
                            context.core.settings.caseSensitiveSorting.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.FindInPage, null)
                        },
                        title = {
                            Text(context.core.t.UseMetaphonyMetadataDecoder)
                        },
                        value = useMetaphony,
                        onChange = { value ->
                            context.core.settings.useMetaphony.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    // BigCar: OFF = load instantly from cache (car-friendly); ON = rescan every launch.
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.Autorenew, null)
                        },
                        title = {
                            Text("Rescan library on every startup")
                        },
                        value = scanOnStartup,
                        onChange = { value ->
                            context.core.settings.scanOnStartup.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    SettingsSimpleTile(
                        icon = {
                            Icon(FaIcons.Storage, null)
                        },
                        title = {
                            Text(context.core.t.ClearSongCache)
                        },
                        onClick = {
                            refreshMediaLibrary(context.core, true)
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(
                                    context.core.t.SongCacheCleared,
                                    withDismissAction = true,
                                )
                            }
                        }
                    )
                }
            }
        }
    )
}

fun ImagePreserver.Quality.label(context: ViewContext) = when (this) {
    ImagePreserver.Quality.Low -> context.core.t.Low
    ImagePreserver.Quality.Medium -> context.core.t.Medium
    ImagePreserver.Quality.High -> context.core.t.High
    ImagePreserver.Quality.Loseless -> context.core.t.Loseless
}

private fun refreshMediaLibrary(core: Core, clearCache: Boolean = false) {
    core.radio.stop()
    core.groove.coroutineScope.launch {
        val options = Groove.FetchOptions(
            resetInMemoryCache = true,
            resetPersistentCache = clearCache,
        )
        core.groove.fetch(options)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun SpotlightTile(isInSpotlight: Boolean, content: @Composable (() -> Unit)) {
    val bringIntoViewRequester = remember { BringIntoViewRequester() }
    val highlightAlphaAnimated = remember { Animatable(0f) }
    val highlightColor = MaterialTheme.colorScheme.surfaceTint

    LaunchedEffect(isInSpotlight) {
        if (isInSpotlight) {
            bringIntoViewRequester.bringIntoView()
            delay(100)
            highlightAlphaAnimated.animateTo(
                targetValue = 0.3f,
                animationSpec = repeatable(
                    2,
                    TransitionDurations.Fast.asTween(easing = LinearEasing)
                ),
            )
            highlightAlphaAnimated.snapTo(0f)
        }
    }

    Box(
        modifier = Modifier
            .bringIntoViewRequester(bringIntoViewRequester)
            .drawWithContent {
                drawContent()
                drawRect(color = highlightColor, alpha = highlightAlphaAnimated.value)
            }
    ) {
        content()
    }
}
