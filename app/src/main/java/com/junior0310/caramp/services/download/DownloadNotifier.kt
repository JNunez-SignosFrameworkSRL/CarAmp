package com.junior0310.caramp.services.download

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.junior0310.caramp.Core
import com.junior0310.caramp.MainActivity
import com.junior0310.caramp.R
import com.junior0310.caramp.utils.Logger

/**
 * BigCar: the download notifications: one ongoing with the progress of the current download (also
 * the foreground notification of [DownloadService]) and one per finished download.
 */
class DownloadNotifier(private val core: Core) {
    private val context get() = core.applicationContext
    private val manager get() = NotificationManagerCompat.from(context)
    private var prepared = false

    fun prepare() {
        if (prepared) return
        prepared = true
        manager.createNotificationChannel(
            NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName(core.t.DownloadsFolderName)
                .setVibrationEnabled(false)
                .setShowBadge(false)
                .build()
        )
    }

    /** [progress] in 0..1, or negative while it is not known (starting, saving). */
    fun progress(title: String, progress: Float, queued: Int) {
        val text = if (progress >= 0f) "${(progress * 100).toInt()}%" else null
        val notification = builder(context)
            .setContentTitle(core.t.DownloadingX(title))
            .setContentText(
                listOfNotNull(text, core.t.DownloadQueuedX(queued.toString()).takeIf { queued > 1 })
                    .joinToString("  ·  ")
            )
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(100, (progress.coerceAtLeast(0f) * 100).toInt(), progress < 0f)
            .build()
        lastOngoing = notification
        post(ONGOING_ID, notification)
    }

    fun finished(jobId: Int, title: String, ok: Boolean) {
        val notification = builder(context)
            .setContentTitle(if (ok) core.t.DownloadDoneX(title) else core.t.DownloadFailedX(title))
            .setAutoCancel(true)
            .build()
        post(FINISHED_ID_BASE + jobId, notification)
    }

    @SuppressLint("MissingPermission")
    private fun post(id: Int, notification: Notification) {
        try {
            if (manager.areNotificationsEnabled()) manager.notify(id, notification)
        } catch (err: Exception) {
            Logger.warn("DownloadNotifier", "notify failed", err)
        }
    }

    companion object {
        const val CHANNEL_ID = "caramp_downloads"
        const val ONGOING_ID = 7301
        private const val FINISHED_ID_BASE = 7400

        @Volatile
        private var lastOngoing: Notification? = null

        /** The current ongoing notification, or a plain one (the service must always go foreground). */
        fun ongoingOrFallback(context: Context): Notification =
            lastOngoing ?: builder(context).setOngoing(true).setProgress(0, 0, true).build()

        private fun builder(context: Context): NotificationCompat.Builder {
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
            return NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.material_icon_music_note)
                .setContentIntent(open)
                .setSilent(true)
        }
    }
}
