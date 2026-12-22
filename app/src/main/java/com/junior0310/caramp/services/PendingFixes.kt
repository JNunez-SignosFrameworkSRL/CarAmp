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
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import java.io.File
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
 *
 * Photos (camera or gallery, shrunk to [PHOTO_MAX_SIDE] px JPEG) are files next to the list, named
 * `foto-<date>-<n>.jpg`, listed under the fix's text as `![foto](<name>)` lines. They wait in
 * [photoDir] until uploaded (before the list that names them); deleting a fix deletes its photos.
 */
class PendingFixes(private val core: Core) {
    @Serializable
    data class Fix(
        val id: String,
        val device: String,
        val text: String,
        // BigCar: names of the photo files (next to the list in Nextcloud).
        val photos: List<String> = emptyList(),
    )

    @Serializable
    sealed class Change {
        @Serializable
        @SerialName("add")
        data class Add(val fix: Fix) : Change()

        @Serializable
        @SerialName("edit")
        data class Edit(val id: String, val text: String, val photos: List<String>? = null) : Change()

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

    fun add(text: String, photos: List<String> = emptyList()) {
        val clean = text.trim()
        if (clean.isEmpty() && photos.isEmpty()) return
        val fix = Fix(LocalDateTime.now().format(ID_FORMAT), deviceName(), clean, photos)
        enqueue(Change.Add(fix))
    }

    fun edit(id: String, text: String, photos: List<String>? = null) {
        val clean = text.trim()
        if (clean.isEmpty() && photos.isNullOrEmpty()) return
        enqueue(Change.Edit(id, clean, photos))
    }

    fun delete(id: String) {
        // A photo never uploaded only lives here.
        _state.value.fixes.firstOrNull { it.id == id }?.photos?.forEach { localPhoto(it)?.delete() }
        enqueue(Change.Delete(id))
    }

    // ---- Photos ----

    val photoDir get() = File(core.applicationContext.filesDir, "pending-photos").apply { mkdirs() }

    /** A new, empty photo file (for the camera app to write, or to copy an image into). */
    fun newPhotoFile(): File {
        val stamp = LocalDateTime.now().format(PHOTO_FORMAT)
        var n = 1
        while (File(photoDir, "foto-$stamp-$n.jpg").exists()) n++
        return File(photoDir, "foto-$stamp-$n.jpg")
    }

    /** The photo while it is still only on this device, else null. */
    fun localPhoto(name: String): File? = File(photoDir, name).takeIf { it.exists() }

    /** Where an uploaded photo is read from. */
    fun photoUrl(name: String): String? = share?.let { (base, token) ->
        "$base/public.php/dav/files/$token/$name"
    }

    /**
     * Decodes [source] (rotated as its EXIF says), shrinks it to [PHOTO_MAX_SIDE] px and writes it as
     * JPEG to [target]. False when the image could not be read. Blocking.
     */
    fun preparePhoto(source: ImageDecoder.Source, target: File): Boolean = try {
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val (w, h) = info.size.width to info.size.height
            val scale = PHOTO_MAX_SIDE.toFloat() / maxOf(w, h)
            if (scale < 1f) decoder.setTargetSize((w * scale).toInt(), (h * scale).toInt())
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        target.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, PHOTO_QUALITY, it) }
        true
    } catch (err: Exception) {
        Logger.warn("PendingFixes", "could not prepare photo", err)
        target.delete()
        false
    }

    /** Uploads the photos the queued changes name that are still only here. */
    private fun uploadPhotos(changes: List<Change>) {
        changes.flatMap {
            when (it) {
                is Change.Add -> it.fix.photos
                is Change.Edit -> it.photos.orEmpty()
                is Change.Delete -> emptyList()
            }
        }.distinct().forEach { name ->
            val file = localPhoto(name) ?: return@forEach
            val request = Request.Builder()
                .url(photoUrl(name) ?: throw IOException("no Pendientes link"))
                .put(file.asRequestBody(JPEG))
                .build()
            http.newCall(request).execute().use { res ->
                if (!res.isSuccessful) throw IOException("photo upload HTTP ${res.code}")
            }
            file.delete()
        }
    }

    /** Best effort: photos of fixes deleted (or photos removed from a fix) go from the server too. */
    private fun deletePhotos(names: Collection<String>) {
        names.forEach { name ->
            try {
                val url = photoUrl(name) ?: return
                http.newCall(Request.Builder().url(url).delete().build()).execute().close()
            } catch (err: Exception) {
                Logger.warn("PendingFixes", "could not delete photo $name: $err")
            }
        }
    }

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
                uploadPhotos(pending)
                if (upload(serialize(preamble, merged), etag)) {
                    deletePhotos(
                        server.flatMap { it.photos }.toSet() - merged.flatMap { it.photos }.toSet()
                    )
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
        private val JPEG = "image/jpeg".toMediaType()
        private val PHOTO_FORMAT = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
        private val PHOTO_LINE = Regex("!\\[[^\\]]*]\\(([^)\\s]+)\\)")
        private const val PHOTO_MAX_SIDE = 1600
        private const val PHOTO_QUALITY = 85
        private const val SEPARATOR = " · "
        private const val DEFAULT_PREAMBLE =
            "<!-- Arreglos pendientes de CarAmp. Se editan desde la app (mantener presionado 5 s " +
                "Configuración → Actualizaciones). Cada arreglo: una línea \"## fecha hora · equipo\" y " +
                "debajo el texto. Los arreglos aplicados se borran al publicar la versión que los trae. -->"

        fun apply(list: List<Fix>, change: Change): List<Fix> = when (change) {
            is Change.Add -> if (list.any { it.id == change.fix.id }) list else list + change.fix
            is Change.Edit -> list.map {
                if (it.id == change.id) it.copy(text = change.text, photos = change.photos ?: it.photos)
                else it
            }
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
                // BigCar: "![foto](name)" lines are the fix's photos, not text.
                val photos = body.mapNotNull { PHOTO_LINE.matchEntire(it.trim())?.groupValues?.get(1) }
                val fixText = body.filterNot { PHOTO_LINE.matches(it.trim()) }.joinToString("\n").trim()
                if (id.isNotEmpty() && (fixText.isNotEmpty() || photos.isNotEmpty())) {
                    fixes += Fix(id, device, fixText, photos)
                }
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
                fix.photos.forEach { append("![foto](").append(it).append(")\n") }
            }
        }
    }
}
