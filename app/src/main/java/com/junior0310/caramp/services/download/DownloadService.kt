package com.junior0310.caramp.services.download

import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.junior0310.caramp.utils.Logger

/**
 * BigCar: keeps CarAmp in the foreground while downloads run (so leaving the app or turning the
 * screen off does not stop them), showing the progress notification. [Downloads] starts it with the
 * first queued download and stops it when the queue is empty.
 */
class DownloadService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A service started with startForegroundService() must always go foreground (or Android
        // kills the app), so there is a fallback notification.
        val notification = DownloadNotifier.ongoingOrFallback(this)
        try {
            ServiceCompat.startForeground(
                this,
                DownloadNotifier.ONGOING_ID,
                notification,
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
                } else {
                    0
                },
            )
        } catch (err: Exception) {
            // Downloads still run while the app is open; only the background guarantee is lost.
            Logger.warn("DownloadService", "could not start in the foreground", err)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    companion object {
        fun start(context: Context) {
            try {
                ContextCompat.startForegroundService(
                    context,
                    Intent(context, DownloadService::class.java),
                )
            } catch (err: Exception) {
                Logger.warn("DownloadService", "could not start", err)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, DownloadService::class.java))
        }
    }
}
