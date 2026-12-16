package com.junior0310.caramp.services

import android.os.Build
import com.junior0310.caramp.BuildConfig
import com.junior0310.caramp.Core
import com.junior0310.caramp.utils.Logger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * BigCar: the user's list of fixes still to do in CarAmp, kept as `PendingFixes.md` in the
 * `Pendientes` folder of the Nextcloud release folder (its own edit link, `CARAMP_FIXES_URL` in
 * secrets/secrets.txt, so the app can never write to the releases). Edited from a hidden screen
 * (hold Settings -> Actualizaciones for 5 s); Claude reads the same file and deletes each fix when the
 * version that applies it is published.
 *
 * File format (Markdown, editable in Nextcloud too): anything before the first `## ` line is kept as
 * is; each fix is a `## <yyyy-MM-dd HH:mm:ss> · <device>` line followed by its text.
 *
 * Every change is queued (kept in settings, so nothing is lost without internet, e.g. in the car) and
 * then saved with WebDAV `If-Match` on the file's ETag: if another device saved in between, the save
 * is refused (412), the file is read again and the queued changes are applied on top of it.
 */
class PendingFixes(private val core: Core) {
    @Serializable
    data class Fix(val id: String, val device: String, val text: String)

    @Serializable
    sealed class Change {
        @Serializable
        @SerialName("add")
        data class Add(val fix: Fix) : Change()

        @Serializable
        @SerialName("edit")
        data class Edit(val id: String, val text: String) : Change()

        @Serializable
        @SerialName("delete")
        data class Delete(val id: String) : Change()
    }

    data class State(
        /** Newest first, with the not-yet-uploaded changes already applied. */
        val fixes: List<Fix> = emptyList(),
        /** Ids of fixes added or edited here that are not on the server yet. */
        val notUploaded: Set<String> = emptySet(),
        val loading: Boolean = false,
        /** The last sync could not reach the server; changes wait in the queue. */
        val offline: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state = _state.asStateFlow()

    private val share = Updater.parseShare(BuildConfig.FIXES_SHARE_URL)

    /** False in builds made without the Pendientes link (debug). */
    val enabled get() = share != null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val json = Json { ignoreUnknownKeys = true }
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    /** Last copy read from the server (before the queued changes). */
    private var server: List<Fix> = emptyList()
    private var preamble = DEFAULT_PREAMBLE

    fun add(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        val fix = Fix(LocalDateTime.now().format(ID_FORMAT), deviceName(), clean)
        enqueue(Change.Add(fix))
    }

    fun edit(id: String, text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        enqueue(Change.Edit(id, clean))
    }

    fun delete(id: String) = enqueue(Change.Delete(id))

    /** Uploads the queued changes (if any) and reads the list again. */
    fun refresh() {
        if (!enabled) return
        scope.launch { sync() }
    }

    /** On startup: upload what was written offline, without touching the screen state otherwise. */
    fun uploadQueued() {
        if (enabled && queue().isNotEmpty()) refresh()
    }

    private fun enqueue(change: Change) {
        if (!enabled) return
        saveQueue(queue() + change)
        publish(offline = _state.value.offline)
        scope.launch { sync() }
    }

    private suspend fun sync() = mutex.withLock {
        _state.value = _state.value.copy(loading = true)
        try {
            repeat(MAX_ATTEMPTS) {
                val (text, etag) = download()
                val parsed = parse(text)
                preamble = parsed.first
                server = parsed.second
                val pending = queue()
                if (pending.isEmpty()) {
                    publish(offline = false)
                    return@withLock
                }
                val merged = pending.fold(server) { list, change -> apply(list, change) }
                if (upload(serialize(preamble, merged), etag)) {
                    server = merged
                    // Changes queued while uploading stay for the next round.
                    saveQueue(queue().drop(pending.size))
                    if (queue().isEmpty()) {
                        publish(offline = false)
                        return@withLock
                    }
                }
                // 412: another device saved in between; read again and re-apply.
            }
            publish(offline = false)
        } catch (err: IOException) {
            Logger.warn("PendingFixes", "sync failed: $err")
            publish(offline = true)
        } catch (err: Exception) {
            Logger.warn("PendingFixes", "sync failed: $err")
            publish(offline = true)
        }
    }

    /** The file's text and ETag; an empty text and no ETag when it does not exist yet. */
    private fun download(): Pair<String, String?> {
        val request = Request.Builder().url(fileUrl()).build()
        return http.newCall(request).execute().use { res ->
            when {
                res.code == 404 -> "" to null
                !res.isSuccessful -> throw IOException("HTTP ${res.code}")
                else -> (res.body?.string().orEmpty()) to res.header("ETag")
            }
        }
    }

    /** True when saved; false when the file changed since [etag] was read (412). */
    private fun upload(text: String, etag: String?): Boolean {
        val request = Request.Builder()
            .url(fileUrl())
            .put(text.toRequestBody(MARKDOWN))
            .apply {
                if (etag != null) header("If-Match", etag) else header("If-None-Match", "*")
            }
            .build()
        return http.newCall(request).execute().use { res ->
            when {
                res.isSuccessful -> true
                res.code == 412 -> false
                else -> throw IOException("HTTP ${res.code}")
            }
        }
    }

    private fun fileUrl(): String {
        val (base, token) = share ?: throw IOException("no Pendientes link")
        return "$base/public.php/dav/files/$token/$FILE_NAME"
    }

    private fun publish(offline: Boolean) {
        val pending = queue()
        val list = pending.fold(server) { acc, change -> apply(acc, change) }
        val notUploaded = pending.mapNotNull {
            when (it) {
                is Change.Add -> it.fix.id
                is Change.Edit -> it.id
                is Change.Delete -> null
            }
        }.toSet()
        _state.value = State(
            fixes = list.sortedByDescending { it.id },
            notUploaded = notUploaded,
            loading = false,
            offline = offline,
        )
    }

    private fun queue(): List<Change> = core.settings.pendingFixesQueue.value
        ?.let { runCatching { json.decodeFromString<List<Change>>(it) }.getOrNull() }
        .orEmpty()

    private fun saveQueue(changes: List<Change>) {
        core.settings.pendingFixesQueue.setValue(
            if (changes.isEmpty()) null else json.encodeToString(changes)
        )
    }

    /** The user's name for the device (e.g. "Galaxy S25 Ultra"), else the model. */
    private fun deviceName(): String {
        val resolver = core.applicationContext.contentResolver
        val name = runCatching {
            android.provider.Settings.Global.getString(resolver, "device_name")
        }.getOrNull()
        return name?.takeIf { it.isNotBlank() } ?: Build.MODEL
    }

    companion object {
        const val FILE_NAME = "PendingFixes.md"
        private const val MAX_ATTEMPTS = 4
        private val ID_FORMAT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
        private val MARKDOWN = "text/markdown; charset=utf-8".toMediaType()
        private const val SEPARATOR = " · "
        private const val DEFAULT_PREAMBLE =
            "<!-- Arreglos pendientes de CarAmp. Se editan desde la app (mantener presionado 5 s " +
                "Configuración → Actualizaciones). Cada arreglo: una línea \"## fecha hora · equipo\" y " +
                "debajo el texto. Los arreglos aplicados se borran al publicar la versión que los trae. -->"

        fun apply(list: List<Fix>, change: Change): List<Fix> = when (change) {
            is Change.Add -> if (list.any { it.id == change.fix.id }) list else list + change.fix
            is Change.Edit -> list.map { if (it.id == change.id) it.copy(text = change.text) else it }
            is Change.Delete -> list.filterNot { it.id == change.id }
        }

        /** (text before the first fix, fixes in file order). */
        fun parse(text: String): Pair<String, List<Fix>> {
            val lines = text.replace("\r\n", "\n").split("\n")
            val first = lines.indexOfFirst { it.startsWith("## ") }
            if (first < 0) return text.trim().ifEmpty { DEFAULT_PREAMBLE } to emptyList()
            val preamble = lines.take(first).joinToString("\n").trim().ifEmpty { DEFAULT_PREAMBLE }
            val fixes = mutableListOf<Fix>()
            var header: String? = null
            val body = mutableListOf<String>()
            fun flush() {
                val h = header ?: return
                val id = h.substringBefore(SEPARATOR).trim()
                val device = if (h.contains(SEPARATOR)) h.substringAfter(SEPARATOR).trim() else ""
                val fixText = body.joinToString("\n").trim()
                if (id.isNotEmpty() && fixText.isNotEmpty()) fixes += Fix(id, device, fixText)
            }
            for (line in lines.drop(first)) {
                if (line.startsWith("## ")) {
                    flush()
                    header = line.removePrefix("## ")
                    body.clear()
                } else {
                    body += line
                }
            }
            flush()
            return preamble to fixes
        }

        /** Newest first, so the file reads like the screen. */
        fun serialize(preamble: String, fixes: List<Fix>): String = buildString {
            append(preamble.trim())
            append("\n")
            fixes.sortedByDescending { it.id }.forEach { fix ->
                append("\n## ").append(fix.id)
                if (fix.device.isNotEmpty()) append(SEPARATOR).append(fix.device)
                append("\n").append(fix.text.trim()).append("\n")
            }
        }
    }
}
