package com.junior0310.caramp.ui.view

import androidx.compose.animation.AnimatedContentScope
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.foundation.layout.Box
import com.junior0310.caramp.ui.components.UpdateDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import com.junior0310.caramp.ui.components.QueueAddedMessage
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import com.junior0310.caramp.ui.components.VideoFullscreen
import com.junior0310.caramp.ui.components.isVideo
import kotlinx.coroutines.withTimeoutOrNull
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination
import androidx.navigation.NavGraphBuilder
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.junior0310.caramp.MainActivity
import com.junior0310.caramp.Core
import com.junior0310.caramp.ui.helpers.ScaleTransition
import com.junior0310.caramp.ui.helpers.SlideTransition
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.components.BrightnessHost
import com.junior0310.caramp.ui.theme.CoreTheme
import com.junior0310.caramp.ui.view.settings.AppearanceSettingsView
import com.junior0310.caramp.ui.view.settings.AppearanceSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.GrooveSettingsView
import com.junior0310.caramp.ui.view.settings.GrooveSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.HomePageSettingsView
import com.junior0310.caramp.ui.view.settings.HomePageSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.KeyboardSettingsView
import com.junior0310.caramp.ui.view.settings.KeyboardSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.RemoteSettingsView
import com.junior0310.caramp.ui.view.settings.NavigationSettingsView
import com.junior0310.caramp.ui.view.settings.NavigationSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.RemoteSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.MiniPlayerSettingsView
import com.junior0310.caramp.ui.view.settings.MiniPlayerSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.NowPlayingSettingsView
import com.junior0310.caramp.ui.view.settings.NowPlayingSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.PlayerSettingsView
import com.junior0310.caramp.ui.view.settings.PlayerSettingsViewRoute
import com.junior0310.caramp.ui.view.settings.UpdateSettingsView
import com.junior0310.caramp.ui.view.settings.UpdateSettingsViewRoute
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.serializer

private const val REMOTE_VIDEO_WAIT_MS = 5000L

@Composable
fun BaseView(core: Core, activity: MainActivity) {
    val navController = rememberNavController()
    val context = remember {
        ViewContext(
            core = core,
            activity = activity,
            navController = navController,
        )
    }

    // BigCar: on launch, jump straight to the player with the restored last song + position.
    LaunchedEffect(Unit) {
        if (!core.settings.openPlayerOnStartup.value) return@LaunchedEffect
        core.groove.readyDeferred.await()
        // Wait (briefly) for the previous queue to be restored, then open the now-playing screen —
        // but only if the user hasn't already navigated away from Home.
        val hasSong = withTimeoutOrNull(5000) {
            core.radio.observatory.queueIndex.first {
                it >= 0 && core.radio.observatory.queue.value.isNotEmpty()
            }
            true
        } ?: false
        if (hasSong && navController.previousBackStackEntry == null) {
            navController.navigate(NowPlayingViewRoute) { launchSingleTop = true }
        }
    }

    // BigCar: phone remote control. What a phone sends opens Now Playing on this device (the TV); a
    // video goes fullscreen as soon as it is the current song (earlier, Now Playing would still show
    // the previous song and close the fullscreen video right away).
    val currentSongId = remember(core) {
        combine(core.radio.observatory.queue, core.radio.observatory.queueIndex) { queue, index ->
            queue.getOrNull(index)
        }
    }
    fun present(songId: String) {
        navController.navigate(NowPlayingViewRoute) { launchSingleTop = true }
        val song = core.groove.song.get(songId) ?: return
        if (song.isVideo && core.settings.showVideo.value) {
            core.settings.nowPlayingView.setValue(NowPlayingView.Normal)
            VideoFullscreen.active.value = true
        } else {
            VideoFullscreen.active.value = false
            val view = core.settings.lastFullscreenView.value
            core.settings.nowPlayingView.setValue(
                if (view == NowPlayingView.Normal) NowPlayingView.OnlySpectrum else view
            )
        }
    }
    LaunchedEffect(Unit) {
        core.remoteServer.opened.collect { songId ->
            withTimeoutOrNull(REMOTE_VIDEO_WAIT_MS) { currentSongId.first { it == songId } }
            present(songId)
        }
    }
    // While the phone drives the TV, each new song keeps the TV on the picture (a video after a
    // radio goes fullscreen video, a radio after a video goes back to the spectrum).
    LaunchedEffect(Unit) {
        currentSongId.distinctUntilChanged().collect { songId ->
            if (songId != null && core.remoteServer.presenting.value) present(songId)
        }
    }

    CoreTheme(context) {
        // BigCar: Box so the brightness host can dim the whole app (overlay above all content,
        // brightness bar above the overlay so it stays usable at the lowest setting).
        Box {
            Surface(color = MaterialTheme.colorScheme.background) {
                NavHost(
                    navController = navController,
                    startDestination = HomeViewRoute,
                ) {
                baseComposable<HomeViewRoute> {
                    HomeView(context)
                }
                baseComposable<NowPlayingViewRoute> {
                    NowPlayingView(context)
                }
                baseComposable<QueueViewRoute> {
                    QueueView(context)
                }
                baseComposable<ArtistViewRoute> {
                    ArtistView(context, it.toRoute())
                }
                baseComposable<AlbumViewRoute> {
                    AlbumView(context, it.toRoute())
                }
                baseComposable<SearchViewRoute> {
                    SearchView(context, it.toRoute())
                }
                baseComposable<AlbumArtistViewRoute> {
                    AlbumArtistView(context, it.toRoute())
                }
                baseComposable<GenreViewRoute> {
                    GenreView(context, it.toRoute())
                }
                baseComposable<PlaylistViewRoute> {
                    PlaylistView(context, it.toRoute())
                }
                baseComposable<LyricsViewRoute> {
                    LyricsView(context)
                }
                baseComposable<SettingsViewRoute> {
                    SettingsView(context, it.toRoute())
                }
                baseComposable<AppearanceSettingsViewRoute> {
                    AppearanceSettingsView(context)
                }
                baseComposable<GrooveSettingsViewRoute> {
                    GrooveSettingsView(context, it.toRoute())
                }
                baseComposable<HomePageSettingsViewRoute> {
                    HomePageSettingsView(context)
                }
                baseComposable<MiniPlayerSettingsViewRoute> {
                    MiniPlayerSettingsView(context)
                }
                baseComposable<NowPlayingSettingsViewRoute> {
                    NowPlayingSettingsView(context)
                }
                baseComposable<PlayerSettingsViewRoute> {
                    PlayerSettingsView(context)
                }
                baseComposable<UpdateSettingsViewRoute> {
                    UpdateSettingsView(context)
                }
                // BigCar: CarAmp keyboard (IME) settings.
                baseComposable<KeyboardSettingsViewRoute> {
                    KeyboardSettingsView(context)
                }
                // BigCar: phone remote control of a CarAmp TV box.
                baseComposable<RemoteSettingsViewRoute> {
                    RemoteSettingsView(context)
                }
                // BigCar: Settings -> Navegación (rail "Nav" button and its apps).
                baseComposable<NavigationSettingsViewRoute> {
                    NavigationSettingsView(context)
                }
                baseComposable<RemoteViewRoute> {
                    RemoteView(context)
                }
                // BigCar: hidden list of fixes to do (hold Settings -> Actualizaciones for 5 s).
                baseComposable<PendingFixesViewRoute> {
                    PendingFixesView(context)
                }
                }
            }
            // BigCar: "Added to queue" + "View queue", on any page.
            QueueAddedMessage(context)
            BrightnessHost(context)
            // BigCar: on a TV box, the code a phone must type to pair (remote control).
            RemotePairingOverlay(context)
            // BigCar: "New version available" (self-update from the Nextcloud release folder).
            UpdateDialog(context)
        }
    }
}

private inline fun <reified T : Any> NavGraphBuilder.baseComposable(
    noinline content: @Composable (AnimatedContentScope.(NavBackStackEntry) -> Unit),
) {
    composable<T>(
        popEnterTransition = {
            when {
                isInitialRoute<SearchViewRoute>() -> ScaleTransition.scaleUp.enterTransition()
                isInitialRoute<NowPlayingViewRoute>() -> ScaleTransition.scaleUp.enterTransition()
                isInitialRoute<QueueViewRoute>() -> ScaleTransition.scaleUp.enterTransition()
                isInitialRoute<LyricsViewRoute>() -> ScaleTransition.scaleUp.enterTransition()
                else -> SlideTransition.slideRight.enterTransition()
            }
        },
        popExitTransition = {
            when {
                isInitialRoute<SearchViewRoute>() -> SlideTransition.slideUp.exitTransition()
                isInitialRoute<NowPlayingViewRoute>() -> SlideTransition.slideDown.exitTransition()
                isInitialRoute<QueueViewRoute>() -> SlideTransition.slideDown.exitTransition()
                isInitialRoute<LyricsViewRoute>() -> SlideTransition.slideDown.exitTransition()
                else -> SlideTransition.slideRight.exitTransition()
            }
        },
        enterTransition = {
            when {
                isTargetRoute<SearchViewRoute>() -> SlideTransition.slideDown.enterTransition()
                isTargetRoute<NowPlayingViewRoute>() -> SlideTransition.slideUp.enterTransition()
                isTargetRoute<QueueViewRoute>() -> SlideTransition.slideUp.enterTransition()
                isTargetRoute<LyricsViewRoute>() -> SlideTransition.slideUp.enterTransition()
                else -> SlideTransition.slideLeft.enterTransition()
            }
        },
        exitTransition = {
            when {
                isTargetRoute<SearchViewRoute>() -> ScaleTransition.scaleDown.exitTransition()
                isTargetRoute<NowPlayingViewRoute>() -> ScaleTransition.scaleDown.exitTransition()
                isTargetRoute<QueueViewRoute>() -> ScaleTransition.scaleDown.exitTransition()
                isTargetRoute<LyricsViewRoute>() -> ScaleTransition.scaleDown.exitTransition()
                else -> SlideTransition.slideLeft.exitTransition()
            }
        },
    ) {
        content(it)
    }
}

@OptIn(ExperimentalSerializationApi::class)
private inline fun <reified T> NavDestination.isRoute() =
    route?.contains(serializer<T>().descriptor.serialName) == true

@OptIn(ExperimentalSerializationApi::class)
private inline fun <reified T> AnimatedContentTransitionScope<NavBackStackEntry>.isInitialRoute() =
    initialState.destination.isRoute<T>()

@OptIn(ExperimentalSerializationApi::class)
private inline fun <reified T> AnimatedContentTransitionScope<NavBackStackEntry>.isTargetRoute() =
    targetState.destination.isRoute<T>()
