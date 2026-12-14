package com.junior0310.caramp.ui.components

import androidx.compose.foundation.basicMarquee
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow

/**
 * BigCar: one line of text that scrolls sideways (marquee) only when it is wider than its slot;
 * short text stays still. Used for song title / artist in the lists, so each line scrolls on its
 * own instead of wrapping to two lines or being cut with "...".
 */
@Composable
fun MarqueeText(
    text: String,
    style: TextStyle,
    modifier: Modifier = Modifier,
) {
    Text(
        text,
        style = style,
        maxLines = 1,
        softWrap = false,
        overflow = TextOverflow.Clip,
        modifier = modifier.basicMarquee(
            iterations = Int.MAX_VALUE,
            initialDelayMillis = MARQUEE_DELAY_MS,
            repeatDelayMillis = MARQUEE_DELAY_MS,
        ),
    )
}

private const val MARQUEE_DELAY_MS = 1500
