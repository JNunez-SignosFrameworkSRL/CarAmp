package com.junior0310.caramp.services.database.store

import com.junior0310.caramp.Core
import com.junior0310.caramp.services.database.adapters.FileTreeDatabaseAdapter
import java.nio.file.Paths

class ArtworkCacheStore(val core: Core) {
    private val adapter = FileTreeDatabaseAdapter(
        Paths
            .get(core.applicationContext.dataDir.absolutePath, "covers")
            .toFile()
    )

    fun get(key: String) = adapter.get(key)
    fun all() = adapter.list()
    fun clear() = adapter.clear()
}
