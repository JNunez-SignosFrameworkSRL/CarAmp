package com.junior0310.caramp.ui.helpers

import com.junior0310.caramp.utils.SimpleFileSystem
import com.junior0310.caramp.utils.SimplePath

fun SimpleFileSystem.Folder.navigateToFolder(path: SimplePath): SimpleFileSystem.Folder? {
    var folder: SimpleFileSystem.Folder? = this
    path.parts.forEach { x ->
        folder = folder?.let {
            val child = it.children[x]
            child as? SimpleFileSystem.Folder
        }
    }
    return folder
}

// BigCar: deepest common ancestor of everything in the tree — descends while a folder holds
// exactly one subfolder and no files. With one library media folder this lands on that folder;
// with several it lands on their common holder. Used as the browser's first-run start point.
fun SimpleFileSystem.Folder.commonContentRoot(): SimpleFileSystem.Folder {
    var folder = this
    while (true) {
        val subFolders = folder.children.values.filterIsInstance<SimpleFileSystem.Folder>()
        val hasFiles = folder.children.size > subFolders.size
        if (hasFiles || subFolders.size != 1) return folder
        folder = subFolders.first()
    }
}

// BigCar: a folder's path relative to this tree root — what navigateToFolder() can resolve
// (fullPath includes the root's own name, which navigateToFolder must NOT receive).
fun SimpleFileSystem.Folder.relativePathOf(descendant: SimpleFileSystem.Folder): SimplePath =
    SimplePath(descendant.fullPath.parts.drop(fullPath.parts.size).joinToString("/"))
