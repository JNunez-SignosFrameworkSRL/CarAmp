package com.junior0310.caramp.services.radio

import android.graphics.Bitmap
import androidx.core.graphics.drawable.toBitmap
import coil.imageLoader
import com.junior0310.caramp.Core
import com.junior0310.caramp.services.groove.Song
import com.junior0310.caramp.ui.helpers.Assets

class RadioArtworkCacher(val core: Core) {
    private val cached = mutableMapOf<String, Bitmap>()
    private val cacheLimit = 3

    // BigCar: the cache is read/written from concurrent background coroutines; every access goes
    // through synchronized(cached) (it was a plain LinkedHashMap → ConcurrentModificationException).
    suspend fun getArtwork(song: Song): Bitmap {
        return synchronized(cached) { cached[song.id] } ?: kotlin.run {
            val result = core.applicationContext.imageLoader
                .execute(song.createArtworkImageRequest(core).build())
            val bitmap = result.drawable?.toBitmap() ?: getDefaultArtwork()
            updateCache(song.id, bitmap)
            bitmap
        }
    }

    private fun getDefaultArtwork(): Bitmap {
        // BigCar: the accent-colored default artwork (cached per accent in Assets).
        return Assets.placeholderBitmap()
    }

    private fun updateCache(key: String, value: Bitmap) {
        synchronized(cached) {
            if (!cached.containsKey(key) && cached.size >= cacheLimit) {
                cached.remove(cached.keys.first())
            }
            cached[key] = value
        }
    }
}
