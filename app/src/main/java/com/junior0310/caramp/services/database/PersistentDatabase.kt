package com.junior0310.caramp.services.database

import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.database.store.PlaylistStore
import com.junior0310.caramp.services.groove.Playlist
import com.junior0310.caramp.utils.RoomConvertors

@Database(entities = [Playlist::class], version = 1)
@TypeConverters(RoomConvertors::class)
abstract class PersistentDatabase : RoomDatabase() {
    abstract fun playlists(): PlaylistStore

    companion object {
        fun create(core: Core) = Room
            .databaseBuilder(
                core.applicationContext,
                PersistentDatabase::class.java,
                "persistent"
            )
            .build()
    }
}
