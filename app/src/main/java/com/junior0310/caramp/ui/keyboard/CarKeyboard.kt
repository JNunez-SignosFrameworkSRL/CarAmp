package com.junior0310.caramp.ui.keyboard

import android.os.Build
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.ui.icons.FaIcons
import kotlin.math.max
import kotlin.math.roundToInt

// BigCar: the CarAmp keyboard. One Compose component used by the system keyboard service
// (services/keyboard/CarKeyboardService) and by the live preview in Settings -> Keyboard. Key height
// and letter size come from settings (KeyboardStyle), independently of each other, so the car can
// get tall keys with big letters. Layout: QWERTY with ñ, numbers on the ?123 page;
// long-press shows alternates (accents) and you slide to pick one; backspace repeats.

enum class KeyboardPage { Letters, Symbols, MoreSymbols }
enum class ShiftState { Off, Once, Locked }
enum class EnterKind { NewLine, Go, Search, Send, Next, Done }

@Stable
class KeyboardState {
    var page by mutableStateOf(KeyboardPage.Letters)
    var shift by mutableStateOf(ShiftState.Off)
    var enterKind by mutableStateOf(EnterKind.NewLine)
    internal var lastShiftTap = 0L
}

interface KeyboardActions {
    fun commit(text: String)
    fun backspace()
    fun enter()
    fun switchKeyboard()

    // BigCar: the bottom-left key closes the keyboard; tapping the text box brings it back.
    fun hide() {}
}

@Immutable
data class KeyboardStyle(
    val keyHeight: Dp,
    val textSize: Dp,
    val vibrate: Boolean,
    val accent: Color,
)

// Tunables.
private val KEYBOARD_BG = Color(0xFF0B0B0B)
private val KEY_BG = Color(0xFF2B2B2B)
private val FN_KEY_BG = Color(0xFF1A1A1A)
private val KEY_FG = Color(0xFFE8E8E8)
private val POPUP_BG = Color(0xFF3E3E3E)
private val KEY_GAP = 6.dp
private val KEY_RADIUS = 8.dp
// The whole keyboard never takes more than this share of the screen height; keys shrink to fit.
private const val MAX_SCREEN_SHARE = 0.5f
private const val ICON_SCALE = 0.8f
private const val FN_LABEL_SCALE = 0.6f
private const val PRESSED_MIX = 0.45f
// Letter/icon caps relative to the key (see fitLetter): width share, height share, label char width.
private const val LETTER_FIT_WIDTH = 0.8f
private const val LETTER_FIT_HEIGHT = 0.7f
private const val ICON_FIT = 0.6f
private const val LABEL_CHAR_EM = 0.68f
private const val REPEAT_DELAY_MS = 400L
private const val REPEAT_INTERVAL_MS = 50L
private const val DOUBLE_TAP_MS = 400L

private enum class Fn { Shift, Backspace, ToSymbols, ToLetters, ToMoreSymbols, Space, Enter, Hide }

private sealed interface Key {
    val weight: Float
}

private data class CharKey(
    val char: String,
    val alts: List<String>,
    override val weight: Float = 1f,
) : Key

private data class FnKey(val fn: Fn, override val weight: Float) : Key

private val ALTS = mapOf(
    "a" to "áàäâãª", "e" to "éèëê€", "i" to "íìïî", "o" to "óòöôõº", "u" to "úùüû",
    "n" to "ñ", "ñ" to "n", "c" to "ç©", "s" to "ß§", "y" to "ý",
    "." to "…?!¿¡", "," to ";:",
    "1" to "¹½¼", "2" to "²", "3" to "³¾", "0" to "°",
    "\$" to "€£¥¢", "%" to "‰", "-" to "–—_", "+" to "±", "(" to "[{<", ")" to "]}>",
    "\"" to "“”«»", "'" to "‘’`", "!" to "¡", "?" to "¿", "*" to "•", "/" to "\\",
)

private fun charKey(char: String) = CharKey(
    char = char,
    alts = (ALTS[char] ?: "").map { it.toString() },
)

private fun charRow(chars: String): List<Key> = chars.map { charKey(it.toString()) }

// BigCar: Hide (bottom left) takes one unit from the space bar, so the row keeps its width.
private fun bottomRow(pageKey: Fn): List<Key> = listOf(
    FnKey(Fn.Hide, 1f), FnKey(pageKey, 1.5f), charKey(","), FnKey(Fn.Space, 4f), charKey("."),
    FnKey(Fn.Enter, 1.5f),
)

// Letters carry no numbers; the number row is the first row of the "?123" page. All pages have
// 4 rows so the keyboard keeps its height when switching pages.
private val LETTERS: List<List<Key>> = listOf(
    charRow("qwertyuiop"),
    charRow("asdfghjklñ"),
    listOf<Key>(FnKey(Fn.Shift, 1.5f)) + charRow("zxcvbnm") + FnKey(Fn.Backspace, 1.5f),
    bottomRow(Fn.ToSymbols),
)

private val SYMBOLS: List<List<Key>> = listOf(
    charRow("1234567890"),
    charRow("@#\$%&-+()/"),
    listOf<Key>(FnKey(Fn.ToMoreSymbols, 1.5f)) + charRow("*\"':;!?") + FnKey(Fn.Backspace, 1.5f),
    bottomRow(Fn.ToLetters),
)

private val MORE_SYMBOLS: List<List<Key>> = listOf(
    charRow("~`|•√π÷×¶∆"),
    charRow("€£¥^°={}\\_"),
    listOf<Key>(FnKey(Fn.ToSymbols, 1.5f)) + charRow("©®™[]<>") + FnKey(Fn.Backspace, 1.5f),
    bottomRow(Fn.ToLetters),
)

private data class AltPopup(
    val options: List<String>,
    val left: Float,
    val top: Float,
    val cellWidth: Float,
    val cellHeight: Float,
    val selected: Int,
)

/** Turns key gestures into keyboard actions; style/actions are refreshed on every recomposition. */
private class KeyHandler(val state: KeyboardState, val view: View) {
    lateinit var style: KeyboardStyle
    lateinit var actions: KeyboardActions

    fun feedback() {
        if (style.vibrate) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
    }

    fun display(char: String) =
        if (state.page == KeyboardPage.Letters && state.shift != ShiftState.Off) {
            // Per-char uppercase keeps single-char results (ß stays ß instead of "SS").
            char.map { it.uppercaseChar() }.joinToString("")
        } else char

    fun type(char: String) {
        actions.commit(display(char))
        if (state.shift == ShiftState.Once) state.shift = ShiftState.Off
    }

    fun tap(fn: Fn) {
        when (fn) {
            Fn.Shift -> {
                val now = SystemClock.uptimeMillis()
                state.shift = when (state.shift) {
                    ShiftState.Off -> ShiftState.Once
                    ShiftState.Once ->
                        if (now - state.lastShiftTap < DOUBLE_TAP_MS) ShiftState.Locked else ShiftState.Off
                    ShiftState.Locked -> ShiftState.Off
                }
                state.lastShiftTap = now
            }
            Fn.Backspace -> actions.backspace()
            Fn.ToSymbols -> state.page = KeyboardPage.Symbols
            Fn.ToLetters -> state.page = KeyboardPage.Letters
            Fn.ToMoreSymbols -> state.page = KeyboardPage.MoreSymbols
            Fn.Space -> actions.commit(" ")
            Fn.Enter -> actions.enter()
            Fn.Hide -> actions.hide()
        }
    }

    /** Returns true when the key has its own long-press action. */
    fun longPress(fn: Fn): Boolean = when (fn) {
        Fn.Shift -> {
            state.shift = ShiftState.Locked
            true
        }
        Fn.Space -> {
            actions.switchKeyboard()
            true
        }
        else -> false
    }
}

@Composable
fun CarKeyboard(
    state: KeyboardState,
    style: KeyboardStyle,
    actions: KeyboardActions,
    modifier: Modifier = Modifier,
) {
    val view = LocalView.current
    val handler = remember(state, view) { KeyHandler(state, view) }
    handler.style = style
    handler.actions = actions

    var root by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var popup by remember { mutableStateOf<AltPopup?>(null) }
    val rows = when (state.page) {
        KeyboardPage.Letters -> LETTERS
        KeyboardPage.Symbols -> SYMBOLS
        KeyboardPage.MoreSymbols -> MORE_SYMBOLS
    }
    // Cap: rows x key height + gaps <= MAX_SCREEN_SHARE of the screen. The screen height comes
    // from the largest window the display allows (the IME's own resources describe its small
    // window, not the screen), in real dp (LocalDensity is scaled by the app), so the preview and
    // the IME agree.
    val context = LocalContext.current
    val maxHeight = remember(context) {
        val wm = context.getSystemService(WindowManager::class.java)
        val screenPx = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            wm.maximumWindowMetrics.bounds.height()
        } else {
            // Android 9/10 (car head units): the real display size.
            DisplayMetrics().also { @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(it) }
                .heightPixels
        }
        (screenPx / context.resources.displayMetrics.density * MAX_SCREEN_SHARE).dp
    }
    val keyHeight = minOf(style.keyHeight, (maxHeight - KEY_GAP) / rows.size)

    Box(
        modifier
            .fillMaxWidth()
            .background(KEYBOARD_BG)
            .onGloballyPositioned { root = it }
    ) {
        Column(Modifier.padding(KEY_GAP / 2)) {
            rows.forEach { row ->
                Row(Modifier.fillMaxWidth()) {
                    row.forEach { key ->
                        KeyView(
                            key = key,
                            state = state,
                            style = style,
                            keyHeight = keyHeight,
                            handler = handler,
                            root = { root },
                            onPopup = { popup = it },
                        )
                    }
                }
            }
        }
        popup?.let { AltPopupView(it, style) }
    }
}

@Composable
private fun RowScope.KeyView(
    key: Key,
    state: KeyboardState,
    style: KeyboardStyle,
    keyHeight: Dp,
    handler: KeyHandler,
    root: () -> LayoutCoordinates?,
    onPopup: (AltPopup?) -> Unit,
) {
    var pressed by remember { mutableStateOf(false) }
    var coords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val density = LocalDensity.current

    val isFn = key is FnKey && key.fn != Fn.Space
    val baseBg = when {
        key is FnKey && key.fn == Fn.Enter -> style.accent
        isFn -> FN_KEY_BG
        else -> KEY_BG
    }
    val bg = if (pressed) lerp(baseBg, style.accent, PRESSED_MIX) else baseBg

    Box(
        Modifier
            .weight(key.weight)
            .height(keyHeight)
            .onGloballyPositioned { coords = it }
            .pointerInput(key) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false).consume()
                    pressed = true
                    try {
                        handler.feedback()
                        val longPressMs = viewConfiguration.longPressTimeoutMillis
                        when (key) {
                            is CharKey -> {
                                val quick = withTimeoutOrNull(longPressMs) { awaitRelease() }
                                when {
                                    quick != null -> handler.type(key.char)
                                    key.alts.isEmpty() -> {
                                        awaitRelease()
                                        handler.type(key.char)
                                    }
                                    else -> {
                                        val kb = root()
                                        val me = coords
                                        if (kb == null || me == null) {
                                            awaitRelease()
                                            handler.type(key.char)
                                        } else {
                                            handler.feedback()
                                            val picked = trackAlternates(key, handler, kb, me, onPopup)
                                            handler.type(picked)
                                        }
                                    }
                                }
                            }
                            is FnKey -> when (key.fn) {
                                Fn.Backspace -> {
                                    handler.tap(Fn.Backspace)
                                    var wait = REPEAT_DELAY_MS
                                    while (withTimeoutOrNull(wait) { awaitRelease() } == null) {
                                        handler.tap(Fn.Backspace)
                                        wait = REPEAT_INTERVAL_MS
                                    }
                                }
                                else -> {
                                    val quick = withTimeoutOrNull(longPressMs) { awaitRelease() }
                                    if (quick != null) {
                                        handler.tap(key.fn)
                                    } else {
                                        val handled = handler.longPress(key.fn)
                                        if (handled) handler.feedback()
                                        awaitRelease()
                                        if (!handled) handler.tap(key.fn)
                                    }
                                }
                            }
                        }
                    } finally {
                        pressed = false
                        onPopup(null)
                    }
                }
            }
    ) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .padding(KEY_GAP / 2)
                .clip(RoundedCornerShape(KEY_RADIUS))
                .background(bg),
            contentAlignment = Alignment.Center,
        ) {
            // The chosen letter size is capped to what fits the key, so a size meant for the car's
            // wide keys never overflows narrow ones (phone) or wraps labels.
            val letter = fitLetter(style.textSize, maxWidth, maxHeight)
            val textSp = with(density) { letter.toSp() }
            when (key) {
                is CharKey -> Text(
                    handler.display(key.char),
                    fontSize = textSp,
                    color = KEY_FG,
                )
                is FnKey -> FnContent(key.fn, state, style, maxWidth, maxHeight)
            }
        }
    }
}

@Composable
private fun FnContent(
    fn: Fn,
    state: KeyboardState,
    style: KeyboardStyle,
    width: Dp,
    height: Dp,
) {
    val density = LocalDensity.current
    val iconSize = minOf(style.textSize * ICON_SCALE, width * ICON_FIT, height * ICON_FIT)

    @Composable
    // Function keys (shift, backspace, ?123 / ABC / =<) use the accent color, like Enter.
    fun icon(vector: ImageVector, tint: Color = style.accent) =
        Icon(vector, null, tint = tint, modifier = Modifier.size(iconSize))

    @Composable
    fun label(text: String) {
        val size = minOf(
            style.textSize * FN_LABEL_SCALE,
            width / (text.length * LABEL_CHAR_EM),
            height * LETTER_FIT_HEIGHT,
        )
        Text(
            text,
            fontSize = with(density) { size.toSp() },
            fontWeight = FontWeight.Bold,
            color = style.accent,
            maxLines = 1,
            softWrap = false,
        )
    }

    when (fn) {
        Fn.Shift -> when (state.shift) {
            ShiftState.Off -> icon(FaIcons.KeyShift)
            ShiftState.Once -> icon(FaIcons.KeyShiftOn)
            ShiftState.Locked -> icon(FaIcons.KeyCapsLock)
        }
        Fn.Backspace -> icon(FaIcons.KeyBackspace)
        Fn.Hide -> icon(FaIcons.KeyHide)
        Fn.ToSymbols -> label("?123")
        Fn.ToLetters -> label("ABC")
        Fn.ToMoreSymbols -> label("=\\<")
        Fn.Space -> {}
        Fn.Enter -> icon(
            when (state.enterKind) {
                EnterKind.NewLine -> FaIcons.KeyEnter
                EnterKind.Go, EnterKind.Next -> FaIcons.KeyGo
                EnterKind.Search -> FaIcons.Search
                EnterKind.Send -> FaIcons.KeySend
                EnterKind.Done -> FaIcons.Check
            },
            Color.White,
        )
    }
}

@Composable
private fun AltPopupView(popup: AltPopup, style: KeyboardStyle) {
    val density = LocalDensity.current
    val cellWidth = with(density) { popup.cellWidth.toDp() }
    val cellHeight = with(density) { popup.cellHeight.toDp() }
    val textSp = with(density) { fitLetter(style.textSize, cellWidth, cellHeight).toSp() }
    Row(
        Modifier
            .offset { IntOffset(popup.left.roundToInt(), popup.top.roundToInt()) }
            .size(
                width = with(density) { (popup.cellWidth * popup.options.size).toDp() },
                height = with(density) { popup.cellHeight.toDp() },
            )
            .clip(RoundedCornerShape(KEY_RADIUS))
            .background(POPUP_BG)
    ) {
        popup.options.forEachIndexed { i, option ->
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .background(if (i == popup.selected) style.accent else Color.Transparent),
                contentAlignment = Alignment.Center,
            ) {
                Text(option, fontSize = textSp, color = if (i == popup.selected) Color.White else KEY_FG)
            }
        }
    }
}

private fun fitLetter(textSize: Dp, width: Dp, height: Dp) =
    minOf(textSize, width * LETTER_FIT_WIDTH, height * LETTER_FIT_HEIGHT)

/** Waits until every pointer is up, consuming events so nothing behind the key reacts. */
private suspend fun AwaitPointerEventScope.awaitRelease() {
    while (true) {
        val event = awaitPointerEvent()
        event.changes.forEach { it.consume() }
        if (event.changes.none { it.pressed }) return
    }
}

/**
 * Shows the alternates row above the key and follows the finger until release; returns the picked
 * alternate (the one under the finger, clamped to the row).
 */
private suspend fun AwaitPointerEventScope.trackAlternates(
    key: CharKey,
    handler: KeyHandler,
    keyboard: LayoutCoordinates,
    keyCoords: LayoutCoordinates,
    onPopup: (AltPopup?) -> Unit,
): String {
    val box = keyboard.localBoundingBoxOf(keyCoords)
    val count = key.alts.size
    val cellWidth = box.width
    val cellHeight = box.height
    val left = box.left.coerceIn(0f, max(0f, keyboard.size.width - cellWidth * count))
    val top = max(0f, box.top - cellHeight)
    var popup = AltPopup(key.alts.map { handler.display(it) }, left, top, cellWidth, cellHeight, 0)
    onPopup(popup)
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull() ?: continue
        change.consume()
        val x = box.left + change.position.x
        val index = ((x - left) / cellWidth).toInt().coerceIn(0, count - 1)
        if (index != popup.selected) {
            popup = popup.copy(selected = index)
            onPopup(popup)
        }
        if (!change.pressed) break
    }
    onPopup(null)
    return key.alts[popup.selected]
}
