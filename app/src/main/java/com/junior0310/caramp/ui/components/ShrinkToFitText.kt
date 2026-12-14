package com.junior0310.caramp.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.isSpecified
import kotlin.math.roundToInt

// BigCar: font steps between full size and [minScale]; 0.05 = 5% of the base size per step.
private const val SHRINK_STEP = 0.05f

/**
 * BigCar: text that keeps [style]'s size when it fits in [maxLines], and otherwise shrinks in
 * small steps until it fits, never below [minScale] of that size. If it still doesn't fit at the
 * minimum it is cut with an ellipsis. Used for long (YouTube) titles in Now Playing.
 * Compose 1.7 has no built-in auto-size, so each candidate size is measured with a TextMeasurer.
 */
@Composable
fun ShrinkToFitText(
    text: String,
    style: TextStyle,
    maxLines: Int,
    modifier: Modifier = Modifier,
    minScale: Float = 0.7f,
) {
    BoxWithConstraints(modifier = modifier) {
        val measurer = rememberTextMeasurer()
        val maxWidth = constraints.maxWidth
        val fitted = remember(text, style, maxLines, minScale, maxWidth) {
            if (maxWidth == Constraints.Infinity) return@remember style
            val steps = ((1f - minScale) / SHRINK_STEP).roundToInt().coerceAtLeast(0)
            var candidate = style
            for (i in 0..steps) {
                candidate = style.scaledBy((1f - i * SHRINK_STEP).coerceAtLeast(minScale))
                val layout = measurer.measure(
                    text = text,
                    style = candidate,
                    maxLines = maxLines,
                    overflow = TextOverflow.Clip,
                    constraints = Constraints(maxWidth = maxWidth),
                )
                if (!layout.hasVisualOverflow) break
            }
            candidate
        }
        Text(
            text,
            style = fitted,
            maxLines = maxLines,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** BigCar: [TextStyle] with font size and line height times [scale] (unspecified ones kept). */
fun TextStyle.scaledBy(scale: Float): TextStyle {
    if (scale == 1f) return this
    return copy(
        fontSize = if (fontSize.isSpecified) fontSize * scale else fontSize,
        lineHeight = if (lineHeight.isSpecified) lineHeight * scale else lineHeight,
    )
}
