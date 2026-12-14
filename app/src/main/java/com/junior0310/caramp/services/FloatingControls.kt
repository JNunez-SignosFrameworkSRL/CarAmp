package com.junior0310.caramp.services

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.ImageButton
import android.widget.LinearLayout
import com.junior0310.caramp.Core
import com.junior0310.caramp.R
import com.junior0310.caramp.services.radio.Radio
import com.junior0310.caramp.utils.Logger
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * BigCar: floating play controls drawn over other apps (Waze) while music plays and CarAmp is fully
 * hidden. Shown when the activity stops, removed when it starts again; in a split screen CarAmp
 * stays visible, so the bubble doesn't appear there. Plain Views in a TYPE_APPLICATION_OVERLAY
 * window (no Compose: it lives outside the activity). Needs the "display over other apps"
 * permission ([Settings.canDrawOverlays]), asked for when the setting is turned on.
 *
 * Buttons: open CarAmp, previous, play/pause, next, close (hides it until CarAmp is shown again).
 * Drag it from anywhere to move it; the position is remembered.
 */
class FloatingControls(private val core: Core) {
    private val main = Handler(Looper.getMainLooper())
    private var root: DragLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private var playButton: ImageButton? = null
    private var unsubscribe: (() -> Unit)? = null
    private var dismissed = false

    private val app: Context get() = core.applicationContext
    private val windowManager get() = app.getSystemService(WindowManager::class.java)

    fun canDrawOverlays() = Settings.canDrawOverlays(app)

    fun permissionIntent() = Intent(
        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        android.net.Uri.parse("package:${app.packageName}"),
    )

    /** The activity went to the background (onStop). */
    fun onAppHidden() {
        if (dismissed || root != null) return
        if (!core.settings.floatingControls.value) return
        if (!core.radio.isPlaying || !canDrawOverlays()) return
        try {
            show()
        } catch (err: Exception) {
            Logger.error(TAG, "could not show the floating controls", err)
            hide()
        }
    }

    /** The activity is visible again (onStart). */
    fun onAppVisible() {
        dismissed = false
        hide()
    }

    private fun show() {
        val scale = uiScale()
        fun px(dp: Float) = (dp * app.resources.displayMetrics.density * scale).roundToInt()

        val layout = DragLayout(app).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(px(6f), px(6f), px(6f), px(6f))
            background = GradientDrawable().apply {
                cornerRadius = px(40f).toFloat()
                setColor(0xEE1B1B20.toInt())
                setStroke(px(1.5f), 0x66FFFFFF)
            }
        }
        fun button(icon: Int, sizeDp: Float, onClick: () -> Unit) = ImageButton(app).apply {
            setImageResource(icon)
            scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            val pad = px(sizeDp * 0.28f)
            setPadding(pad, pad, pad, pad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0x00000000)
            }
            setOnClickListener { onClick() }
            layout.addView(this, LinearLayout.LayoutParams(px(sizeDp), px(sizeDp)))
        }

        button(R.drawable.fc_open, 64f) { openApp() }
        button(R.drawable.fc_previous, 72f) {
            if (core.radio.canJumpToPrevious()) core.radio.jumpToPrevious()
        }
        playButton = button(R.drawable.fc_pause, 80f) { core.radio.shorty.playPause() }.apply {
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(0xFFFF5A00.toInt())
            }
        }
        button(R.drawable.fc_next, 72f) {
            if (core.radio.canJumpToNext()) core.radio.jumpToNext()
        }
        button(R.drawable.fc_close, 56f) {
            dismissed = true
            hide()
        }

        val metrics = app.resources.displayMetrics
        val savedX = core.settings.floatingControlsX.value
        val savedY = core.settings.floatingControlsY.value
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = if (savedX >= 0) savedX else px(16f)
            y = if (savedY >= 0) savedY else (metrics.heightPixels * 0.2f).roundToInt()
        }
        layout.onDrag = { dx, dy ->
            lp.x = (lp.x + dx).coerceIn(0, (metrics.widthPixels - layout.width).coerceAtLeast(0))
            lp.y = (lp.y + dy).coerceIn(0, (metrics.heightPixels - layout.height).coerceAtLeast(0))
            windowManager.updateViewLayout(layout, lp)
        }
        layout.onDragEnd = {
            core.settings.floatingControlsX.setValue(lp.x)
            core.settings.floatingControlsY.setValue(lp.y)
        }

        windowManager.addView(layout, lp)
        root = layout
        params = lp
        refreshPlayButton()
        unsubscribe = core.radio.onUpdate.subscribe { event ->
            main.post {
                when (event) {
                    Radio.Events.Player.Stopped, Radio.Events.Queue.Cleared -> hide()
                    else -> refreshPlayButton()
                }
            }
        }
    }

    private fun refreshPlayButton() {
        playButton?.setImageResource(if (core.radio.isPlaying) R.drawable.fc_pause else R.drawable.fc_play)
    }

    private fun openApp() {
        val intent = app.packageManager.getLaunchIntentForPackage(app.packageName) ?: return
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        try {
            app.startActivity(intent)
        } catch (err: Exception) {
            Logger.error(TAG, "could not open CarAmp", err)
        }
    }

    fun hide() {
        unsubscribe?.invoke()
        unsubscribe = null
        root?.let {
            try {
                windowManager.removeView(it)
            } catch (err: Exception) {
                Logger.warn(TAG, "could not remove the floating controls", err)
            }
        }
        root = null
        params = null
        playButton = null
    }

    // Same automatic factor as the Compose UI (ui/theme/Theme.kt), so the car gets bigger buttons.
    private fun uiScale(): Float {
        val sw = app.resources.configuration.smallestScreenWidthDp
        return when {
            sw >= 720 -> 1.2f
            sw >= 600 -> 1.1f
            else -> 1f
        }
    }

    /** A row that lets its buttons take taps but turns a drag (past the touch slop) into a move. */
    @SuppressLint("ViewConstructor")
    private class DragLayout(context: Context) : LinearLayout(context) {
        var onDrag: ((Int, Int) -> Unit)? = null
        var onDragEnd: (() -> Unit)? = null
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var lastX = 0f
        private var lastY = 0f
        private var dragging = false

        override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    lastX = ev.rawX
                    lastY = ev.rawY
                    dragging = false
                }

                MotionEvent.ACTION_MOVE -> if (
                    abs(ev.rawX - downX) > slop || abs(ev.rawY - downY) > slop
                ) {
                    dragging = true
                }
            }
            return dragging
        }

        @SuppressLint("ClickableViewAccessibility")
        override fun onTouchEvent(ev: MotionEvent): Boolean {
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    lastX = ev.rawX
                    lastY = ev.rawY
                }

                MotionEvent.ACTION_MOVE -> {
                    dragging = true
                    onDrag?.invoke((ev.rawX - lastX).roundToInt(), (ev.rawY - lastY).roundToInt())
                    lastX = ev.rawX
                    lastY = ev.rawY
                }

                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) onDragEnd?.invoke()
                    dragging = false
                }
            }
            return true
        }
    }

    companion object {
        private const val TAG = "FloatingControls"
    }
}
