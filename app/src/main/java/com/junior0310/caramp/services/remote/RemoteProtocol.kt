package com.junior0310.caramp.services.remote

import com.junior0310.caramp.Core
import com.junior0310.caramp.services.stations.Stations
import com.junior0310.caramp.services.youtube.NewPipeSource
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

// BigCar: phone remote control. JSON messages between CarAmp on the phone (RemoteClient) and
// CarAmp on a TV box (RemoteServer), over plain HTTP on the local Wi-Fi.
//
//   GET  /info                 -> RemoteInfo                    (no token)
//   POST /pair/request         -> shows a pairing code on the TV (no token)
//   POST /pair  RemotePair     -> RemotePairResult with a token (no token)
//   GET  /state                -> RemoteState
//   POST /cmd   RemoteCommand  -> RemoteState
//   POST /play  RemotePlay     -> RemoteState
//   GET  /queue                -> RemoteQueue (what the box has queued, to mirror it on the phone)
//   POST /queue RemotePlay     -> RemoteState (replace the queue; the song playing keeps playing)
//   GET  /art?s=<songId>&t=<token> -> the artwork (image bytes or a redirect)
//
// Every call but /info and /pair* needs the token in the X-CarAmp-Token header (or t= for /art).
object RemoteProtocol {
    const val SERVICE_TYPE = "_caramp._tcp."
    const val TXT_ID = "id"
    const val DEFAULT_PORT = 47231
    const val TOKEN_HEADER = "X-CarAmp-Token"

    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
}

@Serializable
data class RemoteInfo(val id: String, val name: String)

@Serializable
data class RemotePair(val code: String, val phone: String = "")

@Serializable
data class RemotePairResult(val token: String)

@Serializable
data class RemoteState(
    val songId: String? = null,
    val title: String? = null,
    val artist: String? = null,
    val playing: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val live: Boolean = false,
    val canFolder: Boolean = false,
    val volume: Float = 1f,
    val queueIndex: Int = -1,
    val queueSize: Int = 0,
)

@Serializable
data class RemoteCommand(val action: String, val value: Double = 0.0) {
    companion object {
        const val TOGGLE = "toggle"
        const val PREVIOUS = "previous"
        const val NEXT = "next"
        const val FOLDER_PREVIOUS = "folder_previous"
        const val FOLDER_NEXT = "folder_next"
        const val SEEK = "seek"
        const val VOLUME = "volume"
        // BigCar: explicit play / pause (TOGGLE can't say which one the phone means).
        const val PLAY = "play"
        const val PAUSE = "pause"
    }
}

/** One queue item the phone sends to play on the box: a YouTube video, a SoundCloud track or a radio station. */
@Serializable
data class RemoteItem(
    val video: NewPipeSource.StoredVideo? = null,
    val station: Stations.Station? = null,
)

@Serializable
data class RemotePlay(val items: List<RemoteItem>, val index: Int, val positionMs: Long = 0)

/** The box's queue, one entry per queue item; null where it can't travel (a file on the box). */
@Serializable
data class RemoteQueue(val items: List<RemoteItem?>, val index: Int)

// BigCar: what a queue item looks like on the wire: a YouTube video or SoundCloud track (its stored
// metadata) or a radio station. Null for a local file, which only exists on its own device.
fun Core.remoteItemOf(songId: String): RemoteItem? = when {
    newPipeSourceOf(songId) != null -> newPipeSourceOf(songId)?.storedVideoOf(songId)?.let { RemoteItem(video = it) }
    Stations.isStationId(songId) -> stations.getStation(songId)?.let { RemoteItem(station = it) }
    else -> null
}

/** Registers an item that arrived from the other device and returns its song id here. */
fun Core.adoptRemoteItem(item: RemoteItem): String? =
    item.video?.let { youtube.adopt(it) ?: soundcloud.adopt(it) } ?: item.station?.let { stations.adopt(it) }
