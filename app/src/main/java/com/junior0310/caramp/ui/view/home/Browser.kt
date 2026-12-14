package com.junior0310.caramp.ui.view.home

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.junior0310.caramp.ui.components.LoaderScaffold
import com.junior0310.caramp.ui.components.SongExplorerList
import com.junior0310.caramp.ui.helpers.ViewContext
import com.junior0310.caramp.ui.helpers.commonContentRoot
import com.junior0310.caramp.ui.helpers.navigateToFolder
import com.junior0310.caramp.ui.helpers.relativePathOf
import com.junior0310.caramp.utils.SimplePath

@Composable
fun BrowserView(context: ViewContext) {
    val isUpdating by context.core.groove.song.isUpdating.collectAsState()
    val id by context.core.groove.song.id.collectAsState()
    val explorer = context.core.groove.song.explorer
    val lastUsedFolderPath by context.core.settings.lastUsedBrowserPath.flow.collectAsState()

    // BigCar: start point priority — (1) last folder used, when it still exists; (2) otherwise
    // the common holder of the library's media folders (so no digging down from root on first
    // use after a fresh install). Note: stored paths carry the tree root's own name as their
    // first part, which navigateToFolder must not receive — that mismatch is also why the
    // last-used restore never worked and the browser always opened at root.
    val initialPath = remember(id) {
        val stored = lastUsedFolderPath
            ?.let { SimplePath(it) }
            ?.let { path ->
                when (path.parts.firstOrNull()) {
                    explorer.name -> SimplePath(path.parts.drop(1).joinToString("/"))
                    else -> path
                }
            }
        val target = stored
            ?.takeIf { it.parts.isNotEmpty() }
            ?.let { explorer.navigateToFolder(it) }
            ?: explorer.commonContentRoot()
        explorer.relativePathOf(target)
    }

    LoaderScaffold(context, isLoading = isUpdating) {
        SongExplorerList(
            context,
            initialPath = initialPath,
            key = id,
            explorer = explorer,
            onPathChange = { path ->
                context.core.settings.lastUsedBrowserPath.setValue(path.pathString)
            }
        )
    }
}
