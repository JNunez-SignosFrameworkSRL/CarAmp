package com.junior0310.caramp.services.radio

import java.util.Timer
import kotlin.math.max
import kotlin.math.min

object RadioEffects {
    class Fader(
        val options: Options,
        val onUpdate: (Float) -> Unit,
        val onFinish: (Boolean) -> Unit,
    ) {
        data class Options(
            val from: Float,
            val to: Float,
            val duration: Int,
            val interval: Int = DEFAULT_INTERVAL,
        ) {
            companion object {
                private const val DEFAULT_INTERVAL = 50
            }
        }

        private var timer: Timer? = null
        private var ended = false

        // BigCar: the goal can move while fading (the volume bar), and the last step lands exactly on it.
        @Volatile
        private var goal = options.to

        @Volatile
        private var volume = options.from

        /** BigCar: aim for [to] in the time left; a lower goal than the current level applies at once. */
        fun retarget(to: Float) {
            goal = to
            volume = min(volume, to)
        }

        fun start() {
            var stepsLeft = max(1, options.duration / options.interval)
            timer = kotlin.concurrent.timer(period = options.interval.toLong()) {
                if (stepsLeft > 0) {
                    volume += (goal - volume) / stepsLeft
                    stepsLeft--
                    onUpdate(volume)
                } else {
                    ended = true
                    onFinish(true)
                    destroy()
                }
            }
        }

        fun stop() {
            if (!ended) onFinish(false)
            destroy()
        }

        private fun destroy() {
            timer?.cancel()
            timer = null
        }
    }

//    fun fadeIn(player: RadioPlayer, onEnd: () -> Unit) {
//        val options = Fader.Options(
//            when {
//                player.isPlaying -> player.volume
//                else -> RadioPlayer.MIN_VOLUME
//            },
//            RadioPlayer.MAX_VOLUME,
//        )
//        val fader = Fader(
//            options,
//            onUpdate = { player.setVolume(it) },
//            onFinish = { onEnd() }
//        )
//        player.setVolume(options.from)
//        player.start()
//        fader.start()
//    }
//
//    fun fadeOut(player: RadioPlayer, onEnd: () -> Unit) {
//        val options = Fader.Options(player.volume, RadioPlayer.MIN_VOLUME)
//        val fader = Fader(
//            options,
//            onUpdate = { player.setVolume(it) },
//            onFinish = {
//                player.pause()
//                onEnd()
//            }
//        )
//        player.setVolume(options.from)
//        fader.start()
//    }
}
