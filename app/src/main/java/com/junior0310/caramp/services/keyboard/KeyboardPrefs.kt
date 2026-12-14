package com.junior0310.caramp.services.keyboard

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.ui.icons.FaStyle
import com.junior0310.caramp.ui.keyboard.KeyboardStyle
import com.junior0310.caramp.ui.theme.ThemeColors

// BigCar: CarAmp keyboard prefs. The keyboard service (IME) runs without Core (Core lives with
// MainActivity), so it reads the same "settings" SharedPreferences directly by key. Settings.kt
// declares entries with these same keys/defaults for the settings page.
object KeyboardPrefs {
    const val FILE = "settings"

    const val KEY_HEIGHT = "keyboard_key_height"
    const val TEXT_SIZE = "keyboard_text_size"
    const val VIBRATE = "keyboard_vibrate"

    const val DEFAULT_KEY_HEIGHT = 80
    const val DEFAULT_TEXT_SIZE = 32
    const val DEFAULT_VIBRATE = true

    val KEY_HEIGHT_RANGE = 40..200
    val TEXT_SIZE_RANGE = 14..96

    // CarAmp theme prefs (Settings.primaryColor / Settings.iconStyle) so the keyboard matches the app.
    private const val PRIMARY_COLOR = "primary_color"
    private const val ICON_STYLE = "icon_style"
    private val DEFAULT_ICON_STYLE = FaStyle.Regular

    fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun readStyle(prefs: SharedPreferences) = KeyboardStyle(
        keyHeight = prefs.getInt(KEY_HEIGHT, DEFAULT_KEY_HEIGHT).dp,
        textSize = prefs.getInt(TEXT_SIZE, DEFAULT_TEXT_SIZE).dp,
        vibrate = prefs.getBoolean(VIBRATE, DEFAULT_VIBRATE),
        accent = ThemeColors.resolvePrimaryColor(prefs.getString(PRIMARY_COLOR, null)),
    )

    fun readIconStyle(prefs: SharedPreferences) = prefs.getString(ICON_STYLE, null)
        ?.let { name -> FaStyle.entries.find { it.name == name } }
        ?: DEFAULT_ICON_STYLE
}
