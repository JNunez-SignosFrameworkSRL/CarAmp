package com.junior0310.caramp.ui.view.home

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import com.junior0310.caramp.ui.components.MarqueeText
import com.junior0310.caramp.ui.components.SongDropdownMenu
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.junior0310.caramp.services.radio.Radio
import com.junior0310.caramp.services.youtube.NewPipeSource
import com.junior0310.caramp.services.soundcloud.SoundCloud
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons
import com.junior0310.caramp.ui.view.NowPlayingViewRoute
import com.junior0310.caramp.ui.view.YouTubePage
import com.junior0310.caramp.utils.DurationUtils

/** BigCar: Home content for the YouTube or SoundCloud source: one view per [YouTubePage] tab. */
@Composable
fun YouTubeView(context: ViewContext, source: NewPipeSource, page: YouTubePage) {
    when (page) {
        YouTubePage.Search -> YouTubeSearchView(context, source)
        YouTubePage.History -> YouTubeHistoryView(context, source)
        YouTubePage.Saved -> YouTubeSavedView(context, source)
        YouTubePage.Lists -> PlaylistsView(context, source)
    }
}

/**
 * BigCar: YouTube search, sized for the car (large field, large rows). Tapping a result plays it in
 * the normal Now Playing screen with the rest of the results as the queue, so next/previous walk
 * through the results. Query and results live in [YouTube] so they survive navigation.
 * Before searching (or after clearing) it shows suggestions with thumbnails.
 */
@Composable
private fun YouTubeSearchView(context: ViewContext, source: NewPipeSource) {
    val query by source.query.collectAsState()
    val state by source.searchState.collectAsState()
    val openList by source.openList.collectAsState()
    val focusManager = LocalFocusManager.current
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    // BigCar: the search runs in YouTube's own scope (leaving the tab doesn't cancel it); a new
    // search replaces a running one, so a stuck request never blocks trying again.
    fun search() {
        focusManager.clearFocus()
        source.search(query)
    }

    LaunchedEffect(Unit) {
        source.loadSuggestions()
        // BigCar: the search text is shared with Local and the other source; search what was typed
        // there (automatic, as asked), or drop old results when it was cleared there.
        source.followSharedQuery()
    }

    // BigCar: an opened playlist / album covers the search; Back returns to the results.
    openList?.let { list ->
        YouTubeOpenList(context, source, list)
        return
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                // BigCar: the search button takes the text field height (it was a fixed, taller size).
                .height(IntrinsicSize.Min),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                modifier = Modifier
                    .weight(1f)
                    .focusRequester(searchFocus),
                value = query,
                onValueChange = { source.setQuery(it) },
                singleLine = true,
                // BigCar: same text size as the radio search field (was headlineSmall, larger than
                // the other sources).
                textStyle = MaterialTheme.typography.titleMedium,
                placeholder = {
                    Text(
                        textsOf(context, source).search,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = { Icon(FaIcons.Search, null, modifier = Modifier.size(28.dp)) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(
                            modifier = Modifier.size(56.dp),
                            // BigCar: clearing keeps the cursor in the box (and the keyboard up) to type right away.
                            onClick = {
                                source.clearSearch()
                                searchFocus.requestFocus()
                                keyboard?.show()
                            },
                        ) {
                            Icon(FaIcons.Close, null, modifier = Modifier.size(28.dp))
                        }
                    }
                },
                shape = RoundedCornerShape(16.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { search() }),
            )
            Spacer(modifier = Modifier.width(12.dp))
            FilledTonalButton(
                modifier = Modifier.fillMaxHeight(),
                shape = RoundedCornerShape(16.dp),
                enabled = query.isNotBlank(),
                onClick = { search() },
            ) {
                Icon(FaIcons.Search, context.core.t.Search, modifier = Modifier.size(28.dp))
            }
        }

        YouTubeKindChips(context, source)

        when (val s = state) {
            NewPipeSource.SearchState.Idle -> YouTubeSuggestions(context, source)
            NewPipeSource.SearchState.Loading -> Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(56.dp))
                Spacer(modifier = Modifier.height(24.dp))
                FilledTonalButton(
                    modifier = Modifier.height(56.dp),
                    onClick = { source.cancelSearch() },
                ) {
                    Icon(FaIcons.Close, null, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(context.core.t.Cancel, style = MaterialTheme.typography.titleMedium)
                }
            }

            is NewPipeSource.SearchState.Failed -> YouTubeMessage(
                textsOf(context, source).searchFailed,
                actionLabel = context.core.t.Retry,
                onAction = { search() },
            )

            is NewPipeSource.SearchState.Done -> when {
                s.collections.isNotEmpty() -> YouTubeCollectionList(
                    context,
                    source,
                    s.collections,
                    loadingMore = s.loadingMore,
                    onNearEnd = if (s.hasMore) {
                        { source.loadMoreResults() }
                    } else {
                        null
                    },
                )

                s.songIds.isEmpty() -> YouTubeMessage(context.core.t.NoResultsFound)
                else -> YouTubeVideoList(
                    context,
                    source,
                    s.songIds,
                    loadingMore = s.loadingMore,
                    onNearEnd = if (s.hasMore) {
                        { source.loadMoreResults() }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

/** BigCar: suggested videos (related to the last one played, or the music chart). */
@Composable
private fun YouTubeSuggestions(context: ViewContext, source: NewPipeSource) {
    val ids by source.suggestions.collectAsState()
    val loading by source.suggestionsLoading.collectAsState()
    // BigCar: endless, like the search results (see NewPipeSource.loadMoreSuggestions).
    val loadingMore by source.suggestionsLoadingMore.collectAsState()
    val hasMore by source.suggestionsHasMore.collectAsState()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                context.core.t.YouTubeSuggestions,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.weight(1f),
            )
            if (loading) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp).padding(2.dp))
                Spacer(modifier = Modifier.width(14.dp))
            } else {
                IconButton(
                    modifier = Modifier.size(56.dp),
                    onClick = { source.loadSuggestions(force = true) },
                ) {
                    Icon(FaIcons.Refresh, context.core.t.Retry, modifier = Modifier.size(26.dp))
                }
            }
        }
        when {
            ids.isNotEmpty() -> YouTubeVideoList(
                context,
                source,
                ids,
                loadingMore = loadingMore,
                onNearEnd = if (hasMore) ({ source.loadMoreSuggestions() }) else null,
            )
            loading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(56.dp))
            }

            else -> YouTubeMessage(
                textsOf(context, source).hint,
                actionLabel = context.core.t.Retry,
                onAction = { source.loadSuggestions(force = true) },
            )
        }
    }
}

/** BigCar: videos played from YouTube, newest first (kept across restarts, last 100). */
@Composable
private fun YouTubeHistoryView(context: ViewContext, source: NewPipeSource) {
    val ids by source.history.collectAsState()
    when {
        ids.isEmpty() -> YouTubeMessage(textsOf(context, source).historyEmpty)
        else -> Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = { source.clearHistory() }) {
                    Icon(FaIcons.Delete, null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(context.core.t.ClearHistory, style = MaterialTheme.typography.titleMedium)
                }
            }
            YouTubeVideoList(context, source, ids)
        }
    }
}

/** BigCar: videos bookmarked in Now Playing, newest first. */
@Composable
private fun YouTubeSavedView(context: ViewContext, source: NewPipeSource) {
    val ids by source.saved.collectAsState()
    when {
        ids.isEmpty() -> YouTubeMessage(textsOf(context, source).favoritesEmpty)
        else -> YouTubeVideoList(context, source, ids)
    }
}

/**
 * BigCar: a list of YouTube videos. Tapping one plays the whole list as the queue from that video,
 * so next/previous walk through the list, and opens Now Playing.
 */
@Composable
private fun YouTubeVideoList(
    context: ViewContext,
    source: NewPipeSource,
    songIds: List<String>,
    loadingMore: Boolean = false,
    onNearEnd: (() -> Unit)? = null,
) {
    val listState = rememberLazyListState()
    LoadMoreEffect(listState, songIds.size, onNearEnd)
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 16.dp,
            vertical = 8.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        itemsIndexed(songIds, key = { _, id -> id }) { index, id ->
            YouTubeResultRow(context, source, id) {
                context.core.radio.shorty.playSong(
                    songIds,
                    index,
                )
                context.navController.navigate(NowPlayingViewRoute) {
                    launchSingleTop = true
                }
            }
        }
        if (loadingMore) item(key = "loading-more") { LoadingMoreRow() }
    }
}

/**
 * BigCar: infinite list. When the last visible row is within LOAD_MORE_THRESHOLD of the end, asks
 * for the next page. Fires once per approach to the end: after a failed page, scrolling away and
 * back retries. A page that arrived while the end was still on screen asks again right away.
 */
@Composable
private fun LoadMoreEffect(listState: LazyListState, itemCount: Int, onNearEnd: (() -> Unit)?) {
    val latestOnNearEnd by rememberUpdatedState(onNearEnd)
    fun nearEnd(): Boolean {
        val info = listState.layoutInfo
        val last = info.visibleItemsInfo.lastOrNull()?.index ?: return false
        return info.totalItemsCount > 0 && last >= info.totalItemsCount - 1 - LOAD_MORE_THRESHOLD
    }
    LaunchedEffect(listState) {
        snapshotFlow { nearEnd() }
            .distinctUntilChanged()
            .collect { near -> if (near) latestOnNearEnd?.invoke() }
    }
    LaunchedEffect(itemCount, onNearEnd != null) {
        if (nearEnd()) onNearEnd?.invoke()
    }
}

@Composable
private fun LoadingMoreRow() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 16.dp),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator(modifier = Modifier.size(40.dp))
    }
}

/** BigCar: what the search looks for: Videos, Songs (YouTube Music), Playlists, Albums. */
@Composable
private fun YouTubeKindChips(context: ViewContext, source: NewPipeSource) {
    val stored by source.searchKindSetting.flow.collectAsState()
    val kind = stored.takeIf { it in source.kinds } ?: source.kinds.first()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        source.kinds.forEach { option ->
            FilterChip(
                selected = kind == option,
                onClick = { source.setSearchKind(option) },
                // BigCar: compact chips (were 48dp, titleMedium) to leave more room to the list.
                modifier = Modifier.height(36.dp),
                label = {
                    Text(
                        when (option) {
                            NewPipeSource.SearchKind.Videos -> context.core.t.YouTubeVideos
                            // BigCar: SoundCloud calls them tracks.
                            NewPipeSource.SearchKind.Songs -> if (source is SoundCloud) {
                                context.core.t.SoundCloudTracks
                            } else {
                                context.core.t.Songs
                            }
                            NewPipeSource.SearchKind.Playlists -> context.core.t.YouTubeKindPlaylists
                            NewPipeSource.SearchKind.Albums -> context.core.t.Albums
                        },
                        style = MaterialTheme.typography.labelLarge,
                    )
                },
            )
        }
    }
    Spacer(modifier = Modifier.height(4.dp))
}

/** BigCar: playlists / albums found by a search. Tapping one opens its videos. */
@Composable
private fun YouTubeCollectionList(
    context: ViewContext,
    source: NewPipeSource,
    collections: List<NewPipeSource.Collection>,
    loadingMore: Boolean,
    onNearEnd: (() -> Unit)?,
) {
    val listState = rememberLazyListState()
    LoadMoreEffect(listState, collections.size, onNearEnd)
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            horizontal = 16.dp,
            vertical = 8.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        items(collections, key = { it.url }) { collection ->
            YouTubeCollectionRow(context, source, collection) { source.openList(collection) }
        }
        if (loadingMore) item(key = "loading-more") { LoadingMoreRow() }
    }
}

@Composable
private fun YouTubeCollectionRow(context: ViewContext, source: NewPipeSource, collection: NewPipeSource.Collection, onClick: () -> Unit) {
    val thumbScale by context.core.settings.listThumbnailScale.flow.collectAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                // BigCar: same height for any shape (SoundCloud art is square, YouTube 16:9).
                .fillMaxWidth(YOUTUBE_THUMB_FRACTION * thumbScale * thumbWidthScale(source))
                .widthIn(max = YOUTUBE_THUMB_MAX_WIDTH * thumbScale * thumbWidthScale(source))
                .aspectRatio(source.thumbnailAspect)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.DarkGray),
        ) {
            AsyncImage(
                model = collection.thumbnail,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    if (collection.album) FaIcons.Album else FaIcons.PlaylistPlay,
                    null,
                    tint = Color.White,
                    modifier = Modifier.size(16.dp),
                )
                if (collection.count > 0) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        collection.count.toString(),
                        style = MaterialTheme.typography.labelLarge.copy(color = Color.White),
                    )
                }
            }
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            MarqueeText(
                collection.title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
            )
            // BigCar: the item count is already on the thumbnail badge.
            val detail = collection.uploader.orEmpty()
            if (detail.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                MarqueeText(
                    detail,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = LocalContentColor.current.copy(alpha = 0.7f),
                    ),
                )
            }
        }
    }
}

/** BigCar: an opened playlist / album: header with Back and Play all, then its videos (paged). */
@Composable
private fun YouTubeOpenList(context: ViewContext, source: NewPipeSource, list: NewPipeSource.ListState) {
    BackHandler { source.closeList() }
    val ids = (list as? NewPipeSource.ListState.Done)?.songIds.orEmpty()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(modifier = Modifier.size(64.dp), onClick = { source.closeList() }) {
                Icon(FaIcons.ArrowBack, null, modifier = Modifier.size(28.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    list.collection.title,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                list.collection.uploader?.let {
                    Text(
                        it,
                        style = MaterialTheme.typography.titleMedium.copy(
                            color = LocalContentColor.current.copy(alpha = 0.7f),
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
        // BigCar: Play all on its own row: beside the title it squeezed the title to a few letters.
        Row(modifier = Modifier.padding(start = 68.dp, end = 16.dp, bottom = 8.dp)) {
            FilledTonalButton(
                modifier = Modifier.height(56.dp),
                enabled = ids.isNotEmpty(),
                onClick = {
                    context.core.radio.shorty.playQueue(ids, Radio.PlayOptions(index = 0))
                    context.navController.navigate(NowPlayingViewRoute) { launchSingleTop = true }
                },
            ) {
                Icon(FaIcons.PlayArrow, null, modifier = Modifier.size(22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(context.core.t.PlayAll, style = MaterialTheme.typography.titleMedium)
            }
        }

        when (list) {
            is NewPipeSource.ListState.Loading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(56.dp))
            }

            is NewPipeSource.ListState.Failed -> YouTubeMessage(
                textsOf(context, source).searchFailed,
                actionLabel = context.core.t.Retry,
                onAction = { source.openList(list.collection) },
            )

            is NewPipeSource.ListState.Done -> when {
                list.songIds.isEmpty() -> YouTubeMessage(context.core.t.NoResultsFound)
                else -> YouTubeVideoList(
                    context,
                    source,
                    list.songIds,
                    loadingMore = list.loadingMore,
                    onNearEnd = if (list.hasMore) {
                        { source.loadMoreList() }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

@Composable
private fun YouTubeResultRow(context: ViewContext, source: NewPipeSource, songId: String, onClick: () -> Unit) {
    val song = source.getSong(songId) ?: return
    val square = source.thumbnailAspect < 1.2f
    val isCurrent by context.core.radio.observatory.queue.collectAsState()
    val queueIndex by context.core.radio.observatory.queueIndex.collectAsState()
    val playing = isCurrent.getOrNull(queueIndex) == songId
    val highlight = if (playing) MaterialTheme.colorScheme.primary else LocalContentColor.current
    val thumbScale by context.core.settings.listThumbnailScale.flow.collectAsState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // BigCar: 40% of the row, capped at 260dp — fixed 208dp crowded the title on narrow screens.
        Box(
            modifier = Modifier
                // BigCar: same height for any shape (SoundCloud art is square, YouTube 16:9).
                .fillMaxWidth(YOUTUBE_THUMB_FRACTION * thumbScale * thumbWidthScale(source))
                .widthIn(max = YOUTUBE_THUMB_MAX_WIDTH * thumbScale * thumbWidthScale(source))
                .aspectRatio(source.thumbnailAspect)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.DarkGray),
        ) {
            AsyncImage(
                model = source.getThumbnailUri(songId),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (song.duration > 0) {
                Text(
                    badgeDuration(song.duration),
                    // BigCar: one line always (on a narrow square cover it wrapped and showed "0"),
                    // and a smaller badge on square covers (SoundCloud), which are narrower.
                    style = (if (square) MaterialTheme.typography.labelMedium else MaterialTheme.typography.labelLarge)
                        .copy(color = Color.White),
                    maxLines = 1,
                    softWrap = false,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(if (square) 4.dp else 6.dp)
                        .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(6.dp))
                        .padding(horizontal = if (square) 4.dp else 6.dp, vertical = 2.dp),
                )
            }
            // BigCar: the song's own menu (play next, add to the queue or a list, favorite, download)
            // sits on the cover's top corner, so it takes no width from the title.
            var showMenu by remember { mutableStateOf(false) }
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(if (square) 3.dp else 5.dp)
                    .size(if (square) 28.dp else 34.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.6f))
                    .clickable { showMenu = true },
            ) {
                Icon(
                    FaIcons.MoreVert,
                    null,
                    tint = Color.White,
                    modifier = Modifier.size(if (square) 16.dp else 20.dp),
                )
                SongDropdownMenu(
                    context,
                    song,
                    isFavorite = false,
                    expanded = showMenu,
                    onDismissRequest = { showMenu = false },
                )
            }
        }
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            MarqueeText(
                song.title,
                // BigCar: radio row sizes (titleMedium bold + bodyMedium); titleLarge + titleMedium
                // made YouTube look much bigger than Local and Radio.
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = highlight,
                ),
            )
            song.artists.firstOrNull()?.let {
                Spacer(modifier = Modifier.height(4.dp))
                MarqueeText(
                    it,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = LocalContentColor.current.copy(alpha = 0.7f),
                    ),
                )
            }
        }
    }
}

@Composable
private fun YouTubeMessage(
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(modifier = Modifier.height(16.dp))
            FilledTonalButton(modifier = Modifier.height(56.dp), onClick = onAction) {
                Text(actionLabel, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

/** BigCar: the texts that name the service (YouTube / SoundCloud). */
private class SourceTexts(
    val search: String,
    val hint: String,
    val searchFailed: String,
    val historyEmpty: String,
    val favoritesEmpty: String,
)

private fun textsOf(context: ViewContext, source: NewPipeSource) = context.core.t.let { t ->
    when (source) {
        is SoundCloud -> SourceTexts(
            t.SearchSoundCloud, t.SoundCloudHint, t.SoundCloudSearchFailed,
            t.SoundCloudHistoryEmpty, t.SoundCloudFavoritesEmpty,
        )

        else -> SourceTexts(
            t.SearchYouTube, t.YouTubeHint, t.YouTubeSearchFailed,
            t.YouTubeHistoryEmpty, t.YouTubeFavoritesEmpty,
        )
    }
}

// BigCar: a thumbnail's width relative to a 16:9 one of the same height, but never under
// SQUARE_THUMB_MIN_SCALE: a square cover that small left no room for the duration.
private fun thumbWidthScale(source: NewPipeSource) =
    (source.thumbnailAspect / (16f / 9f)).coerceAtLeast(SQUARE_THUMB_MIN_SCALE)

private const val SQUARE_THUMB_MIN_SCALE = 0.85f
private const val HOUR_MS = 3_600_000L

// BigCar: row badge duration. An hour or more shows as "1h33" (no seconds): "01:33:05" didn't
// fit on a square cover, and seconds don't matter on a DJ set.
private fun badgeDuration(ms: Long): String = when {
    ms >= HOUR_MS -> String.format(null, "%dh%02d", ms / HOUR_MS, ms / 60_000 % 60)
    else -> DurationUtils.formatMs(ms)
}

private const val LOAD_MORE_THRESHOLD = 4

// BigCar: YouTube row thumbnail at scale 1 (Settings → list thumbnails multiplies both).
private const val YOUTUBE_THUMB_FRACTION = 0.4f
private val YOUTUBE_THUMB_MAX_WIDTH = 260.dp
