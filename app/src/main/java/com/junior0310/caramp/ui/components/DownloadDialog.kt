package com.junior0310.caramp.ui.components

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.download.Downloads
import com.junior0310.caramp.services.groove.Song
import com.junior0310.caramp.services.youtube.YouTube
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons
import com.junior0310.caramp.utils.DocumentFileX
import com.junior0310.caramp.utils.Logger
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * BigCar: "Descargar" from a YouTube / SoundCloud song's menu: audio only or (YouTube) the full
 * video, into a folder. The kind and the folder chosen last are preselected; the folder can be
 * changed on every download ([DownloadFolderPicker]).
 */
@Composable
fun DownloadDialog(context: ViewContext, song: Song, onDismissRequest: () -> Unit) {
    val core = context.core
    val canVideo = YouTube.isYouTube(song)
    var kind by remember {
        mutableStateOf(if (canVideo) core.settings.downloadKind.value else Downloads.Kind.Audio)
    }
    val folderRaw by core.settings.downloadFolder.flow.collectAsState()
    val folder = folderRaw?.let { Uri.parse(it) }
        ?.takeIf { DownloadFolders.canWrite(context.activity, DownloadFolders.treeOf(it)) }
    var picking by remember { mutableStateOf(false) }

    fun start(target: Uri) {
        if (canVideo) core.settings.downloadKind.setValue(kind)
        core.downloads.enqueue(song, kind, target)
        Toast.makeText(context.activity, core.t.DownloadingX(song.title), Toast.LENGTH_SHORT).show()
        onDismissRequest()
    }

    ScaffoldDialog(
        title = { Text(core.t.Download) },
        content = {
            Column(modifier = Modifier.padding(vertical = 8.dp)) {
                Text(
                    song.title,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
                )
                ChoiceRow(FaIcons.FileAudio, core.t.DownloadAudioOnly, kind == Downloads.Kind.Audio) {
                    kind = Downloads.Kind.Audio
                }
                if (canVideo) {
                    ChoiceRow(FaIcons.FileVideo, core.t.DownloadVideo, kind == Downloads.Kind.Video) {
                        kind = Downloads.Kind.Video
                    }
                }
                HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { picking = true }
                        .padding(horizontal = 20.dp, vertical = 10.dp),
                ) {
                    Icon(FaIcons.Folder, null)
                    Spacer(modifier = Modifier.width(16.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            core.t.DownloadFolder,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            folder?.let { DownloadFolders.label(it) } ?: core.t.DownloadChooseFolder,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    Text(
                        core.t.DownloadChange,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
        },
        actions = {
            TextButton(onClick = onDismissRequest) { Text(core.t.Cancel) }
            TextButton(onClick = { if (folder != null) start(folder) else picking = true }) {
                Text(core.t.Download)
            }
        },
        onDismissRequest = onDismissRequest,
    )

    if (picking) {
        DownloadFolderPicker(
            context,
            start = folder,
            onPicked = {
                core.settings.downloadFolder.setValue(it.toString())
                picking = false
            },
            onDismissRequest = { picking = false },
        )
    }
}

@Composable
private fun ChoiceRow(icon: ImageVector, label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Icon(icon, null)
        Spacer(modifier = Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

/**
 * BigCar: picks the download folder inside the library folders, in the app (big, scaled UI; the
 * system picker is only used once per library folder, to get the write grant the library's
 * read-only grant lacks). The first time ever it goes straight into a "Descargas" subfolder,
 * created if missing. Subfolders can be opened and created; "Guardar aquí" picks the one shown.
 */
@Composable
fun DownloadFolderPicker(
    context: ViewContext,
    start: Uri?,
    onPicked: (Uri) -> Unit,
    onDismissRequest: () -> Unit,
) {
    val core = context.core
    val activity = context.activity
    val scope = rememberCoroutineScope()
    val stack = remember { mutableStateListOf<Uri>().apply { start?.let { add(it) } } }
    val current = stack.lastOrNull()
    var folders by remember { mutableStateOf<List<DocumentFileX>?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var naming by remember { mutableStateOf(false) }
    val roots = remember { DownloadFolders.roots(core) }

    fun openRoot(tree: Uri) {
        val rootDoc = DownloadFolders.rootDoc(tree)
        stack.add(rootDoc)
        if (start == null) {
            scope.launch {
                val sub = withContext(Dispatchers.IO) {
                    DownloadFolders.child(activity, rootDoc, core.t.DownloadsFolderName)
                }
                if (sub != null && stack.lastOrNull() == rootDoc) stack.add(sub)
            }
        }
    }

    val grant = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree ->
        if (tree != null) {
            try {
                activity.contentResolver.takePersistableUriPermission(
                    tree,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
                openRoot(tree)
            } catch (err: Exception) {
                Logger.warn("DownloadFolderPicker", "no write grant", err)
            }
        }
    }

    LaunchedEffect(current, refresh) {
        folders = null
        if (current != null) {
            folders = withContext(Dispatchers.IO) { DownloadFolders.subfolders(activity, current) }
        }
    }

    ScaffoldDialog(
        title = {
            Text(
                current?.let { DownloadFolders.label(it) } ?: core.t.DownloadChooseFolder,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        content = {
            LazyColumn {
                if (current == null) {
                    if (roots.isEmpty()) {
                        item {
                            Text(
                                core.t.DownloadNoFolders,
                                modifier = Modifier.padding(20.dp),
                            )
                        }
                    }
                    items(roots) { tree ->
                        FolderRow(FaIcons.Folder, DownloadFolders.label(DownloadFolders.rootDoc(tree))) {
                            if (DownloadFolders.canWrite(activity, tree)) {
                                openRoot(tree)
                            } else {
                                Toast.makeText(activity, core.t.DownloadGrantHint, Toast.LENGTH_LONG)
                                    .show()
                                grant.launch(DownloadFolders.rootDoc(tree))
                            }
                        }
                    }
                } else {
                    item {
                        FolderRow(FaIcons.ArrowBack, "..") { stack.removeAt(stack.lastIndex) }
                    }
                    if (!DownloadFolders.inLibrary(core, current)) {
                        item {
                            Text(
                                core.t.DownloadNotInLibrary,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
                            )
                        }
                    }
                    when (val list = folders) {
                        null -> item {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(20.dp),
                            ) {
                                CircularProgressIndicator()
                            }
                        }

                        else -> items(list) { folder ->
                            FolderRow(FaIcons.Folder, folder.name) { stack.add(folder.uri) }
                        }
                    }
                }
            }
        },
        actions = {
            if (current != null) {
                TextButton(onClick = { naming = true }) {
                    Icon(FaIcons.FolderPlus, null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(core.t.DownloadNewFolder)
                }
                TextButton(onClick = { onPicked(current) }) { Text(core.t.DownloadSaveHere) }
            } else {
                TextButton(onClick = onDismissRequest) { Text(core.t.Cancel) }
            }
        },
        onDismissRequest = onDismissRequest,
    )

    if (naming && current != null) {
        var name by remember { mutableStateOf(core.t.DownloadsFolderName) }
        ScaffoldDialog(
            title = { Text(core.t.DownloadNewFolder) },
            content = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                )
            },
            actions = {
                TextButton(onClick = { naming = false }) { Text(core.t.Cancel) }
                TextButton(
                    enabled = name.isNotBlank(),
                    onClick = {
                        val parent = current
                        naming = false
                        scope.launch {
                            val sub = withContext(Dispatchers.IO) {
                                DownloadFolders.child(activity, parent, name.trim())
                            }
                            if (sub != null) stack.add(sub) else refresh++
                        }
                    },
                ) { Text(core.t.Save) }
            },
            onDismissRequest = { naming = false },
        )
    }
}

@Composable
private fun FolderRow(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Icon(icon, null)
        Spacer(modifier = Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** BigCar: SAF helpers for the download folder (tree = granted root; doc = a folder inside it). */
object DownloadFolders {
    fun treeOf(doc: Uri): Uri =
        DocumentsContract.buildTreeDocumentUri(doc.authority, DocumentsContract.getTreeDocumentId(doc))

    fun rootDoc(tree: Uri): Uri =
        DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))

    fun canWrite(context: Context, tree: Uri) = context.contentResolver.persistedUriPermissions
        .any { it.uri == tree && it.isWritePermission }

    /** The library folders, then any other folder with a write grant (picked in the system picker). */
    fun roots(core: Core): List<Uri> {
        val library = core.settings.mediaFolders.value.toList()
        val granted = core.applicationContext.contentResolver.persistedUriPermissions
            .filter { it.isWritePermission && DocumentsContract.isTreeUri(it.uri) }
            .map { it.uri }
        return (library + granted).distinct()
    }

    /** "Music/Descargas" from the document id "primary:Music/Descargas". */
    fun label(doc: Uri): String {
        val id = runCatching { DocumentsContract.getDocumentId(doc) }.getOrNull() ?: return doc.toString()
        return id.substringAfter(':').ifEmpty { id }
    }

    /** Whether [doc] is inside one of the library folders (so downloads show in local media). */
    fun inLibrary(core: Core, doc: Uri): Boolean {
        val id = runCatching { DocumentsContract.getDocumentId(doc) }.getOrNull() ?: return false
        return core.settings.mediaFolders.value.any { tree ->
            val root = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull()
            root != null && tree.authority == doc.authority &&
                (id == root || id.startsWith(root.trimEnd('/') + "/") || root.endsWith(":"))
        }
    }

    fun subfolders(context: Context, doc: Uri): List<DocumentFileX> = try {
        DocumentFileX.fromSingleUri(context, doc)?.list()
            ?.filter { it.isDirectory && !it.name.startsWith(".") }
            ?.sortedBy { it.name.lowercase() }
            ?: emptyList()
    } catch (err: Exception) {
        Logger.warn("DownloadFolders", "could not list $doc", err)
        emptyList()
    }

    /** The subfolder [name] of [doc], created if missing; null if it could not be created. */
    fun child(context: Context, doc: Uri, name: String): Uri? = try {
        subfolders(context, doc).firstOrNull { it.name.equals(name, ignoreCase = true) }?.uri
            ?: DocumentsContract.createDocument(
                context.contentResolver,
                doc,
                DocumentsContract.Document.MIME_TYPE_DIR,
                name,
            )
    } catch (err: Exception) {
        Logger.warn("DownloadFolders", "could not create $name", err)
        null
    }
}
