package com.junior0310.caramp.ui.view.settings

import com.junior0310.caramp.ui.icons.FaIcons

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.i18n.CommonTranslation
import com.junior0310.caramp.ui.components.IconButtonPlaceholder
import com.junior0310.caramp.ui.components.IconStyleDialog
import com.junior0310.caramp.ui.components.ScaffoldDialog
import com.junior0310.caramp.ui.components.TopAppBarMinimalTitle
import com.junior0310.caramp.ui.components.settings.ConsiderContributingTile
import com.junior0310.caramp.ui.components.settings.SettingsFloatInputTile
import com.junior0310.caramp.ui.components.settings.SettingsOptionTile
import com.junior0310.caramp.ui.components.settings.SettingsSimpleTile
import com.junior0310.caramp.ui.components.settings.SettingsSideHeading
import com.junior0310.caramp.ui.components.settings.SettingsSwitchTile
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.theme.PrimaryThemeColor
import com.junior0310.caramp.ui.theme.CoreTypography
import com.junior0310.caramp.ui.theme.ThemeColors
import com.junior0310.caramp.ui.theme.ThemeMode
import kotlinx.serialization.Serializable

private val scalingPresets = listOf(
    0.25f, 0.5f, 0.75f, 0.9f, 1f,
    1.1f, 1.25f, 1.5f, 1.75f, 2f,
    2.25f, 2.5f, 2.75f, 3f,
)

@Serializable
object AppearanceSettingsViewRoute

// BigCar: one labeled slider for a UI scale factor, snapped to 0.5..3.0 in 0.25 steps, live preview.
@Composable
private fun UiSizeSlider(
    label: String,
    value: Float,
    // BigCar: 0.5..3 in 0.25 steps by default; thumbnails use a narrower range.
    range: ClosedFloatingPointRange<Float> = 0.5f..3f,
    steps: Int = 9,
    onChange: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        Text("$label   ×${"%.2f".format(value.coerceIn(range))}")
        Slider(
            value = value.coerceIn(range),
            onValueChange = onChange,
            valueRange = range,
            steps = steps,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppearanceSettingsView(context: ViewContext) {
    val scrollState = rememberScrollState()
    val language by context.core.settings.language.flow.collectAsState()
    val fontFamily by context.core.settings.fontFamily.flow.collectAsState()
    val themeMode by context.core.settings.themeMode.flow.collectAsState()
    val useMaterialYou by context.core.settings.useMaterialYou.flow.collectAsState()
    val primaryColor by context.core.settings.primaryColor.flow.collectAsState()
    val fontScale by context.core.settings.fontScale.flow.collectAsState()
    val contentScale by context.core.settings.contentScale.flow.collectAsState()
    val controlsScale by context.core.settings.controlsScale.flow.collectAsState()
    val titleScale by context.core.settings.nowPlayingTitleScale.flow.collectAsState()
    val thumbnailScale by context.core.settings.listThumbnailScale.flow.collectAsState()
    val iconStyle by context.core.settings.iconStyle.flow.collectAsState()
    var showSizesDialog by remember { mutableStateOf(false) }
    var showIconStyleDialog by remember { mutableStateOf(false) }

    if (showIconStyleDialog) {
        IconStyleDialog(context, onDismissRequest = { showIconStyleDialog = false })
    }

    if (showSizesDialog) {
        ScaffoldDialog(
            title = { Text(context.core.t.TextAndUiSizes) },
            content = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    UiSizeSlider(context.core.t.SizeFont, fontScale) {
                        context.core.settings.fontScale.setValue(it)
                    }
                    UiSizeSlider(context.core.t.SizeContent, contentScale) {
                        context.core.settings.contentScale.setValue(it)
                    }
                    UiSizeSlider(context.core.t.SizeButtons, controlsScale) {
                        context.core.settings.controlsScale.setValue(it)
                    }
                    // BigCar: Now Playing title base size (long titles also shrink to fit).
                    UiSizeSlider(context.core.t.SizeNowPlayingTitle, titleScale) {
                        context.core.settings.nowPlayingTitleScale.setValue(it)
                    }
                    // BigCar: thumbnails of the song lists (library, radio, YouTube), 0.5–1.5.
                    UiSizeSlider(context.core.t.SizeThumbnails, thumbnailScale, 0.5f..1.5f, 3) {
                        context.core.settings.listThumbnailScale.setValue(it)
                    }
                }
            },
            actions = {
                TextButton(
                    onClick = {
                        context.core.settings.fontScale.setValue(1f)
                        context.core.settings.contentScale.setValue(1f)
                        context.core.settings.controlsScale.setValue(1f)
                        context.core.settings.nowPlayingTitleScale.setValue(1f)
                        context.core.settings.listThumbnailScale.setValue(1f)
                    },
                ) { Text(context.core.t.Reset) }
                TextButton(onClick = { showSizesDialog = false }) {
                    Text(context.core.t.Done)
                }
            },
            onDismissRequest = { showSizesDialog = false },
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    TopAppBarMinimalTitle {
                        Text("${context.core.t.Settings} - ${context.core.t.Appearance}")
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent
                ),
                navigationIcon = {
                    IconButton(
                        onClick = {
                            context.navController.popBackStack()
                        }
                    ) {
                        Icon(FaIcons.ArrowBack, null)
                    }
                },
                actions = {
                    IconButtonPlaceholder()
                },
            )
        },
        content = { contentPadding ->
            Box(
                modifier = Modifier
                    .padding(contentPadding)
                    .fillMaxSize()
            ) {
                Column(modifier = Modifier.verticalScroll(scrollState)) {
                    ConsiderContributingTile(context)
                    SettingsSideHeading(context.core.t.Appearance)
                    // BigCar: FontAwesome icon style family for all in-app icons, with live preview.
                    SettingsSimpleTile(
                        icon = {
                            Icon(FaIcons.Icons, null)
                        },
                        title = {
                            Text(context.core.t.IconStyle)
                        },
                        subtitle = {
                            Text(iconStyle.label)
                        },
                        onClick = { showIconStyleDialog = true },
                    )
                    HorizontalDivider()
                    SettingsOptionTile(
                        icon = {
                            Icon(FaIcons.Language, null)
                        },
                        title = {
                            Text(context.core.t.Language_)
                        },
                        value = language ?: "",
                        values = run {
                            val defaultLocaleNativeName =
                                context.core.translator.getDefaultLocaleNativeName()
                            mapOf(
                                "" to "${context.core.t.System} (${defaultLocaleNativeName})"
                            ) + context.core.translator.translations.localeNativeNames
                        },
                        captions = run {
                            val defaultLocaleDisplayName =
                                context.core.translator.getDefaultLocaleDisplayName()
                            mapOf(
                                "" to "${CommonTranslation.System} (${defaultLocaleDisplayName})"
                            ) + context.core.translator.translations.localeDisplayNames
                        },
                        onChange = { value ->
                            context.core.settings.language.setValue(value.takeUnless { it == "" })
                        }
                    )
                    HorizontalDivider()
                    SettingsOptionTile(
                        icon = {
                            Icon(FaIcons.TextFormat, null)
                        },
                        title = {
                            Text(context.core.t.Font)
                        },
                        value = CoreTypography.resolveFont(fontFamily).fontName,
                        values = CoreTypography.all.keys.associateWith { it },
                        onChange = { value ->
                            context.core.settings.fontFamily.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    // BigCar: Font/Content/Buttons sizes combined into one entry → a modal with 3 sliders.
                    SettingsSimpleTile(
                        icon = {
                            Icon(FaIcons.FormatSize, null)
                        },
                        title = {
                            Text(context.core.t.TextAndUiSizes)
                        },
                        subtitle = {
                            Text(
                                "Font ×${"%.2f".format(fontScale)}  ·  " +
                                        "Content ×${"%.2f".format(contentScale)}  ·  " +
                                        "Buttons ×${"%.2f".format(controlsScale)}"
                            )
                        },
                        onClick = { showSizesDialog = true },
                    )
                    HorizontalDivider()
                    SettingsOptionTile(
                        icon = {
                            Icon(FaIcons.Palette, null)
                        },
                        title = {
                            Text(context.core.t.Theme)
                        },
                        value = themeMode,
                        values = mapOf(
                            ThemeMode.SYSTEM to context.core.t.SystemLightDark,
                            ThemeMode.SYSTEM_BLACK to context.core.t.SystemLightBlack,
                            ThemeMode.LIGHT to context.core.t.Light,
                            ThemeMode.DARK to context.core.t.Dark,
                            ThemeMode.BLACK to context.core.t.Black,
                        ),
                        onChange = { value ->
                            context.core.settings.themeMode.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    SettingsSwitchTile(
                        icon = {
                            Icon(FaIcons.Face, null)
                        },
                        title = {
                            Text(context.core.t.MaterialYou)
                        },
                        value = useMaterialYou,
                        onChange = { value ->
                            context.core.settings.useMaterialYou.setValue(value)
                        }
                    )
                    HorizontalDivider()
                    SettingsOptionTile(
                        icon = {
                            Icon(FaIcons.Colorize, null)
                        },
                        title = {
                            Text(context.core.t.PrimaryColor)
                        },
                        value = ThemeColors.resolvePrimaryColorKey(primaryColor),
                        values = PrimaryThemeColor.entries.associateWith { it.label(context) },
                        enabled = !useMaterialYou,
                        onChange = { value ->
                            context.core.settings.primaryColor.setValue(value.name)
                        }
                    )
                }
            }
        }
    )
}

fun PrimaryThemeColor.label(context: ViewContext) = when (this) {
    PrimaryThemeColor.Red -> context.core.t.Red
    PrimaryThemeColor.Orange -> context.core.t.Orange
    PrimaryThemeColor.Amber -> context.core.t.Amber
    PrimaryThemeColor.Yellow -> context.core.t.Yellow
    PrimaryThemeColor.Lime -> context.core.t.Lime
    PrimaryThemeColor.Green -> context.core.t.Green
    PrimaryThemeColor.Emerald -> context.core.t.Emerald
    PrimaryThemeColor.Teal -> context.core.t.Teal
    PrimaryThemeColor.Cyan -> context.core.t.Cyan
    PrimaryThemeColor.Sky -> context.core.t.Sky
    PrimaryThemeColor.Blue -> context.core.t.Blue
    PrimaryThemeColor.Indigo -> context.core.t.Indigo
    PrimaryThemeColor.Violet -> context.core.t.Violet
    PrimaryThemeColor.Purple -> context.core.t.Purple
    PrimaryThemeColor.Fuchsia -> context.core.t.Fuchsia
    PrimaryThemeColor.Pink -> context.core.t.Pink
    PrimaryThemeColor.Rose -> context.core.t.Rose
}
