package com.junior0310.caramp.ui.view

import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.groove.Groove
import com.junior0310.caramp.ui.components.AlbumArtistDropdownMenu
import com.junior0310.caramp.ui.components.AlbumDropdownMenu
import com.junior0310.caramp.ui.components.AnimatedNowPlayingBottomBar
import com.junior0310.caramp.ui.components.ArtistDropdownMenu
import com.junior0310.caramp.ui.components.GenericGrooveCard
import com.junior0310.caramp.ui.components.IconTextBody
import com.junior0310.caramp.ui.components.PlaylistDropdownMenu
import com.junior0310.caramp.ui.components.SongCard
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.utils.joinToStringIfNotEmpty
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable

private data class SearchResult(
    val songIds: List<String>,
    val artistNames: List<String>,
    val albumIds: List<String>,
    val albumArtistNames: List<String>,
    val genreNames: List<String>,
    val playlistIds: List<String>,
)

@Serializable
data class SearchViewRoute(val initialChip: String?)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchView(context: ViewContext, route: SearchViewRoute) {
    val coroutineScope = rememberCoroutineScope()
    // BigCar: starts with the music search text shared with YouTube and SoundCloud (Core.musicQuery).
    var terms by rememberSaveable { mutableStateOf(context.core.musicQuery.value) }
    var isSearching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<SearchResult?>(null) }
    val initialChip = remember {
        route.initialChip?.let { enumValueOf<Groove.Kind>(it) }
    }
    var selectedChip by rememberSaveable {
        mutableStateOf(initialChip)
    }

    fun isChipSelected(kind: Groove.Kind) = selectedChip == null || selectedChip == kind

    var currentTermsRoutine: Job? = null
    fun setTerms(nTerms: String) {
        terms = nTerms
        context.core.musicQuery.value = nTerms
        isSearching = true
        currentTermsRoutine?.cancel()
        currentTermsRoutine = coroutineScope.launch {
            withContext(Dispatchers.Default) {
                delay(250)
                val songIds = mutableListOf<String>()
                val artistNames = mutableListOf<String>()
                val albumIds = mutableListOf<String>()
                val albumArtistNames = mutableListOf<String>()
                val genreNames = mutableListOf<String>()
                val playlistIds = mutableListOf<String>()

                if (nTerms.isNotEmpty()) {
                    if (isChipSelected(Groove.Kind.SONG)) {
                        songIds.addAll(
                            context.core.groove.song
                                .search(context.core.groove.song.ids(), terms)
                                .map { it.entity }
                        )
                    }
                    if (isChipSelected(Groove.Kind.ARTIST)) {
                        artistNames.addAll(
                            context.core.groove.artist
                                .search(context.core.groove.artist.ids(), terms)
                                .map { it.entity }
                        )
                    }
                    if (isChipSelected(Groove.Kind.ALBUM)) {
                        albumIds.addAll(
                            context.core.groove.album
                                .search(context.core.groove.album.ids(), terms)
                                .map { it.entity }
                        )
                    }
                    if (isChipSelected(Groove.Kind.ALBUM_ARTIST)) {
                        albumArtistNames.addAll(
                            context.core.groove.albumArtist
                                .search(context.core.groove.albumArtist.ids(), terms)
                                .map { it.entity }
                        )
                    }
                    if (isChipSelected(Groove.Kind.GENRE)) {
                        genreNames.addAll(
                            context.core.groove.genre
                                .search(context.core.groove.genre.ids(), terms)
                                .map { it.entity }
                        )
                    }
                    if (isChipSelected(Groove.Kind.PLAYLIST)) {
                        playlistIds.addAll(
                            context.core.groove.playlist
                                .search(
                                    // BigCar: local lists only.
                                    context.core.groove.playlist.ids()
                                        .filter { context.core.newPipeSourceOf(it) == null },
                                    terms,
                                )
                                .map { it.entity }
                        )
                    }

                    results = SearchResult(
                        songIds = songIds,
                        artistNames = artistNames,
                        albumIds = albumIds,
                        albumArtistNames = albumArtistNames,
                        genreNames = genreNames,
                        playlistIds = playlistIds,
                    )
                }
                isSearching = false
            }
        }
    }

    val configuration = LocalConfiguration.current
    val density = LocalDensity.current
    val textFieldFocusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val chipsScrollState = rememberScrollState()
    var initialScroll = remember { false }

    LaunchedEffect(LocalContext.current) {
        textFieldFocusRequester.requestFocus()
        snapshotFlow { configuration.orientation }.collect {
            setTerms(terms)
        }
    }

    Scaffold(
        topBar = {
            Column(
                modifier = Modifier
                    .windowInsetsPadding(TopAppBarDefaults.windowInsets)
                    .clipToBounds()
            ) {
                TextField(
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(textFieldFocusRequester),
                    keyboardOptions = KeyboardOptions(
                        imeAction = ImeAction.Search,
                    ),
                    colors = TextFieldDefaults.colors(
                        focusedContainerColor = Color.Transparent,
                        unfocusedContainerColor = Color.Transparent,
                    ),
                    singleLine = true,
                    value = terms,
                    onValueChange = { setTerms(it) },
                    placeholder = {
                        Text(context.core.t.SearchYourMusic)
                    },
                    leadingIcon = {
                        IconButton(
                            onClick = {
                                context.navController.popBackStack()
                            }
                        ) {
                            Icon(FaIcons.ArrowBack, null)
                        }
                    },
                    trailingIcon = {
                        if (terms.isNotEmpty()) {
                            // BigCar: clearing keeps the cursor in the box (and the keyboard up) to type right away.
                            IconButton(
                                onClick = {
                                    setTerms("")
                                    textFieldFocusRequester.requestFocus()
                                    keyboard?.show()
                                }
                            ) {
                                Icon(FaIcons.Close, null)
                            }
                        }
                    }
                )
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.horizontalScroll(chipsScrollState)
                ) {
                    Spacer(modifier = Modifier.width(4.dp))
                    FilterChip(
                        selected = selectedChip == null,
                        label = {
                            Text(context.core.t.All)
                        },
                        onClick = {
                            selectedChip = null
                            setTerms(terms)
                        }
                    )
                    Groove.Kind.entries.map {
                        FilterChip(
                            selected = selectedChip == it,
                            label = {
                                Text(it.label(context))
                            },
                            modifier = Modifier.onGloballyPositioned { coordinates ->
                                if (!initialScroll && initialChip == it) {
                                    val windowWidth = with(density) {
                                        configuration.screenWidthDp.dp.toPx()
                                    }
                                    val position = coordinates.positionInWindow()
                                    val start = position.x.toInt()
                                    val width = coordinates.size.width
                                    val end = start + width
                                    val scrollTo = when {
                                        width < windowWidth && end > windowWidth -> start + width
                                        start > windowWidth -> start
                                        else -> null
                                    }
                                    scrollTo?.let { v ->
                                        coroutineScope.launch {
                                            chipsScrollState.animateScrollTo(v)
                                        }
                                    }
                                    initialScroll = true
                                }
                            },
                            onClick = {
                                selectedChip = it
                                setTerms(terms)
                            }
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
                Spacer(modifier = Modifier.height(4.dp))
            }
        },
        content = { contentPadding ->
            results?.run {
                val hasSongs = isChipSelected(Groove.Kind.SONG) && songIds.isNotEmpty()
                val hasArtists = isChipSelected(Groove.Kind.ARTIST) && artistNames.isNotEmpty()
                val hasAlbums = isChipSelected(Groove.Kind.ALBUM) && albumIds.isNotEmpty()
                val hasAlbumArtists =
                    isChipSelected(Groove.Kind.ALBUM_ARTIST) && albumArtistNames.isNotEmpty()
                val hasPlaylists =
                    isChipSelected(Groove.Kind.PLAYLIST) && playlistIds.isNotEmpty()
                val hasGenres = isChipSelected(Groove.Kind.GENRE) && genreNames.isNotEmpty()
                val hasNoResults =
                    !hasSongs && !hasArtists && !hasAlbums && !hasAlbumArtists && !hasPlaylists && !hasGenres

                Box(
                    modifier = Modifier
                        .padding(contentPadding)
                        .fillMaxSize(),
                ) {
                    if (terms.isNotEmpty()) {
                        when {
                            isSearching -> {
                                Box(modifier = Modifier.align(Alignment.Center)) {
                                    IconTextBody(
                                        icon = { modifier ->
                                            Icon(
                                                FaIcons.Search,
                                                null,
                                                modifier = modifier
                                            )
                                        },
                                        content = {
                                            Text(context.core.t.FilteringResults)
                                        }
                                    )
                                }
                            }

                            hasNoResults -> {
                                Box(modifier = Modifier.align(Alignment.Center)) {
                                    IconTextBody(
                                        icon = { modifier ->
                                            Icon(
                                                FaIcons.PriorityHigh,
                                                null,
                                                modifier = modifier
                                            )
                                        },
                                        content = {
                                            Text(context.core.t.NoResultsFound)
                                        }
                                    )
                                }
                            }

                            else -> {
                                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                                    if (hasSongs) {
                                        SideHeading(context, Groove.Kind.SONG)
                                        songIds.forEach { songId ->
                                            context.core.groove.song.get(songId)?.let { song ->
                                                SongCard(context, song) {
                                                    context.core.radio.shorty.playSong(listOf(song.id), 0)
                                                }
                                            }
                                        }
                                    }
                                    if (hasArtists) {
                                        SideHeading(context, Groove.Kind.ARTIST)
                                        artistNames.forEach { artistName ->
                                            context.core.groove.artist.get(artistName)
                                                ?.let { artist ->
                                                    GenericGrooveCard(
                                                        image = artist
                                                            .createArtworkImageRequest(context.core)
                                                            .build(),
                                                        title = {
                                                            Text(artist.name)
                                                        },
                                                        options = { expanded, onDismissRequest ->
                                                            ArtistDropdownMenu(
                                                                context,
                                                                artist,
                                                                expanded = expanded,
                                                                onDismissRequest = onDismissRequest,
                                                            )
                                                        },
                                                        onClick = {
                                                            context.navController.navigate(
                                                                ArtistViewRoute(artist.name)
                                                            )
                                                        }
                                                    )
                                                }
                                        }
                                    }
                                    if (hasAlbums) {
                                        SideHeading(context, Groove.Kind.ALBUM)
                                        albumIds.forEach { albumId ->
                                            context.core.groove.album.get(albumId)
                                                ?.let { album ->
                                                    GenericGrooveCard(
                                                        image = album
                                                            .createArtworkImageRequest(context.core)
                                                            .build(),
                                                        title = {
                                                            Text(album.name)
                                                        },
                                                        subtitle = album.artists
                                                            .joinToStringIfNotEmpty()
                                                            ?.let { { Text(it) } },
                                                        options = { expanded, onDismissRequest ->
                                                            AlbumDropdownMenu(
                                                                context,
                                                                album,
                                                                expanded = expanded,
                                                                onDismissRequest = onDismissRequest,
                                                            )
                                                        },
                                                        onClick = {
                                                            context.navController.navigate(
                                                                AlbumViewRoute(album.id)
                                                            )
                                                        }
                                                    )
                                                }
                                        }
                                    }
                                    if (hasAlbumArtists) {
                                        SideHeading(context, Groove.Kind.ALBUM_ARTIST)
                                        albumArtistNames.forEach { albumArtistName ->
                                            context.core.groove.albumArtist.get(albumArtistName)
                                                ?.let { albumArtist ->
                                                    GenericGrooveCard(
                                                        image = albumArtist
                                                            .createArtworkImageRequest(context.core)
                                                            .build(),
                                                        title = {
                                                            Text(albumArtist.name)
                                                        },
                                                        options = { expanded, onDismissRequest ->
                                                            AlbumArtistDropdownMenu(
                                                                context,
                                                                albumArtist,
                                                                expanded = expanded,
                                                                onDismissRequest = onDismissRequest,
                                                            )
                                                        },
                                                        onClick = {
                                                            context.navController.navigate(
                                                                AlbumArtistViewRoute(albumArtist.name)
                                                            )
                                                        }
                                                    )
                                                }
                                        }
                                    }
                                    if (hasPlaylists) {
                                        SideHeading(context, Groove.Kind.PLAYLIST)
                                        playlistIds.forEach { playlistId ->
                                            context.core.groove.playlist.get(playlistId)
                                                ?.let { playlist ->
                                                    GenericGrooveCard(
                                                        image = playlist
                                                            .createArtworkImageRequest(context.core)
                                                            .build(),
                                                        title = {
                                                            Text(playlist.title)
                                                        },
                                                        options = { expanded, onDismissRequest ->
                                                            PlaylistDropdownMenu(
                                                                context,
                                                                playlist,
                                                                expanded = expanded,
                                                                onDismissRequest = onDismissRequest,
                                                            )
                                                        },
                                                        onClick = {
                                                            context.navController.navigate(
                                                                PlaylistViewRoute(playlist.id)
                                                            )
                                                        }
                                                    )
                                                }
                                        }
                                    }
                                    if (hasGenres) {
                                        SideHeading(context, Groove.Kind.GENRE)
                                        genreNames.forEach { genreName ->
                                            context.core.groove.genre.get(genreName)
                                                ?.let { genre ->
                                                    GenericGrooveCard(
                                                        image = null,
                                                        title = { Text(genre.name) },
                                                        subtitle = {
                                                            Text(
                                                                context.core.t.XSongs(
                                                                    genre.numberOfTracks.toString()
                                                                )
                                                            )
                                                        },
                                                        options = null,
                                                        onClick = {
                                                            context.navController.navigate(
                                                                GenreViewRoute(genre.name)
                                                            )
                                                        }
                                                    )
                                                }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                }
                            }
                        }
                    }
                }
            }
        },
        bottomBar = {
            AnimatedNowPlayingBottomBar(context)
        }
    )
}

@Composable
private fun SideHeading(context: ViewContext, kind: Groove.Kind) {
    SideHeading(kind.label(context))
}

@Composable
private fun SideHeading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
        modifier = Modifier.padding(12.dp, 12.dp, 12.dp, 4.dp)
    )
}

private fun Groove.Kind.label(context: ViewContext) = when (this) {
    Groove.Kind.SONG -> context.core.t.Songs
    Groove.Kind.ALBUM -> context.core.t.Albums
    Groove.Kind.ARTIST -> context.core.t.Artists
    Groove.Kind.ALBUM_ARTIST -> context.core.t.AlbumArtists
    Groove.Kind.GENRE -> context.core.t.Genres
    Groove.Kind.PLAYLIST -> context.core.t.Playlists
}
