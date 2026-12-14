package com.junior0310.caramp.services.database

import com.junior0310.caramp.Core
import com.junior0310.caramp.services.database.store.ArtworkCacheStore
import com.junior0310.caramp.services.database.store.LyricsCacheStore

class Database(core: Core) {
    private val cache = CacheDatabase.create(core)
    private val persistent = PersistentDatabase.create(core)

    val artworkCache = ArtworkCacheStore(core)
    val lyricsCache = LyricsCacheStore(core)
    val songCache get() = cache.songs()
    val playlists get() = persistent.playlists()
}
