package com.junior0310.caramp.services.radio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import com.junior0310.caramp.utils.Logger
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * BigCar: decodes an audio file just enough to find where REAL audio begins and ends, so leading /
 * trailing silence can be skipped (independent of crossfade). Results are cached per song id; any
 * failure falls back to the full [0, duration] range so playback is never broken by this.
 */
object SilenceScanner {
    data class Bounds(val startMs: Long, val endMs: Long)

    private val cache = ConcurrentHashMap<String, Bounds>()

    fun cached(songId: String): Bounds? = cache[songId]

    fun scan(context: Context, songId: String, uri: Uri, durationMs: Long): Bounds {
        cache[songId]?.let { return it }
        val bounds = try {
            analyze(context, uri, durationMs)
        } catch (err: Throwable) {
            Logger.warn("SilenceScanner", "scan failed for $songId: $err")
            Bounds(0, durationMs)
        }
        cache[songId] = bounds
        return bounds
    }

    // 16-bit PCM amplitude (~ -49 dBFS) below which a frame is treated as silence.
    private const val SILENCE_AMP = 110
    // Don't bother trimming (and don't trust) tiny amounts.
    private const val MIN_TRIM_MS = 300L

    private fun analyze(context: Context, uri: Uri, durationMs: Long): Bounds {
        val fallback = Bounds(0, durationMs.coerceAtLeast(0))
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            var trackIndex = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    trackIndex = i
                    format = f
                    break
                }
            }
            if (trackIndex < 0 || format == null) return fallback
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return fallback
            extractor.selectTrack(trackIndex)
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val info = MediaCodec.BufferInfo()
            val timeoutUs = 10_000L
            var sawInputEOS = false
            var sawOutputEOS = false
            var firstLoudUs = -1L
            var lastLoudUs = -1L

            while (!sawOutputEOS) {
                if (!sawInputEOS) {
                    val inIndex = codec.dequeueInputBuffer(timeoutUs)
                    if (inIndex >= 0) {
                        val inBuf = codec.getInputBuffer(inIndex)
                        val size = if (inBuf != null) extractor.readSampleData(inBuf, 0) else -1
                        if (size < 0) {
                            codec.queueInputBuffer(
                                inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM,
                            )
                            sawInputEOS = true
                        } else {
                            codec.queueInputBuffer(inIndex, 0, size, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                    }
                }
                val outIndex = codec.dequeueOutputBuffer(info, timeoutUs)
                if (outIndex >= 0) {
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        sawOutputEOS = true
                    }
                    if (info.size > 0) {
                        val outBuf = codec.getOutputBuffer(outIndex)
                        if (outBuf != null && isLoud(outBuf, info.offset, info.offset + info.size)) {
                            if (firstLoudUs < 0) firstLoudUs = info.presentationTimeUs
                            lastLoudUs = info.presentationTimeUs
                        }
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                }
            }

            if (firstLoudUs < 0 || lastLoudUs < 0) return fallback
            val total = durationMs.coerceAtLeast(lastLoudUs / 1000)
            var startMs = (firstLoudUs / 1000 - 40).coerceAtLeast(0)
            var endMs = (lastLoudUs / 1000 + 120).coerceAtMost(total)
            // Sanity: never trust absurd trims (bad decode / mostly-silent detection).
            if (startMs > total / 2) startMs = 0
            if (endMs < total / 2) endMs = total
            if (startMs < MIN_TRIM_MS) startMs = 0
            if (total - endMs < MIN_TRIM_MS) endMs = total
            return Bounds(startMs, endMs)
        } finally {
            try {
                codec?.stop()
            } catch (_: Throwable) {
            }
            try {
                codec?.release()
            } catch (_: Throwable) {
            }
            try {
                extractor.release()
            } catch (_: Throwable) {
            }
        }
    }

    // Treats the buffer as 16-bit little-endian PCM; samples a subset of frames for speed.
    private fun isLoud(buf: ByteBuffer, start: Int, end: Int): Boolean {
        var i = start
        val step = 2 * 8 // every 8th 16-bit sample
        while (i + 1 < end) {
            val lo = buf.get(i).toInt() and 0xFF
            val hi = buf.get(i + 1).toInt()
            val sample = (hi shl 8) or lo
            if (abs(sample) > SILENCE_AMP) return true
            i += step
        }
        return false
    }
}
