package com.junior0310.caramp.ui.helpers

import android.content.ContentResolver
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.net.Uri
import androidx.compose.runtime.mutableIntStateOf
import androidx.core.graphics.ColorUtils
import coil.request.ImageRequest
import com.junior0310.caramp.R
import com.junior0310.caramp.Core
import com.junior0310.caramp.ui.theme.isLight
import com.junior0310.caramp.ui.theme.toColorSchemeMode

object Assets {
    // BigCar: default artwork = the CarAmp icon look (gradient + centered white bars), shown
    // whenever a song/folder has no cover. Same for light/dark. The resource keeps the original
    // orange; what is actually shown is [placeholderBitmap], drawn in the current accent color.
    val placeholderDarkId = R.drawable.artwork_placeholder
    val placeholderLightId = R.drawable.artwork_placeholder

    /**
     * BigCar: the app's accent color (ARGB), kept in step with the theme by CoreTheme. A snapshot
     * state, so images whose request is built during composition redraw when the accent changes.
     */
    val accent = mutableIntStateOf(DEFAULT_ACCENT)

    private var cachedAccent = 0
    private var cachedBitmap: Bitmap? = null

    private fun getPlaceholderId(isLight: Boolean = false) = when {
        isLight -> placeholderLightId
        else -> placeholderDarkId
    }

    fun getPlaceholderId(core: Core) = getPlaceholderId(
        isLight = core.settings.themeMode.value.toColorSchemeMode(core)
            .isLight(),
    )

    fun getPlaceholderUri(core: Core) = buildUriOfResource(
        core.applicationContext.resources,
        getPlaceholderId(core),
    )

    fun createPlaceholderImageRequest(core: Core) =
        ImageRequest.Builder(core.applicationContext)
            .data(placeholderBitmap())

    /** True for the placeholder resource id (as passed as an image request fallback). */
    fun isPlaceholderId(resId: Int?) = resId == placeholderDarkId || resId == placeholderLightId

    /** True for the placeholder's android.resource uri (what songs without a cover resolve to). */
    fun isPlaceholderUri(image: Any?): Boolean {
        val uri = image as? Uri ?: return false
        return uri.scheme == ContentResolver.SCHEME_ANDROID_RESOURCE &&
            uri.lastPathSegment == PLACEHOLDER_NAME
    }

    /**
     * BigCar: the default artwork drawn in the current accent: a top-to-bottom gradient (lighter
     * accent, accent, darker accent) with the icon's 9 white rounded bars. Cached until the accent
     * changes, so every list shares one bitmap.
     */
    @Synchronized
    fun placeholderBitmap(): Bitmap {
        val color = accent.intValue
        cachedBitmap?.takeIf { cachedAccent == color }?.let { return it }
        val size = PLACEHOLDER_SIZE
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val k = size / 108f
        val background = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, 0f, size.toFloat(),
                intArrayOf(
                    ColorUtils.blendARGB(color, android.graphics.Color.WHITE, 0.35f),
                    color,
                    ColorUtils.blendARGB(color, android.graphics.Color.BLACK, 0.55f),
                ),
                floatArrayOf(0f, 0.5f, 1f),
                Shader.TileMode.CLAMP,
            )
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), background)
        val bar = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = android.graphics.Color.WHITE
            strokeWidth = 8f * k
            strokeCap = Paint.Cap.ROUND
            style = Paint.Style.STROKE
        }
        // Same bars as res/drawable/artwork_placeholder.xml (108x108 viewport).
        BARS.forEach { (x, top, bottom) -> canvas.drawLine(x * k, top * k, x * k, bottom * k, bar) }
        cachedAccent = color
        cachedBitmap = bitmap
        return bitmap
    }

    private fun buildUriOfResource(resources: Resources, resourceId: Int): Uri {
        return Uri.Builder()
            .scheme(ContentResolver.SCHEME_ANDROID_RESOURCE)
            .authority(resources.getResourcePackageName(resourceId))
            .appendPath(resources.getResourceTypeName(resourceId))
            .appendPath(resources.getResourceEntryName(resourceId))
            .build()
    }

    // The original placeholder orange, used until the theme reports the real accent.
    private const val DEFAULT_ACCENT = 0xFFFF5A00.toInt()
    private const val PLACEHOLDER_NAME = "artwork_placeholder"
    private const val PLACEHOLDER_SIZE = 512
    private val BARS = listOf(
        Triple(14f, 46f, 62f),
        Triple(24f, 41f, 67f),
        Triple(34f, 34f, 74f),
        Triple(44f, 26f, 82f),
        Triple(54f, 18f, 90f),
        Triple(64f, 26f, 82f),
        Triple(74f, 34f, 74f),
        Triple(84f, 41f, 67f),
        Triple(94f, 46f, 62f),
    )
}
