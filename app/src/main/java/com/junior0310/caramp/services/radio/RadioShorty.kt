package com.junior0310.caramp.services.radio

import com.junior0310.caramp.Core
import com.junior0310.caramp.services.remote.remoteItemOf
import kotlin.random.Random

class RadioShorty(private val core: Core) {
    fun playPause() {
        // BigCar: controller mode: play / pause the TV box (or start the queue on it).
        if (core.remoteClient.isCasting) {
            if (core.radio.isPlaying) core.radio.pause() else core.radio.resume()
            return
        }
        if (!core.radio.hasPlayer) {
            // BigCar: nothing loaded here, e.g. just after leaving a TV: play the queue on the phone,
            // from where the TV was.
            val queue = core.radio.queue
            if (!queue.isEmpty()) {
                val index = queue.currentSongIndex.coerceAtLeast(0)
                core.radio.play(
                    Radio.PlayOptions(index = index, startPosition = core.remoteClient.takeHandoff(queue.getSongIdAt(index)))
                )
            }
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
        // BigCar: controller mode: only what can travel to the TV box is queued. Tapping a local
        // file is refused before the queue (which mirrors the TV) is touched.
        var ids = songIds
        var index = options.index
        if (core.remoteClient.isCasting) {
            val target = songIds.getOrNull(options.index)
            ids = songIds.filter { core.remoteItemOf(it) != null }
            if (ids.isEmpty() || (!shuffle && target != null && target !in ids)) {
                core.remoteClient.notifyLocalBlocked()
                return
            }
            index = if (!shuffle && target != null) ids.indexOf(target) else 0
        }
        core.radio.stop(ended = false)
        if (ids.isEmpty()) {
            return
        }
        core.radio.queue.add(
            ids,
            options = options.run {
                copy(index = if (shuffle) Random.nextInt(ids.size) else index)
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
