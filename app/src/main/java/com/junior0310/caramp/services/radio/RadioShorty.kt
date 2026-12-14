package com.junior0310.caramp.services.radio

import com.junior0310.caramp.Core
import kotlin.random.Random

class RadioShorty(private val core: Core) {
    fun playPause() {
        if (!core.radio.hasPlayer) {
            return
        }
        when {
            core.radio.isPlaying -> core.radio.pause()
            else -> core.radio.resume()
        }
    }

    fun seekFromCurrent(offsetSecs: Int) {
        if (!core.radio.hasPlayer) {
            return
        }
        core.radio.currentPlaybackPosition?.run {
            val to = (played + (offsetSecs * 1000)).coerceIn(0..total)
            core.radio.seek(to)
        }
    }

    fun previous(): Boolean {
        return when {
            !core.radio.hasPlayer -> false
            // BigCar: a live station can't restart; "played" is just time listened, so previous
            // always goes to the previous station.
            core.radio.queue.currentSongId
                ?.let { com.junior0310.caramp.services.stations.Stations.isStationId(it) } == true -> {
                if (core.radio.canJumpToPrevious()) core.radio.jumpToPrevious()
                true
            }

            core.radio.currentPlaybackPosition!!.played <= 3000 && core.radio.canJumpToPrevious() -> {
                core.radio.jumpToPrevious()
                true
            }

            else -> {
                core.radio.seek(0)
                false
            }
        }
    }

    fun skip(): Boolean {
        return when {
            !core.radio.hasPlayer -> false
            core.radio.canJumpToNext() -> {
                core.radio.jumpToNext()
                true
            }

            else -> {
                core.radio.play(Radio.PlayOptions(index = 0, autostart = false))
                false
            }
        }
    }

    fun playQueue(
        songIds: List<String>,
        options: Radio.PlayOptions = Radio.PlayOptions(),
        shuffle: Boolean = false,
    ) {
        core.radio.stop(ended = false)
        if (songIds.isEmpty()) {
            return
        }
        core.radio.queue.add(
            songIds,
            options = options.run {
                copy(index = if (shuffle) Random.nextInt(songIds.size) else options.index)
            }
        )
        core.radio.queue.setShuffleMode(shuffle)
    }

    fun playQueue(
        songId: String,
        options: Radio.PlayOptions = Radio.PlayOptions(),
        shuffle: Boolean = false,
    ) = playQueue(listOf(songId), options = options, shuffle = shuffle)
}
