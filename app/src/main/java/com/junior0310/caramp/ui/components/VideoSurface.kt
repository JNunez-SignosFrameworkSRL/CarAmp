package com.junior0310.caramp.ui.components

import android.graphics.SurfaceTexture
import android.view.View
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.viewinterop.AndroidView
import com.junior0310.caramp.services.groove.Song
import com.junior0310.caramp.services.youtube.YouTube
import com.junior0310.caramp.ui.helpers.ViewContext

private val VIDEO_EXTENSIONS = setOf(
    "mp4", "mkv", "webm", "avi", "mov", "3gp", "m4v", "ts", "m2ts", "flv", "wmv", "mpg", "mpeg",
)

/** BigCar: true when this "song" is actually a video file (music video etc.) or a YouTube video. */
val Song.isVideo: Boolean
    get() = YouTube.isYouTube(this) ||
        path.substringAfterLast('.', "").lowercase() in VIDEO_EXTENSIONS

/**
 * BigCar: a TextureView that feeds its surface to the player so video files render their picture,
 * fitted (letterboxed) to the real video aspect ratio so proportions are preserved. With [fill] the
 * video covers the whole box instead and the overflow is cropped (fullscreen "Fill").
 */
@Composable
fun VideoSurface(
    context: ViewContext,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
    // BigCar: a SurfaceView instead of the TextureView. Frames go straight to the display hardware
    // instead of through the GPU like a texture: smooth video on a weak TV box. It can't be clipped
    // or rounded, so only the fullscreen video uses it (on a TV).
    direct: Boolean = false,
    // BigCar: drawn over the video picture itself (not the letterbox), e.g. the expand button.
    overlay: @Composable BoxScope.() -> Unit = {},
) {
    val videoSize by context.core.radio.videoSize.collectAsState()
    val vw = videoSize.first
    val vh = videoSize.second

    BoxWithConstraints(modifier = modifier.clipToBounds(), contentAlignment = Alignment.Center) {
        val boxAspect = maxWidth.value / maxHeight.value
        val videoAspect = if (vw > 0 && vh > 0) vw.toFloat() / vh else boxAspect
        // Fit inside the box while keeping the video's aspect ratio (letterbox / pillarbox).
        // Fill: the other way round, and "required" so it may overflow the box (clipped above).
        val fitModifier = if ((videoAspect > boxAspect) != fill) {
            Modifier
                .requiredWidth(maxWidth)
                .requiredHeight(maxWidth / videoAspect)
        } else {
            Modifier
                .requiredHeight(maxHeight)
                .requiredWidth(maxHeight * videoAspect)
        }

        Box(modifier = fitModifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                if (direct) return@AndroidView directSurfaceView(ctx, context)
                TextureView(ctx).apply {
                    surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                        private var surface: Surface? = null

                        override fun onSurfaceTextureAvailable(
                            texture: SurfaceTexture, width: Int, height: Int,
                        ) {
                            surface = Surface(texture)
                            context.core.radio.setVideoSurface(surface)
                        }

                        override fun onSurfaceTextureSizeChanged(
                            texture: SurfaceTexture, width: Int, height: Int,
                        ) = Unit

                        override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                            context.core.radio.clearVideoSurface(surface)
                            surface = null
                            return true
                        }

                        override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                    }
                }
            },
        )
        overlay()
        }
    }
}

// BigCar: the [VideoSurface] `direct` path: the player draws into the SurfaceView's own surface.
private fun directSurfaceView(ctx: android.content.Context, context: ViewContext): View =
    SurfaceView(ctx).apply {
        holder.addCallback(object : SurfaceHolder.Callback {
            override fun surfaceCreated(holder: SurfaceHolder) {
                context.core.radio.setVideoSurface(holder.surface)
            }

            override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit

            override fun surfaceDestroyed(holder: SurfaceHolder) {
                context.core.radio.clearVideoSurface(holder.surface)
            }
        })
    }
