package com.junior0310.caramp.ui.components

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.DropdownMenu
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.junior0310.caramp.ui.theme.ProvideScaledDensity

/**
 * BigCar: a drop-in replacement for [DropdownMenu] whose content honors the app's content/font
 * scaling. A plain DropdownMenu renders in its own popup window, which resets LocalDensity to the
 * raw system density — so without this the menus ignore the size sliders.
 */
@Composable
fun ScaledDropdownMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        modifier = modifier,
    ) {
        val scope = this
        ProvideScaledDensity {
            with(scope) { content() }
        }
    }
}
