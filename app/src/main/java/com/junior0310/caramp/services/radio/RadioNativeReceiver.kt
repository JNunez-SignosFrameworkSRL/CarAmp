package com.junior0310.caramp.services.radio

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import com.junior0310.caramp.Core

class RadioNativeReceiver(private val core: Core) : BroadcastReceiver() {
    fun start() {
        core.applicationContext.registerReceiver(
            this,
            IntentFilter().apply {
                addAction(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
                addAction(Intent.ACTION_HEADSET_PLUG)
            }
        )
    }

    fun destroy() {
        core.applicationContext.unregisterReceiver(this)
    }

    override fun onReceive(context: Context?, intent: Intent?) {
        intent?.action?.let { action ->
            when (action) {
                Intent.ACTION_HEADSET_PLUG -> {
                    intent.extras?.getInt("state", -1)?.let {
                        when (it) {
                            0 -> onHeadphonesDisconnect()
                            1 -> onHeadphonesConnect()
                            else -> {}
                        }
                    }
                }

                AudioManager.ACTION_AUDIO_BECOMING_NOISY -> onHeadphonesDisconnect()
                else -> {}
            }
        }
    }

    private fun onHeadphonesConnect() {
        if (!core.radio.hasPlayer) {
            return
        }
        if (!core.radio.isPlaying && core.settings.playOnHeadphonesConnect.value) {
            core.radio.resume()
        }
    }

    private fun onHeadphonesDisconnect() {
        if (!core.radio.hasPlayer) {
            return
        }
        if (core.radio.isPlaying && core.settings.pauseOnHeadphonesDisconnect.value) {
            core.radio.pauseInstant()
        }
    }
}
