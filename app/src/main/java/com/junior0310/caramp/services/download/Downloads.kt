package com.junior0310.caramp.services.download

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.DocumentsContract
import android.webkit.MimeTypeMap
import android.widget.Toast
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.groove.Song
import com.junior0310.caramp.services.youtube.NewPipeSource
import com.junior0310.caramp.utils.Logger
import com.junior0310.metaphony.AudioMetadataParser
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext

/**
 * BigCar: downloads a YouTube / SoundCloud song into a folder of the local library, as audio only
 * (.m4a as served, no re-encoding; SoundCloud may give .mp3) or as the full video (.mp4: the same
 * H.264 video up to 1080p that is played, plus the AAC audio).
 *
 * One download at a time, in order. Each one:
 * 1. resolves fresh stream URLs ([NewPipeSource.resolveDownload]);
 * 2. fetches them into the cache dir in 1 MB ranges (YouTube throttles open-ended requests; the
 *    same trick as ChunkedDataSource), or joins the segments of an HLS playlist;
 * 3. remuxes with MediaMuxer: video + audio into one .mp4, or YouTube's fragmented (DASH) .m4a
 *    into a plain one, so every player and TagLib see its real length;
 * 4. tags title, artist and cover (metaphony / TagLib);
 * 5. copies it into the chosen folder (SAF document, write grant persisted by the folder picker)
 *    and adds that one file to the library ([com.junior0310.caramp.services.groove.MediaExposer.addFile]).
 *
 * While there is work, [DownloadService] keeps the process in the foreground, with the progress
 * notification ([DownloadNotifier]).
 */
class Downloads(private val core: Core) {
    enum class Kind { Audio, Video }

    data class Job(
        val id: Int,
        val songId: String,
        val title: String,
        val kind: Kind,
        val folder: Uri,
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val queue = Channel<Job>(Channel.UNLIMITED)
    private val pending = AtomicInteger(0)
    private val ids = AtomicInteger(1)
    private val main = Handler(Looper.getMainLooper())
    val notifier = DownloadNotifier(core)

    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    init {
        scope.launch {
            for (job in queue) run(job)
        }
    }

    /** Queues [song] (a YouTube / SoundCloud song) for download into the document [folder]. */
    fun enqueue(song: Song, kind: Kind, folder: Uri) {
        val job = Job(ids.getAndIncrement(), song.id, song.title, kind, folder)
        pending.incrementAndGet()
        notifier.prepare()
        notifier.progress(job.title, -1f, pending.get())
        DownloadService.start(core.applicationContext)
        queue.trySend(job)
    }

    // BigCar: what the current download is doing, named in the failure message.
    @Volatile
    private var step = "start"

    private suspend fun run(job: Job) {
        step = "resolve"
        val work = File(core.applicationContext.cacheDir, "downloads/${job.id}")
        work.deleteRecursively()
        work.mkdirs()
        try {
            val source = core.newPipeSourceOf(job.songId)
                ?: throw IllegalStateException("not an online song: ${job.songId}")
            val key = job.songId.removePrefix(source.idPrefix)
            // BigCar: a refused link (stale session) resets the source's session and starts over
            // once with fresh links, which is what closing and reopening the app used to fix.
            try {
                download(job, source, key, work)
            } catch (err: Refused) {
                Logger.warn(TAG, "link refused for ${job.songId}; new session, starting over")
                source.resetSession()
                work.listFiles()?.forEach { it.delete() }
                download(job, source, key, work)
            }
        } catch (err: Throwable) {
            Logger.error(TAG, "download ${job.songId} failed at $step", err)
            // BigCar: the step and the error go into the message, so a failure in the car can be
            // diagnosed without a log (R8 renames classes, so the message is what is readable).
            val reason = "$step: ${err.message ?: err.javaClass.simpleName}".take(160)
            notifier.finished(job.id, "${job.title} ($reason)", ok = false)
            toast(core.t.DownloadFailedX("${job.title} ($reason)"))
        } finally {
            work.deleteRecursively()
            if (pending.decrementAndGet() == 0) DownloadService.stop(core.applicationContext)
        }
    }

    /** One attempt: resolve fresh links, fetch, assemble, tag and save. */
    private suspend fun download(job: Job, source: NewPipeSource, key: String, work: File) {
        step = "resolve"
        val info = source.resolveDownload(key)
        val streams = info.streams
        val title = info.title.ifBlank { job.title }
        val report = { p: Float -> notifier.progress(title, p, pending.get()) }

        val withVideo = job.kind == Kind.Video && streams.videoUrl != null
        val audioSuffix = streams.audioSuffix ?: "m4a"
        val audio = File(work, "audio.$audioSuffix")
        if (withVideo) {
            // The video is most of the bytes: it gets most of the bar.
            val video = File(work, "video.mp4")
            step = "video"
            fetch(streams.videoUrl!!, video) { report(it * VIDEO_SHARE) }
            step = "audio"
            fetch(streams.audioUrl, audio) { report(VIDEO_SHARE + it * (1f - VIDEO_SHARE)) }
            if (audioSuffix != "m4a") {
                throw IllegalStateException("audio $audioSuffix cannot go into an mp4")
            }
            report(-1f)
            step = "mux"
            val out = File(work, "out.mp4")
            mux(listOf(video, audio), out)
            finish(job, info, out, "video/mp4")
        } else {
            step = if (streams.hls) "hls" else "audio"
            if (streams.hls) fetchHls(streams.audioUrl, audio, report)
            else fetch(streams.audioUrl, audio, report)
            report(-1f)
            val out = if (audioSuffix == "m4a") {
                val plain = File(work, "out.m4a")
                try {
                    mux(listOf(audio), plain)
                    plain
                } catch (err: Exception) {
                    Logger.warn(TAG, "remux failed, keeping the file as served", err)
                    audio
                }
            } else {
                audio
            }
            finish(job, info, out, if (out.extension == "m4a") "audio/mp4" else mimeOf(out.extension))
        }
    }

    private suspend fun finish(job: Job, info: NewPipeSource.DownloadInfo, file: File, mime: String) {
        val title = info.title.ifBlank { job.title }
        val cover = info.thumbnailUrl?.let { coverJpeg(it) }
        try {
            val tagged = AudioMetadataParser.write(
                file.path,
                title,
                info.uploader,
                cover?.let { "image/jpeg" },
                cover,
            )
            if (!tagged) Logger.warn(TAG, "could not tag ${file.name}")
        } catch (err: Throwable) {
            Logger.warn(TAG, "tagging failed", err)
        }
        val name = "${fileName(info.uploader, title)}.${file.extension}"
        step = "save"
        val uri = save(file, job.folder, name, mime)
        step = "library"
        try {
            core.groove.exposer.addFile(uri)
        } catch (err: Exception) {
            Logger.warn(TAG, "could not add the download to the library", err)
        }
        notifier.finished(job.id, title, ok = true)
        toast(core.t.DownloadDoneX(title))
    }

    // ---- Network ----

    /** BigCar: the server refused the link itself (403): retrying the same link is pointless. */
    private class Refused(message: String) : IOException(message)

    /** BigCar: what a refused stream link was and what the server said (no signatures logged). */
    private fun logRefusal(url: String, response: Response) {
        val uri = Uri.parse(url)
        val params = listOf("c", "itag", "mime", "clen", "source", "expire", "ip", "ratebypass", "pot", "n")
            .joinToString(" ") { "$it=${uri.getQueryParameter(it)?.take(24)}" }
        val headers = response.headers.joinToString("; ") { "${it.first}: ${it.second.take(80)}" }
        val body = runCatching { response.peekBody(300).string() }.getOrNull()
        Logger.warn(TAG, "403 from ${uri.host} ${response.protocol} $params")
        Logger.warn(TAG, "403 headers: $headers")
        Logger.warn(TAG, "403 body: $body")
    }

    /** Fetches [url] into [to] in [CHUNK]-byte ranges, retrying each range a few times. */
    private suspend fun fetch(url: String, to: File, onProgress: (Float) -> Unit) {
        var total = -1L
        var position = 0L
        to.outputStream().use { out ->
            while (total < 0 || position < total) {
                coroutineContext.ensureActive()
                val end = position + CHUNK - 1
                var read = 0L
                var done = false
                val request = Request.Builder()
                    .url(url)
                    .header("User-Agent", NewPipeSource.USER_AGENT)
                    .header("Range", "bytes=$position-$end")
                    .build()
                retry {
                    http.newCall(request).execute().use { response ->
                        if (response.code == 403) {
                            logRefusal(url, response)
                            throw Refused("HTTP 403 at byte $position")
                        }
                        if (response.code == 416 && position > 0) {
                            done = true
                            return@retry
                        }
                        if (!response.isSuccessful) {
                            throw IOException("HTTP ${response.code} at byte $position")
                        }
                        val body = response.body ?: throw IOException("empty body")
                        if (response.code == 200) {
                            // The server ignored the range: the body is the whole file.
                            read = body.byteStream().copyTo(out)
                            position = read
                            total = read
                            done = true
                            return@retry
                        }
                        total = response.header("Content-Range")
                            ?.substringAfterLast('/')
                            ?.toLongOrNull()
                            ?: -1L
                        read = body.byteStream().copyTo(out)
                    }
                }
                if (done) break
                position += read
                if (read == 0L || (total < 0 && read < CHUNK)) break
                if (total > 0) onProgress(position.toFloat() / total)
            }
        }
        if (position == 0L) throw IOException("nothing downloaded")
    }

    /** Joins the segments of an HLS playlist (following a master playlist's first variant). */
    private suspend fun fetchHls(url: String, to: File, onProgress: (Float) -> Unit) {
        var playlistUrl = url
        var lines = text(playlistUrl).lines().map { it.trim() }
        if (lines.any { it.startsWith("#EXT-X-STREAM-INF") }) {
            val variant = lines.first { it.isNotEmpty() && !it.startsWith("#") }
            playlistUrl = resolve(playlistUrl, variant)
            lines = text(playlistUrl).lines().map { it.trim() }
        }
        if (lines.any { it.startsWith("#EXT-X-KEY") && !it.contains("METHOD=NONE") }) {
            throw IOException("encrypted HLS")
        }
        val init = lines.firstOrNull { it.startsWith("#EXT-X-MAP") }
            ?.let { Regex("URI=\"([^\"]+)\"").find(it)?.groupValues?.get(1) }
        val segments = lines.filter { it.isNotEmpty() && !it.startsWith("#") }
        if (segments.isEmpty()) throw IOException("empty HLS playlist")
        to.outputStream().use { out ->
            init?.let { out.write(bytes(resolve(playlistUrl, it))) }
            segments.forEachIndexed { index, segment ->
                coroutineContext.ensureActive()
                out.write(bytes(resolve(playlistUrl, segment)))
                onProgress((index + 1f) / segments.size)
            }
        }
    }

    private fun resolve(base: String, ref: String): String =
        base.toHttpUrl().resolve(ref)?.toString() ?: ref

    private suspend fun text(url: String) = String(bytes(url))

    private suspend fun bytes(url: String): ByteArray {
        var result = ByteArray(0)
        retry {
            val request = Request.Builder()
                .url(url)
                .header("User-Agent", NewPipeSource.USER_AGENT)
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
                result = response.body?.bytes() ?: throw IOException("empty body")
            }
        }
        return result
    }

    private suspend fun retry(block: () -> Unit) {
        var attempt = 0
        while (true) {
            coroutineContext.ensureActive()
            try {
                block()
                return
            } catch (err: IOException) {
                if (err is Refused || ++attempt >= RETRIES) throw err
                Logger.warn(TAG, "retrying after ${err.message}")
                kotlinx.coroutines.delay(1000L * attempt)
            }
        }
    }

    /** The cover, re-encoded as JPEG (YouTube may serve WebP, which MP4 / ID3 covers can't hold). */
    private fun coverJpeg(url: String): ByteArray? = try {
        val request = Request.Builder().url(url).header("User-Agent", NewPipeSource.USER_AGENT).build()
        val raw = http.newCall(request).execute().use { it.body?.bytes() }
        val bitmap = raw?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
        bitmap?.let {
            ByteArrayOutputStream().also { out -> it.compress(Bitmap.CompressFormat.JPEG, 90, out) }
                .toByteArray()
        }
    } catch (err: Exception) {
        Logger.warn(TAG, "no cover", err)
        null
    }

    // ---- Files ----

    /**
     * Copies the first audio / video track of each input into one MP4, interleaved by time.
     * Also turns a fragmented (DASH) file into a plain one.
     */
    private fun mux(inputs: List<File>, out: File) {
        val extractors = mutableListOf<MediaExtractor>()
        val muxer = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var started = false
        try {
            val tracks = inputs.map { file ->
                val extractor = MediaExtractor().also { extractors.add(it) }
                extractor.setDataSource(file.path)
                val index = (0 until extractor.trackCount).first {
                    val mime = extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) ?: ""
                    mime.startsWith("audio/") || mime.startsWith("video/")
                }
                extractor.selectTrack(index)
                extractor to muxer.addTrack(extractor.getTrackFormat(index))
            }
            muxer.start()
            started = true
            val buffer = ByteBuffer.allocate(MUX_BUFFER)
            val info = MediaCodec.BufferInfo()
            while (true) {
                // The track whose next sample comes first in time.
                val (extractor, track) = tracks
                    .filter { it.first.sampleTime >= 0 }
                    .minByOrNull { it.first.sampleTime }
                    ?: break
                val size = extractor.readSampleData(buffer, 0)
                if (size < 0) {
                    extractor.unselectTrack(extractor.sampleTrackIndex.coerceAtLeast(0))
                    continue
                }
                info.offset = 0
                info.size = size
                info.presentationTimeUs = extractor.sampleTime
                info.flags = if (extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else {
                    0
                }
                muxer.writeSampleData(track, buffer, info)
                extractor.advance()
            }
        } finally {
            try {
                if (started) muxer.stop()
            } finally {
                muxer.release()
                extractors.forEach { it.release() }
            }
        }
    }

    /** Creates [name] in the document [folder] and copies [file] into it. */
    private fun save(file: File, folder: Uri, name: String, mime: String): Uri {
        val resolver = core.applicationContext.contentResolver
        val uri = DocumentsContract.createDocument(resolver, folder, mime, name)
            ?: throw IOException("could not create $name")
        try {
            resolver.openOutputStream(uri)?.use { out ->
                file.inputStream().use { it.copyTo(out) }
            } ?: throw IOException("could not write $name")
        } catch (err: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, uri) }
            throw err
        }
        return uri
    }

    private fun toast(text: String) {
        main.post { Toast.makeText(core.applicationContext, text, Toast.LENGTH_LONG).show() }
    }

    companion object {
        private const val TAG = "Downloads"
        private const val CHUNK = 1L shl 20 // 1 MB, same as ChunkedDataSource
        private const val RETRIES = 4
        private const val VIDEO_SHARE = 0.85f
        private const val MUX_BUFFER = 4 shl 20

        private fun mimeOf(extension: String) =
            MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "audio/$extension"

        /**
         * "Artist - Title", without characters file systems refuse. Titles that already read
         * "Artist - Song" (common on YouTube) are kept as they are.
         */
        fun fileName(uploader: String?, title: String): String {
            val base = when {
                uploader.isNullOrBlank() || title.contains(" - ") -> title
                else -> "$uploader - $title"
            }
            return base.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
                .take(120)
                .ifEmpty { "download" }
        }
    }
}
