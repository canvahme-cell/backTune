package com.backtune.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Disk cache for streamed audio, so replaying a track (or seeking back)
 * doesn't download it again. Bounded LRU; lives in the app's cache dir.
 */
@OptIn(UnstableApi::class)
@Singleton
class StreamCache @Inject constructor(
    @ApplicationContext context: Context,
) {
    val directory: File = File(context.cacheDir, DIR_NAME)

    val cache: SimpleCache by lazy {
        SimpleCache(
            directory,
            LeastRecentlyUsedCacheEvictor(MAX_BYTES),
            StandaloneDatabaseProvider(context),
        )
    }

    fun sizeBytes(): Long = runCatching { cache.cacheSpace }.getOrDefault(0L)

    /** Removes every cached stream. Safe while the cache is open. */
    fun clear() {
        runCatching {
            cache.keys.toList().forEach { key -> cache.removeResource(key) }
        }
    }

    companion object {
        const val DIR_NAME = "exo_stream_cache"
        const val KEY_PREFIX = "bt:"
        const val MAX_BYTES = 400L * 1024 * 1024

        /**
         * Stable cache key for a resolved stream. Google's URLs change on every
         * resolution, so key by the source video plus format (itag) instead.
         */
        fun keyFor(sourceUrl: String, streamUrl: String): String {
            val itag = streamUrl.substringAfter('?', "")
                .split('&')
                .firstOrNull { it.startsWith("itag=") }
                ?.substringAfter('=')
            return "$KEY_PREFIX$sourceUrl#${itag ?: "default"}"
        }
    }
}
