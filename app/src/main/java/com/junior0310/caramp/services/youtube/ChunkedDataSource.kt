package com.junior0310.caramp.services.youtube

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import android.os.SystemClock
import com.junior0310.caramp.utils.Logger
import java.util.concurrent.ConcurrentHashMap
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
    private val links: Links? = null,
) : BaseDataSource(true) {
    class Factory(
        private val upstreamFactory: DataSource.Factory,
        private val chunkSize: Long = DEFAULT_CHUNK_SIZE,
        refresher: LinkRefresher? = null,
    ) : DataSource.Factory {
        private val links = refresher?.let { Links(it) }
        override fun createDataSource() = ChunkedDataSource(upstreamFactory, chunkSize, links)
    }

    /**
     * BigCar: gives a fresh link for the same stream when the server refuses one (HTTP 403).
     * YouTube binds each link to the IP that resolved it, so after the connection drops and comes
     * back (new IP) every further range was refused and the buffer stopped growing until it ran out.
     * Called on the loading thread; may block. Returns null when there is no equivalent link.
     */
    fun interface LinkRefresher {
        fun refresh(refused: Uri): Uri?
    }

    /** BigCar: original link -> its latest replacement, shared by every source of one player load. */
    class Links(private val refresher: LinkRefresher) {
        private val replaced = ConcurrentHashMap<String, Uri>()
        private val lastRefresh = ConcurrentHashMap<String, Long>()

        fun current(original: Uri): Uri = replaced[original.toString()] ?: original

        /** A new link for [original], at most once per [MIN_REFRESH_GAP_MS]; null if none. */
        fun refresh(original: Uri): Uri? {
            val key = original.toString()
            val now = SystemClock.elapsedRealtime()
            val last = lastRefresh[key]
            if (last != null && now - last < MIN_REFRESH_GAP_MS) return null
            lastRefresh[key] = now
            val fresh = try {
                refresher.refresh(original)
            } catch (err: Throwable) {
                Logger.warn(TAG, "could not refresh a refused link", err)
                null
            } ?: return null
            replaced[key] = fresh
            Logger.warn(TAG, "refused link replaced; loading continues")
            return fresh
        }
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
        var source = upstreamFactory.createDataSource()
        val chunk = spec.buildUpon().setPosition(position).setLength(length)
        val opened = try {
            source.open(chunk.setUri(links?.current(spec.uri) ?: spec.uri).build())
        } catch (err: HttpDataSource.InvalidResponseCodeException) {
            // BigCar: a refused link: continue at the same byte with a fresh link of the stream.
            val fresh = if (err.responseCode == 403) links?.refresh(spec.uri) else null
            if (fresh == null) throw err
            runCatching { source.close() }
            source = upstreamFactory.createDataSource()
            source.open(chunk.setUri(fresh).build())
        }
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
        private const val TAG = "ChunkedDataSource"
        private const val MIN_REFRESH_GAP_MS = 10_000L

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
