package com.junior0310.caramp.services.remote

import android.app.UiModeManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.radio.Radio
import com.junior0310.caramp.services.stations.Stations
import com.junior0310.caramp.utils.Logger
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.encodeToString
import kotlinx.serialization.decodeFromString
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.net.URLDecoder
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random

// BigCar: phone remote control, box side. A tiny HTTP server (one request per connection) that
// CarAmp on a phone uses to see and drive what this device plays. It is announced on the Wi-Fi with
// NSD (mDNS, "_caramp._tcp") so phones find it without typing an address. A phone pairs once with
// a 4-digit code shown on the TV and then sends a token with every call. Radio / queue calls run on
// the main thread, like the rest of the app.
class RemoteServer(private val core: Core) {
    private val main = Handler(Looper.getMainLooper())
    private val json = RemoteProtocol.json
    private var serverSocket: ServerSocket? = null
    private var executor: ExecutorService? = null
    private var nsdListener: NsdManager.RegistrationListener? = null
    private var wrongCodes = 0
    private val clearCode = Runnable { _pairingCode.value = null }

    // The code shown on the TV while a phone is pairing (null = nothing to show).
    private val _pairingCode = MutableStateFlow<String?>(null)
    val pairingCode = _pairingCode.asStateFlow()

    // The song a phone just sent to play here: the UI opens Now Playing for it (fullscreen if it is
    // a video), so the TV shows the picture without touching it.
    private val _opened = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val opened = _opened.asSharedFlow()

    // True while a phone drives this device: the TV then shows only the picture (fullscreen video or
    // spectrum, no controls), following the song. Cleared when someone leaves fullscreen on the TV.
    private val _presenting = MutableStateFlow(false)
    val presenting = _presenting.asStateFlow()

    fun stopPresenting() {
        _presenting.value = false
    }

    private val _port = MutableStateFlow<Int?>(null)
    val port = _port.asStateFlow()

    val deviceId: String
        get() = core.settings.remoteDeviceId.value ?: UUID.randomUUID().toString().also {
            core.settings.remoteDeviceId.setValue(it)
        }

    val deviceName: String
        get() = Settings.Global.getString(
            core.applicationContext.contentResolver,
            Settings.Global.DEVICE_NAME,
        )?.takeIf { it.isNotBlank() } ?: Build.MODEL

    @Synchronized
    fun start() {
        if (serverSocket != null) return
        val socket = try {
            ServerSocket(RemoteProtocol.DEFAULT_PORT)
        } catch (err: IOException) {
            Logger.warn(TAG, "port ${RemoteProtocol.DEFAULT_PORT} busy, using any", err)
            ServerSocket(0)
        }
        serverSocket = socket
        val pool = Executors.newCachedThreadPool { r -> Thread(r, "CarAmpRemote").apply { isDaemon = true } }
        executor = pool
        _port.value = socket.localPort
        pool.execute { acceptLoop(socket, pool) }
        register(socket.localPort)
        Log.d(LOG_TAG, "listening on ${socket.localPort}")
    }

    @Synchronized
    fun stop() {
        unregister()
        try {
            serverSocket?.close()
        } catch (_: IOException) {
        }
        serverSocket = null
        executor?.shutdownNow()
        executor = null
        _port.value = null
        main.removeCallbacks(clearCode)
        _pairingCode.value = null
    }

    private fun acceptLoop(socket: ServerSocket, pool: ExecutorService) {
        while (!socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (_: IOException) {
                break
            }
            try {
                pool.execute { handle(client) }
            } catch (_: Exception) {
                client.close()
            }
        }
    }

    // --- NSD -------------------------------------------------------------------------------

    private fun register(port: Int) {
        val nsd = core.applicationContext.getSystemService(NsdManager::class.java) ?: return
        val info = NsdServiceInfo().apply {
            serviceName = deviceName
            serviceType = RemoteProtocol.SERVICE_TYPE
            setPort(port)
            setAttribute(RemoteProtocol.TXT_ID, deviceId)
        }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) {
                Log.d(LOG_TAG, "announced as ${info.serviceName}")
            }

            override fun onRegistrationFailed(info: NsdServiceInfo, code: Int) {
                Logger.warn(TAG, "announce failed: $code")
            }

            override fun onServiceUnregistered(info: NsdServiceInfo) {}
            override fun onUnregistrationFailed(info: NsdServiceInfo, code: Int) {}
        }
        try {
            nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener)
            nsdListener = listener
        } catch (err: Exception) {
            Logger.warn(TAG, "announce failed", err)
        }
    }

    private fun unregister() {
        val listener = nsdListener ?: return
        nsdListener = null
        try {
            core.applicationContext.getSystemService(NsdManager::class.java)?.unregisterService(listener)
        } catch (err: Exception) {
            Logger.warn(TAG, "unannounce failed", err)
        }
    }

    // --- HTTP ------------------------------------------------------------------------------

    private class Request(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String>,
        val body: String,
    )

    private fun handle(socket: Socket) {
        socket.use {
            try {
                it.soTimeout = SOCKET_TIMEOUT_MS
                val request = readRequest(it.getInputStream()) ?: return
                route(request, it.getOutputStream())
            } catch (err: Exception) {
                Logger.warn(TAG, "request failed", err)
                try {
                    respond(it.getOutputStream(), 500, "text/plain", ByteArray(0))
                } catch (_: Exception) {
                }
            }
        }
    }

    private fun route(request: Request, out: OutputStream) {
        val key = "${request.method} ${request.path}"
        when (key) {
            "GET /info" -> respondJson(out, json.encodeToString(RemoteInfo(deviceId, deviceName)))
            "POST /pair/request" -> {
                onMain { showPairingCode() }
                respondJson(out, "{}")
            }

            "POST /pair" -> pair(request, out)
            else -> {
                val token = request.headers[RemoteProtocol.TOKEN_HEADER.lowercase()] ?: request.query["t"]
                if (token == null || token !in tokens()) {
                    respond(out, 401, "text/plain", ByteArray(0))
                    return
                }
                when (key) {
                    "GET /state" -> respondJson(out, json.encodeToString(onMain { linkPolled(); state() }))
                    "POST /cmd" -> {
                        val command = json.decodeFromString<RemoteCommand>(request.body)
                        respondJson(out, json.encodeToString(onMain { execute(command); state() }))
                    }

                    "POST /play" -> {
                        val play = json.decodeFromString<RemotePlay>(request.body)
                        respondJson(out, json.encodeToString(onMain { play(play); state() }))
                    }

                    // BigCar: the phone mirrors the box's queue, and keeps it in step with its own.
                    "GET /queue" -> respondJson(out, json.encodeToString(onMain { queue() }))
                    "POST /queue" -> {
                        val play = json.decodeFromString<RemotePlay>(request.body)
                        respondJson(out, json.encodeToString(onMain { syncQueue(play); state() }))
                    }

                    "GET /art" -> artwork(request.query["s"], out)
                    else -> respond(out, 404, "text/plain", ByteArray(0))
                }
            }
        }
    }

    private fun readRequest(input: InputStream): Request? {
        val requestLine = readLine(input) ?: return null
        val parts = requestLine.split(' ')
        if (parts.size < 2) return null
        val headers = mutableMapOf<String, String>()
        while (true) {
            val line = readLine(input) ?: break
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        val length = headers["content-length"]?.toIntOrNull()?.coerceIn(0, MAX_BODY_BYTES) ?: 0
        val body = ByteArray(length)
        var read = 0
        while (read < length) {
            val n = input.read(body, read, length - read)
            if (n < 0) break
            read += n
        }
        val target = parts[1]
        val query = target.substringAfter('?', "")
            .split('&')
            .filter { it.isNotEmpty() }
            .associate {
                URLDecoder.decode(it.substringBefore('='), "UTF-8") to
                    URLDecoder.decode(it.substringAfter('=', ""), "UTF-8")
            }
        return Request(parts[0], target.substringBefore('?'), query, headers, String(body, 0, read, Charsets.UTF_8))
    }

    private fun readLine(input: InputStream): String? {
        val buffer = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (buffer.size() == 0) null else buffer.toString("ISO-8859-1")
            if (b == '\n'.code) break
            if (b != '\r'.code) buffer.write(b)
            if (buffer.size() > MAX_LINE_BYTES) return null
        }
        return buffer.toString("ISO-8859-1")
    }

    private fun respondJson(out: OutputStream, body: String) =
        respond(out, 200, "application/json; charset=utf-8", body.toByteArray(Charsets.UTF_8))

    private fun respond(
        out: OutputStream,
        status: Int,
        type: String,
        body: ByteArray,
        extraHeaders: Map<String, String> = emptyMap(),
    ) {
        val reason = when (status) {
            200 -> "OK"
            302 -> "Found"
            401 -> "Unauthorized"
            403 -> "Forbidden"
            404 -> "Not Found"
            else -> "Error"
        }
        val head = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $type\r\n")
            append("Content-Length: ${body.size}\r\n")
            append("Cache-Control: no-store\r\n")
            extraHeaders.forEach { (k, v) -> append("$k: $v\r\n") }
            append("Connection: close\r\n\r\n")
        }
        out.write(head.toByteArray(Charsets.ISO_8859_1))
        out.write(body)
        out.flush()
    }

    // --- Pairing ---------------------------------------------------------------------------

    private fun showPairingCode() {
        wrongCodes = 0
        _pairingCode.value = (0 until PAIRING_CODE_DIGITS).joinToString("") { Random.nextInt(10).toString() }
        main.removeCallbacks(clearCode)
        main.postDelayed(clearCode, PAIRING_CODE_TTL_MS)
        // Also as a toast: it shows even when CarAmp is in the background on the TV.
        Toast.makeText(
            core.applicationContext,
            "${core.t.RemotePairCode}: ${_pairingCode.value}",
            Toast.LENGTH_LONG,
        ).show()
    }

    private fun pair(request: Request, out: OutputStream) {
        val pair = json.decodeFromString<RemotePair>(request.body)
        val token = onMain {
            val code = _pairingCode.value
            when {
                code == null -> null
                pair.code.trim() != code -> {
                    // A few wrong tries burn the code; the phone has to ask for a new one.
                    if (++wrongCodes >= MAX_WRONG_CODES) clearCode.run()
                    null
                }

                else -> {
                    main.removeCallbacks(clearCode)
                    clearCode.run()
                    UUID.randomUUID().toString().replace("-", "").also { addToken(it) }
                }
            }
        }
        if (token == null) {
            respond(out, 403, "text/plain", ByteArray(0))
        } else {
            respondJson(out, json.encodeToString(RemotePairResult(token)))
        }
    }

    private fun tokens(): List<String> = try {
        core.settings.remoteTokens.value?.let { json.decodeFromString<List<String>>(it) } ?: emptyList()
    } catch (_: Exception) {
        emptyList()
    }

    private fun addToken(token: String) {
        val list = (listOf(token) + tokens()).take(MAX_TOKENS)
        core.settings.remoteTokens.setValue(json.encodeToString(list))
    }

    /** Forgets every paired phone (they have to pair again with a new code). */
    fun forgetPhones() = core.settings.remoteTokens.setValue(null)

    // --- Playback --------------------------------------------------------------------------

    private fun state(): RemoteState {
        val radio = core.radio
        val songId = radio.queue.currentSongId
        val song = songId?.let { core.groove.song.get(it) }
        val position = radio.currentPlaybackPosition
        return RemoteState(
            songId = songId,
            title = song?.title,
            artist = song?.artists?.joinToString(", ")?.takeIf { it.isNotBlank() },
            playing = radio.isPlaying,
            positionMs = position?.played ?: 0L,
            durationMs = position?.total ?: 0L,
            live = songId?.let { Stations.isStationId(it) } == true,
            canFolder = radio.folderJumpSupported(songId),
            volume = radio.appVolume,
            queueIndex = radio.queue.currentSongIndex,
            queueSize = radio.queue.currentQueue.size,
        )
    }

    private fun execute(command: RemoteCommand) {
        val radio = core.radio
        if (command.action != RemoteCommand.SEEK && command.action != RemoteCommand.VOLUME) {
            startPresenting()
        }
        when (command.action) {
            RemoteCommand.TOGGLE -> when {
                radio.hasPlayer -> radio.shorty.playPause()
                // Nothing loaded: resume the queue, or start the library from its first folder.
                !radio.queue.isEmpty() -> radio.play(
                    Radio.PlayOptions(index = radio.queue.currentSongIndex.coerceAtLeast(0))
                )

                else -> radio.jumpToNextFolder()
            }

            RemoteCommand.PREVIOUS -> radio.shorty.previous()
            RemoteCommand.NEXT -> radio.shorty.skip()
            RemoteCommand.FOLDER_PREVIOUS -> if (radio.canJumpToPreviousFolder()) radio.jumpToPreviousFolder()
            RemoteCommand.FOLDER_NEXT -> if (radio.canJumpToNextFolder()) radio.jumpToNextFolder()
            RemoteCommand.PLAY -> when {
                radio.hasPlayer -> if (!radio.isPlaying) radio.resume()
                !radio.queue.isEmpty() -> radio.play(
                    Radio.PlayOptions(index = radio.queue.currentSongIndex.coerceAtLeast(0))
                )

                else -> {}
            }

            RemoteCommand.PAUSE -> radio.pause()
            RemoteCommand.SEEK -> radio.seek(command.value.toLong().coerceAtLeast(0L))
            RemoteCommand.VOLUME -> radio.setAppVolume(command.value.toFloat())
        }
    }

    // BigCar: a phone in controller mode reads /state every second. The first read after a gap is a
    // new link: the TV goes to the picture (fullscreen video / spectrum) even when the phone sends no
    // /play (it only mirrors what already plays here). Later reads don't restart it, so leaving
    // fullscreen on the TV itself still holds until the next link or command.
    private var lastStateAt = 0L

    private fun linkPolled() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastStateAt > LINK_GAP_MS) startPresenting(force = true)
        lastStateAt = now
    }

    private fun startPresenting(force: Boolean = false) {
        if (_presenting.value && !force) return
        _presenting.value = true
        core.radio.queue.currentSongId?.let { _opened.tryEmit(it) }
    }

    private fun play(play: RemotePlay) {
        val ids = play.items.mapNotNull { core.adoptRemoteItem(it) }
        if (ids.isEmpty()) return
        _presenting.value = true
        val index = play.index.coerceIn(ids.indices)
        core.radio.shorty.playQueue(
            ids,
            Radio.PlayOptions(
                index = index,
                startPosition = play.positionMs.takeIf { it > 0 },
            ),
        )
        _opened.tryEmit(ids[index])
    }

    // BigCar: the queue as the phone needs it to mirror this box (null = a local file of the box).
    private fun queue() = RemoteQueue(
        items = core.radio.queue.currentQueue.toList().map { core.remoteItemOf(it) },
        index = core.radio.queue.currentSongIndex,
    )

    // BigCar: the phone changed its queue (added, removed, reordered). When the song that plays here
    // is still the current one, only the queue around it is replaced, so it keeps playing without a
    // restart; otherwise it is a normal play.
    private fun syncQueue(play: RemotePlay) {
        val ids = play.items.mapNotNull { core.adoptRemoteItem(it) }
        if (ids.isEmpty()) return
        val index = play.index.coerceIn(ids.indices)
        val radio = core.radio
        if (!radio.hasPlayer || radio.queue.currentSongId != ids[index]) {
            play(play)
            return
        }
        radio.queue.reset()
        radio.queue.add(ids)
        radio.queue.currentSongIndex = index
    }

    private fun artwork(songId: String?, out: OutputStream) {
        val uri = songId?.let { core.groove.song.getArtworkUri(it) }
        val bytes = when (uri?.scheme) {
            "http", "https" -> {
                respond(out, 302, "text/plain", ByteArray(0), mapOf("Location" to uri.toString()))
                return
            }

            "file" -> uri.path?.let { File(it) }?.takeIf { it.isFile }?.readBytes()
            "content" -> readContent(uri)
            else -> null
        }
        if (bytes == null) {
            respond(out, 404, "text/plain", ByteArray(0))
        } else {
            respond(out, 200, "image/jpeg", bytes)
        }
    }

    private fun readContent(uri: Uri): ByteArray? = try {
        core.applicationContext.contentResolver.openInputStream(uri)?.use { it.readBytes() }
    } catch (_: Exception) {
        null
    }

    private fun <T> onMain(block: () -> T): T {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        val latch = CountDownLatch(1)
        var result: Result<T>? = null
        main.post {
            result = runCatching(block)
            latch.countDown()
        }
        if (!latch.await(MAIN_TIMEOUT_MS, TimeUnit.MILLISECONDS)) throw IOException("main thread busy")
        return result!!.getOrThrow()
    }

    companion object {
        private const val TAG = "RemoteServer"
        private const val LOG_TAG = "CarAmpRemote"
        private const val SOCKET_TIMEOUT_MS = 10_000
        private const val MAIN_TIMEOUT_MS = 5_000L
        // BigCar: no /state read for this long = the phone left; the next read is a new link.
        private const val LINK_GAP_MS = 10_000L
        private const val MAX_BODY_BYTES = 1_000_000
        private const val MAX_LINE_BYTES = 8_192
        private const val MAX_TOKENS = 20
        private const val MAX_WRONG_CODES = 5
        private const val PAIRING_CODE_DIGITS = 4
        private const val PAIRING_CODE_TTL_MS = 120_000L

        fun isTelevision(context: Context): Boolean =
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK) ||
                context.getSystemService(UiModeManager::class.java)?.currentModeType ==
                Configuration.UI_MODE_TYPE_TELEVISION

        /**
         * This device's IPv4 addresses on the local network, for typing into the phone by hand. Wi-Fi /
         * Ethernet first: a phone also has a private address on mobile data, which is no use here.
         */
        fun localAddresses(): List<String> = try {
            val up = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            val lan = up.filter { LAN_INTERFACES.any { prefix -> it.name.startsWith(prefix) } }
            lan.ifEmpty { up }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .filter { it.isSiteLocalAddress }
                .mapNotNull { it.hostAddress }
        } catch (_: Exception) {
            emptyList()
        }

        private val LAN_INTERFACES = listOf("wlan", "eth")
    }
}
