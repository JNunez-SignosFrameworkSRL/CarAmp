package com.junior0310.caramp.ui.components

import com.junior0310.caramp.services.remote.RemoteServer
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.WindowManager
import android.view.MotionEvent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * BigCar: night-driving brightness control (right-edge bar, mirror of the volume bar).
 *
 * Two modes:
 * - [BrightnessMode.App]: dims ONLY this app — window backlight floored at 0.5 plus a black
 *   overlay for deep dimming; everything restores when leaving the app. No permissions.
 * - [BrightnessMode.Screen]: writes the head unit's system brightness (persists outside the app).
 *   Needs the one-time WRITE_SETTINGS grant; we open the grant screen when missing.
 *
 * The bar itself is drawn ABOVE the dim overlay and only half-dims, so it stays findable at the
 * lowest setting.
 */
enum class BrightnessMode {
    App,
    Screen,
}

/**
 * BigCar: where Now Playing wants the edge bars, in window pixels: [top] = top of the content
 * right under the "Now Playing" top bar, [bottom] = seek bar top. Both null = default placement (centered, 60% of the height), which is
 * also used in fullscreen views and landscape.
 */
object EdgeBarsAnchor {
    val top = mutableStateOf<Float?>(null)
    val bottom = mutableStateOf<Float?>(null)

    fun clear() {
        top.value = null
        bottom.value = null
    }
}

/**
 * BigCar: horizontal room an edge bar's TRACK takes from its screen edge (6dp margin + 16dp to the
 * centered 8dp track inside the 40dp column = 30dp) plus an 8dp gap. Now Playing pads the title
 * and the buttons by this; the wider level marker (30dp) may overlap them slightly, by design.
 */
val EDGE_BAR_CLEARANCE = 38.dp

// BigCar: gap between the top bar and the top of the anchored edge bars (their icon).
private val EDGE_BARS_TOP_GAP = 8.dp

// BigCar: gap between the bottom of the anchored bars (their % label) and the seek bar.
private val EDGE_BARS_BOTTOM_GAP = 8.dp

// BigCar: below this anchored height the bars fall back to the default placement.
private val EDGE_BARS_MIN_HEIGHT = 120.dp

object BrightnessUi {
    /** Set by the now-playing screen so the root-level host knows when to show the bar. */
    val barVisible = mutableStateOf(false)
}

/**
 * BigCar: screen touches, fed from MainActivity.dispatchTouchEvent so it sees every touch, even
 * those a slider or the spectrum consumes. [touches] changes on each finger down / up; [pressed]
 * is true while any finger is on the screen.
 */
object ScreenTouch {
    val touches = mutableIntStateOf(0)
    val pressed = mutableStateOf(false)

    fun onTouch(ev: MotionEvent) {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                pressed.value = true
                touches.intValue++
            }

            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                pressed.value = false
                touches.intValue++
            }
        }
    }
}

// BigCar: the edge bars fade after EDGE_BARS_IDLE_MS without touches, and come back solid on any touch
// (while a finger is down they stay solid), in every view. Each part keeps its own share of its normal
// opacity: the line almost disappears, the icon and the percentage dim, the level marker stays clear.
private const val EDGE_BARS_IDLE_MS = 10_000L
internal const val EDGE_BARS_IDLE_TRACK = 0.2f
internal const val EDGE_BARS_IDLE_LABELS = 0.5f
internal const val EDGE_BARS_IDLE_MARKER = 0.8f
private const val EDGE_BARS_FADE_MS = 400

/** Opacity of a bar part: [idle] when [awake] is 0, full when it is 1. */
internal fun Modifier.idleAlpha(idle: Float, awake: () -> Float): Modifier =
    graphicsLayer { alpha = idle + (1f - idle) * awake() }

/** Extra in-app dim for the lower part of the slider range (0 at ratio>=0.6, up to 0.9 at 0). */
fun brightnessOverlayAlpha(ratio: Float): Float {
    val r = ratio.coerceIn(0f, 1f)
    return if (r >= 0.6f) 0f else (0.6f - r) / 0.6f * 0.9f
}

fun readSystemBrightnessRatio(app: Context): Float =
    Settings.System.getInt(app.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 255) / 255f

/**
 * In Screen mode the system value is the source of truth: observed live, so changes made from
 * the OS quick settings while the app is backgrounded show in the slider on return.
 */
@Composable
private fun rememberSystemBrightnessRatio(context: ViewContext): State<Float> {
    val app = context.core.applicationContext
    val state = remember { mutableFloatStateOf(readSystemBrightnessRatio(app)) }
    DisposableEffect(Unit) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                state.floatValue = readSystemBrightnessRatio(app)
            }
        }
        app.contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
            false,
            observer,
        )
        onDispose { app.contentResolver.unregisterContentObserver(observer) }
    }
    return state
}

/**
 * BigCar: writes the unit's system brightness (Screen mode). False when the one-time WRITE_SETTINGS
 * grant is missing. Shared by the bar and the brightness schedule (services/BrightnessSchedule.kt).
 */
fun writeSystemBrightness(app: Context, ratio: Float): Boolean {
    if (!Settings.System.canWrite(app)) return false
    Settings.System.putInt(
        app.contentResolver,
        Settings.System.SCREEN_BRIGHTNESS_MODE,
        Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL,
    )
    Settings.System.putInt(
        app.contentResolver,
        Settings.System.SCREEN_BRIGHTNESS,
        (ratio.coerceIn(0f, 1f) * 255).roundToInt().coerceIn(1, 255),
    )
    return true
}

/** BigCar: true when the brightness can be set; if not (Screen mode), opens the grant screen. */
private fun ensureCanSetBrightness(context: ViewContext): Boolean {
    if (context.core.brightnessGlide.canSet()) return true
    context.activity.startActivity(
        Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${context.core.applicationContext.packageName}"),
        ),
    )
    return false
}

/**
 * Root-level host: renders the App-mode dim overlay over the whole app, keeps the window
 * backlight in sync, and draws BOTH edge bars while the now-playing screen is active — volume
 * (left, below the overlay so it dims with content) and brightness (right, ABOVE the overlay so
 * it stays usable at the lowest setting). Hosting both here guarantees they always share the
 * same size and vertical position on every view, including fullscreen spectrum.
 * Must be composed as the LAST child of the app root box.
 */
@Composable
fun BrightnessHost(context: ViewContext) {
    val mode by context.core.settings.brightnessMode.flow.collectAsState()
    val ratio by context.core.settings.appBrightness.flow.collectAsState()
    val barOn by context.core.settings.nowPlayingBrightnessBar.flow.collectAsState()
    val volumeBarOn by context.core.settings.nowPlayingVolumeBar.flow.collectAsState()

    LaunchedEffect(mode, ratio) {
        val window = context.activity.window
        val attrs = window.attributes
        attrs.screenBrightness = when (mode) {
            // Floored at 0.5 so the panel never goes fully dark from the backlight alone.
            BrightnessMode.App -> 0.5f + 0.5f * ratio.coerceIn(0f, 1f)
            BrightnessMode.Screen -> WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        }
        window.attributes = attrs
    }

    val fullscreen = SpectrumFullscreen.active.value || VideoFullscreen.active.value
    // BigCar: on a TV (no touch) or while a phone is presenting on this screen, fullscreen
    // video/spectrum gets the whole screen: no edge bars at all, not even faded.
    val presenting by context.core.remoteServer.presenting.collectAsState()
    val isTelevision = remember { RemoteServer.isTelevision(context.activity) }
    val hideBars = fullscreen && (presenting || isTelevision)
    val touches by ScreenTouch.touches
    val pressed by ScreenTouch.pressed
    var awake by remember { mutableStateOf(true) }
    LaunchedEffect(touches, pressed, fullscreen) {
        awake = true
        if (!pressed) {
            delay(EDGE_BARS_IDLE_MS)
            awake = false
        }
    }
    val barsAwake by animateFloatAsState(
        targetValue = if (awake) 1f else 0f,
        animationSpec = tween(EDGE_BARS_FADE_MS),
        label = "edge-bars-awake",
    )

    // BigCar: the host's own window offset, to turn the anchors (window px) into local offsets.
    var hostTop by remember { mutableFloatStateOf(0f) }
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .onGloballyPositioned { hostTop = it.positionInWindow().y },
    ) {
        val density = LocalDensity.current
        val anchorTop = EdgeBarsAnchor.top.value
        val anchorBottom = EdgeBarsAnchor.bottom.value
        // BigCar: in normal portrait Now Playing the bars run from the album image top down to
        // just above the seek bar; otherwise (fullscreen, landscape, no anchors) centered at 60%.
        val anchoredHeight = if (
            !fullscreen && maxHeight > maxWidth && anchorTop != null && anchorBottom != null
        ) {
            with(density) { (anchorBottom - anchorTop).toDp() } - EDGE_BARS_TOP_GAP -
                EDGE_BARS_BOTTOM_GAP
        } else {
            null
        }?.takeIf { it >= EDGE_BARS_MIN_HEIGHT }

        fun Modifier.placeBar(start: Boolean): Modifier = if (anchoredHeight != null) {
            this
                .align(if (start) Alignment.TopStart else Alignment.TopEnd)
                .offset {
                    IntOffset(
                        0,
                        ((anchorTop ?: 0f) - hostTop + EDGE_BARS_TOP_GAP.toPx()).roundToInt(),
                    )
                }
                .height(anchoredHeight)
        } else {
            this
                .align(if (start) Alignment.CenterStart else Alignment.CenterEnd)
                .fillMaxHeight(0.6f)
        }

        if (volumeBarOn && BrightnessUi.barVisible.value && !hideBars) {
            VerticalVolumeBar(
                context,
                modifier = Modifier
                    .placeBar(start = true)
                    .padding(start = 6.dp),
                awake = { barsAwake },
            )
        }
        if (mode == BrightnessMode.App) {
            val overlay = brightnessOverlayAlpha(ratio)
            if (overlay > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = overlay)),
                )
            }
        }
        if (barOn && BrightnessUi.barVisible.value && !hideBars) {
            VerticalBrightnessBar(
                context,
                modifier = Modifier
                    .placeBar(start = false)
                    .padding(end = 6.dp),
                awake = { barsAwake },
            )
        }
    }
}

@Composable
fun VerticalBrightnessBar(
    context: ViewContext,
    modifier: Modifier = Modifier,
    awake: () -> Float = { 1f },
) {
    val mode by context.core.settings.brightnessMode.flow.collectAsState()
    val appRatio by context.core.settings.appBrightness.flow.collectAsState()
    val systemRatio by rememberSystemBrightnessRatio(context)
    // Screen mode tracks the ACTUAL system brightness (stays in sync even when it's changed from
    // the OS while the app is backgrounded); App mode uses our own remembered level.
    val ratio = when (mode) {
        BrightnessMode.App -> appRatio
        BrightnessMode.Screen -> systemRatio
    }
    val percent = (ratio.coerceIn(0f, 1f) * 100).roundToInt()

    // BigCar: taps glide and drags follow the finger, like the volume bar (services/BrightnessGlide.kt).
    val glide = context.core.brightnessGlide
    val gliding by glide.goal.collectAsState()

    fun ratioAt(y: Float, heightPx: Float) = (1f - (y / heightPx)).coerceIn(0f, 1f)

    val trackColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.3f)
    val fillColor = MaterialTheme.colorScheme.primary
    val levelFillColor = fillColor.copy(alpha = 0.25f)
    val markerColor = fillColor.copy(alpha = 0.85f)
    // Half-strength self-dim: the bar follows the overlay but never below ~55% visibility.
    val selfAlpha = when (mode) {
        BrightnessMode.App -> 1f - brightnessOverlayAlpha(ratio) / 2f
        BrightnessMode.Screen -> 1f
    }

    Column(
        modifier = modifier.alpha(selfAlpha),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            if (percent < 30) FaIcons.Moon else FaIcons.Sun,
            contentDescription = null,
            tint = fillColor,
            modifier = Modifier
                .idleAlpha(EDGE_BARS_IDLE_LABELS, awake)
                .size(22.dp),
        )
        BoxWithConstraints(
            modifier = Modifier
                .weight(1f)
                .width(40.dp),
            contentAlignment = Alignment.Center,
        ) {
            val barHeight = maxHeight
            val heightPx = with(LocalDensity.current) { barHeight.toPx() }
            val clamped = ratio.coerceIn(0f, 1f)
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(heightPx) {
                        detectTapGestures { offset ->
                            if (ensureCanSetBrightness(context)) glide.glideTo(ratioAt(offset.y, heightPx))
                        }
                    }
                    .pointerInput(heightPx) {
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                if (ensureCanSetBrightness(context)) {
                                    glide.dragStart(ratioAt(offset.y, heightPx))
                                }
                            },
                        ) { change, _ ->
                            change.consume()
                            glide.dragTo(ratioAt(change.position.y, heightPx))
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .idleAlpha(EDGE_BARS_IDLE_TRACK, awake)
                        .width(8.dp)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(4.dp))
                        .background(trackColor),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(clamped)
                            .clip(RoundedCornerShape(4.dp))
                            .background(levelFillColor),
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .offset(y = barHeight * (1f - clamped) - 2.dp)
                        .idleAlpha(EDGE_BARS_IDLE_MARKER, awake)
                        .width(30.dp)
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(markerColor),
                )
            }
        }
        Text(
            "$percent%",
            modifier = Modifier.idleAlpha(EDGE_BARS_IDLE_LABELS, awake),
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
        )
        // BigCar: with the brightness schedule on, after a manual change an "Auto" chip returns to
        // the level the schedule sets for this time (±1 tolerates Screen mode's 0..255 rounding).
        val target by context.core.brightnessSchedule.target.collectAsState()
        // While a change is in progress what counts is where it is going.
        val settled = gliding?.let { (it * 100).roundToInt() } ?: percent
        target?.takeIf { abs(it - settled) > 1 }?.let {
            Text(
                context.core.t.BrightnessAuto,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier
                    .idleAlpha(EDGE_BARS_IDLE_LABELS, awake)
                    .clip(RoundedCornerShape(8.dp))
                    .background(fillColor)
                    .clickable {
                        if (ensureCanSetBrightness(context)) {
                            context.core.brightnessSchedule.applyNow()
                        }
                    }
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}
