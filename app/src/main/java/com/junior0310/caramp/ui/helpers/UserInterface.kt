package com.junior0310.caramp.ui.helpers

import android.content.Context
import android.content.res.Configuration
import androidx.compose.foundation.layout.BoxWithConstraintsScope
import androidx.compose.ui.unit.Dp
import coil.request.ImageRequest

enum class ScreenOrientation {
    PORTRAIT,
    LANDSCAPE;

    val isPortrait: Boolean get() = this == PORTRAIT
    val isLandscape: Boolean get() = this == LANDSCAPE

    companion object {
        fun fromConfiguration(configuration: Configuration) = when (configuration.orientation) {
            Configuration.ORIENTATION_LANDSCAPE -> LANDSCAPE
            else -> PORTRAIT
        }

        fun fromConstraints(constraints: BoxWithConstraintsScope) =
            fromDimension(constraints.maxHeight, constraints.maxWidth)

        fun fromDimension(height: Dp, width: Dp) = when {
            width.value > height.value -> LANDSCAPE
            else -> PORTRAIT
        }
    }
}

fun createHandyImageRequest(context: Context, image: Any, fallback: Int) =
    createHandyImageRequest(context, image, fallbackResId = fallback)

private fun createHandyImageRequest(
    context: Context,
    image: Any,
    fallbackResId: Int? = null,
) = ImageRequest.Builder(context).apply {
    // BigCar: the default artwork follows the accent color, so it is drawn at runtime
    // (Assets.placeholderBitmap) instead of loading the fixed-orange resource.
    data(if (Assets.isPlaceholderUri(image)) Assets.placeholderBitmap() else image)
    fallbackResId?.let {
        if (Assets.isPlaceholderId(it)) {
            val drawable = android.graphics.drawable.BitmapDrawable(
                context.resources,
                Assets.placeholderBitmap(),
            )
            placeholder(drawable)
            fallback(drawable)
            error(drawable)
        } else {
            placeholder(it)
            fallback(it)
            error(it)
        }
    }
    crossfade(true)
}
