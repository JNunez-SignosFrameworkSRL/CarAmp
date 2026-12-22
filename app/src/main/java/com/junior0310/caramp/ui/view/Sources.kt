package com.junior0310.caramp.ui.view

import com.junior0310.caramp.ui.components.ScaledDropdownMenu
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import com.junior0310.caramp.ui.components.scaledBy
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBarDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons
import com.junior0310.caramp.ui.theme.ProvideScaledDensity
import com.junior0310.caramp.utils.Logger

/**
 * BigCar: where Home's content comes from. The rail's first button opens a sheet to switch source;
 * the rest of the rail shows the current source's own tabs. Sources with [available] = false are
 * listed as "coming later" and can't be picked.
 */
enum class MediaSource(
    val label: (ViewContext) -> String,
    val shortLabel: (ViewContext) -> String,
    val icon: @Composable () -> ImageVector,
    val available: Boolean = true,
) {
    Local({ it.core.t.LocalMedia }, { it.core.t.Local }, { FaIcons.LibraryMusic }),
    YouTube({ it.core.t.YouTube }, { it.core.t.YouTube }, { FaIcons.PlayCircle }),
    // BigCar: SoundCloud (same NewPipe engine as YouTube; audio only). Uses YouTube's tabs.
    SoundCloud({ it.core.t.SoundCloud }, { it.core.t.SoundCloud }, { FaIcons.CloudMusic }),
    // BigCar: internet radio from the Radio Browser directory (services/stations). Vimeo was
    // dropped: not supported by NewPipe, needs an app login, and has little music.
    InternetRadio({ it.core.t.InternetRadio }, { it.core.t.Radio }, { FaIcons.Radio }),
}

/** BigCar: the internet radio source's tabs. */
enum class RadioPage(
    val label: (ViewContext) -> String,
    val icon: @Composable () -> ImageVector,
) {
    Explore({ it.core.t.RadioExplore }, { FaIcons.Search }),
    Recent({ it.core.t.RadioRecent }, { FaIcons.Update }),
    Favorites({ it.core.t.RadioFavorites }, { FaIcons.Star }),
}

/** BigCar: the YouTube source's tabs (also SoundCloud's). */
enum class YouTubePage(
    val label: (ViewContext) -> String,
    val icon: @Composable () -> ImageVector,
) {
    Search({ it.core.t.Search }, { FaIcons.Search }),
    History({ it.core.t.History }, { FaIcons.Update }),
    // BigCar: shown as "Favorites" with a star, like local songs and radio (it was "Saved" with a
    // bookmark). The enum name stays Saved: it is the persisted last-tab value.
    Saved({ it.core.t.YouTubeFavorites }, { FaIcons.Star }),
    // BigCar: the user's own lists of this source.
    Lists({ it.core.t.YouTubeKindPlaylists }, { FaIcons.QueueMusic }),
}

/**
 * BigCar: opens a navigation app (Waze or Google Maps, whichever the user picks from the rail's "Nav"
 * button) next to CarAmp (split screen where the system supports launching adjacent).
 * Android puts the app launched "adjacent" in the second slot (bottom in portrait) and apps can't
 * choose it. Reversing the order (Waze first, then CarAmp adjacent from the background) was tried:
 * Android ignores "adjacent" when the request doesn't come from the app on screen, so CarAmp just
 * came back full screen. To have Waze on top, swap the halves with the system's split-screen divider.
 */
object NavApps {
    private const val TAG = "NavApps"

    // The packages must also be listed in the manifest's <queries>, or they look "not installed".
    enum class App(val packageName: String) {
        Waze("com.waze"),
        GoogleMaps("com.google.android.apps.maps");

        fun label(context: ViewContext) = when (this) {
            Waze -> context.core.t.Waze
            GoogleMaps -> context.core.t.GoogleMaps
        }
    }

    fun installed(context: Context) = App.entries.filter {
        context.packageManager.getLaunchIntentForPackage(it.packageName) != null
    }

    /** The app's own launcher icon, for the pick menu (null if it can't be read). */
    fun icon(context: Context, app: App): ImageBitmap? = try {
        context.packageManager.getApplicationIcon(app.packageName)
            .toBitmap(NAV_ICON_PX, NAV_ICON_PX)
            .asImageBitmap()
    } catch (err: Exception) {
        null
    }

    fun open(context: Context, app: App) {
        val intent = context.packageManager.getLaunchIntentForPackage(app.packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_LAUNCH_ADJACENT or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            context.startActivity(intent)
        } catch (err: Exception) {
            Logger.error(TAG, "could not open ${app.name}", err)
        }
    }

    private const val NAV_ICON_PX = 96
}

/**
 * BigCar: the window is "short" (car 50/50 split, phone landscape) when it is wider than tall. The
 * rail then drops its labels and shrinks so the content keeps most of the height.
 */
@Composable
fun isShortWindow(): Boolean {
    val configuration = LocalConfiguration.current
    return configuration.screenWidthDp > configuration.screenHeightDp
}

private class RailTab(
    val label: String,
    val icon: ImageVector,
    val selected: Boolean,
    val onClick: () -> Unit,
)

/**
 * BigCar: the bottom rail shared by Home and Now Playing: [source button] | source tabs | [Nav].
 *
 * In Now Playing ([inNowPlaying]) picking a tab or a source goes back to Home on it. In Home,
 * tapping the selected Local tab calls [onReselect] (opens the full tab picker).
 */
@Composable
fun SourceRail(
    context: ViewContext,
    inNowPlaying: Boolean,
    modifier: Modifier = Modifier,
    onReselect: () -> Unit = {},
) {
    val settings = context.core.settings
    val source by settings.mediaSource.flow.collectAsState()
    val railTabs by settings.homeTabs.flow.collectAsState()
    val currentHomeTab by settings.lastHomeTab.flow.collectAsState()
    // BigCar: a tab opened from the full tab sheet that is not on the rail shows there meanwhile.
    val homeTabs = railTabs + currentHomeTab
    val currentYouTubeTab by settings.lastYouTubeTab.flow.collectAsState()
    val currentSoundCloudTab by settings.lastSoundCloudTab.flow.collectAsState()
    val currentRadioTab by settings.lastRadioTab.flow.collectAsState()
    val labelVisibility by settings.homePageBottomBarLabelVisibility.flow.collectAsState()
    var showSources by remember { mutableStateOf(false) }
    val androidContext = LocalContext.current
    // BigCar: the installed navigation apps the user kept in Settings -> Navegación (one: Nav opens
    // it directly; several: Nav asks). The button is hidden when turned off there.
    val navInstalled = remember { NavApps.installed(androidContext) }
    val navButtonOn by settings.navButton.flow.collectAsState()
    val navChosen by settings.navApps.flow.collectAsState()
    // If none of the kept apps is installed any more, fall back to whatever is installed.
    val navApps = if (navButtonOn) navInstalled.filter { it in navChosen }.ifEmpty { navInstalled } else emptyList()
    var showNavMenu by remember { mutableStateOf(false) }
    // BigCar: the scale each rail label needs to fit its slot; all labels use the smallest, so they
    // keep one size instead of ending in "…" on a narrow (phone) rail.
    // Reset when the tabs or the window width change, so stale labels never keep the size down.
    val railWidthDp = LocalConfiguration.current.screenWidthDp
    val labelFits = remember(source, homeTabs, railWidthDp) { mutableStateMapOf<String, Float>() }
    val labelScale = labelFits.values.minOrNull() ?: 1f
    val compact = isShortWindow()

    fun leave() {
        if (inNowPlaying) context.navController.popBackStack()
    }

    val tabs = when (source) {
        MediaSource.YouTube -> YouTubePage.entries.map { x ->
            val selected = currentYouTubeTab == x
            RailTab(x.label(context), x.icon(), selected) {
                if (!selected || inNowPlaying) settings.lastYouTubeTab.setValue(x)
                leave()
            }
        }

        MediaSource.SoundCloud -> YouTubePage.entries.map { x ->
            val selected = currentSoundCloudTab == x
            RailTab(x.label(context), x.icon(), selected) {
                if (!selected || inNowPlaying) settings.lastSoundCloudTab.setValue(x)
                leave()
            }
        }

        MediaSource.InternetRadio -> RadioPage.entries.map { x ->
            val selected = currentRadioTab == x
            RailTab(x.label(context), x.icon(), selected) {
                if (!selected || inNowPlaying) settings.lastRadioTab.setValue(x)
                leave()
            }
        }

        else -> homeTabs.map { x ->
            val selected = currentHomeTab == x
            RailTab(
                x.label(context),
                if (selected) x.selectedIcon() else x.unselectedIcon(),
                selected,
            ) {
                when {
                    selected && !inNowPlaying -> onReselect()
                    else -> settings.lastHomeTab.setValue(x)
                }
                leave()
            }
        }
    }

    val showLabel = { selected: Boolean ->
        !compact && when (labelVisibility) {
            HomePageBottomBarLabelVisibility.ALWAYS_VISIBLE -> true
            HomePageBottomBarLabelVisibility.VISIBLE_WHEN_ACTIVE -> selected
            HomePageBottomBarLabelVisibility.INVISIBLE -> false
        }
    }
    val railHeight: Dp = if (compact) 56.dp else 80.dp

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = NavigationBarDefaults.containerColor,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(NavigationBarDefaults.windowInsets)
                .height(railHeight)
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SourceButton(
                label = source.shortLabel(context),
                icon = source.icon(),
                showLabel = !compact,
                onClick = { showSources = true },
            )
            Box(
                modifier = Modifier
                    .padding(vertical = 14.dp, horizontal = 2.dp)
                    .width(1.dp)
                    .fillMaxHeight()
                    .background(MaterialTheme.colorScheme.outlineVariant),
            )
            tabs.forEach { tab ->
                RailItem(
                    tab.label, tab.icon, tab.selected, showLabel(tab.selected), tab.onClick,
                    labelScale = labelScale,
                    onLabelFit = { labelFits[tab.label] = it },
                )
            }
            // BigCar: "Nav" (was "Waze"): with Waze and Google Maps both installed it asks which one;
            // with only one it opens it straight away.
            if (navApps.isNotEmpty()) {
                Box(
                    modifier = Modifier
                        .padding(vertical = 14.dp, horizontal = 2.dp)
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outlineVariant),
                )
                RailItem(
                    context.core.t.Nav,
                    FaIcons.Navigation,
                    selected = false,
                    showLabel = showLabel(false),
                    labelScale = labelScale,
                    onLabelFit = { labelFits[context.core.t.Nav] = it },
                    onClick = {
                        if (navApps.size == 1) NavApps.open(androidContext, navApps.first())
                        else showNavMenu = true
                    },
                ) {
                    // BigCar: scaled like the rest of the UI (a popup is its own window and missed the app scale).
                    ScaledDropdownMenu(expanded = showNavMenu, onDismissRequest = { showNavMenu = false }) {
                        navApps.forEach { app ->
                            val icon = remember(app) { NavApps.icon(androidContext, app) }
                            DropdownMenuItem(
                                text = {
                                    Text(app.label(context), style = MaterialTheme.typography.titleMedium)
                                },
                                leadingIcon = icon?.let {
                                    { Image(it, null, modifier = Modifier.size(32.dp)) }
                                },
                                onClick = {
                                    showNavMenu = false
                                    NavApps.open(androidContext, app)
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSources) {
        SourcesSheet(
            context,
            current = source,
            onPick = {
                settings.mediaSource.setValue(it)
                showSources = false
                leave()
            },
            onDismiss = { showSources = false },
        )
    }
}

@Composable
private fun SourceButton(
    label: String,
    icon: ImageVector,
    showLabel: Boolean,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .width(76.dp)
            .fillMaxHeight()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(width = 54.dp, height = 34.dp)
                .border(1.5.dp, accent, RoundedCornerShape(12.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = accent, modifier = Modifier.size(22.dp))
        }
        if (showLabel) {
            Spacer(modifier = Modifier.height(4.dp))
            // BigCar: the label shrinks to fit (like the tab labels) instead of "SoundCl…".
            val style = MaterialTheme.typography.labelSmall.copy(
                color = accent,
                fontWeight = FontWeight.Bold,
            )
            val measurer = rememberTextMeasurer()
            val arrowPx = with(LocalDensity.current) { SOURCE_ARROW_SPACE.roundToPx() }
            BoxWithConstraints(contentAlignment = Alignment.Center) {
                val maxWidthPx = constraints.maxWidth
                val scale = remember(label, style, maxWidthPx) {
                    railLabelFit(measurer, label, style, maxWidthPx - arrowPx)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        label,
                        style = style.scaledBy(scale),
                        maxLines = 1,
                        softWrap = false,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Icon(
                        FaIcons.ExpandLess,
                        null,
                        tint = accent,
                        modifier = Modifier
                            .padding(start = 2.dp)
                            .size(10.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun RowScope.RailItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    showLabel: Boolean,
    onClick: () -> Unit,
    labelScale: Float = 1f,
    onLabelFit: (Float) -> Unit = {},
    // BigCar: extra content inside the item, e.g. a DropdownMenu anchored to it.
    extra: @Composable () -> Unit = {},
) {
    val pill = if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
    val iconColor = when {
        selected -> MaterialTheme.colorScheme.onSecondaryContainer
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        // The pill narrows when many tabs share a narrow rail (phone), so neighbours never overlap.
        Box(
            modifier = Modifier
                .padding(horizontal = 2.dp)
                .widthIn(max = 52.dp)
                .fillMaxWidth()
                .height(32.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(pill),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, label, tint = iconColor, modifier = Modifier.size(22.dp))
        }
        if (showLabel) {
            Spacer(modifier = Modifier.height(4.dp))
            val baseStyle = MaterialTheme.typography.labelSmall.copy(
                color = MaterialTheme.colorScheme.onSurface,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            )
            // BigCar: measured in bold (the widest form) so selecting a tab never changes the size.
            BoxWithConstraints(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                val measurer = rememberTextMeasurer()
                val maxWidthPx = constraints.maxWidth
                val fit = remember(label, baseStyle, maxWidthPx) {
                    railLabelFit(measurer, label, baseStyle.copy(fontWeight = FontWeight.Bold), maxWidthPx)
                }
                LaunchedEffect(fit) { onLabelFit(fit) }
                Text(
                    label,
                    style = baseStyle.scaledBy(labelScale),
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        extra()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SourcesSheet(
    context: ViewContext,
    current: MediaSource,
    onPick: (MediaSource) -> Unit,
    onDismiss: () -> Unit,
) {
    ModalBottomSheet(
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surface,
        onDismissRequest = onDismiss,
    ) {
        ProvideScaledDensity {
            Column(
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                // BigCar: one size down (was headlineSmall); the car UI scale already makes it big.
                Text(
                    context.core.t.Sources,
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
                )
                MediaSource.entries.forEach { x ->
                    SourceRow(context, x, x == current) { onPick(x) }
                }
            }
        }
    }
}

@Composable
private fun SourceRow(
    context: ViewContext,
    source: MediaSource,
    isCurrent: Boolean,
    onClick: () -> Unit,
) {
    val accent = MaterialTheme.colorScheme.primary
    val enabled = source.available
    val contentAlpha = if (enabled) 1f else 0.5f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 76.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(
                if (isCurrent) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent
            )
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(52.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                source.icon(),
                null,
                tint = if (isCurrent) accent else MaterialTheme.colorScheme.onSurface
                    .copy(alpha = contentAlpha),
                modifier = Modifier.size(28.dp),
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        // BigCar: titleMedium (was titleLarge, which cut "Radio por internet" to "Radio por...");
        // up to 2 lines before the ellipsis.
        Text(
            source.label(context),
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = contentAlpha),
            ),
            modifier = Modifier.weight(1f),
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
        when {
            isCurrent -> Icon(FaIcons.Check, null, tint = accent, modifier = Modifier.size(28.dp))
            !enabled -> Text(
                context.core.t.ComingLater,
                style = MaterialTheme.typography.labelMedium.copy(
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                ),
                modifier = Modifier
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(10.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
    }
}

// BigCar: room for the source button's little arrow next to its label.
private val SOURCE_ARROW_SPACE = 14.dp

// BigCar: rail labels shrink down to this fraction of labelSmall before giving up and using "…".
private const val RAIL_LABEL_MIN_SCALE = 0.6f
private const val RAIL_LABEL_STEP = 0.05f

/** BigCar: the largest scale (1 → [RAIL_LABEL_MIN_SCALE]) at which [label] fits in one line. */
private fun railLabelFit(
    measurer: TextMeasurer,
    label: String,
    style: TextStyle,
    maxWidthPx: Int,
): Float {
    if (maxWidthPx == Constraints.Infinity) return 1f
    var scale = 1f
    while (scale > RAIL_LABEL_MIN_SCALE) {
        val width = measurer.measure(label, style.scaledBy(scale), maxLines = 1, softWrap = false).size.width
        if (width <= maxWidthPx) return scale
        scale -= RAIL_LABEL_STEP
    }
    return RAIL_LABEL_MIN_SCALE
}
