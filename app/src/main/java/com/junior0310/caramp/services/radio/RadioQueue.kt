package com.junior0310.caramp.services.radio

import com.junior0310.caramp.Core
import com.junior0310.caramp.utils.concurrentListOf
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow

class RadioQueue(private val core: Core) {
    enum class LoopMode {
        None,
        Queue,
        Song;

        companion object {
            val values = enumValues<LoopMode>()
        }
    }

    val originalQueue = concurrentListOf<String>()
    val currentQueue = concurrentListOf<String>()

    var currentSongIndex = -1
        internal set(value) {
            field = value
            core.radio.onUpdate.dispatch(Radio.Events.Queue.IndexChanged)
        }

    var currentShuffleMode = false
        private set(value) {
            field = value
            core.radio.onUpdate.dispatch(Radio.Events.QueueOption.ShuffleModeChanged)
        }

    var currentLoopMode = LoopMode.None
        private set(value) {
            field = value
            core.radio.onUpdate.dispatch(Radio.Events.QueueOption.LoopModeChanged)
        }

    // BigCar: [queuedStart, queuedEnd) in currentQueue: the songs the user queued, waiting right after
    // the current one. The rest of the queue is just what follows the song that was tapped.
    private var queuedStart = 0
    private var queuedEnd = 0

    // Where the next song the user queues goes: after the ones already waiting.
    private fun queuedInsertIndex(): Int {
        val next = currentSongIndex + 1
        return (if (next in queuedStart..queuedEnd) queuedEnd else next).coerceAtMost(currentQueue.size)
    }

    private fun queuedSongs(): List<String> {
        val next = currentSongIndex + 1
        if (next !in queuedStart until queuedEnd) return emptyList()
        return currentQueue.toList().let { it.subList(next, queuedEnd.coerceIn(next, it.size)) }
    }

    // BigCar: how many songs were just added with "add to queue", for the message on screen.
    private val _enqueued = MutableSharedFlow<Int>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val enqueued = _enqueued.asSharedFlow()

    /** BigCar: "add to queue": plays after the current song and the ones queued before. */
    fun enqueue(songIds: List<String>) {
        when {
            currentQueue.isEmpty() || currentSongIndex < 0 -> add(songIds)
            else -> add(songIds, queuedInsertIndex())
        }
        if (songIds.isNotEmpty()) _enqueued.tryEmit(songIds.size)
    }

    fun enqueue(songId: String) = enqueue(listOf(songId))

    val currentSongId: String?
        get() = getSongIdAt(currentSongIndex)

    fun hasSongAt(index: Int) = index > -1 && index < currentQueue.size
    // BigCar: the bounds check and the read must not be separate steps — the queue can be cleared
    // on the main thread (reset / folder jump / new queue) between them while a background
    // coroutine (RadioSession) reads it, which threw "ArrayIndexOutOfBounds: length=0; index=0".
    fun getSongIdAt(index: Int): String? {
        if (index < 0) return null
        return try {
            currentQueue[index]
        } catch (_: IndexOutOfBoundsException) {
            null
        }
    }

    fun reset() {
        originalQueue.clear()
        currentQueue.clear()
        queuedStart = 0
        queuedEnd = 0
        currentSongIndex = -1
        core.radio.onUpdate.dispatch(Radio.Events.Queue.Cleared)
    }

    fun add(
        songIds: List<String>,
        index: Int? = null,
        options: Radio.PlayOptions = Radio.PlayOptions(),
    ) {
        index?.let {
            // BigCar: shuffled, the same position is another place in the original order: go after
            // the same song there.
            val originalIndex = when {
                currentShuffleMode && it > 0 -> originalQueue.indexOf(currentQueue[it - 1]) + 1
                else -> it
            }
            originalQueue.addAll(originalIndex, songIds)
            val next = currentSongIndex + 1
            when {
                // Queued by the user (also "play next"): joins the ones waiting, or starts them.
                currentSongIndex >= 0 && it >= next && next in queuedStart..queuedEnd && it <= queuedEnd -> {
                    queuedStart = next
                    queuedEnd += songIds.size
                }

                currentSongIndex >= 0 && it == next -> {
                    queuedStart = next
                    queuedEnd = next + songIds.size
                }

                it <= queuedStart -> {
                    queuedStart += songIds.size
                    queuedEnd += songIds.size
                }
            }
            currentQueue.addAll(it, songIds)
            if (it <= currentSongIndex) {
                currentSongIndex += songIds.size
            }
        } ?: run {
            originalQueue.addAll(songIds)
            currentQueue.addAll(songIds)
        }
        afterAdd(options)
    }

    fun add(
        songId: String,
        index: Int? = null,
        options: Radio.PlayOptions = Radio.PlayOptions(),
    ) = add(listOf(songId), index, options)

    private fun afterAdd(options: Radio.PlayOptions) {
        if (!core.radio.hasPlayer) {
            core.radio.play(options)
        }
        core.radio.onUpdate.dispatch(Radio.Events.Queue.Modified)
    }

    /** BigCar: moves a song to another place (dragged in the queue screen); playback goes on. */
    fun move(from: Int, to: Int) {
        if (from == to || !hasSongAt(from) || !hasSongAt(to)) return
        val playing = currentSongIndex
        val waiting = queuedSongs().size
        val wasWaiting = from > playing && from <= playing + waiting
        currentQueue.add(to, currentQueue.removeAt(from))
        // Shuffled, the original order is not what is on screen: it stays.
        if (!currentShuffleMode) originalQueue.add(to, originalQueue.removeAt(from))
        val nowPlaying = when {
            playing == from -> to
            playing in (from + 1)..to -> playing - 1
            playing in to until from -> playing + 1
            else -> playing
        }
        // Dropped among the songs the user queued (or right after the current one): it is one more.
        queuedStart = nowPlaying + 1
        val others = if (playing == from) 0 else waiting - (if (wasWaiting) 1 else 0)
        val joins = playing != from && to in queuedStart..(queuedStart + others)
        queuedEnd = queuedStart + others + (if (joins) 1 else 0)
        if (nowPlaying != playing) currentSongIndex = nowPlaying
        core.radio.onUpdate.dispatch(Radio.Events.Queue.Modified)
    }

    // BigCar: shuffled, the same position in the original order is another song.
    private fun removeSongAt(index: Int) {
        val songId = currentQueue.removeAt(index)
        if (currentShuffleMode) originalQueue.remove(songId) else originalQueue.removeAt(index)
        if (index < queuedStart) queuedStart--
        if (index < queuedEnd) queuedEnd--
    }

    fun remove(index: Int) {
        removeSongAt(index)
        core.radio.onUpdate.dispatch(Radio.Events.Queue.Modified)
        if (currentSongIndex == index) {
            core.radio.play(Radio.PlayOptions(index = currentSongIndex))
        } else if (index < currentSongIndex) {
            currentSongIndex--
        }
    }

    fun remove(indices: List<Int>) {
        var deflection = 0
        var currentSongRemoved = false
        val wasPlaying = core.radio.isPlaying
        val sortedIndices = indices.sortedDescending()
        for (i in sortedIndices) {
            // BigCar: from last to first, so the positions still to remove don't move.
            removeSongAt(i)
            when {
                i < currentSongIndex -> deflection++
                i == currentSongIndex -> currentSongRemoved = true
            }
        }
        currentSongIndex -= deflection
        core.radio.onUpdate.dispatch(Radio.Events.Queue.Modified)
        if (currentSongRemoved && currentQueue.isNotEmpty()) {
            // BigCar: go on with the song that follows; if there is none, wait on the last one left.
            // While paused it stays paused.
            val hasNext = currentSongIndex <= currentQueue.lastIndex
            core.radio.play(
                Radio.PlayOptions(
                    index = currentSongIndex.coerceAtMost(currentQueue.lastIndex),
                    autostart = hasNext && wasPlaying,
                )
            )
        }
    }

    fun setLoopMode(loopMode: LoopMode) {
        currentLoopMode = loopMode
    }

    fun toggleLoopMode() {
        val next = (currentLoopMode.ordinal + 1) % LoopMode.values.size
        setLoopMode(LoopMode.values[next])
    }

    fun toggleShuffleMode() = setShuffleMode(!currentShuffleMode)

    fun setShuffleMode(to: Boolean) {
        currentShuffleMode = to
        if (currentQueue.isNotEmpty()) {
            val currentSongId = getSongIdAt(currentSongIndex) ?: getSongIdAt(0)!!
            // BigCar: what the user queued stays next, not shuffled with the rest.
            val queued = queuedSongs()
            currentSongIndex = if (currentShuffleMode) {
                val newQueue = originalQueue.toMutableList()
                newQueue.removeAt(currentSongIndex)
                queued.forEach { newQueue.remove(it) }
                newQueue.shuffle()
                newQueue.addAll(0, queued)
                newQueue.add(0, currentSongId)
                currentQueue.clear()
                currentQueue.addAll(newQueue)
                0
            } else {
                currentQueue.clear()
                currentQueue.addAll(originalQueue)
                originalQueue.indexOfFirst { it == currentSongId }
            }
            val next = currentSongIndex + 1
            queuedStart = next
            queuedEnd = next + queued.size
            if (currentQueue.toList().drop(next).take(queued.size) != queued) queuedEnd = next
        }
        core.radio.onUpdate.dispatch(Radio.Events.Queue.Modified)
    }

    fun isEmpty() = originalQueue.isEmpty()

    data class Serialized(
        val currentSongIndex: Int,
        val playedDuration: Long,
        val originalQueue: List<String>,
        val currentQueue: List<String>,
        val shuffled: Boolean,
        // BigCar: how many songs right after the current one were queued by the user.
        val queued: Int = 0,
    ) {
        fun serialize() =
            listOf(
                currentSongIndex.toString(),
                playedDuration.toString(),
                originalQueue.joinToString(","),
                currentQueue.joinToString(","),
                shuffled.toString(),
                queued.toString(),
            ).joinToString(";")

        companion object {
            fun create(queue: RadioQueue, playbackPosition: RadioPlayer.PlaybackPosition) =
                Serialized(
                    currentSongIndex = queue.currentSongIndex,
                    playedDuration = playbackPosition.played,
                    originalQueue = queue.originalQueue.toList(),
                    currentQueue = queue.currentQueue.toList(),
                    shuffled = queue.currentShuffleMode,
                    queued = queue.queuedSongs().size,
                )

            fun parse(data: String): Serialized? {
                try {
                    val semi = data.split(";")
                    return Serialized(
                        currentSongIndex = semi[0].toInt(),
                        playedDuration = semi[1].toLong(),
                        originalQueue = semi[2].split(","),
                        currentQueue = semi[3].split(","),
                        shuffled = semi[4].toBoolean(),
                        queued = semi.getOrNull(5)?.toIntOrNull() ?: 0,
                    )
                } catch (_: Exception) {
                }
                return null
            }
        }
    }

    fun restore(serialized: Serialized) {
        if (serialized.originalQueue.isNotEmpty()) {
            core.radio.stop(ended = false)
            originalQueue.clear()
            originalQueue.addAll(serialized.originalQueue)
            currentQueue.clear()
            currentQueue.addAll(serialized.currentQueue)
            queuedStart = serialized.currentSongIndex + 1
            queuedEnd = (queuedStart + serialized.queued).coerceAtMost(currentQueue.size).coerceAtLeast(queuedStart)
            core.radio.onUpdate.dispatch(Radio.Events.Queue.Modified)
            currentShuffleMode = serialized.shuffled
            afterAdd(
                Radio.PlayOptions(
                    index = serialized.currentSongIndex,
                    // BigCar: optionally resume playback from where it left off on startup.
                    autostart = core.settings.resumeOnStartup.value,
                    startPosition = serialized.playedDuration,
                )
            )
        }
    }
}
