package com.junior0310.caramp.ui.view.home

import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.IntrinsicSize
import com.junior0310.caramp.ui.components.MarqueeText
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import com.junior0310.caramp.services.radio.Radio
import com.junior0310.caramp.services.stations.Stations
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons
import com.junior0310.caramp.ui.view.NowPlayingViewRoute
import com.junior0310.caramp.ui.view.RadioPage
import java.text.Collator
import java.text.Normalizer
import java.util.Locale

/** BigCar: Home content for the internet radio source: one view per [RadioPage] tab. */
@Composable
fun InternetRadioView(context: ViewContext, page: RadioPage) {
    when (page) {
        RadioPage.Explore -> RadioExploreView(context)
        RadioPage.Recent -> RadioRecentView(context)
        RadioPage.Favorites -> RadioFavoritesView(context)
    }
}

/**
 * BigCar: genre tiles for the Explore tab. [tag] is the Radio Browser tag searched (see
 * [Stations.GENRES]); [color] is the tile's base color (a gradient to a darker shade).
 */
private enum class RadioGenre(
    val tag: String,
    val color: Long,
    val icon: () -> ImageVector,
) {
    Salsa("salsa", 0xFFC62828, { FaIcons.Trumpet }),
    Bachata("bachata", 0xFFAD1457, { FaIcons.Guitar }),
    Merengue("merengue", 0xFF1565C0, { FaIcons.Drum }),
    Reggaeton("reggaeton", 0xFF6A1B9A, { FaIcons.Speaker }),
    Cumbia("cumbia", 0xFF2E7D32, { FaIcons.DrumSteelpan }),
    Tropical("tropical", 0xFF00838F, { FaIcons.TreePalm }),
    Ballads("baladas", 0xFFD84315, { FaIcons.Flower }),
    Pop("pop", 0xFF283593, { FaIcons.Microphone }),
    Rock("rock", 0xFF37474F, { FaIcons.GuitarElectric }),
    HipHop("hiphop", 0xFF4E342E, { FaIcons.Boombox }),
    Electronic("electronic", 0xFF0277BD, { FaIcons.Headphones }),
    Jazz("jazz", 0xFF827717, { FaIcons.Saxophone }),
    Classical("classical", 0xFF4527A0, { FaIcons.Violin }),
    Oldies("oldies", 0xFFBF360C, { FaIcons.RecordVinyl }),
    Christian("christian", 0xFF00695C, { FaIcons.Church }),
    News("news", 0xFF455A64, { FaIcons.Newspaper });

    // The name comes from Stations.genreLabel (shared with the folder-jump toast).
    fun label(context: ViewContext) = context.core.stations.genreLabel(tag)

    companion object {
        fun of(tag: String?) = entries.find { it.tag == tag }
    }
}

private val GENRE_TILE_HEIGHT = 84.dp
private val GENRE_TILE_MIN_WIDTH = 170.dp
private val GENRE_TILE_GAP = 10.dp
private const val GENRE_MIN_COLUMNS = 2
private const val GENRE_MAX_COLUMNS = 6
private const val GENRE_ICON_TILT = -12f

/** The app's language tag (Settings language, else the system's), for country names. */
private fun ViewContext.languageTag(): String? =
    core.settings.language.value ?: core.translator.getDefaultLocaleCode()

/**
 * BigCar: search by station name, a country filter, genre tiles and (before searching) the most
 * listened stations of the country. Tapping a station plays the list it is in, so next /
 * previous switch stations, and opens Now Playing.
 */
@Composable
private fun RadioExploreView(context: ViewContext) {
    val searchFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    var pickingCountry by rememberSaveable { mutableStateOf(false) }
    if (pickingCountry) {
        RadioCountryPicker(context, onClose = { pickingCountry = false })
        return
    }

    val stations = context.core.stations
    val query by stations.query.collectAsState()
    val state by stations.searchState.collectAsState()
    val genre by stations.genre.collectAsState()
    val focusManager = LocalFocusManager.current

    fun search() {
        focusManager.clearFocus()
        stations.search(query)
    }

    LaunchedEffect(Unit) { stations.loadTop() }
    // Back leaves search / genre results before leaving the screen.
    BackHandler(enabled = state != Stations.SearchState.Idle) { stations.clearSearch() }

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
                onValueChange = { stations.setQuery(it) },
                singleLine = true,
                textStyle = MaterialTheme.typography.titleMedium, // BigCar: titleLarge cut "Buscar emisoras..." to "Buscar emi..."
                placeholder = {
                    Text(
                        context.core.t.SearchStations,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                leadingIcon = { Icon(FaIcons.Search, null, modifier = Modifier.size(26.dp)) },
                trailingIcon = {
                    if (query.isNotEmpty() || genre != null) {
                        IconButton(
                            modifier = Modifier.size(56.dp),
                            // BigCar: clearing keeps the cursor in the box (and the keyboard up) to type right away.
                            onClick = {
                                stations.clearSearch()
                                searchFocus.requestFocus()
                                keyboard?.show()
                            },
                        ) {
                            Icon(FaIcons.Close, null, modifier = Modifier.size(26.dp))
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
                Icon(FaIcons.Search, context.core.t.Search, modifier = Modifier.size(26.dp))
            }
        }

        RadioCountryButton(context) {
            focusManager.clearFocus()
            pickingCountry = true
        }
        Spacer(modifier = Modifier.height(8.dp))

        when (val s = state) {
            Stations.SearchState.Idle -> RadioExploreHome(context)
            Stations.SearchState.Loading -> Column(
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(56.dp))
                Spacer(modifier = Modifier.height(24.dp))
                FilledTonalButton(
                    modifier = Modifier.height(56.dp),
                    onClick = { stations.cancelSearch() },
                ) {
                    Icon(FaIcons.Close, null, modifier = Modifier.size(22.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(context.core.t.Cancel, style = MaterialTheme.typography.titleMedium)
                }
            }

            is Stations.SearchState.Failed -> RadioMessage(
                context.core.t.RadioSearchFailed,
                actionLabel = context.core.t.Retry,
                onAction = {
                    val g = genre
                    if (g != null) stations.searchGenre(g) else search()
                },
            )

            is Stations.SearchState.Done -> Column(modifier = Modifier.fillMaxSize()) {
                RadioGenre.of(genre)?.let { g ->
                    RadioResultsHeader(g.label(context)) { stations.clearSearch() }
                }
                when {
                    s.songIds.isNotEmpty() -> RadioStationList(context, s.songIds)
                    // Nothing in this country: offer to drop the country filter.
                    stations.effectiveCountry() != null -> RadioMessage(
                        context.core.t.NoResultsFound,
                        actionLabel = context.core.t.RadioSearchWorldwide,
                        onAction = { stations.setCountry(Stations.WORLDWIDE) },
                    )

                    else -> RadioMessage(context.core.t.NoResultsFound)
                }
            }
        }
    }
}

/** BigCar: the country filter in use; opens the country picker. */
@Composable
private fun RadioCountryButton(context: ViewContext, onClick: () -> Unit) {
    val stored by context.core.stations.country.collectAsState()
    val language = context.languageTag()
    val code = when (stored) {
        null -> context.core.stations.autoCountry()
        Stations.WORLDWIDE -> null
        else -> stored
    }

    OutlinedButton(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .height(56.dp),
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(horizontal = 16.dp),
        onClick = onClick,
    ) {
        if (code == null) {
            Icon(FaIcons.EarthAmericas, null, modifier = Modifier.size(24.dp))
        } else {
            Text(Stations.flagOf(code), style = MaterialTheme.typography.titleLarge)
        }
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            if (code == null) context.core.t.RadioWorldwide else Stations.countryName(code, language),
            style = MaterialTheme.typography.titleMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (stored == null && code != null) {
            // Automatic: follows the phone's country.
            Icon(FaIcons.LocationDot, null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(12.dp))
        }
        Icon(FaIcons.ExpandMore, context.core.t.RadioChooseCountry, modifier = Modifier.size(22.dp))
    }
}

/** BigCar: Explore before searching: genre tiles, then the country's most listened stations. */
@Composable
private fun RadioExploreHome(context: ViewContext) {
    val stations = context.core.stations
    val ids by stations.top.collectAsState()
    val loading by stations.topLoading.collectAsState()
    val stored by stations.country.collectAsState()
    val language = context.languageTag()
    val topCountry = when (stored) {
        null -> stations.autoCountry()
        Stations.WORLDWIDE -> null
        else -> stored
    }
    val topTitle = when {
        topCountry == null -> context.core.t.RadioTopWorldwide
        else -> context.core.t.RadioTopInX(Stations.countryName(topCountry, language))
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val columns = ((maxWidth - 32.dp + GENRE_TILE_GAP) / (GENRE_TILE_MIN_WIDTH + GENRE_TILE_GAP))
            .toInt()
            .coerceIn(GENRE_MIN_COLUMNS, GENRE_MAX_COLUMNS)
        val rows = RadioGenre.entries.chunked(columns)

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            item(key = "genres-title") { RadioSectionTitle(context.core.t.RadioGenres) }
            items(rows, key = { row -> "genres-" + row.first().tag }) { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(GENRE_TILE_GAP)) {
                    row.forEach { g ->
                        RadioGenreTile(context, g, Modifier.weight(1f)) { stations.searchGenre(g.tag) }
                    }
                    repeat(columns - row.size) { Spacer(modifier = Modifier.weight(1f)) }
                }
            }
            item(key = "top-title") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(modifier = Modifier.weight(1f)) { RadioSectionTitle(topTitle) }
                    if (loading) {
                        CircularProgressIndicator(modifier = Modifier.size(26.dp).padding(2.dp))
                        Spacer(modifier = Modifier.width(14.dp))
                    } else {
                        IconButton(
                            modifier = Modifier.size(56.dp),
                            onClick = { stations.loadTop(force = true) },
                        ) {
                            Icon(FaIcons.Refresh, context.core.t.Retry, modifier = Modifier.size(24.dp))
                        }
                    }
                }
            }
            when {
                ids.isNotEmpty() -> stationItems(context, ids)
                loading -> item(key = "top-loading") {
                    Box(
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(56.dp))
                    }
                }

                else -> item(key = "top-failed") {
                    RadioMessage(
                        context.core.t.RadioSearchFailed,
                        actionLabel = context.core.t.Retry,
                        onAction = { stations.loadTop(force = true) },
                        fill = false,
                    )
                }
            }
        }
    }
}

@Composable
private fun RadioSectionTitle(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        modifier = Modifier.padding(start = 4.dp, top = 8.dp, bottom = 4.dp),
    )
}

/** BigCar: a big colored genre tile (label + tilted icon), one tap = stations of that genre. */
@Composable
private fun RadioGenreTile(
    context: ViewContext,
    genre: RadioGenre,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val base = Color(genre.color)
    val dark = Color(
        red = base.red * 0.55f,
        green = base.green * 0.55f,
        blue = base.blue * 0.55f,
    )
    Box(
        modifier = modifier
            .height(GENRE_TILE_HEIGHT)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.linearGradient(listOf(base, dark)))
            .clickable(onClick = onClick),
    ) {
        Icon(
            genre.icon(),
            null,
            tint = Color.White.copy(alpha = 0.85f),
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 14.dp)
                .size(40.dp)
                .rotate(GENRE_ICON_TILT),
        )
        Text(
            genre.label(context),
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                color = Color.White,
            ),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 14.dp, end = 64.dp),
        )
    }
}

/** BigCar: "← Salsa" above genre results; back returns to the tiles. */
@Composable
private fun RadioResultsHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(modifier = Modifier.size(56.dp), onClick = onBack) {
            Icon(FaIcons.ArrowBack, null, modifier = Modifier.size(24.dp))
        }
        Text(
            title,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/**
 * BigCar: picks the country filter: automatic (the phone's country), worldwide, or any country
 * the directory has stations for (flag, name in the app's language, station count). Shown in
 * place of Explore (not a dialog), with a filter box for the long list.
 */
@Composable
private fun RadioCountryPicker(context: ViewContext, onClose: () -> Unit) {
    val filterFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val stations = context.core.stations
    val countries by stations.countries.collectAsState()
    val loading by stations.countriesLoading.collectAsState()
    val stored by stations.country.collectAsState()
    var filter by rememberSaveable { mutableStateOf("") }
    val language = context.languageTag()
    val auto = remember { stations.autoCountry() }

    LaunchedEffect(Unit) { stations.loadCountries() }
    BackHandler(onBack = onClose)

    val named = remember(countries, language) {
        val collator = Collator.getInstance(
            language?.let { Locale.forLanguageTag(it) } ?: Locale.getDefault()
        )
        countries
            .map { it to Stations.countryName(it.code, language) }
            .sortedWith { a, b -> collator.compare(a.second, b.second) }
    }
    val needle = foldForSearch(filter.trim())
    val shown = if (needle.isEmpty()) named else named.filter { (country, name) ->
        foldForSearch(name).contains(needle) || country.code.equals(needle, ignoreCase = true)
    }

    fun choose(code: String?) {
        stations.setCountry(code)
        onClose()
    }

    Column(modifier = Modifier.fillMaxSize()) {
        RadioResultsHeader(context.core.t.RadioChooseCountry, onBack = onClose)
        OutlinedTextField(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .focusRequester(filterFocus),
            value = filter,
            onValueChange = { filter = it },
            singleLine = true,
            textStyle = MaterialTheme.typography.titleMedium,
            placeholder = {
                Text(context.core.t.RadioFilterCountries, style = MaterialTheme.typography.titleMedium)
            },
            leadingIcon = { Icon(FaIcons.Search, null, modifier = Modifier.size(26.dp)) },
            trailingIcon = {
                if (filter.isNotEmpty()) {
                    // BigCar: clearing keeps the cursor in the box (and the keyboard up) to type right away.
                    IconButton(modifier = Modifier.size(56.dp), onClick = {
                        filter = ""
                        filterFocus.requestFocus()
                        keyboard?.show()
                    }) {
                        Icon(FaIcons.Close, null, modifier = Modifier.size(26.dp))
                    }
                }
            },
            shape = RoundedCornerShape(16.dp),
        )

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (needle.isEmpty()) {
                item(key = "auto") {
                    RadioCountryRow(
                        leading = { Icon(FaIcons.LocationDot, null, modifier = Modifier.size(28.dp)) },
                        title = context.core.t.RadioAutoCountryX(
                            auto?.let { Stations.countryName(it, language) } ?: context.core.t.RadioWorldwide
                        ),
                        subtitle = null,
                        selected = stored == null,
                        onClick = { choose(null) },
                    )
                }
                item(key = "worldwide") {
                    RadioCountryRow(
                        leading = { Icon(FaIcons.EarthAmericas, null, modifier = Modifier.size(28.dp)) },
                        title = context.core.t.RadioWorldwide,
                        subtitle = null,
                        selected = stored == Stations.WORLDWIDE,
                        onClick = { choose(Stations.WORLDWIDE) },
                    )
                }
            }
            items(shown, key = { it.first.code }) { (country, name) ->
                RadioCountryRow(
                    leading = {
                        Text(Stations.flagOf(country.code), style = MaterialTheme.typography.headlineSmall)
                    },
                    title = name,
                    subtitle = context.core.t.RadioXStations(country.stationCount.toString()),
                    selected = stored == country.code,
                    onClick = { choose(country.code) },
                )
            }
            if (countries.isEmpty()) {
                item(key = "countries-state") {
                    if (loading) {
                        Box(
                            modifier = Modifier.fillMaxWidth().padding(32.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(56.dp))
                        }
                    } else {
                        RadioMessage(
                            context.core.t.RadioSearchFailed,
                            actionLabel = context.core.t.Retry,
                            onAction = { stations.loadCountries(force = true) },
                            fill = false,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RadioCountryRow(
    leading: @Composable () -> Unit,
    title: String,
    subtitle: String?,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val color = if (selected) MaterialTheme.colorScheme.primary else LocalContentColor.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(44.dp), contentAlignment = Alignment.Center) { leading() }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = color,
                ),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle != null) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = LocalContentColor.current.copy(alpha = 0.7f),
                    ),
                )
            }
        }
        if (selected) {
            Icon(FaIcons.Check, null, tint = color, modifier = Modifier.size(24.dp))
        }
    }
}

// Lowercase without accents, so "republica" finds "República Dominicana".
private fun foldForSearch(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "")
        .lowercase(Locale.ROOT)

/** BigCar: stations played, newest first (kept across restarts, last 50). */
@Composable
private fun RadioRecentView(context: ViewContext) {
    val ids by context.core.stations.recent.collectAsState()
    when {
        ids.isEmpty() -> RadioMessage(context.core.t.RadioRecentEmpty)
        else -> Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.End,
            ) {
                TextButton(onClick = { context.core.stations.clearRecent() }) {
                    Icon(FaIcons.Delete, null, modifier = Modifier.size(20.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(context.core.t.ClearHistory, style = MaterialTheme.typography.titleMedium)
                }
            }
            RadioStationList(context, ids)
        }
    }
}

/** BigCar: stations marked as favorite (with the star here or in Now Playing). */
@Composable
private fun RadioFavoritesView(context: ViewContext) {
    val ids by context.core.stations.favorites.collectAsState()
    when {
        ids.isEmpty() -> RadioMessage(context.core.t.RadioFavoritesEmpty)
        else -> RadioStationList(context, ids)
    }
}

@Composable
private fun RadioStationList(context: ViewContext, songIds: List<String>) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        stationItems(context, songIds)
    }
}

/** Station rows; a tap plays [songIds] from that row and opens Now Playing. */
private fun LazyListScope.stationItems(context: ViewContext, songIds: List<String>) {
    itemsIndexed(songIds, key = { _, id -> id }) { index, id ->
        RadioStationRow(context, id) {
            context.core.radio.shorty.playQueue(songIds, Radio.PlayOptions(index = index))
            context.navController.navigate(NowPlayingViewRoute) {
                launchSingleTop = true
            }
        }
    }
}

@Composable
private fun RadioStationRow(context: ViewContext, songId: String, onClick: () -> Unit) {
    val stations = context.core.stations
    val song = stations.getSong(songId) ?: return
    val station = stations.getStation(songId)
    val queue by context.core.radio.observatory.queue.collectAsState()
    val queueIndex by context.core.radio.observatory.queueIndex.collectAsState()
    val favorites by stations.favorites.collectAsState()
    val playing = queue.getOrNull(queueIndex) == songId
    val highlight = if (playing) MaterialTheme.colorScheme.primary else LocalContentColor.current
    val isFavorite = songId in favorites
    val thumbScale by context.core.settings.listThumbnailScale.flow.collectAsState()

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(64.dp * thumbScale) // BigCar: list thumbnail size setting
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            // Station logo when it has one and it loads; the radio icon otherwise.
            SubcomposeAsyncImage(
                model = station?.favicon?.takeIf { it.isNotBlank() },
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = { RadioIcon() },
                error = { RadioIcon() },
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            MarqueeText(
                song.title,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontWeight = FontWeight.Bold,
                    color = highlight,
                ),
            )
            val details = listOfNotNull(
                song.artists.firstOrNull(),
                station?.takeIf { it.bitrate > 0 }?.let { "${it.codec} ${it.bitrate}k".trim() },
            ).joinToString(" · ")
            if (details.isNotEmpty()) {
                MarqueeText(
                    details,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        color = LocalContentColor.current.copy(alpha = 0.7f),
                    ),
                )
            }
        }
        IconButton(
            modifier = Modifier.size(56.dp),
            onClick = { stations.toggleFavorite(songId) },
        ) {
            when {
                isFavorite -> Icon(
                    FaIcons.StarFilled,
                    context.core.t.RadioFavorites,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(26.dp),
                )

                else -> Icon(
                    FaIcons.Star,
                    context.core.t.RadioFavorites,
                    modifier = Modifier.size(26.dp),
                )
            }
        }
    }
}

@Composable
private fun RadioIcon() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Icon(FaIcons.Radio, null, modifier = Modifier.size(30.dp))
    }
}

@Composable
private fun RadioMessage(
    text: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    fill: Boolean = true,
) {
    Column(
        modifier = (if (fill) Modifier.fillMaxSize() else Modifier.fillMaxWidth())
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
