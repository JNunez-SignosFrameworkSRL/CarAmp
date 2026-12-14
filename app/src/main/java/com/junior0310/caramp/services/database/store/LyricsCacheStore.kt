package com.junior0310.caramp.services.database.store

import com.junior0310.caramp.Core
import com.junior0310.caramp.services.database.adapters.SQLiteKeyValueDatabaseAdapter

class LyricsCacheStore(val core: Core) {
    private val adapter = SQLiteKeyValueDatabaseAdapter(
        SQLiteKeyValueDatabaseAdapter.Transformer.AsString(),
        SQLiteKeyValueDatabaseAdapter.CacheOpenHelper(core.applicationContext, "lyrics", 1)
    )

    fun get(key: String) = adapter.get(key)
    fun put(key: String, value: String) = adapter.put(key, value)
    fun delete(key: String) = adapter.delete(key)
    fun delete(keys: Collection<String>) = adapter.delete(keys)
    fun keys() = adapter.keys()
    fun all() = adapter.all()
    fun clear() = adapter.clear()
}
