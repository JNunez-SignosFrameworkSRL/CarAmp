package com.junior0310.caramp.services.remote

import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.Uri
import android.os.Build
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.radio.Radio
import com.junior0310.caramp.services.stations.Stations
import com.junior0310.caramp.services.youtube.YouTube
import com.junior0310.caramp.utils.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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
    enum class SendResult { Sent, Unsupported, Unreachable }

    private val json = RemoteProtocol.json
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val http = OkHttpClient.Builder()
        .connectTimeout(CONNECT_TIMEOUT_S, TimeUnit.SECONDS)
        .readTimeout(READ_TIMEOUT_S, TimeUnit.SECONDS)
        .build()
    private val jsonType = "application/json; charset=utf-8".toMediaType()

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

    // BigCar: while linked to a box, whatever starts (or resumes) playing here and can travel
    // (a YouTube video or a radio station) is sent to the box at once and paused here, with no
    // Send tap. Local files keep playing on the phone. A new start cancels a send still in flight.
    private var autoSendJob: Job? = null

    init {
        core.radio.onUpdate.subscribe { event ->
            if (event == Radio.Events.Player.Started || event == Radio.Events.Player.Resumed) {
                autoSend()
            }
        }
    }

    private fun autoSend() {
        if (!core.settings.remoteControl.value) return
        val device = _connected.value ?: return
        // Never to itself (the same device acting as box and remote would loop).
        if (device.id == core.settings.remoteDeviceId.value) return
        autoSendJob?.cancel()
        autoSendJob = scope.launch(Dispatchers.Main) {
            val songId = core.radio.queue.getSongIdAt(core.radio.queue.currentSongIndex)
            if (!canSendCurrent(songId)) return@launch
            // Silence the phone right away; the box takes over.
            if (core.radio.isPlaying) core.radio.pauseInstant()
            if (sendCurrent() == SendResult.Unreachable) {
                // The box is gone: unlink and play here instead.
                disconnect()
                core.radio.resume()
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
    }

    /** [forget] = the user tapped Disconnect: no automatic reconnect to that box next time. */
    fun disconnect(forget: Boolean = false) {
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
            _state.value = json.decodeFromString<RemoteState>(body)
            true
        } catch (err: IOException) {
            Logger.warn(TAG, "command $action failed", err)
            false
        }
    }

    /**
     * Sends this phone's queue to the box and plays it there from the current song (at the same
     * second for a video), then pauses it here. Only YouTube videos and radio stations travel: a
     * local file lives on the phone.
     */
    suspend fun sendCurrent(): SendResult {
        val device = _connected.value ?: return SendResult.Unreachable
        val play = withContext(Dispatchers.Main) {
            val queue = core.radio.queue.currentQueue.toList()
            val current = core.radio.queue.currentSongIndex
            val items = queue.mapIndexedNotNull { index, id -> itemOf(id)?.let { index to it } }
            val at = items.indexOfFirst { it.first == current }
            if (at < 0) return@withContext null
            val currentId = queue[current]
            val position = if (core.newPipeSourceOf(currentId) != null) {
                core.radio.currentPlaybackPosition?.played ?: 0L
            } else {
                0L
            }
            RemotePlay(items.map { it.second }, at, position)
        } ?: return SendResult.Unsupported
        val sent = withContext(Dispatchers.IO) {
            try {
                post(device, "/play", json.encodeToString(play), tokenOf(device))
                    ?.let { _state.value = json.decodeFromString<RemoteState>(it) } != null
            } catch (err: IOException) {
                Logger.warn(TAG, "send failed", err)
                false
            }
        }
        if (!sent) return SendResult.Unreachable
        withContext(Dispatchers.Main) {
            if (core.radio.isPlaying) core.radio.pause()
        }
        return SendResult.Sent
    }

    private fun itemOf(songId: String): RemoteItem? = when {
        // BigCar: SoundCloud tracks travel the same way as YouTube videos.
        core.newPipeSourceOf(songId) != null ->
            core.newPipeSourceOf(songId)?.storedVideoOf(songId)?.let { RemoteItem(video = it) }
        Stations.isStationId(songId) -> core.stations.getStation(songId)?.let { RemoteItem(station = it) }
        else -> null
    }

    /** Whether what plays here right now can be sent to a box. */
    fun canSendCurrent(songId: String?): Boolean =
        songId != null && (core.newPipeSourceOf(songId) != null || Stations.isStationId(songId))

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
    }
}
