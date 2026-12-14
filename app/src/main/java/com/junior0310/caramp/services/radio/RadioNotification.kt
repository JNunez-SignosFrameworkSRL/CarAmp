package com.junior0310.caramp.services.radio

import android.app.PendingIntent
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.junior0310.caramp.MainActivity
import com.junior0310.caramp.R
import com.junior0310.caramp.Core
import com.junior0310.caramp.utils.Logger


class RadioNotification(private val core: Core) {
    private var manager = RadioNotificationManager(core)

    fun start() {
        manager.prepare()
    }

    fun cancel() {
        manager.cancel()
    }

    fun update(req: RadioSession.UpdateRequest) {
        val notification = NotificationCompat.Builder(
            core.applicationContext,
            CHANNEL_ID
        ).run {
            setSmallIcon(R.drawable.material_icon_music_note)
            setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            setContentIntent(
                PendingIntent.getActivity(
                    core.applicationContext,
                    0,
                    Intent(core.applicationContext, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
            )
            setContentTitle(req.song.title)
            setContentText(req.song.artists.joinToString(", "))
            setLargeIcon(req.artworkBitmap)
            setOngoing(req.isPlaying)
            addAction(
                createAction(
                    R.drawable.material_icon_skip_previous,
                    core.t.Previous,
                    RadioSession.ACTION_PREVIOUS
                )
            )
            addAction(
                when {
                    req.isPlaying -> createAction(
                        R.drawable.material_icon_pause,
                        core.t.Play,
                        RadioSession.ACTION_PLAY_PAUSE
                    )

                    else -> createAction(
                        R.drawable.material_icon_play,
                        core.t.Pause,
                        RadioSession.ACTION_PLAY_PAUSE
                    )
                }
            )
            addAction(
                createAction(
                    R.drawable.material_icon_skip_next,
                    core.t.Next,
                    RadioSession.ACTION_NEXT
                )
            )
            addAction(
                createAction(
                    R.drawable.material_icon_stop,
                    core.t.Stop,
                    RadioSession.ACTION_STOP
                )
            )
            setStyle(
                androidx.media.app.NotificationCompat.MediaStyle()
                    .setMediaSession(core.radio.session.mediaSession.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
        }
        try {
            manager.notify(notification.build())
        } catch (err: Exception) {
            Logger.error("RadioNotification", "unable to update notification", err)
        }
    }

    private fun createAction(icon: Int, title: String, action: String): NotificationCompat.Action {
        return NotificationCompat.Action
            .Builder(icon, title, createActionIntent(action))
            .build()
    }

    private fun createActionIntent(action: String): PendingIntent {
        return PendingIntent.getBroadcast(
            core.applicationContext,
            0,
            Intent(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    companion object {
        val CHANNEL_ID = "${R.string.app_name}_media_notification"
        const val NOTIFICATION_ID = 69421
    }
}
