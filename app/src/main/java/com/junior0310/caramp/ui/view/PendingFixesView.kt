package com.junior0310.caramp.ui.view

import android.content.pm.PackageManager
import android.graphics.ImageDecoder
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.services.PendingFixes
import com.junior0310.caramp.ui.components.ConfirmationDialog
import com.junior0310.caramp.ui.components.TopAppBarMinimalTitle
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons
import kotlinx.serialization.Serializable

@Serializable
object PendingFixesViewRoute

/**
 * BigCar: hidden "Arreglos pendientes" screen (hold Settings -> Actualizaciones for 5 s): write a
 * fix to do later, and read / edit / delete the ones already written, newest first, as cards. The
 * list is `Pendientes/PendingFixes.md` in Nextcloud (see services/PendingFixes.kt).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PendingFixesView(context: ViewContext) {
    val t = context.core.t
    val pending = context.core.pendingFixes
    val state by pending.state.collectAsState()
    var draft by rememberSaveable { mutableStateOf("") }
    // BigCar: photos of the fix being written / edited (file names, see PendingFixes).
    var draftPhotos by rememberSaveable { mutableStateOf(listOf<String>()) }
    var editingId by remember { mutableStateOf<String?>(null) }
    var editText by remember { mutableStateOf("") }
    var editPhotos by remember { mutableStateOf(listOf<String>()) }
    var deleteId by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        pending.refresh()
    }

    deleteId?.let { id ->
        ConfirmationDialog(
            context,
            title = { Text(t.Delete) },
            description = { Text(t.PendingFixesDeleteConfirm) },
            onResult = { yes ->
                if (yes) pending.delete(id)
                deleteId = null
            },
        )
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    TopAppBarMinimalTitle { Text(t.PendingFixes) }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor = Color.Transparent
                ),
                navigationIcon = {
                    IconButton(onClick = { context.navController.popBackStack() }) {
                        Icon(FaIcons.ArrowBack, null)
                    }
                },
                actions = {
                    IconButton(onClick = { pending.refresh() }, enabled = pending.enabled) {
                        Icon(FaIcons.Refresh, null)
                    }
                },
            )
        },
        content = { contentPadding ->
            LazyColumn(
                modifier = Modifier
                    .padding(contentPadding)
                    .fillMaxSize(),
                contentPadding = PaddingValues(16.dp, 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (!pending.enabled) {
                    item { Text(t.PendingFixesUnavailable) }
                    return@LazyColumn
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it },
                            placeholder = { Text(t.PendingFixesNew) },
                            minLines = 3,
                            modifier = Modifier.fillMaxWidth(),
                        )
                        if (draftPhotos.isNotEmpty()) {
                            PhotoStrip(context, draftPhotos) { name ->
                                pending.localPhoto(name)?.delete()
                                draftPhotos = draftPhotos - name
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            PhotoButtons(context) { draftPhotos = draftPhotos + it }
                            if (state.loading) {
                                LinearProgressIndicator(modifier = Modifier.weight(1f))
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Button(
                                enabled = draft.isNotBlank() || draftPhotos.isNotEmpty(),
                                onClick = {
                                    pending.add(draft, draftPhotos)
                                    draft = ""
                                    draftPhotos = emptyList()
                                },
                            ) {
                                Text(t.PendingFixesAdd)
                            }
                        }
                        if (state.offline) {
                            Text(
                                t.PendingFixesOffline,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
                if (state.fixes.isEmpty() && !state.loading) {
                    item {
                        Text(
                            t.PendingFixesEmpty,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                items(state.fixes, key = { it.id }) { fix ->
                    FixCard(
                        context = context,
                        fix = fix,
                        notUploaded = fix.id in state.notUploaded,
                        editing = editingId == fix.id,
                        editText = editText,
                        onEditTextChange = { editText = it },
                        editPhotos = editPhotos,
                        onEditPhotosChange = { editPhotos = it },
                        onEdit = {
                            editingId = fix.id
                            editText = fix.text
                            editPhotos = fix.photos
                        },
                        onSave = {
                            pending.edit(fix.id, editText, editPhotos)
                            editingId = null
                        },
                        onCancel = { editingId = null },
                        onDelete = { deleteId = fix.id },
                    )
                }
            }
        },
    )
}

@Composable
private fun FixCard(
    context: ViewContext,
    fix: PendingFixes.Fix,
    notUploaded: Boolean,
    editing: Boolean,
    editText: String,
    onEditTextChange: (String) -> Unit,
    editPhotos: List<String>,
    onEditPhotosChange: (List<String>) -> Unit,
    onEdit: () -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
) {
    val t = context.core.t
    Card(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp, 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            val header = buildString {
                append(fix.id)
                if (fix.device.isNotEmpty()) append(" · ").append(fix.device)
                if (notUploaded) append(" · ").append(t.PendingFixesNotUploaded)
            }
            Text(
                header,
                style = MaterialTheme.typography.labelMedium,
                color = if (notUploaded) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (editing) {
                OutlinedTextField(
                    value = editText,
                    onValueChange = onEditTextChange,
                    minLines = 2,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (editPhotos.isNotEmpty()) {
                    PhotoStrip(context, editPhotos) { onEditPhotosChange(editPhotos - it) }
                }
            } else {
                if (fix.text.isNotEmpty()) Text(fix.text, style = MaterialTheme.typography.bodyLarge)
                if (fix.photos.isNotEmpty()) PhotoStrip(context, fix.photos, onRemove = null)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (editing) {
                    PhotoButtons(context) { onEditPhotosChange(editPhotos + it) }
                    Spacer(modifier = Modifier.weight(1f))
                    TextButton(onClick = onCancel) { Text(t.Cancel) }
                    TextButton(onClick = onSave, enabled = editText.isNotBlank() || editPhotos.isNotEmpty()) {
                        Text(t.Save)
                    }
                } else {
                    TextButton(onClick = onDelete) { Text(t.Delete) }
                    TextButton(onClick = onEdit) { Text(t.PendingFixesEdit) }
                }
            }
        }
    }
}

/**
 * BigCar: camera (only where there is one) and gallery buttons. The picture is shrunk to a JPEG in
 * the pending-photos folder and its file name handed to [onAdded].
 */
@Composable
private fun PhotoButtons(context: ViewContext, onAdded: (String) -> Unit) {
    val t = context.core.t
    val pending = context.core.pendingFixes
    val activity = context.activity
    val scope = rememberCoroutineScope()
    // Where the camera app writes, kept across a possible activity restart while it is open.
    var cameraPath by rememberSaveable { mutableStateOf<String?>(null) }
    val hasCamera = remember {
        activity.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY)
    }

    fun failed() = Toast.makeText(activity, t.PendingFixesPhotoFailed, Toast.LENGTH_SHORT).show()

    fun process(source: () -> ImageDecoder.Source, after: () -> Unit = {}) {
        val target = pending.newPhotoFile()
        scope.launch {
            val ok = withContext(Dispatchers.IO) {
                pending.preparePhoto(source(), target).also { after() }
            }
            if (ok) onAdded(target.name) else failed()
        }
    }

    val camera = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { taken ->
        val raw = cameraPath?.let { File(it) }
        cameraPath = null
        if (taken && raw != null && raw.length() > 0) {
            process({ ImageDecoder.createSource(raw) }) { raw.delete() }
        } else {
            raw?.delete()
        }
    }
    val gallery = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) process({ ImageDecoder.createSource(activity.contentResolver, uri) })
    }

    if (hasCamera) {
        IconButton(
            onClick = {
                try {
                    val raw = File(pending.photoDir, "raw-${System.currentTimeMillis()}.jpg")
                    cameraPath = raw.path
                    camera.launch(
                        FileProvider.getUriForFile(activity, "${activity.packageName}.updates", raw)
                    )
                } catch (err: Exception) {
                    cameraPath = null
                    failed()
                }
            },
        ) {
            Icon(FaIcons.Camera, t.PendingFixesTakePhoto)
        }
    }
    IconButton(
        onClick = {
            try {
                gallery.launch(
                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                )
            } catch (err: Exception) {
                failed()
            }
        },
    ) {
        Icon(FaIcons.Image, t.PendingFixesAddImage)
    }
}

/** BigCar: a fix's photos as thumbnails; tap one to see it full screen. [onRemove] adds an ✕. */
@Composable
private fun PhotoStrip(context: ViewContext, names: List<String>, onRemove: ((String) -> Unit)?) {
    val pending = context.core.pendingFixes
    var open by remember { mutableStateOf<String?>(null) }
    Row(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.horizontalScroll(rememberScrollState()),
    ) {
        names.forEach { name ->
            Box {
                AsyncImage(
                    model = pending.localPhoto(name) ?: pending.photoUrl(name),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(PHOTO_THUMB)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.DarkGray)
                        .clickable { open = name },
                )
                onRemove?.let { remove ->
                    IconButton(
                        onClick = { remove(name) },
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp)
                            .size(32.dp)
                            .background(Color.Black.copy(alpha = 0.6f), CircleShape),
                    ) {
                        Icon(FaIcons.Close, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }
    open?.let { name ->
        Dialog(
            onDismissRequest = { open = null },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .clickable { open = null },
            ) {
                AsyncImage(
                    model = pending.localPhoto(name) ?: pending.photoUrl(name),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}

private val PHOTO_THUMB = 96.dp
