package com.junior0310.caramp.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.junior0310.caramp.Core
import com.junior0310.caramp.utils.Logger

/**
 * BigCar: "Volumen bajo al iniciar". When the app starts, or the screen turns on after being off for
 * at least [MIN_OFF_MS] (a head unit usually only sleeps when the car is switched off, so the app is
 * not restarted), a volume above [Settings.startVolume] is lowered to it, so the music doesn't start
 * loud. It never raises the volume.
 */
class StartVolume(private val core: Core) {
    @Volatile
    private var screenOffAt = 0L

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> screenOffAt = SystemClock.elapsedRealtime()
                Intent.ACTION_SCREEN_ON -> {
                    val off = screenOffAt
                    screenOffAt = 0L
                    if (off > 0L && SystemClock.elapsedRealtime() - off >= MIN_OFF_MS) apply("screen on")
                }
            }
        }
    }

    fun start() {
        apply("app start")
        val filter = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_SCREEN_ON) }
        ContextCompat.registerReceiver(
            core.applicationContext,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
    }

    private fun apply(reason: String) {
        if (!core.settings.startVolumeEnabled.value) return
        // Controller mode: the volume bar is the TV's; the phone's own volume is not in use.
        if (core.remoteClient.casting.value) return
        val level = core.settings.startVolume.value.coerceIn(0f, 1f)
        if (core.radio.appVolume <= level + 0.005f) return
        Logger.warn(TAG, "volume lowered to ${(level * 100).toInt()}% ($reason)")
        core.radio.setAppVolume(level)
    }

    companion object {
        private const val TAG = "StartVolume"
        private const val MIN_OFF_MS = 10 * 60 * 1000L
    }
}
