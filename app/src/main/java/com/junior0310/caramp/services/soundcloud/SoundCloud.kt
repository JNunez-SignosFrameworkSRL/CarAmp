package com.junior0310.caramp.services.soundcloud

import android.net.Uri
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.groove.Song
import com.junior0310.caramp.services.youtube.NewPipeSource
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.services.soundcloud.linkHandler.SoundcloudSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.TimeUnit

/**
 * BigCar: SoundCloud search and playback through NewPipeExtractor, the same way as YouTube (see
 * [NewPipeSource]): no account, audio only.
 *
 * Results are songs with id `sc:<permalink path>` (e.g. `sc:artist/track`), taken from the track's
 * URL: NewPipe's own SoundCloud id needs one network call per track. The uri is
 * `caramp-sc://track/<path, encoded>`.
 *
 * SoundCloud serves most tracks only as HLS now (progressive MP3 is being phased out), so the
 * engine plays either (in 2026-12 every track tested was HLS AAC 96k, fMP4 segments). "Go+" tracks
 * only give a 30 s preview to apps without a subscription, so they are hidden ([accepts]).
 */
class SoundCloud(core: Core) : NewPipeSource(core) {
    override val tag get() = TAG
    override val idPrefix get() = ID_PREFIX
    override val service: StreamingService get() = ServiceList.SoundCloud
    override val filePrefix get() = "soundcloud"
    override val kinds = listOf(SearchKind.Songs, SearchKind.Playlists)
    override val searchKindSetting get() = core.settings.soundcloudSearchKind
    // SoundCloud artwork is square.
    override val thumbnailAspect get() = 1f

    init {
        loadStored()
    }

    override fun filterOf(kind: SearchKind) = when (kind) {
        SearchKind.Playlists, SearchKind.Albums -> SoundcloudSearchQueryHandlerFactory.PLAYLISTS
        SearchKind.Videos, SearchKind.Songs -> SoundcloudSearchQueryHandlerFactory.TRACKS
    }

    override fun urlOf(key: String) = "https://soundcloud.com/$key"

    override fun keyOf(item: StreamInfoItem): String? {
        val uri = Uri.parse(item.url)
        if (uri.host?.endsWith("soundcloud.com") != true) return null
        return uri.path?.trim('/')?.takeIf { it.contains('/') }
    }

    override fun uriOf(key: String): Uri = Uri.parse("$SCHEME://track/${Uri.encode(key)}")

    // BigCar: "Go+" tracks (most big-label releases) only play a 30 s preview without a
    // subscription, and SoundCloud reports them as exactly 30 s long. They are left out of the
    // lists: a song that stops after 30 s in the car looks broken.
    override fun accepts(item: StreamInfoItem) = item.duration != PREVIEW_SECONDS

    /**
     * Progressive MP3 when SoundCloud still offers it (plain HTTP, seeks anywhere), else HLS: AAC
     * first (best quality), then MP3, then anything else.
     */
    override fun pickStreams(key: String, info: StreamInfo): Streams {
        val usable = info.audioStreams.filter { it.isUrl }
        val progressive = usable
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .maxByOrNull { it.averageBitrate }
        val hls = usable
            .filter { it.deliveryMethod == DeliveryMethod.HLS }
            .sortedWith(
                compareBy<org.schabi.newpipe.extractor.stream.AudioStream> {
                    when (it.format) {
                        MediaFormat.M4A -> 0
                        MediaFormat.MP3 -> 1
                        else -> 2
                    }
                }.thenByDescending { it.averageBitrate }
            )
            .firstOrNull()
        val audio = progressive ?: hls
            ?: throw IllegalStateException("no playable audio stream for $key")
        return Streams(
            videoUrl = null,
            audioUrl = audio.content,
            expiresAt = expiryOf(audio.content),
            hls = audio.deliveryMethod == DeliveryMethod.HLS,
            audioSuffix = audio.format?.suffix,
        )
    }

    // BigCar: a download joins HLS segments into one file; MP3 segments join into a plain MP3,
    // so MP3 is preferred there (playback prefers M4A).
    override fun pickDownload(key: String, info: StreamInfo): Streams {
        val usable = info.audioStreams.filter { it.isUrl }
        val audio = usable
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
            .maxByOrNull { it.averageBitrate }
            ?: usable.filter { it.deliveryMethod == DeliveryMethod.HLS }
                .sortedWith(
                    compareBy<org.schabi.newpipe.extractor.stream.AudioStream> {
                        when (it.format) {
                            MediaFormat.MP3 -> 0
                            MediaFormat.M4A -> 1
                            else -> 2
                        }
                    }.thenByDescending { it.averageBitrate }
                )
                .firstOrNull()
            ?: throw IllegalStateException("no downloadable audio stream for $key")
        return Streams(
            videoUrl = null,
            audioUrl = audio.content,
            expiresAt = expiryOf(audio.content),
            hls = audio.deliveryMethod == DeliveryMethod.HLS,
            audioSuffix = audio.format?.suffix,
        )
    }

    // The signed CDN URLs carry "expires" (seconds). Re-resolving is cheap, so never cache long.
    private fun expiryOf(url: String): Long {
        val now = System.currentTimeMillis()
        val cap = now + TimeUnit.MINUTES.toMillis(MAX_CACHE_MINUTES)
        val query = Uri.parse(url)
        val expires = (query.getQueryParameter("expires") ?: query.getQueryParameter("Expires"))
            ?.toLongOrNull()
            ?: return cap
        return minOf(cap, expires * 1000L - TimeUnit.MINUTES.toMillis(1))
    }

    companion object {
        private const val TAG = "SoundCloud"
        const val SCHEME = "caramp-sc"
        const val ID_PREFIX = "sc:"
        private const val MAX_CACHE_MINUTES = 10L
        private const val PREVIEW_SECONDS = 30L

        fun isSoundCloud(uri: Uri) = uri.scheme == SCHEME
        fun isSoundCloud(song: Song) = song.id.startsWith(ID_PREFIX)
        fun keyOf(uri: Uri): String = uri.lastPathSegment.orEmpty()
    }
}
