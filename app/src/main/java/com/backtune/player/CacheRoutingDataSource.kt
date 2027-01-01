package com.backtune.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.TransferListener
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import java.io.IOException

/**
 * Sends only resolved songs (requests carrying a [StreamCache] key) through the
 * disk cache. Live playlists must be fetched afresh every time, and files on
 * the phone gain nothing from being copied.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class CacheRoutingDataSource(
    private val cached: DataSource.Factory,
    private val direct: DataSource.Factory,
    private val cacheEnabled: () -> Boolean,
) : DataSource {

    private val listeners = mutableListOf<TransferListener>()
    private var active: DataSource? = null

    override fun addTransferListener(transferListener: TransferListener) {
        listeners += transferListener
    }

    override fun open(dataSpec: DataSpec): Long {
        val factory = if (dataSpec.key?.startsWith(StreamCache.KEY_PREFIX) == true && cacheEnabled()) cached else direct
        val source = factory.createDataSource()
        listeners.forEach(source::addTransferListener)
        active = source
        return source.open(dataSpec)
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        active?.read(buffer, offset, length) ?: C.RESULT_END_OF_INPUT

    override fun getUri(): Uri? = active?.uri

    override fun getResponseHeaders(): Map<String, List<String>> = active?.responseHeaders ?: emptyMap()

    override fun close() {
        try {
            active?.close()
        } finally {
            active = null
        }
    }
}

/** Retries network hiccups as usual, but not answers that trying again can't change. */
@androidx.annotation.OptIn(UnstableApi::class)
class ResolverAwareErrorPolicy : DefaultLoadErrorHandlingPolicy() {
    override fun getRetryDelayMsFor(loadErrorInfo: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
        val final = generateSequence<Throwable>(loadErrorInfo.exception as IOException) { it.cause }
            .filterIsInstance<androidx.media3.datasource.DataSourceException>()
            .any { it.reason == StreamResolver.ERROR_CODE_UNRESOLVABLE || it.reason == StreamResolver.ERROR_CODE_WRONG_KIND }
        return if (final) C.TIME_UNSET else super.getRetryDelayMsFor(loadErrorInfo)
    }
}
