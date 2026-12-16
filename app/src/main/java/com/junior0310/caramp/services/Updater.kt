package com.junior0310.caramp.services

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.widget.Toast
import androidx.core.content.FileProvider
import com.junior0310.caramp.BuildConfig
import com.junior0310.caramp.Core
import com.junior0310.caramp.utils.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * BigCar: self-update from the public Nextcloud share where every release is saved as
 * `CarAmp-YY.MDD.HHMM.apk`. On startup (and from Settings -> Updates) it lists that folder, and if
 * the newest file is newer than this build, [prompt] asks to update: the APK is downloaded, checked
 * to be signed with this app's own key, and handed to the system installer (Android always asks the
 * user to confirm; a silent update needs root or device-owner rights).
 *
 * Only release builds update themselves (debug is another package and another key), and only when
 * the build carries the share link (`CARAMP_UPDATE_URL` in secrets/secrets.txt).
 */
class Updater(private val core: Core) {
    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val version: String, val fileName: String) : State
        data class Downloading(val version: String, val percent: Int) : State
        data class Failed(val reason: Reason) : State
    }

    enum class Reason { Network, Signature }

    /** One version's entry in the release notes file (`version.txt` in the release folder). */
    data class Release(val version: String, val notes: List<String>)

    sealed interface History {
        data object Loading : History
        data object Failed : History
        data class Loaded(val releases: List<Release>) : History
    }

    private val _history = MutableStateFlow<History>(History.Loading)
    val history = _history.asStateFlow()

    private val _state = MutableStateFlow<State>(State.Idle)
    val state = _state.asStateFlow()

    /** The update the dialog offers; null hides it ("Later" or after the installer opened). */
    private val _prompt = MutableStateFlow<State.Available?>(null)
    val prompt = _prompt.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    private val share = parseShare(BuildConfig.UPDATE_SHARE_URL)

    /** False in debug builds and in builds made without the share link. */
    val enabled get() = share != null && BuildConfig.BUILD_TYPE == "release"

    val currentVersion: String get() = BuildConfig.VERSION_NAME

    /**
     * Looks for a newer release. [manual] = from the menu or Settings: then "up to date" and errors
     * show a toast too (the startup check stays quiet).
     */
    fun check(manual: Boolean) {
        if (!enabled) {
            if (manual) toast(core.t.UpdateReleaseOnly)
            return
        }
        if (job?.isActive == true) return
        job = scope.launch {
            _state.value = State.Checking
            val found = try {
                newestRelease()
            } catch (err: Exception) {
                Logger.warn("Updater", "check failed: $err")
                _state.value = if (manual) State.Failed(Reason.Network) else State.Idle
                if (manual) toast(core.t.UpdateFailedNetwork)
                return@launch
            }
            val current = parseVersion(currentVersion)
            if (found == null || current == null || compareVersions(found.first, current) <= 0) {
                _state.value = State.UpToDate
                if (manual) toast(core.t.UpdateUpToDate)
                return@launch
            }
            val version = found.second.removePrefix("CarAmp-").removeSuffix(".apk")
            val available = State.Available(version, found.second)
            _state.value = available
            loadHistory()
            _prompt.value = available
        }
    }

    private fun toast(text: String) {
        scope.launch(Dispatchers.Main) {
            Toast.makeText(core.applicationContext, text, Toast.LENGTH_SHORT).show()
        }
    }

    fun dismiss() {
        _prompt.value = null
        val state = _state.value
        if (state is State.Downloading) {
            job?.cancel()
            _state.value = State.Idle
        }
    }

    /** Downloads [update] (unless already downloaded), checks its signature and opens the installer. */
    fun install(activity: Activity, update: State.Available) {
        if (job?.isActive == true) return
        job = scope.launch {
            val file = File(File(activity.cacheDir, UPDATES_DIR), update.fileName)
            try {
                if (!file.exists()) download(update, file) { !isActive }
            } catch (err: Exception) {
                Logger.warn("Updater", "download failed: $err")
                file.delete()
                if (isActive) _state.value = State.Failed(Reason.Network)
                return@launch
            }
            if (!signedLikeThisApp(activity, file)) {
                Logger.warn("Updater", "${update.fileName} is not signed with this app's key")
                file.delete()
                _state.value = State.Failed(Reason.Signature)
                return@launch
            }
            _state.value = update
            withContext(Dispatchers.Main) { openInstaller(activity, file) }
        }
    }

    /** Reads the release notes (newest first) from `version.txt` in the release folder. */
    fun loadHistory() {
        val (base, token) = share ?: run {
            _history.value = History.Failed
            return
        }
        scope.launch {
            if (_history.value !is History.Loaded) _history.value = History.Loading
            _history.value = try {
                val request = Request.Builder().url("$base/public.php/dav/files/$token/$HISTORY_FILE").build()
                val text = http.newCall(request).execute().use { res ->
                    when {
                        res.code == 404 -> ""
                        !res.isSuccessful -> throw IllegalStateException("HTTP ${res.code}")
                        else -> res.body?.string().orEmpty()
                    }
                }
                History.Loaded(parseHistory(text))
            } catch (err: Exception) {
                Logger.warn("Updater", "history failed: $err")
                History.Failed
            }
        }
    }

    private fun newestRelease(): Pair<List<Int>, String>? {
        val (base, token) = share ?: return null
        val request = Request.Builder()
            .url("$base/public.php/dav/files/$token/")
            .method("PROPFIND", PROPFIND_BODY.toRequestBody())
            .header("Depth", "1")
            .build()
        val body = http.newCall(request).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("HTTP ${res.code}")
            res.body?.string().orEmpty()
        }
        return HREF.findAll(body)
            .map { URLDecoder.decode(it.groupValues[1].substringAfterLast('/'), "UTF-8") }
            .mapNotNull { name ->
                RELEASE_FILE.matchEntire(name)?.let { match ->
                    match.groupValues.drop(1).map { it.toInt() } to name
                }
            }
            .maxWithOrNull { a, b -> compareVersions(a.first, b.first) }
    }

    private fun download(update: State.Available, file: File, cancelled: () -> Boolean) {
        val (base, token) = share ?: throw IllegalStateException("no share")
        file.parentFile?.let { dir ->
            dir.mkdirs()
            dir.listFiles()?.forEach { it.delete() }
        }
        val name = URLEncoder.encode(update.fileName, "UTF-8").replace("+", "%20")
        val request = Request.Builder().url("$base/public.php/dav/files/$token/$name").build()
        val partial = File(file.parentFile, "${file.name}.part")
        http.newCall(request).execute().use { res ->
            if (!res.isSuccessful) throw IllegalStateException("HTTP ${res.code}")
            val body = res.body ?: throw IllegalStateException("empty body")
            val total = body.contentLength()
            var read = 0L
            _state.value = State.Downloading(update.version, 0)
            body.byteStream().use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        if (cancelled()) throw IllegalStateException("cancelled")
                        val n = input.read(buffer)
                        if (n < 0) break
                        output.write(buffer, 0, n)
                        read += n
                        if (total > 0) {
                            _state.value = State.Downloading(update.version, (read * 100 / total).toInt())
                        }
                    }
                }
            }
        }
        if (!partial.renameTo(file)) throw IllegalStateException("rename failed")
    }

    private fun openInstaller(activity: Activity, file: File) {
        val pm = activity.packageManager
        if (!pm.canRequestPackageInstalls()) {
            Toast.makeText(activity, core.t.UpdateAllowInstall, Toast.LENGTH_LONG).show()
            val settings = Intent(
                android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${activity.packageName}"),
            )
            try {
                activity.startActivity(settings)
            } catch (_: ActivityNotFoundException) {
                // Some TV boxes have no such screen; the toast says what to allow.
            }
            return
        }
        val uri = FileProvider.getUriForFile(activity, "${activity.packageName}.updates", file)
        val intent = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            activity.startActivity(intent)
            _prompt.value = null
        } catch (err: ActivityNotFoundException) {
            Logger.warn("Updater", "no installer: $err")
            _state.value = State.Failed(Reason.Network)
        }
    }

    /** The APK is this app and is signed with the same certificate as the installed copy. */
    @Suppress("DEPRECATION")
    private fun signedLikeThisApp(context: Context, file: File): Boolean {
        val pm = context.packageManager
        val flags = PackageManager.GET_SIGNING_CERTIFICATES or PackageManager.GET_SIGNATURES
        val archive = pm.getPackageArchiveInfo(file.path, flags) ?: return false
        if (archive.packageName != context.packageName) return false
        val installed = pm.getPackageInfo(context.packageName, flags)
        val mine = certificates(installed)
        val theirs = certificates(archive)
        return mine.isNotEmpty() && mine == theirs
    }

    @Suppress("DEPRECATION")
    private fun certificates(info: PackageInfo): Set<String> {
        val signatures = info.signingInfo?.apkContentsSigners?.takeIf { it.isNotEmpty() }
            ?: info.signatures
            ?: return emptySet()
        val sha = MessageDigest.getInstance("SHA-256")
        return signatures.map { sig ->
            sha.digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }.toSet()
    }

    companion object {
        private const val UPDATES_DIR = "updates"
        private val RELEASE_FILE = Regex("""CarAmp-(\d+)\.(\d+)\.(\d+)\.apk""")
        private const val HISTORY_FILE = "version.txt"
        private val VERSION_LINE = Regex("""\d+\.\d+\.\d+""")

        /**
         * `version.txt`: a line with only a version (`26.1215.0010`) starts that version's block; the
         * lines under it (`- ...`) are its notes. Blank lines and `#` comments are skipped. Returned
         * newest first, whatever the order in the file.
         */
        fun parseHistory(text: String): List<Release> {
            val releases = mutableListOf<Release>()
            var version: String? = null
            var notes = mutableListOf<String>()
            fun flush() {
                version?.let { releases += Release(it, notes.toList()) }
            }
            for (raw in text.lineSequence()) {
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith("#")) continue
                if (VERSION_LINE.matches(line)) {
                    flush()
                    version = line
                    notes = mutableListOf()
                } else if (version != null) {
                    notes += line.removePrefix("-").removePrefix("•").trim()
                }
            }
            flush()
            return releases.sortedWith { a, b ->
                compareVersions(parseVersion(b.version) ?: emptyList(), parseVersion(a.version) ?: emptyList())
            }
        }
        private val HREF = Regex("""<d:href>([^<]+)</d:href>""")
        private const val PROPFIND_BODY =
            """<?xml version="1.0"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>"""
        private val SHARE_LINK = Regex("""^(https?://.+?)/(?:index\.php/)?s/([A-Za-z0-9]+)/?$""")

        /** `https://host[/path]/index.php/s/TOKEN` -> (`https://host[/path]`, `TOKEN`). */
        fun parseShare(link: String): Pair<String, String>? =
            SHARE_LINK.matchEntire(link.trim())?.let { it.groupValues[1] to it.groupValues[2] }

        /** `26.1214.2231` -> [26, 1214, 2231]; null for anything else (e.g. a `-debug` name). */
        fun parseVersion(name: String): List<Int>? =
            Regex("""(\d+)\.(\d+)\.(\d+)""").matchEntire(name)?.groupValues?.drop(1)?.map { it.toInt() }

        /** YY.MDD.HHMM compares part by part as numbers (Jan 105 < Dec 1214 within a year). */
        fun compareVersions(a: List<Int>, b: List<Int>): Int {
            for (i in 0 until maxOf(a.size, b.size)) {
                val diff = (a.getOrNull(i) ?: 0).compareTo(b.getOrNull(i) ?: 0)
                if (diff != 0) return diff
            }
            return 0
        }
    }
}
