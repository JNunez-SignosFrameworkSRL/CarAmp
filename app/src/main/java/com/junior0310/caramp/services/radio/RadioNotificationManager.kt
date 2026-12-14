package com.junior0310.caramp.services.radio

import android.app.Notification
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import com.junior0310.caramp.R
import com.junior0310.caramp.Core

class RadioNotificationManager(val core: Core) {
    private var manager = NotificationManagerCompat.from(core.applicationContext)
    private var lastNotification: Notification? = null
    // BigCar: the last notification ever built, kept even after cancel() (see onServiceStart).
    private var lastBuilt: Notification? = null

    enum class State {
        PREPARING,
        READY,
        DESTROYED,
    }

    private var state = State.DESTROYED
    private val service: RadioNotificationService?
        get() = RadioNotificationService.instance
    private val hasService: Boolean
        get() = state == State.READY && service != null

    fun prepare() {
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(
                RadioNotification.CHANNEL_ID,
                NotificationManagerCompat.IMPORTANCE_LOW,
            ).run {
                setName(core.applicationContext.getString(R.string.app_name))
                setLightsEnabled(false)
                setVibrationEnabled(false)
                setShowBadge(false)
                build()
            }
        )
        RadioNotificationService.events.subscribe {
            when (it) {
                RadioNotificationService.Event.START -> onServiceStart()
                RadioNotificationService.Event.STOP -> onServiceStop()
            }
        }
    }

    fun cancel() {
        destroyNotification()
        RadioNotificationService.destroy()
    }

    fun notify(notification: Notification) {
        lastBuilt = notification
        if (!hasService) {
            createService()
            lastNotification = notification
            return
        }
        try {
            manager.notify(RadioNotification.NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
            // NOTE: the notification updates even without permission...
        }
    }

    private fun destroyNotification() {
        if (state == State.DESTROYED) {
            return
        }
        state = State.DESTROYED
        lastNotification = null
        manager.cancel(RadioNotification.CHANNEL_ID, RadioNotification.NOTIFICATION_ID)
    }

    private fun createService() {
        if (hasService || state == State.PREPARING) {
            return
        }
        val intent = Intent(core.applicationContext, RadioNotificationService::class.java)
        core.applicationContext.startForegroundService(intent)
        state = State.PREPARING
    }

    // BigCar: a service started with startForegroundService() MUST call startForeground(), even when
    // playback was cancelled while it was starting (cancel() clears lastNotification). Skipping it
    // made Android kill the app with "CarAmp no responde" (ANR: startForegroundService() did not then
    // call startForeground()). Now it always goes foreground and, if cancelled meanwhile, stops
    // right after.
    private fun onServiceStart() {
        val cancelledWhileStarting = state == State.DESTROYED
        state = State.READY
        (lastNotification ?: lastBuilt)?.let { notification ->
            lastNotification = null
            ServiceCompat.startForeground(
                service!!,
                RadioNotification.NOTIFICATION_ID,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
            )
        }
        if (cancelledWhileStarting) {
            cancel()
        }
    }

    private fun onServiceStop() {
        destroyNotification()
    }
}
