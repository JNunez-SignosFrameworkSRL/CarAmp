package com.junior0310.caramp.ui.theme

import android.app.Activity
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.toArgb
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Density
import androidx.core.view.WindowCompat
import com.junior0310.caramp.Core
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons

enum class ThemeMode {
    SYSTEM,
    SYSTEM_BLACK,
    LIGHT,
    DARK,
    BLACK,
}

enum class ColorSchemeMode {
    LIGHT,
    DARK,
    BLACK
}

// BigCar: the UI scale multipliers (content/font, incl. car auto-scale). Provided by the theme and,
// unlike LocalDensity, PROPAGATES into popups/dialogs (which get their own system LocalDensity from
// their window). [ProvideScaledDensity] re-applies these inside those windows so submenus scale too.
data class UiScale(val density: Float, val font: Float)

val LocalUiScale = compositionLocalOf { UiScale(1f, 1f) }

/**
 * Re-applies the app's content/font scaling to a popup/dialog/sheet, whose separate window resets
 * LocalDensity to the raw system density. Wrap the CONTENT of any Dialog/DropdownMenu/BottomSheet.
 */
@Composable
fun ProvideScaledDensity(content: @Composable () -> Unit) {
    val scale = LocalUiScale.current
    val base = LocalDensity.current
    CompositionLocalProvider(
        LocalDensity provides Density(
            base.density * scale.density,
            base.fontScale * scale.font,
        ),
    ) {
        content()
    }
}

@Composable
fun CoreTheme(
    context: ViewContext,
    content: @Composable () -> Unit,
) {
    val themeMode by context.core.settings.themeMode.flow.collectAsState()
    val useMaterialYou by context.core.settings.useMaterialYou.flow.collectAsState()
    val primaryColorName by context.core.settings.primaryColor.flow.collectAsState()
    val fontName by context.core.settings.fontFamily.flow.collectAsState()
    val fontScale by context.core.settings.fontScale.flow.collectAsState()
    val contentScale by context.core.settings.contentScale.flow.collectAsState()

    // BigCar: drive the global FontAwesome icon style from settings. Assigned before any child
    // reads it, so every FaIcons getter recomposes live when the style changes.
    val iconStyle by context.core.settings.iconStyle.flow.collectAsState()
    FaIcons.current.value = iconStyle

    // BigCar: auto-enlarge on big low-density screens (car head units) so the UI starts big there
    // while phones stay normal. Still multiplied by the user's manual content/font scale sliders.
    val swDp = LocalConfiguration.current.smallestScreenWidthDp
    val autoScale = when {
        swDp >= 720 -> 1.2f
        swDp >= 600 -> 1.1f
        else -> 1f
    }

    val colorSchemeMode = themeMode.toColorSchemeMode(isSystemInDarkTheme())
    val colorScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && useMaterialYou) {
        val currentContext = LocalContext.current
        when (colorSchemeMode) {
            ColorSchemeMode.LIGHT -> dynamicLightColorScheme(currentContext)
            ColorSchemeMode.DARK -> dynamicDarkColorScheme(currentContext)
            ColorSchemeMode.BLACK -> ThemeColorSchemes.toBlackColorScheme(
                dynamicDarkColorScheme(currentContext)
            )
        }
    } else {
        val primaryColor = ThemeColors.resolvePrimaryColor(primaryColorName)
        when (colorSchemeMode) {
            ColorSchemeMode.LIGHT -> ThemeColorSchemes.createLightColorScheme(primaryColor)
            ColorSchemeMode.DARK -> ThemeColorSchemes.createDarkColorScheme(primaryColor)
            ColorSchemeMode.BLACK -> ThemeColorSchemes.createBlackColorScheme(primaryColor)
        }
    }

    // BigCar: the default artwork (songs without a cover) is drawn in the accent color.
    val accentArgb = colorScheme.primary.toArgb()
    SideEffect { com.junior0310.caramp.ui.helpers.Assets.accent.intValue = accentArgb }

    val view = LocalView.current
    if (!view.isInEditMode) {
        val activity = view.context as Activity
        SideEffect {
            WindowCompat.getInsetsController(activity.window, view)
                .isAppearanceLightStatusBars = colorSchemeMode == ColorSchemeMode.LIGHT
        }
    }

    val textDirection = when (context.core.t.LocaleDirection) {
        "ltr" -> TextDirection.Ltr
        "rtl" -> TextDirection.Rtl
        else -> TextDirection.Unspecified
    }
    val typography = CoreTypography.toTypography(
        CoreTypography.resolveFont(fontName),
        textDirection,
    )

    val densityMul = contentScale * autoScale
    val fontMul = fontScale * autoScale
    MaterialTheme(
        colorScheme = colorScheme,
        typography = typography,
        content = {
            CompositionLocalProvider(
                // Carries the multipliers into popups/dialogs so ProvideScaledDensity can re-apply them.
                LocalUiScale provides UiScale(densityMul, fontMul),
                LocalDensity provides Density(
                    LocalDensity.current.density * densityMul,
                    LocalDensity.current.fontScale * fontMul,
                ),
            ) {
                content()
            }
        }
    )
}

fun ThemeMode.toColorSchemeMode(core: Core): ColorSchemeMode {
    val isSystemInDarkTheme = core.applicationContext.resources.configuration.uiMode.let {
        (it and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
    }
    return toColorSchemeMode(isSystemInDarkTheme)
}

fun ThemeMode.toColorSchemeMode(isSystemInDarkTheme: Boolean) = when (this) {
    ThemeMode.SYSTEM -> if (isSystemInDarkTheme) ColorSchemeMode.DARK else ColorSchemeMode.LIGHT
    ThemeMode.SYSTEM_BLACK -> if (isSystemInDarkTheme) ColorSchemeMode.BLACK else ColorSchemeMode.LIGHT
    ThemeMode.LIGHT -> ColorSchemeMode.LIGHT
    ThemeMode.DARK -> ColorSchemeMode.DARK
    ThemeMode.BLACK -> ColorSchemeMode.BLACK
}

fun ColorSchemeMode.isLight() = this == ColorSchemeMode.LIGHT
