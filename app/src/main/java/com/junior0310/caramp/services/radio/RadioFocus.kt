package com.junior0310.caramp.services.radio

import android.media.AudioManager
import androidx.media.AudioAttributesCompat
import androidx.media.AudioFocusRequestCompat
import androidx.media.AudioManagerCompat
import com.junior0310.caramp.Core

// Credits: https://github.com/RetroMusicPlayer/RetroMusicPlayer/blob/7b1593009319c8d8e04660470ba37f814e8203eb/app/src/main/java/code/name/monkey/retromusic/service/LocalPlayback.kt
class RadioFocus(val core: Core) {
    var hasFocus = false
        private set
    private var restoreVolumeOnFocusGain = false

    private val audioManager: AudioManager =
        core.applicationContext.getSystemService(AudioManager::class.java)

    private val audioFocusRequest: AudioFocusRequestCompat =
        AudioFocusRequestCompat.Builder(AudioManagerCompat.AUDIOFOCUS_GAIN)
            .setAudioAttributes(
                AudioAttributesCompat.Builder()
                    .setContentType(AudioAttributesCompat.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setOnAudioFocusChangeListener { event ->
                when (event) {
                    AudioManager.AUDIOFOCUS_GAIN -> {
                        hasFocus = true
                        if (restoreVolumeOnFocusGain) {
                            restoreVolumeOnFocusGain = false
                            when {
                                core.radio.isPlaying -> core.radio.restoreVolume()
                                else -> core.radio.resume()
                            }
                        }
                    }

                    AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                        hasFocus = false
                        restoreVolumeOnFocusGain = core.radio.isPlaying
                        if (!core.settings.ignoreAudioFocusLoss.value) {
                            core.radio.pauseForFocusLoss()
                        }
                    }

                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                        restoreVolumeOnFocusGain = core.radio.isPlaying
                        if (core.radio.isPlaying) {
                            core.radio.duck()
                        }
                    }
                }
            }
            .build()

    fun requestFocus() = AudioManagerCompat.requestAudioFocus(
        audioManager,
        audioFocusRequest
    ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED

    fun abandonFocus() = AudioManagerCompat.abandonAudioFocusRequest(
        audioManager,
        audioFocusRequest
    ) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
}
