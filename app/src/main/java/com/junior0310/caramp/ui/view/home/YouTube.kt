package com.junior0310.caramp.ui.view.home

import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import com.junior0310.caramp.ui.components.MarqueeText
import androidx.compose.material3.FilterChip
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import com.junior0310.caramp.services.youtube.YouTube
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons
import com.junior0310.caramp.ui.view.NowPlayingViewRoute
import com.junior0310.caramp.ui.view.YouTubePage
import com.junior0310.caramp.utils.DurationUtils

/** BigCar: Home content for the YouTube source: one view per [YouTubePage] tab. */
@Composable
fun YouTubeView(context: ViewContext, page: YouTubePage) {
    when (page) {
        YouTubePage.Search -> YouTubeSearchView(context)
        YouTubePage.History -> YouTubeHistoryView(context)
        YouTubePage.Saved -> YouTubeSavedView(context)
    }
}

/**
 * BigCar: YouTube search, sized for the car (large field, large rows). Tapping a result plays it in
 * the normal Now Playing screen with the rest of the results as the queue, so next/previous walk
 * through the results. Query and results live in [YouTube] so they survive navigation.
 * Before searching (or after clearing) it shows suggestions with thumbnails.
 */
@Composable
private fun YouTubeSearchView(context: ViewContext) {
    val youtube = context.core.youtube
    val query by youtube.query.collectAsState()
    val state by youtube.searchState.collectAsState()
    val openList by youtube.openList.collectAsState()
    val focusManager = LocalFocusManager.current

    // BigCar: the search runs in YouTube's own scope (leaving the tab doesn't cancel it); a new
    // search replaces a running one, so a stuck request never blocks trying again.
    fun search() {
        focusManager.clearFocus()
        youtube.search(query)
    }

    LaunchedEffect(Unit) { youtube.loadSuggestions() }

    // BigCar: an opened playlist / album covers the search; Back returns to the results.
    openList?.let { list ->
        YouTubeOpenList(context, list)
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
                modifier = Modifier.weight(1f),
                value = query,
                onValueChange = { youtube.setQuery(it) },
                singleLine = true,
                // BigCar: same text size as the radio search field (was headlineSmall, larger than
                // the other sources).
                textStyle = MaterialTheme.typography.titleMedium,
                placeholder = {
                    Text(
                        context.core.t.SearchYouTube,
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
                            onClick = { youtube.clearSearch() },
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

        YouTubeKindChips(context)

        when (val s = state) {
            YouTube.SearchState.Idle -> YouTubeSuggestions(context)
            YouTube.SearchState.Loading -> Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(56.dp))
                Spacer(modifier = Modifier.height(24.dp))
                FilledTonalButton(
                    modifier = Modifier.height(56.dp),
                    onClick = { youtube.cancelSearch() },
                ) {
                    Icon(FaIcons.Close, null, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(context.core.t.Cancel, style = MaterialTheme.typography.titleMedium)
                }
            }

            is YouTube.SearchState.Failed -> YouTubeMessage(
                context.core.t.YouTubeSearchFailed,
                actionLabel = context.core.t.Retry,
                onAction = { search() },
            )

            is YouTube.SearchState.Done -> when {
                s.collections.isNotEmpty() -> YouTubeCollectionList(
                    context,
                    s.collections,
                    loadingMore = s.loadingMore,
                    onNearEnd = if (s.hasMore) {
                        { context.core.youtube.loadMoreResults() }
                    } else {
                        null
                    },
                )

                s.songIds.isEmpty() -> YouTubeMessage(context.core.t.NoResultsFound)
                else -> YouTubeVideoList(
                    context,
                    s.songIds,
                    loadingMore = s.loadingMore,
                    onNearEnd = if (s.hasMore) {
                        { context.core.youtube.loadMoreResults() }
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
private fun YouTubeSuggestions(context: ViewContext) {
    val youtube = context.core.youtube
    val ids by youtube.suggestions.collectAsState()
    val loading by youtube.suggestionsLoading.collectAsState()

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
                    onClick = { youtube.loadSuggestions(force = true) },
                ) {
                    Icon(FaIcons.Refresh, context.core.t.Retry, modifier = Modifier.size(26.dp))
                }
            }
        }
        when {
            ids.isNotEmpty() -> YouTubeVideoList(context, ids)
            loading -> Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(modifier = Modifier.size(56.dp))
            }

            else -> YouTubeMessage(
                context.core.t.YouTubeHint,
                actionLabel = context.core.t.Retry,
                onAction = { youtube.loadSuggestions(force = true) },
            )
        }
    }
}

/** BigCar: videos played from YouTube, newest first (kept across restarts, last 100). */
@Composable
private fun YouTubeHistoryView(context: ViewContext) {
    val ids by context.core.youtube.history.collectAsState()
    when {
        ids.isEmpty() -> YouTubeMessage(context.core.t.YouTubeHistoryEmpty)
        else -> Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = { context.core.youtube.clearHistory() }) {
                    Icon(FaIcons.Delete, null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(context.core.t.ClearHistory, style = MaterialTheme.typography.titleMedium)
                }
            }
            YouTubeVideoList(context, ids)
        }
    }
}

/** BigCar: videos bookmarked in Now Playing, newest first. */
@Composable
private fun YouTubeSavedView(context: ViewContext) {
    val ids by context.core.youtube.saved.collectAsState()
    when {
        ids.isEmpty() -> YouTubeMessage(context.core.t.YouTubeFavoritesEmpty)
        else -> YouTubeVideoList(context, ids)
    }
}

/**
 * BigCar: a list of YouTube videos. Tapping one plays the whole list as the queue from that video,
 * so next/previous walk through the list, and opens Now Playing.
 */
@Composable
private fun YouTubeVideoList(
    context: ViewContext,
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
            YouTubeResultRow(context, id) {
                context.core.radio.shorty.playQueue(
                    songIds,
                    Radio.PlayOptions(index = index),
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
private fun YouTubeKindChips(context: ViewContext) {
    val kind by context.core.settings.youtubeSearchKind.flow.collectAsState()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        YouTube.SearchKind.entries.forEach { option ->
            FilterChip(
                selected = kind == option,
                onClick = { context.core.youtube.setSearchKind(option) },
                // BigCar: compact chips (were 48dp, titleMedium) to leave more room to the list.
                modifier = Modifier.height(36.dp),
                label = {
                    Text(
                        when (option) {
                            YouTube.SearchKind.Videos -> context.core.t.YouTubeVideos
                            YouTube.SearchKind.Songs -> context.core.t.Songs
                            YouTube.SearchKind.Playlists -> context.core.t.YouTubeKindPlaylists
                            YouTube.SearchKind.Albums -> context.core.t.Albums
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
    collections: List<YouTube.Collection>,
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
            YouTubeCollectionRow(context, collection) { context.core.youtube.openList(collection) }
        }
        if (loadingMore) item(key = "loading-more") { LoadingMoreRow() }
    }
}

@Composable
private fun YouTubeCollectionRow(context: ViewContext, collection: YouTube.Collection, onClick: () -> Unit) {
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
                .fillMaxWidth(YOUTUBE_THUMB_FRACTION * thumbScale)
                .widthIn(max = YOUTUBE_THUMB_MAX_WIDTH * thumbScale)
                .aspectRatio(16f / 9f)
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
private fun YouTubeOpenList(context: ViewContext, list: YouTube.ListState) {
    val youtube = context.core.youtube
    BackHandler { youtube.closeList() }
    val ids = (list as? YouTube.ListState.Done)?.songIds.orEmpty()

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(modifier = Modifier.size(64.dp), onClick = { youtube.closeList() }) {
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
            is YouTube.ListState.Loading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(56.dp))
            }

            is YouTube.ListState.Failed -> YouTubeMessage(
                context.core.t.YouTubeSearchFailed,
                actionLabel = context.core.t.Retry,
                onAction = { youtube.openList(list.collection) },
            )

            is YouTube.ListState.Done -> when {
                list.songIds.isEmpty() -> YouTubeMessage(context.core.t.NoResultsFound)
                else -> YouTubeVideoList(
                    context,
                    list.songIds,
                    loadingMore = list.loadingMore,
                    onNearEnd = if (list.hasMore) {
                        { youtube.loadMoreList() }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

@Composable
private fun YouTubeResultRow(context: ViewContext, songId: String, onClick: () -> Unit) {
    val song = context.core.youtube.getSong(songId) ?: return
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
                .fillMaxWidth(YOUTUBE_THUMB_FRACTION * thumbScale)
                .widthIn(max = YOUTUBE_THUMB_MAX_WIDTH * thumbScale)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(Color.DarkGray),
        ) {
            AsyncImage(
                model = context.core.youtube.getThumbnailUri(songId),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (song.duration > 0) {
                Text(
                    DurationUtils.formatMs(song.duration),
                    style = MaterialTheme.typography.labelLarge.copy(color = Color.White),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                        .background(Color.Black.copy(alpha = 0.75f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp),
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

private const val LOAD_MORE_THRESHOLD = 4

// BigCar: YouTube row thumbnail at scale 1 (Settings → list thumbnails multiplies both).
private const val YOUTUBE_THUMB_FRACTION = 0.4f
private val YOUTUBE_THUMB_MAX_WIDTH = 260.dp
