package com.junior0310.caramp.services.radio

import android.app.Notification
import android.app.Service
import android.app.Service.START_NOT_STICKY
import android.app.Service.STOP_FOREGROUND_REMOVE
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import com.junior0310.caramp.utils.Eventer

class RadioNotificationService : Service() {
    enum class Event {
        START,
        STOP,
    }

    override fun onBind(p0: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // BigCar: a service started with startForegroundService() MUST call startForeground(), also
        // when playback was cancelled meanwhile (else Android kills the app). It does so itself and
        // before anyone can reach it through [instance], so a cancel can't get in between.
        notification?.let {
            ServiceCompat.startForeground(
                this,
                RadioNotification.NOTIFICATION_ID,
                it,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
                } else {
                    0
                }
            )
        }
        instance = this
        events.dispatch(Event.START)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        destroy(false)
    }

    companion object {
        val events = Eventer<Event>()

        @Volatile
        var instance: RadioNotificationService? = null

        // BigCar: the last notification built; what the service shows when it starts.
        @Volatile
        var notification: Notification? = null

        fun destroy(stop: Boolean = true) {
            instance?.let {
                instance = null
                if (stop) {
                    it.stopForeground(STOP_FOREGROUND_REMOVE)
                    it.stopSelf()
                }
                events.dispatch(Event.STOP)
            }
        }
    }
}
