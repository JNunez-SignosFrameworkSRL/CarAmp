package com.junior0310.caramp.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.junior0310.caramp.ui.theme.LocalUiScale
import com.junior0310.caramp.ui.theme.ProvideScaledDensity

@Suppress("ConstPropertyName")
object ScaffoldDialogDefaults {
    const val PreferredMaxHeight = 0.8f
}

// BigCar: share of the screen width a wide dialog takes.
private const val WIDE_FRACTION = 0.9f

@Composable
fun ScaffoldDialog(
    title: @Composable () -> Unit,
    titleLeading: (@Composable () -> Unit)? = null,
    titleTrailing: (@Composable () -> Unit)? = null,
    topBar: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
    actions: (@Composable RowScope.() -> Unit)? = null,
    contentHeight: Float? = null,
    removeActionsVerticalPadding: Boolean = false,
    // BigCar: use almost the whole screen width. The platform caps a dialog's width (~560 dp), so on
    // the wide car / TV screens long text sat in a narrow centered column with big empty margins.
    wide: Boolean = false,
    onDismissRequest: () -> Unit,
) {
    val configuration = LocalConfiguration.current
    val uiScale = LocalUiScale.current.density

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = !wide),
    ) {
      ProvideScaledDensity {
        Surface(
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.run {
                if (wide) fillMaxWidth(WIDE_FRACTION) else this
            }.run {
                // BigCar: screenHeightDp is in unscaled dp, but inside ProvideScaledDensity a dp is
                // bigger (UI scale x1.2 on the car, times the user's size setting), so 90% of the
                // screen measured in scaled dp was taller than the screen: long dialogs (update notes)
                // pushed their buttons off-screen. Divide by the scale, and heightIn (not required)
                // so the window's own limit also applies; the content then scrolls.
                val maxHeight = (configuration.screenHeightDp * 0.9f / uiScale).dp
                when {
                    contentHeight != null -> height(maxHeight.times(contentHeight))
                    else -> heightIn(max = maxHeight)
                }
            },
        ) {
            Column {
                Spacer(modifier = Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    titleLeading?.invoke()
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .padding(20.dp, 0.dp)
                            .weight(1f)
                    ) {
                        ProvideTextStyle(
                            value = MaterialTheme.typography.bodyLarge.copy(
                                textAlign = TextAlign.Center,
                                fontWeight = FontWeight.Bold
                            )
                        ) {
                            title()
                        }
                    }
                    titleTrailing?.invoke()
                }
                Spacer(modifier = Modifier.height(12.dp))
                HorizontalDivider()
                topBar?.invoke()
                Box(
                    modifier = Modifier.run {
                        contentHeight?.let { weight(it) } ?: weight(1f, fill = false)
                    }
                ) {
                    content()
                }
                actions?.let {
                    if (!removeActionsVerticalPadding) {
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                    Row(
                        horizontalArrangement = Arrangement.End,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp, 0.dp),
                    ) {
                        actions()
                    }
                    if (!removeActionsVerticalPadding) {
                        Spacer(modifier = Modifier.height(8.dp))
                    }
                }
            }
        }
      }
    }
}
