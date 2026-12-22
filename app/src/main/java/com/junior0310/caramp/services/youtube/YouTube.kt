package com.junior0310.caramp.services.youtube

import android.net.Uri
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.groove.Song
import com.junior0310.caramp.utils.Logger
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.StreamingService
import org.schabi.newpipe.extractor.services.youtube.YoutubeJavaScriptPlayerManager
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import org.schabi.newpipe.extractor.services.youtube.linkHandler.YoutubeSearchQueryHandlerFactory
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.util.concurrent.TimeUnit

/**
 * BigCar: YouTube search and playback, through NewPipeExtractor (no ads, no Google account).
 * Everything shared with SoundCloud lives in [NewPipeSource].
 *
 * Results are songs with id `yt:<videoId>` and uri `caramp-yt://<videoId>`.
 */
class YouTube(core: Core) : NewPipeSource(core) {
    override val tag get() = TAG
    override val idPrefix get() = ID_PREFIX
    override val service: StreamingService get() = ServiceList.YouTube
    override val filePrefix get() = "youtube"
    // BigCar: Songs and Albums use YouTube Music's search; every result is still a YouTube video id,
    // so it plays, saves and goes to the TV like any other video.
    override val kinds = listOf(SearchKind.Videos, SearchKind.Songs, SearchKind.Playlists, SearchKind.Albums)
    override val searchKindSetting get() = core.settings.youtubeSearchKind
    override val thumbnailAspect get() = 16f / 9f

    init {
        loadStored()
    }

    // BigCar: also drop the extractor's cached JavaScript player (signature / throttling functions)
    // and client version; stale ones make YouTube answer 403 to every link until a restart.
    override fun resetSession() {
        super.resetSession()
        val now = System.currentTimeMillis()
        if (now - lastReset < MIN_RESET_GAP_MS) return
        lastReset = now
        Logger.warn(TAG, "resetting the YouTube session after a refused link")
        YoutubeJavaScriptPlayerManager.clearAllCaches()
        YoutubeParsingHelper.resetClientVersion()
    }

    @Volatile
    private var lastReset = 0L

    override fun filterOf(kind: SearchKind) = when (kind) {
        SearchKind.Videos -> YoutubeSearchQueryHandlerFactory.VIDEOS
        SearchKind.Songs -> YoutubeSearchQueryHandlerFactory.MUSIC_SONGS
        SearchKind.Playlists -> YoutubeSearchQueryHandlerFactory.PLAYLISTS
        SearchKind.Albums -> YoutubeSearchQueryHandlerFactory.MUSIC_ALBUMS
    }

    override fun urlOf(key: String) = "https://www.youtube.com/watch?v=$key"

    override fun keyOf(item: StreamInfoItem): String? = ServiceList.YouTube.streamLHFactory.getId(item.url)

    override fun uriOf(key: String): Uri = Uri.parse("$SCHEME://$key")

    /**
     * Picks the best H.264 MP4 video up to 1080p (hardware-decodable on the head unit) plus the best
     * AAC audio of the original track.
     */
    override fun pickStreams(key: String, info: StreamInfo): Streams {
        val video = info.videoOnlyStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl }
            .filter { it.format == MediaFormat.MPEG_4 && it.height in 1..MAX_VIDEO_HEIGHT }
            .maxByOrNull { it.height }
        val audioCandidates = info.audioStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.isUrl }
        val originalTrack = audioCandidates.filter {
            it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL
        }.ifEmpty { audioCandidates }
        val audio = originalTrack.filter { it.format == MediaFormat.M4A }
            .ifEmpty { originalTrack }
            .maxByOrNull { it.averageBitrate }
            ?: throw IllegalStateException("no playable audio stream for $key")

        return Streams(
            videoUrl = video?.content,
            audioUrl = audio.content,
            expiresAt = expiryOf(audio.content),
            audioSuffix = audio.format?.suffix,
        )
    }

    private fun expiryOf(url: String): Long {
        val expireSeconds = Uri.parse(url).getQueryParameter("expire")?.toLongOrNull()
        val fallback = System.currentTimeMillis() + TimeUnit.HOURS.toMillis(4)
        val fromUrl = expireSeconds?.let { it * 1000L } ?: return fallback
        // Re-resolve a little before YouTube rejects the URL.
        return fromUrl - TimeUnit.MINUTES.toMillis(15)
    }

    companion object {
        private const val TAG = "YouTube"
        const val SCHEME = "caramp-yt"
        const val ID_PREFIX = "yt:"
        private const val MAX_VIDEO_HEIGHT = 1080
        private const val MIN_RESET_GAP_MS = 20_000L

        fun isYouTube(uri: Uri) = uri.scheme == SCHEME
        fun isYouTube(song: Song) = song.id.startsWith(ID_PREFIX)
        fun videoIdOf(uri: Uri): String = uri.host ?: uri.schemeSpecificPart.trimStart('/')
    }
}
