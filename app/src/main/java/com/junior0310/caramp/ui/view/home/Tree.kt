package com.junior0310.caramp.ui.view.home

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.junior0310.caramp.ui.view.NowPlayingViewRoute
import com.junior0310.caramp.ui.components.IconTextBody
import com.junior0310.caramp.ui.components.LoaderScaffold
import com.junior0310.caramp.ui.components.SongCard
import com.junior0310.caramp.ui.components.drawScrollBar
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.icons.FaIcons
import com.junior0310.caramp.utils.SimpleFileSystem

/**
 * BigCar: the Tree tab is a folder browser. It opens at "home" (the first folder of the library
 * that branches or holds songs, so storage/emulated/0 is skipped), lists the subfolders first and
 * then the songs of the folder, and goes into a folder with a tap. Home and Up buttons and a
 * clickable path move back; the system Back goes up one level. The folder is remembered
 * (tree_browser_path), also across restarts.
 */
@Composable
fun TreeView(context: ViewContext) {
    val isUpdating by context.core.groove.song.isUpdating.collectAsState()
    val libraryId by context.core.groove.song.id.collectAsState()
    val savedPath by context.core.settings.treeBrowserPath.flow.collectAsState()
    val explorer = remember(libraryId) { context.core.groove.song.explorer }
    val home = remember(explorer) { homeOf(explorer) }
    val current = remember(explorer, home, savedPath) {
        resolveFolder(explorer, savedPath)?.takeIf { it.isInside(home) } ?: home
    }

    fun open(folder: SimpleFileSystem.Folder) {
        context.core.settings.treeBrowserPath.setValue(relativePath(explorer, folder))
    }

    BackHandler(current !== home) {
        open(current.parent?.takeIf { current !== home } ?: home)
    }

    LoaderScaffold(context, isLoading = isUpdating) {
        Column(modifier = Modifier.fillMaxSize()) {
            FolderBrowserBar(
                context,
                home = home,
                current = current,
                onOpen = ::open,
            )
            HorizontalDivider()
            FolderContents(context, current, onOpen = ::open)
        }
    }
}

@Composable
private fun FolderBrowserBar(
    context: ViewContext,
    home: SimpleFileSystem.Folder,
    current: SimpleFileSystem.Folder,
    onOpen: (SimpleFileSystem.Folder) -> Unit,
) {
    val trail = remember(home, current) { trailFrom(home, current) }
    val scroll = rememberScrollState()
    // Keep the deepest folder of the path in view.
    LaunchedEffect(trail) { scroll.scrollTo(scroll.maxValue) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconButton(modifier = Modifier.size(56.dp), onClick = { onOpen(home) }) {
            Icon(FaIcons.Home, context.core.t.Home, modifier = Modifier.size(26.dp))
        }
        IconButton(
            modifier = Modifier.size(56.dp),
            enabled = current !== home,
            onClick = { current.parent?.let(onOpen) },
        ) {
            Icon(FaIcons.ArrowUpward, context.core.t.FolderUp, modifier = Modifier.size(26.dp))
        }
        Row(
            modifier = Modifier
                .weight(1f)
                .horizontalScroll(scroll),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            trail.forEachIndexed { i, folder ->
                if (i > 0) {
                    Icon(
                        FaIcons.ChevronRight,
                        null,
                        modifier = Modifier.size(16.dp),
                        tint = LocalContentColor.current.copy(alpha = 0.5f),
                    )
                }
                val last = i == trail.lastIndex
                TextButton(onClick = { onOpen(folder) }, enabled = !last) {
                    Text(
                        folder.name,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = if (last) FontWeight.Bold else FontWeight.Normal,
                            color = if (last) MaterialTheme.colorScheme.primary
                            else LocalContentColor.current,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun FolderContents(
    context: ViewContext,
    folder: SimpleFileSystem.Folder,
    onOpen: (SimpleFileSystem.Folder) -> Unit,
) {
    val sortBy by context.core.settings.lastUsedSongsSortBy.flow.collectAsState()
    val sortReverse by context.core.settings.lastUsedSongsSortReverse.flow.collectAsState()
    val subfolders = remember(folder) { folder.subfolders() }
    val songIds = remember(folder, sortBy, sortReverse) {
        context.core.groove.song.sort(folder.songIds(), sortBy, sortReverse)
    }

    if (subfolders.isEmpty() && songIds.isEmpty()) {
        IconTextBody(
            icon = { modifier -> Icon(FaIcons.FolderOpen, null, modifier = modifier) },
            content = { Text(context.core.t.DamnThisIsSoEmpty) },
        )
        return
    }

    val listState = rememberLazyListState()
    // A new folder starts at the top.
    LaunchedEffect(folder) { listState.scrollToItem(0) }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .drawScrollBar(listState),
    ) {
        items(subfolders, key = { "folder:" + it.name }) { child ->
            FolderRow(context, child, onOpen = { onOpen(child) })
        }
        if (songIds.isNotEmpty()) {
            item(key = "songs-header") {
                Text(
                    context.core.t.XSongs(songIds.size.toString()),
                    style = MaterialTheme.typography.labelLarge.copy(
                        color = LocalContentColor.current.copy(alpha = 0.7f),
                    ),
                    modifier = Modifier.padding(start = 20.dp, top = 12.dp, bottom = 4.dp),
                )
            }
        }
        itemsIndexed(songIds, key = { i, id -> "song:$i-$id" }) { i, songId ->
            context.core.groove.song.get(songId)?.let { song ->
                SongCard(context, song = song) {
                    context.core.radio.shorty.playSong(songIds, i)
                }
            }
        }
    }
}

@Composable
private fun FolderRow(
    context: ViewContext,
    folder: SimpleFileSystem.Folder,
    onOpen: () -> Unit,
) {
    val counts = remember(folder) { folder.subfolders().size to folder.allSongIds().size }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            FaIcons.Folder,
            null,
            modifier = Modifier.size(36.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            Text(
                folder.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                listOfNotNull(
                    counts.first.takeIf { it > 0 }?.let { context.core.t.XFolders(it.toString()) },
                    context.core.t.XSongs(counts.second.toString()),
                ).joinToString(" · "),
                style = MaterialTheme.typography.bodyMedium.copy(
                    color = LocalContentColor.current.copy(alpha = 0.7f),
                ),
                maxLines = 1,
            )
        }
        // Play everything under this folder, subfolders included, in folder order.
        IconButton(
            modifier = Modifier.size(56.dp),
            onClick = {
                val ids = folder.allSongIds(context)
                if (ids.isNotEmpty()) {
                    context.core.radio.shorty.playQueue(ids)
                    // BigCar: playing a whole folder goes straight to Now Playing (pending-fixes list).
                    context.navController.navigate(NowPlayingViewRoute) { launchSingleTop = true }
                }
            },
        ) {
            Icon(FaIcons.PlayArrow, context.core.t.Play, modifier = Modifier.size(26.dp))
        }
    }
}

// --- folder helpers ----------------------------------------------------------------------------

/** First folder from the root that has songs or more than one subfolder. */
private fun homeOf(root: SimpleFileSystem.Folder): SimpleFileSystem.Folder {
    var folder = root
    while (true) {
        val children = folder.children.values
        val only = children.singleOrNull() as? SimpleFileSystem.Folder ?: return folder
        folder = only
    }
}

private fun SimpleFileSystem.Folder.isInside(ancestor: SimpleFileSystem.Folder): Boolean {
    var folder: SimpleFileSystem.Folder? = this
    while (folder != null) {
        if (folder === ancestor) return true
        folder = folder.parent
    }
    return false
}

/** Folders from [home] down to [current], both included. */
private fun trailFrom(
    home: SimpleFileSystem.Folder,
    current: SimpleFileSystem.Folder,
): List<SimpleFileSystem.Folder> {
    val trail = mutableListOf<SimpleFileSystem.Folder>()
    var folder: SimpleFileSystem.Folder? = current
    while (folder != null) {
        trail.add(0, folder)
        if (folder === home) break
        folder = folder.parent
    }
    return trail
}

/** Path of [folder] below [root], as "a/b/c" (empty for the root itself). */
private fun relativePath(root: SimpleFileSystem.Folder, folder: SimpleFileSystem.Folder): String {
    val names = mutableListOf<String>()
    var f: SimpleFileSystem.Folder? = folder
    while (f != null && f !== root) {
        names.add(0, f.name)
        f = f.parent
    }
    return names.joinToString("/")
}

private fun resolveFolder(root: SimpleFileSystem.Folder, path: String?): SimpleFileSystem.Folder? {
    if (path.isNullOrEmpty()) return null
    var folder = root
    for (name in path.split("/")) {
        folder = folder.children[name] as? SimpleFileSystem.Folder ?: return null
    }
    return folder
}

private fun SimpleFileSystem.Folder.subfolders() = children.values
    .filterIsInstance<SimpleFileSystem.Folder>()
    .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name })

private fun SimpleFileSystem.Folder.songIds() = children.values
    .filterIsInstance<SimpleFileSystem.File>()
    .mapNotNull { it.data as? String }

private fun SimpleFileSystem.Folder.allSongIds(): List<String> =
    songIds() + subfolders().flatMap { it.allSongIds() }

/** Every song under this folder: its own songs (user sort), then each subfolder's, by name. */
private fun SimpleFileSystem.Folder.allSongIds(context: ViewContext): List<String> =
    context.core.groove.song.sort(
        songIds(),
        context.core.settings.lastUsedSongsSortBy.value,
        context.core.settings.lastUsedSongsSortReverse.value,
    ) + subfolders().flatMap { it.allSongIds(context) }
