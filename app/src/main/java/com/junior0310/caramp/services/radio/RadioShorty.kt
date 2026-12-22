package com.junior0310.caramp.services.radio

import com.junior0310.caramp.Core
import com.junior0310.caramp.services.remote.remoteItemOf
import com.junior0310.caramp.services.stations.Stations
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

    /**
     * BigCar: a tapped song: goes right after the current one and plays now; the rest of the queue
     * stays. With nothing queued, [songIds] (the list it was tapped in) follows it. Radio stations
     * and songs don't share a queue.
     */
    fun playSong(songIds: List<String>, index: Int) {
        val songId = songIds.getOrNull(index) ?: return
        val radio = core.radio
        val queue = radio.queue
        if (queue.isEmpty() || queue.currentQueue.any { Stations.isStationId(it) }) {
            playQueue(songIds, Radio.PlayOptions(index = index))
            return
        }
        if (core.remoteClient.isCasting && core.remoteItemOf(songId) == null) {
            core.remoteClient.notifyLocalBlocked()
            return
        }
        val current = queue.currentSongIndex
        if (queue.currentSongId == songId) {
            radio.jumpTo(current)
            return
        }
        val queuedAt = queue.currentQueue.indexOf(songId)
        if (queuedAt >= 0) {
            // Already there: moved, not repeated.
            val to = if (queuedAt < current) current else current + 1
            queue.move(queuedAt, to)
            radio.jumpTo(to)
            return
        }
        val to = current + 1
        // With no player, add() itself starts it.
        val startsAlone = !radio.hasPlayer
        queue.add(songId, to, Radio.PlayOptions(index = to))
        if (!startsAlone) radio.jumpTo(to)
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
