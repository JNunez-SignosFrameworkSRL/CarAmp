package com.junior0310.caramp.services.youtube

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import kotlin.math.min

/**
 * BigCar: reads a YouTube stream as a series of small bounded range requests.
 *
 * YouTube throttles a single open-ended download to roughly 1.5x the video's own bitrate (measured:
 * 184 KB/s for a 480p music video), so any dip in the car's connection stalls playback. Bounded
 * requests are served at full speed (measured: ~9.5 MB/s with 1 MB ranges). ExoPlayer asks for one
 * open-ended range; this source transparently splits it into [chunkSize] requests, the same idea
 * as NewPipe's YouTube data source.
 */
@UnstableApi
class ChunkedDataSource(
    private val upstreamFactory: DataSource.Factory,
    private val chunkSize: Long,
) : BaseDataSource(true) {
    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val chunkSize: Long = DEFAULT_CHUNK_SIZE,
    ) : DataSource.Factory {
        override fun createDataSource() = ChunkedDataSource(upstreamFactory, chunkSize)
    }

    private var dataSpec: DataSpec? = null
    private var upstream: DataSource? = null
    private var opened = false

    // Absolute byte position of the next byte to return.
    private var position = 0L

    // Absolute end (exclusive) requested by ExoPlayer, or C.LENGTH_UNSET for "to the end".
    private var requestEnd = C.LENGTH_UNSET.toLong()

    // Total size of the resource, learned from the first response's Content-Range.
    private var resourceLength = C.LENGTH_UNSET.toLong()
    private var chunkRemaining = 0L

    override fun open(dataSpec: DataSpec): Long {
        this.dataSpec = dataSpec
        transferInitializing(dataSpec)
        position = dataSpec.position
        requestEnd = if (dataSpec.length != C.LENGTH_UNSET.toLong()) {
            dataSpec.position + dataSpec.length
        } else {
            C.LENGTH_UNSET.toLong()
        }
        openChunk()
        opened = true
        transferStarted(dataSpec)
        val end = effectiveEnd()
        return if (end == C.LENGTH_UNSET.toLong()) C.LENGTH_UNSET.toLong() else end - dataSpec.position
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        while (true) {
            val end = effectiveEnd()
            if (end != C.LENGTH_UNSET.toLong() && position >= end) return C.RESULT_END_OF_INPUT
            if (chunkRemaining <= 0L) {
                closeUpstream()
                if (!openChunk()) return C.RESULT_END_OF_INPUT
            }
            val source = upstream ?: return C.RESULT_END_OF_INPUT
            val read = source.read(buffer, offset, min(length.toLong(), chunkRemaining).toInt())
            if (read == C.RESULT_END_OF_INPUT) {
                // The chunk ended early. Without a known total size, treat it as the end of the
                // resource; otherwise continue with the next chunk.
                chunkRemaining = 0L
                if (resourceLength == C.LENGTH_UNSET.toLong()) return C.RESULT_END_OF_INPUT
                continue
            }
            position += read
            chunkRemaining -= read
            bytesTransferred(read)
            return read
        }
    }

    override fun getUri(): Uri? = upstream?.uri ?: dataSpec?.uri

    override fun getResponseHeaders(): Map<String, List<String>> =
        upstream?.responseHeaders ?: emptyMap()

    override fun close() {
        closeUpstream()
        dataSpec = null
        if (opened) {
            opened = false
            transferEnded()
        }
    }

    private fun effectiveEnd(): Long = when {
        requestEnd != C.LENGTH_UNSET.toLong() && resourceLength != C.LENGTH_UNSET.toLong() ->
            min(requestEnd, resourceLength)

        requestEnd != C.LENGTH_UNSET.toLong() -> requestEnd
        else -> resourceLength
    }

    /** Opens the next bounded range at [position]. Returns false when there is nothing left. */
    private fun openChunk(): Boolean {
        val spec = dataSpec ?: return false
        val end = effectiveEnd()
        val length = if (end == C.LENGTH_UNSET.toLong()) chunkSize else min(chunkSize, end - position)
        if (length <= 0L) return false
        val source = upstreamFactory.createDataSource()
        val opened = source.open(
            spec.buildUpon()
                .setPosition(position)
                .setLength(length)
                .build()
        )
        upstream = source
        chunkRemaining = if (opened == C.LENGTH_UNSET.toLong()) length else min(opened, length)
        if (resourceLength == C.LENGTH_UNSET.toLong()) {
            resourceLength = parseResourceLength(source.responseHeaders)
        }
        return true
    }

    private fun closeUpstream() {
        try {
            upstream?.close()
        } finally {
            upstream = null
            chunkRemaining = 0L
        }
    }

    companion object {
        const val DEFAULT_CHUNK_SIZE = 1L shl 20 // 1 MB

        // "Content-Range: bytes 0-1048575/22757543" -> 22757543
        private fun parseResourceLength(headers: Map<String, List<String>>): Long {
            val value = headers.entries
                .firstOrNull { it.key.equals("Content-Range", ignoreCase = true) }
                ?.value?.firstOrNull()
                ?: return C.LENGTH_UNSET.toLong()
            return value.substringAfterLast('/', "").trim().toLongOrNull()
                ?: C.LENGTH_UNSET.toLong()
        }
    }
}
