package com.junior0310.caramp.ui.view.settings

import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.keyboard.KeyboardPrefs
import com.junior0310.caramp.services.keyboard.KeyboardSystem
import com.junior0310.caramp.ui.components.IconButtonPlaceholder
import com.junior0310.caramp.ui.components.TopAppBarMinimalTitle
import com.junior0310.caramp.ui.components.settings.SettingsSideHeading
import com.junior0310.caramp.ui.components.settings.SettingsSimpleTile
import com.junior0310.caramp.ui.components.settings.SettingsSwitchTile
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons
import com.junior0310.caramp.ui.keyboard.CarKeyboard
import com.junior0310.caramp.ui.keyboard.EnterKind
import com.junior0310.caramp.ui.keyboard.KeyboardActions
import com.junior0310.caramp.ui.keyboard.KeyboardState
import com.junior0310.caramp.ui.keyboard.KeyboardStyle
import com.junior0310.caramp.ui.keyboard.ShiftState
import com.junior0310.caramp.ui.theme.ThemeColors
import kotlinx.coroutines.delay
import kotlinx.serialization.Serializable
import kotlin.math.roundToInt

// BigCar: Settings -> Keyboard. Turns on / switches to the CarAmp keyboard (IME), sets key height and
// letter size, and shows the same keyboard pinned at the bottom as a live preview to type into.

@Serializable
object KeyboardSettingsViewRoute

// How often the status line re-checks Android (the keyboard picker is a dialog, so the page is not
// resumed after using it).
private const val STATUS_POLL_MS = 1000L
private const val PREVIEW_MAX_CHARS = 40

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KeyboardSettingsView(context: ViewContext) {
    val settings = context.core.settings
    val t = context.core.t
    val scrollState = rememberScrollState()
    val keyHeight by settings.keyboardKeyHeight.flow.collectAsState()
    val textSize by settings.keyboardTextSize.flow.collectAsState()
    val vibrate by settings.keyboardVibrate.flow.collectAsState()
    val primaryColorName by settings.primaryColor.flow.collectAsState()

    val androidContext = LocalContext.current
    var status by remember { mutableStateOf(KeyboardSystem.status(androidContext)) }
    LaunchedEffect(Unit) {
        while (true) {
            status = KeyboardSystem.status(androidContext)
            delay(STATUS_POLL_MS)
        }
    }

    val previewState = remember {
        KeyboardState().apply {
            shift = ShiftState.Once
            enterKind = EnterKind.Done
        }
    }
    var previewText by remember { mutableStateOf("") }
    val previewActions = remember {
        object : KeyboardActions {
            fun autoCaps() {
                if (previewState.shift == ShiftState.Locked) return
                val start = previewText.isEmpty() || previewText.trimEnd().endsWith('.') &&
                    previewText.endsWith(' ')
                previewState.shift = if (start) ShiftState.Once else ShiftState.Off
            }

            override fun commit(text: String) {
                previewText = (previewText + text).takeLast(PREVIEW_MAX_CHARS)
                autoCaps()
            }

            override fun backspace() {
                previewText = previewText.dropLast(1)
                autoCaps()
            }

            override fun enter() {
                previewText = ""
                autoCaps()
            }

            override fun switchKeyboard() = KeyboardSystem.showPicker(androidContext)
        }
    }
    val previewStyle = KeyboardStyle(
        keyHeight = keyHeight.dp,
        textSize = textSize.dp,
        vibrate = vibrate,
        accent = ThemeColors.resolvePrimaryColor(primaryColorName),
    )

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    TopAppBarMinimalTitle {
                        Text("${t.Settings} - ${t.Keyboard}")
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent
                ),
                navigationIcon = {
                    IconButton(onClick = { context.navController.popBackStack() }) {
                        Icon(FaIcons.ArrowBack, null)
                    }
                },
                actions = {
                    IconButtonPlaceholder()
                },
            )
        },
        content = { contentPadding ->
            // BigCar: the preview keyboard is pinned to the bottom and grows upward (like the real
            // one); it is capped at half the screen, so the settings above always keep the other
            // half and scroll there.
            Column(
                modifier = Modifier
                    .padding(contentPadding)
                    .fillMaxSize()
            ) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(scrollState)
                ) {
                    SettingsSideHeading(t.Keyboard)
                    SettingsSimpleTile(
                        icon = { Icon(FaIcons.Keyboard, null) },
                        title = { Text(t.KeyboardEnable) },
                        subtitle = {
                            Text(
                                when (status) {
                                    KeyboardSystem.Status.Off -> t.KeyboardStatusOff
                                    KeyboardSystem.Status.Enabled -> t.KeyboardStatusEnabled
                                    KeyboardSystem.Status.Default -> t.KeyboardStatusDefault
                                }
                            )
                        },
                        onClick = {
                            context.activity.startActivity(
                                Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        },
                    )
                    HorizontalDivider()
                    SettingsSimpleTile(
                        icon = { Icon(FaIcons.SwapHoriz, null) },
                        title = { Text(t.KeyboardChoose) },
                        subtitle = { Text(t.KeyboardChooseHint) },
                        onClick = { KeyboardSystem.showPicker(androidContext) },
                    )
                    HorizontalDivider()
                    SettingsSwitchTile(
                        icon = { Icon(FaIcons.Vibrate, null) },
                        title = { Text(t.KeyboardVibrate) },
                        value = vibrate,
                        onChange = { settings.keyboardVibrate.setValue(it) },
                    )
                    HorizontalDivider()
                    KeyboardSizeSlider(
                        icon = FaIcons.KeyHeight,
                        title = t.KeyboardKeyHeight,
                        value = keyHeight,
                        range = KeyboardPrefs.KEY_HEIGHT_RANGE,
                        onChange = { settings.keyboardKeyHeight.setValue(it) },
                    )
                    HorizontalDivider()
                    KeyboardSizeSlider(
                        icon = FaIcons.FormatSize,
                        title = t.KeyboardTextSize,
                        value = textSize,
                        range = KeyboardPrefs.TEXT_SIZE_RANGE,
                        onChange = { settings.keyboardTextSize.setValue(it) },
                    )
                }
                HorizontalDivider()
                Text(
                    if (previewText.isEmpty()) t.KeyboardPreview else "$previewText▏",
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    style = MaterialTheme.typography.titleLarge,
                    color = if (previewText.isEmpty()) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Clip,
                )
                // The app scales its UI (content scale x car auto-scale); the system keyboard does
                // not, so the preview uses the raw screen density to look exactly like it.
                val metrics = androidContext.resources
                CompositionLocalProvider(
                    LocalDensity provides Density(
                        metrics.displayMetrics.density,
                        metrics.configuration.fontScale,
                    )
                ) {
                    Box(Modifier.fillMaxWidth()) {
                        CarKeyboard(previewState, previewStyle, previewActions)
                    }
                }
            }
        }
    )
}

@Composable
private fun KeyboardSizeSlider(
    icon: ImageVector,
    title: String,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit,
) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(24.dp))
            Spacer(Modifier.width(16.dp))
            Text(
                title,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.bodyLarge,
            )
            Text("$value dp", style = MaterialTheme.typography.bodyMedium)
        }
        Slider(
            value = value.toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
        )
    }
}
