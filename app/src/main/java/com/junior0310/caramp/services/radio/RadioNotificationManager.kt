package com.junior0310.caramp.services.radio

import android.app.Notification
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat
import com.junior0310.caramp.R
import com.junior0310.caramp.Core

class RadioNotificationManager(val core: Core) {
    private var manager = NotificationManagerCompat.from(core.applicationContext)
    private var lastNotification: Notification? = null
    // BigCar: this manager asked for the service and it has not started yet.
    @Volatile
    private var requested = false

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
        if (core.cleared) return
        RadioNotificationService.notification = notification
        if (!hasService) {
            lastNotification = notification
            createService()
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
        // Before starting it: updates come from another thread, and the start could arrive first.
        requested = true
        state = State.PREPARING
        try {
            core.applicationContext.startForegroundService(intent)
        } catch (err: Exception) {
            requested = false
            state = State.DESTROYED
            throw err
        }
    }

    // BigCar: the service is already in the foreground here (see RadioNotificationService). If playback
    // was cancelled while it was starting, it stops right after. A start asked by another manager is
    // ignored: cancelling it left that one without its service and crashed the app.
    private fun onServiceStart() {
        if (!requested) return
        requested = false
        val cancelledWhileStarting = state == State.DESTROYED
        state = State.READY
        if (cancelledWhileStarting) {
            cancel()
            return
        }
        lastNotification?.let {
            lastNotification = null
            notify(it)
        }
    }

    private fun onServiceStop() {
        destroyNotification()
    }
}
