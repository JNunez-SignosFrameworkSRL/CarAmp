package com.junior0310.caramp.ui.view

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.Crossfade
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.groove.Groove
import com.junior0310.caramp.ui.components.IntroductoryDialog
import com.junior0310.caramp.ui.components.VersionDialog
import com.junior0310.caramp.ui.components.NowPlayingBottomBar
import com.junior0310.caramp.ui.components.ScaledDropdownMenu
import com.junior0310.caramp.ui.theme.ProvideScaledDensity
import com.junior0310.caramp.ui.components.TopAppBarMinimalTitle
import com.junior0310.caramp.ui.components.swipeable
import com.junior0310.caramp.ui.helpers.ScaleTransition
import com.junior0310.caramp.ui.helpers.SlideTransition
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.view.home.AlbumArtistsView
import com.junior0310.caramp.ui.view.home.AlbumsView
import com.junior0310.caramp.ui.view.home.ArtistsView
import com.junior0310.caramp.ui.view.home.InternetRadioView
import com.junior0310.caramp.ui.view.home.BrowserView
import com.junior0310.caramp.ui.view.home.FoldersView
import com.junior0310.caramp.ui.view.home.FavoritesView
import com.junior0310.caramp.ui.view.home.ForYouView
import com.junior0310.caramp.ui.view.home.GenresView
import com.junior0310.caramp.ui.view.home.PlaylistsView
import com.junior0310.caramp.ui.view.home.SongsView
import com.junior0310.caramp.ui.view.home.TreeView
import com.junior0310.caramp.ui.view.home.YouTubeView
import kotlinx.serialization.Serializable

enum class HomePage(
    val kind: Groove.Kind? = null,
    val label: (context: ViewContext) -> String,
    val selectedIcon: @Composable () -> ImageVector,
    val unselectedIcon: @Composable () -> ImageVector,
) {
    // BigCar: renamed from "For You" (t.ForYou) per user preference; sparkles icon (the star is
    // reserved for favorite radio stations).
    ForYou(
        label = { it.core.t.Suggested },
        selectedIcon = { FaIcons.Sparkles },
        unselectedIcon = { FaIcons.Sparkles }
    ),
    // BigCar: only the songs favorited via the now-playing star (built-in Favorites playlist).
    Favorites(
        label = { it.core.t.Favorites },
        selectedIcon = { FaIcons.Favorite },
        unselectedIcon = { FaIcons.FavoriteBorder }
    ),
    Songs(
        kind = Groove.Kind.SONG,
        label = { it.core.t.Songs },
        selectedIcon = { FaIcons.MusicNote },
        unselectedIcon = { FaIcons.MusicNote }
    ),
    Artists(
        kind = Groove.Kind.ARTIST,
        label = { it.core.t.Artists },
        selectedIcon = { FaIcons.Group },
        unselectedIcon = { FaIcons.Group }
    ),
    Albums(
        kind = Groove.Kind.ALBUM,
        label = { it.core.t.Albums },
        selectedIcon = { FaIcons.Album },
        unselectedIcon = { FaIcons.Album }
    ),
    AlbumArtists(
        kind = Groove.Kind.ALBUM_ARTIST,
        label = { it.core.t.AlbumArtists },
        selectedIcon = { FaIcons.SupervisorAccount },
        unselectedIcon = { FaIcons.SupervisorAccount }
    ),
    Genres(
        kind = Groove.Kind.GENRE,
        label = { it.core.t.Genres },
        selectedIcon = { FaIcons.Tune },
        unselectedIcon = { FaIcons.Tune }
    ),
    Playlists(
        kind = Groove.Kind.PLAYLIST,
        label = { it.core.t.Playlists },
        selectedIcon = { FaIcons.QueueMusic },
        unselectedIcon = { FaIcons.QueueMusic }
    ),
    // BigCar: folder-tree icon per user preference (swapped with the Tree tab's list-tree).
    Browser(
        label = { it.core.t.Browser },
        selectedIcon = { FaIcons.AccountTree },
        unselectedIcon = { FaIcons.AccountTree }
    ),
    Folders(
        label = { it.core.t.Folders },
        selectedIcon = { FaIcons.FolderOpen },
        unselectedIcon = { FaIcons.FolderOpen }
    ),
    Tree(
        label = { it.core.t.Tree },
        selectedIcon = { FaIcons.ListTree },
        unselectedIcon = { FaIcons.ListTree }
    );
}

enum class HomePageBottomBarLabelVisibility {
    ALWAYS_VISIBLE,
    VISIBLE_WHEN_ACTIVE,
    INVISIBLE,
}

@Serializable
object HomeViewRoute

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeView(context: ViewContext) {
    val coroutineScope = rememberCoroutineScope()
    val readIntroductoryMessage by context.core.settings.readIntroductoryMessage.flow.collectAsState()
    val tabs by context.core.settings.homeTabs.flow.collectAsState()
    val labelVisibility by context.core.settings.homePageBottomBarLabelVisibility.flow.collectAsState()
    val currentTab by context.core.settings.lastHomeTab.flow.collectAsState()
    // BigCar: if the remembered tab was turned off in the tab picker, Home kept showing it with no
    // tab selected in the rail. Fall back to Songs (or the first tab that is on).
    LaunchedEffect(tabs, currentTab) {
        if (tabs.isNotEmpty() && currentTab !in tabs) {
            val fallback = HomePage.Songs.takeIf { it in tabs }
                ?: HomePage.entries.first { it in tabs }
            context.core.settings.lastHomeTab.setValue(fallback)
        }
    }
    // BigCar: the current source decides the tabs, title, search and content (see Sources.kt).
    val source by context.core.settings.mediaSource.flow.collectAsState()
    val youtubeTab by context.core.settings.lastYouTubeTab.flow.collectAsState()
    val isYouTube = source == MediaSource.YouTube
    // BigCar: SoundCloud: same tabs and views as YouTube, on its own NewPipeSource.
    val soundcloudTab by context.core.settings.lastSoundCloudTab.flow.collectAsState()
    val isSoundCloud = source == MediaSource.SoundCloud
    // BigCar: internet radio source (tabs: Explore / Recent / Favorites).
    val radioTab by context.core.settings.lastRadioTab.flow.collectAsState()
    val isRadio = source == MediaSource.InternetRadio
    var showOptionsDropdown by remember { mutableStateOf(false) }
    // BigCar: version information dialog (menu -> "Versión ...").
    var showVersionDialog by remember { mutableStateOf(false) }
    var showTabsSheet by remember { mutableStateOf(false) }

    if (showVersionDialog) {
        VersionDialog(context) { showVersionDialog = false }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent
                ),
                navigationIcon = {
                    IconButton(
                        content = {
                            Icon(FaIcons.Search, null)
                        },
                        onClick = {
                            // BigCar: search the current source.
                            when {
                                isYouTube -> context.core.settings.lastYouTubeTab
                                    .setValue(YouTubePage.Search)

                                isSoundCloud -> context.core.settings.lastSoundCloudTab
                                    .setValue(YouTubePage.Search)

                                isRadio -> context.core.settings.lastRadioTab
                                    .setValue(RadioPage.Explore)

                                else -> context.navController
                                    .navigate(SearchViewRoute(currentTab.kind?.name))
                            }
                        }
                    )
                },
                title = {
                    Crossfade(
                        label = "home-title",
                        targetState = when {
                            isYouTube -> youtubeTab.label(context)
                            isSoundCloud -> soundcloudTab.label(context)
                            isRadio -> radioTab.label(context)
                            else -> currentTab.label(context)
                        },
                    ) {
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            TopAppBarMinimalTitle { Text(it) }
                        }
                    }
                },
                actions = {
                    // BigCar: single kebab — Settings lives inside it (the extra top-bar gear was
                    // redundant; icons are legible on the car since the Regular default style).
                    IconButton(
                        content = {
                            Icon(FaIcons.MoreVert, null)
                            ScaledDropdownMenu(
                                expanded = showOptionsDropdown,
                                onDismissRequest = { showOptionsDropdown = false },
                            ) {
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            FaIcons.Refresh,
                                            context.core.t.Rescan,
                                        )
                                    },
                                    text = {
                                        Text(context.core.t.Rescan)
                                    },
                                    onClick = {
                                        showOptionsDropdown = false
                                        context.core.radio.stop()
                                        context.core.groove.fetch(
                                            Groove.FetchOptions(resetInMemoryCache = true),
                                        )
                                    }
                                )
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(
                                            FaIcons.Settings,
                                            context.core.t.Settings,
                                        )
                                    },
                                    text = {
                                        Text(context.core.t.Settings)
                                    },
                                    onClick = {
                                        showOptionsDropdown = false
                                        context.navController.navigate(SettingsViewRoute())
                                    }
                                )
                                // BigCar: version information (update check and history live in
                                // Settings -> Actualizaciones), set apart by a divider.
                                HorizontalDivider()
                                DropdownMenuItem(
                                    leadingIcon = {
                                        Icon(FaIcons.Info, context.core.t.Version)
                                    },
                                    text = {
                                        Text(context.core.t.VersionX(context.core.updater.currentVersion))
                                    },
                                    onClick = {
                                        showOptionsDropdown = false
                                        showVersionDialog = true
                                    }
                                )
                            }
                        },
                        onClick = {
                            showOptionsDropdown = !showOptionsDropdown
                        }
                    )
                }
            )
        },
        content = { contentPadding ->
            AnimatedContent(
                label = "home-content",
                // BigCar: paired with the source, since YouTube and SoundCloud share the tab values.
                targetState = source to when {
                    isYouTube -> youtubeTab
                    isSoundCloud -> soundcloudTab
                    isRadio -> radioTab
                    else -> currentTab
                },
                modifier = Modifier
                    .padding(contentPadding)
                    .fillMaxSize(),
                transitionSpec = {
                    SlideTransition.slideUp.enterTransition()
                        .togetherWith(ScaleTransition.scaleDown.exitTransition())
                },
            ) { (pageSource, page) ->
                if (page is YouTubePage) {
                    YouTubeView(
                        context,
                        if (pageSource == MediaSource.SoundCloud) context.core.soundcloud else context.core.youtube,
                        page,
                    )
                } else if (page is RadioPage) {
                    InternetRadioView(context, page)
                } else when (page as HomePage) {
                    HomePage.ForYou -> ForYouView(context)
                    HomePage.Favorites -> FavoritesView(context)
                    HomePage.Songs -> SongsView(context)
                    HomePage.Albums -> AlbumsView(context)
                    HomePage.Artists -> ArtistsView(context)
                    HomePage.AlbumArtists -> AlbumArtistsView(context)
                    HomePage.Genres -> GenresView(context)
                    HomePage.Browser -> BrowserView(context)
                    HomePage.Folders -> FoldersView(context)
                    HomePage.Playlists -> PlaylistsView(context)
                    HomePage.Tree -> TreeView(context)
                }
            }
        },
        bottomBar = {
            Column {
                NowPlayingBottomBar(context, false)
                // BigCar: the shared source rail (source button, the source's tabs, Waze).
                SourceRail(
                    context,
                    inNowPlaying = false,
                    modifier = Modifier.swipeable(onSwipeUp = {
                        if (!isYouTube && !isSoundCloud && !isRadio) showTabsSheet = true
                    }),
                    onReselect = { showTabsSheet = true },
                )
            }
        }
    )

    if (showTabsSheet) {
        val sheetState = rememberModalBottomSheetState()
        val orderedTabs = remember {
            setOf<HomePage>(*tabs.toTypedArray(), *HomePage.entries.toTypedArray())
        }

        ModalBottomSheet(
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            onDismissRequest = {
                showTabsSheet = false
            },
        ) {
          ProvideScaledDensity {
            LazyVerticalGrid(
                modifier = Modifier.padding(6.dp),
                columns = GridCells.Fixed(tabs.size),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(orderedTabs.toList(), key = { it.ordinal }) { x ->
                    val isSelected = x == currentTab
                    val label = x.label(context)

                    val containerColor = when {
                        isSelected -> MaterialTheme.colorScheme.secondaryContainer
                        else -> Color.Unspecified
                    }
                    val contentColor = when {
                        isSelected -> MaterialTheme.colorScheme.onSecondaryContainer
                        else -> Color.Unspecified
                    }

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(2.dp, 0.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                context.core.settings.lastHomeTab.setValue(x)
                                showTabsSheet = false
                            }
                            .background(containerColor)
                            .padding(0.dp, 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        when {
                            isSelected -> Icon(x.selectedIcon(), label, tint = contentColor)
                            else -> Icon(x.unselectedIcon(), label)
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            label,
                            style = MaterialTheme.typography.bodySmall.copy(color = contentColor),
                            modifier = Modifier.padding(8.dp, 0.dp),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
          }
        }
    }

    // BigCar: community/open-beta introductory dialog removed.
}
