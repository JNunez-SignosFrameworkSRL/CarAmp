package com.junior0310.caramp

import android.app.Application
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.junior0310.caramp.services.AppMeta
import com.junior0310.caramp.services.Updater
import com.junior0310.caramp.services.PendingFixes
import com.junior0310.caramp.services.BrightnessSchedule
import com.junior0310.caramp.services.StartVolume
import com.junior0310.caramp.services.Permissions
import com.junior0310.caramp.services.Settings
import com.junior0310.caramp.services.database.Database
import com.junior0310.caramp.services.groove.Groove
import com.junior0310.caramp.services.i18n.Translator
import com.junior0310.caramp.services.radio.Radio
import com.junior0310.caramp.services.remote.RemoteClient
import com.junior0310.caramp.services.remote.RemoteServer
import com.junior0310.caramp.services.FloatingControls
import com.junior0310.caramp.services.stations.Stations
import com.junior0310.caramp.services.youtube.YouTube
import com.junior0310.caramp.services.youtube.NewPipeSource
import com.junior0310.caramp.services.soundcloud.SoundCloud
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class Core(application: Application) : AndroidViewModel(application), Core.Hooks {
    interface Hooks {
        fun onCoreReady() {}
        fun onCoreDestroy() {}
        fun onCoreActivityReady() {}
        fun onCoreActivityPause() {}
        fun onCoreActivityDestroy() {}
    }

    val permission = Permissions(this)
    val settings = Settings(this)
    val database = Database(this)
    // BigCar: one search text for music: Local search, YouTube and SoundCloud share it (type once,
    // see it in the others). Internet radio keeps its own (Stations.query).
    val musicQuery = kotlinx.coroutines.flow.MutableStateFlow("")

    // BigCar: YouTube search + streams (transient songs outside the local library). Created before
    // groove because SongRepository.get falls back to it.
    val youtube = YouTube(this)
    // BigCar: SoundCloud, the same way as YouTube (shared NewPipeSource).
    val soundcloud = SoundCloud(this)
    // BigCar: internet radio stations (same transient-song approach as YouTube).
    val stations = Stations(this)
    val groove = Groove(this)
    val radio = Radio(this)
    // BigCar: play controls over other apps (Waze) while CarAmp is hidden.
    val floatingControls = FloatingControls(this)
    // BigCar: phone remote control: the server lets phones drive this device (TV box); the client
    // drives a box from this phone.
    val remoteServer = RemoteServer(this)
    val remoteClient = RemoteClient(this)
    // BigCar: self-update from the Nextcloud release folder.
    val updater = Updater(this)
    // BigCar: the user's list of fixes to do (Nextcloud Pendientes/PendingFixes.md).
    val pendingFixes = PendingFixes(this)
    // BigCar: automatic brightness by time of day.
    val brightnessGlide = com.junior0310.caramp.services.BrightnessGlide(this)
    val brightnessSchedule = BrightnessSchedule(this)
    val startVolume = StartVolume(this)
    // BigCar: downloads of YouTube / SoundCloud songs into the local library.
    val downloads = com.junior0310.caramp.services.download.Downloads(this)
    val translator = Translator(this)

    var t by mutableStateOf(translator.getCurrentTranslation())

    val applicationContext get() = getApplication<Application>().applicationContext
    var closeApp: (() -> Unit)? = null
    private var isReady = false

    // BigCar: this Core was discarded (Android can open the app twice in a row and rebuild it); what it
    // still had loading must not restore the queue or play next to the new one.
    @Volatile
    var cleared = false
        private set
    private var hooks = listOf(this, radio, groove)

    internal fun emitReady() {
        if (isReady) {
            return
        }
        isReady = true
        notifyHooks { onCoreReady() }
    }

    internal fun emitDestroy() {
        notifyHooks { onCoreDestroy() }
    }

    internal fun emitActivityReady() {
        emitReady()
        notifyHooks { onCoreActivityReady() }
    }

    internal fun emitActivityPause() {
        notifyHooks { onCoreActivityPause() }
    }

    internal fun emitActivityDestroy() {
        notifyHooks { onCoreActivityDestroy() }
    }

    override fun onCoreReady() {
        settings.addListsTab()
        recordYouTubeHistory()
        checkVersion()
        // BigCar: fixes written without internet (e.g. in the car) go up on the next start.
        pendingFixes.uploadQueued()
        brightnessSchedule.start(viewModelScope)
        startVolume.start()
        // BigCar: run the remote-control server while its setting (and the main remote switch) is on.
        viewModelScope.launch {
            kotlinx.coroutines.flow.combine(
                settings.remoteControl.flow,
                settings.remoteServer.flow,
            ) { enabled, server -> enabled && server }.collect { on ->
                try {
                    if (on) remoteServer.start() else remoteServer.stop()
                } catch (err: Exception) {
                    com.junior0310.caramp.utils.Logger.error("Core", "remote server failed", err)
                }
            }
        }
        // BigCar: turning remote control off unlinks this phone from its box.
        viewModelScope.launch {
            settings.remoteControl.flow.collect { on -> if (!on) remoteClient.disconnect() }
        }
        // BigCar: a phone links again to its last TV box at start (quietly: only if the box is on and
        // still knows it). It waits for the saved queue to be restored first, so the restore is not
        // mistaken for something the user just played and sent to the TV.
        viewModelScope.launch {
            groove.readyDeferred.await()
            kotlinx.coroutines.delay(REMOTE_RECONNECT_DELAY_MS)
            if (!RemoteServer.isTelevision(applicationContext)) remoteClient.reconnectQuietly()
        }
        viewModelScope.launch {
            translator.onChange { nTranslation ->
                t = nTranslation
            }
        }
    }

    override fun onCleared() {
        cleared = true
        super.onCleared()
        remoteServer.stop()
        remoteClient.release()
        emitDestroy()
    }

    private fun notifyHooks(fn: Hooks.() -> Unit) {
        hooks.forEach { fn.invoke(it) }
    }

    // BigCar: a YouTube video that becomes the current song goes to the YouTube History tab. Done on
    // Started (not when the engine prepares) because the next song is pre-prepared before it plays.
    /** BigCar: the online (NewPipe) source a song id belongs to: YouTube, SoundCloud or none. */
    // BigCar: a YouTube / SoundCloud song id from a user list's stored path.
    fun onlineSongIdOfPath(path: String): String? =
        youtube.songIdOfPath(path) ?: soundcloud.songIdOfPath(path)

    fun newPipeSourceOf(songId: String?): NewPipeSource? = when {
        songId == null -> null
        youtube.owns(songId) -> youtube
        soundcloud.owns(songId) -> soundcloud
        else -> null
    }

    private fun recordYouTubeHistory() {
        radio.onUpdate.subscribe { event ->
            if (event == Radio.Events.Player.Started) {
                radio.queue.currentSongId?.let {
                    youtube.recordPlayed(it)
                    soundcloud.recordPlayed(it)
                    stations.recordPlayed(it)
                }
            }
        }
    }

    // BigCar: Symphony asked GitHub releases (a repo that doesn't exist for CarAmp); now the
    // updater looks in the Nextcloud release folder and offers the update in a dialog.
    private fun checkVersion() {
        if (!settings.checkForUpdates.value) {
            return
        }
        updater.check(manual = false)
    }

    companion object {
        // BigCar: after the library is ready, the wait before linking again to the last TV box (the
        // saved queue is restored in that time).
        private const val REMOTE_RECONNECT_DELAY_MS = 1500L
    }
}
