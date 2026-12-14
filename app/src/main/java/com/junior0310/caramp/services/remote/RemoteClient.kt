package com.junior0310.caramp.services.remote

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.Toast
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.radio.Radio
import com.junior0310.caramp.services.radio.RadioPlayer
import com.junior0310.caramp.services.stations.Stations
import com.junior0310.caramp.utils.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

// BigCar: phone remote control, phone side. Finds CarAmp TV boxes on the Wi-Fi (NSD), pairs with a
// code shown on the TV, then reads the box's state and sends it commands (RemoteServer). The pairing
// tokens and the last box used are kept in Settings, so the next time it connects with one tap.
class RemoteClient(private val core: Core) {
    @Serializable
    data class Device(val id: String, val name: String, val host: String, val port: Int) {
        val baseUrl get() = "http://${if (':' in host) "[$host]" else host}:$port"
        val address get() = if (port == RemoteProtocol.DEFAULT_PORT) host else "$host:$port"
    }

    enum class ConnectResult { Connected, NeedsCode, WrongCode, Unreachable }

    private val json = RemoteProtocol.json
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_S, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()
    private val main = Handler(Looper.getMainLooper())

    private val _devices = MutableStateFlow<List<Device>>(emptyList())
    val devices = _devices.asStateFlow()
    private val _searching = MutableStateFlow(false)
    val searching = _searching.asStateFlow()
    private val _connected = MutableStateFlow<Device?>(null)
    val connected = _connected.asStateFlow()
    private val _state = MutableStateFlow<RemoteState?>(null)
    val state = _state.asStateFlow()

    val lastDevice: Device?
        get() = core.settings.remoteLastDevice.value?.let {
            try {
                json.decodeFromString<Device>(it)
            } catch (_: Exception) {
                null
            }
        }

    // --- Controller mode ---------------------------------------------------------------------
    //
    // BigCar: while linked to a box this phone is only its controller, like a search console for a
    // second screen: it never opens a local player. Radio asks [isCasting] and, when true, sends
    // what would play here to the box (castQueue / castCommand / castVolume) and reads the playing
    // state, position and volume from the box (boxPlaying / boxPosition). The box's state is polled
    // every second and mirrored into the phone's queue index, so Now Playing, the notification and
    // the queue follow what the TV plays. Local files can't travel: they are refused with a message.

    private val _casting = MutableStateFlow(false)
    val casting = _casting.asStateFlow()
    val isCasting get() = _casting.value

    /** Whether the box has something loaded (Radio.hasPlayer while casting). */
    var boxLoaded = false
        private set
    private var stateAt = 0L
    // Box queue index -> phone queue index of the same item (local files are not sent).
    private var castIndices: List<Int> = emptyList()
    // The song ids the box got last: a queue sync with the same list is skipped (a new queue fires
    // "modified" right after its own play; sending it again could restart a stream still loading).
    private var sentIds: List<String> = emptyList()
    private var mirroring = false
    private var adoptTriedFor: String? = null
    private var pollJob: Job? = null
    private var castJob: Job? = null
    private var syncJob: Job? = null
    private var volumeJob: Job? = null
    @Volatile
    private var pendingVolume: Float? = null
    // After leaving or losing the box: where the current song continues on the phone.
    private var handoffSongId: String? = null
    private var handoffPositionMs = 0L

    val boxPlaying get() = _state.value?.playing == true
    private var expectPlaying: Boolean? = null
    private var expectUntil = 0L

    private fun expect(playing: Boolean, forMs: Long) {
        expectPlaying = playing
        expectUntil = SystemClock.elapsedRealtime() + forMs
    }

    /** The box's position now: the last one read plus the time since, while it plays. */
    fun boxPosition(): RadioPlayer.PlaybackPosition {
        val state = _state.value ?: return RadioPlayer.PlaybackPosition.zero
        val elapsed = if (state.playing && !state.live) SystemClock.elapsedRealtime() - stateAt else 0L
        val played = state.positionMs + elapsed
        return RadioPlayer.PlaybackPosition(
            if (state.durationMs > 0) played.coerceAtMost(state.durationMs) else played,
            state.durationMs,
        )
    }

    init {
        core.radio.onUpdate.subscribe { event ->
            // The phone's queue changed (added, removed, moved, shuffled): the box gets it too.
            if (event == Radio.Events.Queue.Modified && isCasting && boxLoaded && !mirroring) scheduleSync()
        }
    }

    private fun startCasting() {
        if (_casting.value || !core.settings.remoteControl.value) return
        val device = _connected.value ?: return
        // Never to itself (the same device acting as box and remote would loop).
        if (device.id == core.settings.remoteDeviceId.value) return
        val radio = core.radio
        val wasPlaying = radio.isPlaying
        val position = radio.currentPlaybackPosition?.played ?: 0L
        val index = radio.queue.currentSongIndex
        val songId = radio.queue.currentSongId
        _casting.value = true
        adoptTriedFor = null
        radio.releaseLocalPlayer()
        when {
            // What plays here goes on in the TV, at the same second for a video.
            wasPlaying && songId != null && core.remoteItemOf(songId) != null ->
                castQueue(index, if (Stations.isStationId(songId)) 0L else position)

            else -> {
                if (wasPlaying) notifyLocalBlocked()
                // Whatever the TV plays shows here (its queue is adopted on the first poll).
                boxLoaded = _state.value?.songId != null
                radio.onUpdate.dispatch(Radio.Events.Player.Paused)
            }
        }
        pollJob?.cancel()
        pollJob = scope.launch { poll() }
    }

    private fun stopCasting() {
        if (!_casting.value) return
        val songId = core.radio.queue.currentSongId
        if (songId != null && _state.value?.songId == songId && _state.value?.live != true) {
            handoffSongId = songId
            handoffPositionMs = boxPosition().played
        }
        pollJob?.cancel()
        castJob?.cancel()
        syncJob?.cancel()
        _casting.value = false
        boxLoaded = false
        castIndices = emptyList()
        core.radio.onUpdate.dispatch(Radio.Events.Player.Paused)
    }

    /** Radio.stop in controller mode: a new queue follows, and its first play is sent to the box. */
    fun forgetBoxLoaded() {
        boxLoaded = false
        syncJob?.cancel()
    }

    /** Where the current song continues on the phone after leaving the box (ms), once. */
    fun takeHandoff(songId: String?): Long? {
        val at = handoffPositionMs.takeIf { songId != null && songId == handoffSongId && it > 0 }
        handoffSongId = null
        handoffPositionMs = 0L
        return at
    }

    private suspend fun poll() {
        var failures = 0
        while (_casting.value) {
            val device = _connected.value ?: return
            try {
                val body = get(device, "/state", tokenOf(device))
                if (body == null) {
                    // The box forgot this phone.
                    withContext(Dispatchers.Main) { lost() }
                    return
                }
                failures = 0
                val state = json.decodeFromString<RemoteState>(body)
                withContext(Dispatchers.Main) { accept(state) }
            } catch (err: IOException) {
                if (++failures >= LOST_AFTER_FAILURES) {
                    withContext(Dispatchers.Main) { lost() }
                    return
                }
            } catch (err: Exception) {
                Logger.warn(TAG, "bad state", err)
            }
            delay(POLL_MS)
        }
    }

    // Main thread: takes a state read from the box and mirrors it into the phone's player events.
    private fun accept(read: RemoteState) {
        val old = _state.value
        // A pause still fading out on the TV, or a video still loading, reads as the opposite of
        // what was just asked for: keep what was asked for a moment, so the button doesn't flicker.
        val state = expectPlaying?.takeIf { SystemClock.elapsedRealtime() < expectUntil && it != read.playing }
            ?.let { read.copy(playing = it) } ?: read
        _state.value = state
        stateAt = SystemClock.elapsedRealtime()
        if (!_casting.value) return
        val radio = core.radio
        boxLoaded = state.songId != null
        state.songId?.let { songId ->
            val index = castIndices.getOrNull(state.queueIndex)?.takeIf { radio.queue.getSongIdAt(it) == songId }
                ?: radio.queue.currentQueue.indexOf(songId).takeIf { it >= 0 }
            when {
                index == null -> if (adoptTriedFor != songId) {
                    adoptTriedFor = songId
                    scope.launch { mirrorBoxQueue() }
                }

                index != radio.queue.currentSongIndex -> radio.queue.currentSongIndex = index
            }
            if (old?.songId != songId) radio.onUpdate.dispatch(Radio.Events.Player.Staged)
        }
        if (old?.playing != state.playing) {
            radio.onUpdate.dispatch(if (state.playing) Radio.Events.Player.Resumed else Radio.Events.Player.Paused)
        }
        radio.onPlaybackPositionUpdate.dispatch(boxPosition())
    }

    /** The box plays something this phone doesn't have queued: take the box's queue as the phone's. */
    private suspend fun mirrorBoxQueue() {
        val device = _connected.value ?: return
        val boxQueue = try {
            get(device, "/queue", tokenOf(device))?.let { json.decodeFromString<RemoteQueue>(it) }
        } catch (err: Exception) {
            Logger.warn(TAG, "queue read failed", err)
            null
        } ?: return
        withContext(Dispatchers.Main) {
            if (!_casting.value) return@withContext
            val ids = boxQueue.items.map { item -> item?.let { core.adoptRemoteItem(it) } }
            val phoneIds = ids.filterNotNull()
            if (phoneIds.isEmpty()) return@withContext
            var next = 0
            castIndices = ids.map { if (it != null) next++ else -1 }
            sentIds = phoneIds
            val radio = core.radio
            boxLoaded = true
            mirroring = true
            try {
                radio.queue.reset()
                radio.queue.add(phoneIds)
                castIndices.getOrNull(boxQueue.index)?.takeIf { it >= 0 }?.let { radio.queue.currentSongIndex = it }
            } finally {
                mirroring = false
            }
            radio.onUpdate.dispatch(Radio.Events.Player.Staged)
        }
    }

    // What the phone's queue looks like to the box: the items that can travel, and where.
    private fun boxQueueOf(phoneIndex: Int, positionMs: Long): RemotePlay? {
        val queue = core.radio.queue.currentQueue.toList()
        val items = queue.mapIndexedNotNull { i, id -> core.remoteItemOf(id)?.let { i to it } }
        val at = items.indexOfFirst { it.first == phoneIndex }
        if (at < 0) return null
        castIndices = items.map { it.first }
        sentIds = items.map { queue[it.first] }
        return RemotePlay(items.map { it.second }, at, positionMs)
    }

    /** Main thread: plays the phone's queue on the box from [phoneIndex]. False for a local file. */
    fun castQueue(phoneIndex: Int, positionMs: Long): Boolean {
        val device = _connected.value ?: return false
        val play = boxQueueOf(phoneIndex, positionMs) ?: return false
        val songId = core.radio.queue.getSongIdAt(phoneIndex)
        boxLoaded = true
        syncJob?.cancel()
        expect(true, EXPECT_START_MS)
        // Shown at once; the next poll brings the box's real state.
        _state.update { (it ?: RemoteState()).copy(songId = songId, playing = true, positionMs = positionMs, durationMs = 0L, queueIndex = play.index) }
        stateAt = SystemClock.elapsedRealtime()
        // BigCar: the optimistic "playing" above means the box's reply changes nothing, so accept()
        // would never announce it; announce it here, or the notification stays paused.
        core.radio.onUpdate.dispatch(Radio.Events.Player.Resumed)
        core.radio.onPlaybackPositionUpdate.dispatch(boxPosition())
        castJob?.cancel()
        castJob = scope.launch {
            try {
                post(device, "/play", json.encodeToString(play), tokenOf(device))
                    ?.let { body -> json.decodeFromString<RemoteState>(body).let { withContext(Dispatchers.Main) { accept(it) } } }
            } catch (err: IOException) {
                Logger.warn(TAG, "cast failed", err)
            }
        }
        return true
    }

    private fun scheduleSync() {
        syncJob?.cancel()
        syncJob = scope.launch {
            delay(SYNC_DELAY_MS)
            val device = _connected.value ?: return@launch
            val play = withContext(Dispatchers.Main) {
                val before = sentIds
                boxQueueOf(core.radio.queue.currentSongIndex, 0L)?.takeIf { sentIds != before }
            } ?: return@launch
            try {
                post(device, "/queue", json.encodeToString(play), tokenOf(device))
            } catch (err: IOException) {
                Logger.warn(TAG, "queue sync failed", err)
            }
        }
    }

    /** Main thread: a transport command for the box, shown at once and sent in the background. */
    fun castCommand(action: String, value: Double = 0.0) {
        val radio = core.radio
        when (action) {
            RemoteCommand.PLAY -> {
                expect(true, EXPECT_COMMAND_MS)
                _state.update { it?.copy(playing = true) }
                stateAt = SystemClock.elapsedRealtime()
                radio.onUpdate.dispatch(Radio.Events.Player.Resumed)
            }

            RemoteCommand.PAUSE -> {
                val at = boxPosition().played
                expect(false, EXPECT_COMMAND_MS)
                _state.update { it?.copy(playing = false, positionMs = at) }
                stateAt = SystemClock.elapsedRealtime()
                radio.onUpdate.dispatch(Radio.Events.Player.Paused)
            }

            RemoteCommand.SEEK -> {
                _state.update { it?.copy(positionMs = value.toLong()) }
                stateAt = SystemClock.elapsedRealtime()
                radio.onUpdate.dispatch(Radio.Events.Player.Seeked)
                radio.onPlaybackPositionUpdate.dispatch(boxPosition())
            }
        }
        scope.launch { command(action, value) }
    }

    /** The box's volume (0..1), sent conflated: dragging the bar sends only the latest value. */
    fun castVolume(volume: Float) {
        _state.update { it?.copy(volume = volume) }
        pendingVolume = volume
        if (volumeJob?.isActive == true) return
        volumeJob = scope.launch {
            while (true) {
                val next = pendingVolume ?: break
                pendingVolume = null
                command(RemoteCommand.VOLUME, next.toDouble())
            }
        }
    }

    /**
     * Leaves the box: pauses it and unlinks. [continueHere] then plays the same song on the phone
     * from where the TV was.
     */
    suspend fun leave(continueHere: Boolean) {
        command(RemoteCommand.PAUSE)
        withContext(Dispatchers.Main) {
            disconnect(forget = true)
            if (continueHere) {
                val radio = core.radio
                val index = radio.queue.currentSongIndex
                if (index >= 0) {
                    radio.play(Radio.PlayOptions(index = index, startPosition = takeHandoff(radio.queue.currentSongId)))
                }
            }
        }
    }

    // The box stopped answering: unlink (it reconnects at the next start) and stay silent here.
    private fun lost() {
        disconnect()
        notify(core.t.RemoteLost)
    }

    fun notifyLocalBlocked() = notify(core.t.RemoteLocalBlocked)

    private fun notify(text: String) {
        main.post { Toast.makeText(core.applicationContext, text, Toast.LENGTH_LONG).show() }
    }

    /** At app start: links again to the last box, only if it still knows this phone (no pairing). */
    fun reconnectQuietly() {
        if (!core.settings.remoteControl.value || _connected.value != null) return
        val device = lastDevice ?: return
        if (tokenOf(device) == null) return
        scope.launch {
            try {
                val body = get(device, "/state", tokenOf(device)) ?: return@launch
                val state = json.decodeFromString<RemoteState>(body)
                withContext(Dispatchers.Main) {
                    if (_connected.value != null) return@withContext
                    _state.value = state
                    stateAt = SystemClock.elapsedRealtime()
                    setConnected(device)
                }
            } catch (err: Exception) {
                Logger.warn(TAG, "box not around", err)
            }
        }
    }

    // --- Discovery -------------------------------------------------------------------------

    private var discoveryListener: NsdManager.DiscoveryListener? = null
    private val resolveLock = Mutex()
    private val nsd get() = core.applicationContext.getSystemService(NsdManager::class.java)

    fun startDiscovery() {
        if (discoveryListener != null) return
        val manager = nsd ?: return
        _devices.value = emptyList()
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {
                _searching.value = true
            }

            override fun onDiscoveryStopped(serviceType: String) {
                _searching.value = false
            }

            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                Logger.warn(TAG, "discovery failed: $errorCode")
                _searching.value = false
            }

            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}

            override fun onServiceFound(info: NsdServiceInfo) {
                scope.launch { resolve(info)?.let { add(it) } }
            }

            override fun onServiceLost(info: NsdServiceInfo) {
                _devices.update { list -> list.filterNot { it.name == info.serviceName } }
            }
        }
        try {
            manager.discoverServices(RemoteProtocol.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
            discoveryListener = listener
        } catch (err: Exception) {
            Logger.warn(TAG, "discovery failed", err)
        }
    }

    fun stopDiscovery() {
        val listener = discoveryListener ?: return
        discoveryListener = null
        _searching.value = false
        try {
            nsd?.stopServiceDiscovery(listener)
        } catch (err: Exception) {
            Logger.warn(TAG, "stop discovery failed", err)
        }
    }

    private fun add(device: Device) {
        // Never list this same device (it may be announcing itself too).
        if (device.id == core.settings.remoteDeviceId.value) return
        _devices.update { list -> list.filterNot { it.id == device.id } + device }
    }

    // Android resolves one service at a time, so resolves are queued.
    @Suppress("DEPRECATION")
    private suspend fun resolve(info: NsdServiceInfo): Device? = resolveLock.withLock {
        val manager = nsd ?: return@withLock null
        val resolved = suspendCancellableCoroutine<NsdServiceInfo?> { cont ->
            try {
                manager.resolveService(info, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) {
                        if (cont.isActive) cont.resume(null)
                    }

                    override fun onServiceResolved(info: NsdServiceInfo) {
                        if (cont.isActive) cont.resume(info)
                    }
                })
            } catch (err: Exception) {
                if (cont.isActive) cont.resume(null)
            }
        } ?: return@withLock null
        val host = resolved.host?.hostAddress ?: return@withLock null
        val id = resolved.attributes[RemoteProtocol.TXT_ID]?.decodeToString()
        if (id != null) {
            Device(id, resolved.serviceName, host, resolved.port)
        } else {
            deviceAt(host, resolved.port)
        }
    }

    /** The device at a typed address ("192.168.1.20" or "192.168.1.20:47231"), or null. */
    suspend fun deviceAt(address: String): Device? {
        val trimmed = address.trim()
        val host = trimmed.substringBeforeLast(':').takeIf { ':' in trimmed } ?: trimmed
        val port = trimmed.substringAfterLast(':', "").toIntOrNull() ?: RemoteProtocol.DEFAULT_PORT
        if (host.isBlank()) return null
        return deviceAt(host, port)?.also { add(it) }
    }

    private suspend fun deviceAt(host: String, port: Int): Device? = withContext(Dispatchers.IO) {
        val probe = Device("", "", host, port)
        try {
            get(probe, "/info", null)?.let { json.decodeFromString<RemoteInfo>(it) }
                ?.let { Device(it.id, it.name, host, port) }
        } catch (err: Exception) {
            Logger.warn(TAG, "no CarAmp at $host:$port", err)
            null
        }
    }

    // --- Pairing / connection --------------------------------------------------------------

    private fun tokens(): Map<String, String> = try {
        core.settings.remotePaired.value?.let { json.decodeFromString<Map<String, String>>(it) } ?: emptyMap()
    } catch (_: Exception) {
        emptyMap()
    }

    private fun setToken(deviceId: String, token: String?) {
        val map = tokens().toMutableMap()
        if (token == null) map.remove(deviceId) else map[deviceId] = token
        core.settings.remotePaired.setValue(json.encodeToString(map))
    }

    private fun tokenOf(device: Device) = tokens()[device.id]

    suspend fun connect(device: Device): ConnectResult = withContext(Dispatchers.IO) {
        try {
            val token = tokenOf(device)
            if (token != null) {
                val body = get(device, "/state", token)
                if (body != null) {
                    _state.value = json.decodeFromString<RemoteState>(body)
                    setConnected(device)
                    return@withContext ConnectResult.Connected
                }
                // The box forgot this phone: pair again.
                setToken(device.id, null)
            }
            post(device, "/pair/request", "{}", null)
            ConnectResult.NeedsCode
        } catch (err: IOException) {
            Logger.warn(TAG, "connect failed", err)
            ConnectResult.Unreachable
        }
    }

    suspend fun pair(device: Device, code: String): ConnectResult = withContext(Dispatchers.IO) {
        try {
            val phone = Build.MODEL
            val body = post(device, "/pair", json.encodeToString(RemotePair(code, phone)), null)
                ?: return@withContext ConnectResult.WrongCode
            setToken(device.id, json.decodeFromString<RemotePairResult>(body).token)
            connect(device)
        } catch (err: IOException) {
            Logger.warn(TAG, "pairing failed", err)
            ConnectResult.Unreachable
        }
    }

    private fun setConnected(device: Device) {
        _connected.value = device
        core.settings.remoteLastDevice.setValue(json.encodeToString(device))
        // BigCar: linked = this phone becomes the box's controller (main thread: Radio state).
        main.post { startCasting() }
    }

    /** [forget] = the user tapped Disconnect: no automatic reconnect to that box next time. */
    fun disconnect(forget: Boolean = false) {
        if (Looper.myLooper() == Looper.getMainLooper()) stopCasting() else main.post { stopCasting() }
        _connected.value = null
        _state.value = null
        if (forget) core.settings.remoteLastDevice.setValue(null)
    }

    // --- Control ---------------------------------------------------------------------------

    /** Re-reads the box's state. False when the box can't be reached. */
    suspend fun refresh(): Boolean = withContext(Dispatchers.IO) {
        val device = _connected.value ?: return@withContext false
        try {
            val body = get(device, "/state", tokenOf(device))
            if (body == null) {
                disconnect()
                return@withContext false
            }
            _state.value = json.decodeFromString<RemoteState>(body)
            true
        } catch (_: IOException) {
            false
        }
    }

    suspend fun command(action: String, value: Double = 0.0): Boolean = withContext(Dispatchers.IO) {
        val device = _connected.value ?: return@withContext false
        try {
            val body = post(device, "/cmd", json.encodeToString(RemoteCommand(action, value)), tokenOf(device))
                ?: return@withContext false
            val state = json.decodeFromString<RemoteState>(body)
            // BigCar: in controller mode every state goes through accept (it mirrors it into Radio).
            if (_casting.value) withContext(Dispatchers.Main) { accept(state) } else _state.value = state
            true
        } catch (err: IOException) {
            Logger.warn(TAG, "command $action failed", err)
            false
        }
    }

    fun artworkUrl(state: RemoteState): String? {
        val device = _connected.value ?: return null
        val songId = state.songId ?: return null
        val token = tokenOf(device) ?: return null
        return "${device.baseUrl}/art?s=${Uri.encode(songId)}&t=${Uri.encode(token)}"
    }

    fun release() {
        stopDiscovery()
        disconnect()
    }

    // --- HTTP ------------------------------------------------------------------------------

    /** Body of a 2xx answer; null on 401/403 (not paired / wrong code). Throws when unreachable. */
    private fun get(device: Device, path: String, token: String?): String? =
        call(Request.Builder().url(device.baseUrl + path).get(), token)

    private fun post(device: Device, path: String, body: String, token: String?): String? =
        call(Request.Builder().url(device.baseUrl + path).post(body.toRequestBody(jsonType)), token)

    private fun call(builder: Request.Builder, token: String?): String? {
        token?.let { builder.header(RemoteProtocol.TOKEN_HEADER, it) }
        http.newCall(builder.build()).execute().use { response ->
            return when {
                response.isSuccessful -> response.body?.string() ?: ""
                response.code == 401 || response.code == 403 -> null
                else -> throw IOException("HTTP ${response.code}")
            }
        }
    }

    companion object {
        private const val TAG = "RemoteClient"
        private const val CONNECT_TIMEOUT_S = 3L
        private const val READ_TIMEOUT_S = 8L
        // BigCar: controller mode. The box's state is read every POLL_MS; after LOST_AFTER_FAILURES
        // reads in a row fail, the box counts as gone. Queue edits reach the box SYNC_DELAY_MS later
        // (a burst of edits becomes one sync).
        private const val POLL_MS = 1000L
        private const val LOST_AFTER_FAILURES = 3
        private const val SYNC_DELAY_MS = 600L
        // How long a play / pause just asked for wins over a box state that still says otherwise.
        private const val EXPECT_COMMAND_MS = 1500L
        private const val EXPECT_START_MS = 5000L
    }
}
