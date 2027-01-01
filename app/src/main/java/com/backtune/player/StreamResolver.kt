package com.backtune.player

import android.net.Uri
import androidx.media3.common.PlaybackException
import com.backtune.core.AppError
import com.backtune.core.AppErrorKind
import com.backtune.core.AppResult
import com.backtune.extraction.AudioStreamInfo
import com.backtune.extraction.ExtractedMedia
import com.backtune.extraction.StreamExtractor
import com.backtune.extraction.StreamUrlValidator
import com.backtune.extraction.UrlNormalizer
import com.backtune.extraction.Platform
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Shared, in-memory cache of extracted media keyed by source URL.
 *
 * Both the player service (resolving lazy queue items just before they
 * play) and the UI (chapters, video mode, downloads) go through here, so a
 * track is extracted once and every expired stream URL is refreshed in one
 * place. Concurrent requests for the same URL share a single extraction.
 */
@Singleton
class StreamResolver @Inject constructor(
    private val extractor: StreamExtractor,
) {

    private class Entry(val media: ExtractedMedia, val fetchedAtMs: Long)
    private class FailureEntry(val error: AppError, val atMs: Long)

    private val cache = ConcurrentHashMap<String, Entry>()
    private val failures = ConcurrentHashMap<String, FailureEntry>()
    private val locks = ConcurrentHashMap<String, Mutex>()

    /** Returns cached media if its audio URL is still valid, without network. */
    fun cached(sourceUrl: String): ExtractedMedia? {
        val entry = cache[sourceUrl] ?: return null
        return entry.media.takeIf { isFresh(entry) }
    }

    suspend fun getMedia(sourceUrl: String, forceRefresh: Boolean = false): AppResult<ExtractedMedia> {
        if (!forceRefresh) cached(sourceUrl)?.let { return AppResult.Success(it) }
        val lock = locks.getOrPut(sourceUrl) { Mutex() }
        return lock.withLock {
            // Another caller may have finished the extraction while we waited.
            if (!forceRefresh) cached(sourceUrl)?.let { return@withLock AppResult.Success(it) }
            val recentFailure = failures[sourceUrl]
            if (!forceRefresh && recentFailure != null &&
                System.currentTimeMillis() - recentFailure.atMs < FAILURE_TTL_MS
            ) {
                return@withLock AppResult.Failure(recentFailure.error)
            }
            when (val res = extractor.extractMedia(sourceUrl)) {
                is AppResult.Success -> {
                    cache[sourceUrl] = Entry(res.value, System.currentTimeMillis())
                    failures.remove(sourceUrl)
                    res
                }
                is AppResult.Failure -> {
                    failures[sourceUrl] = FailureEntry(res.error, System.currentTimeMillis())
                    res
                }
            }
        }
    }

    /** Resolves the audio stream that plays for [sourceUrl] (highest bitrate). */
    suspend fun resolveAudio(sourceUrl: String): AppResult<AudioStreamInfo> =
        when (val res = getMedia(sourceUrl)) {
            is AppResult.Success -> bestAudio(res.value)
                ?.let { AppResult.Success(it) }
                ?: AppResult.Failure(AppError(AppErrorKind.NO_AUDIO_STREAM, "No audio stream found"))
            is AppResult.Failure -> res
        }

    private fun isFresh(entry: Entry): Boolean {
        val url = bestAudio(entry.media)?.url ?: return false
        return !StreamUrlValidator.isExpiredOrStale(url, entry.fetchedAtMs)
    }

    companion object {
        private const val FAILURE_TTL_MS = 30_000L

        /** Player error code for a queue item whose stream can't be resolved at all. */
        const val ERROR_CODE_UNRESOLVABLE = PlaybackException.CUSTOM_ERROR_CODE_BASE + 1

        /** The item was queued as a normal track but is a live stream, or the other way round. */
        const val ERROR_CODE_WRONG_KIND = PlaybackException.CUSTOM_ERROR_CODE_BASE + 2

        /** HLS, the only form YouTube offers for live streams. */
        const val LIVE_MIME = "application/x-mpegURL"

        const val LAZY_SCHEME = "backtune"
        private const val LAZY_HOST = "stream"
        private const val PARAM_SOURCE = "src"
        private const val PARAM_HINT = "hint"
        private const val PARAM_LIVE = "live"

        fun bestAudio(media: ExtractedMedia): AudioStreamInfo? =
            media.audioStreams.maxByOrNull { it.bitrate }

        /**
         * True for queue items that stream from YouTube or Facebook. Those get a
         * lazy URI so the real stream URL is fetched (or refreshed) only when the
         * item is about to load. Local files and downloads are left alone.
         */
        fun shouldResolveLazily(track: SimpleTrack): Boolean {
            if (UrlNormalizer.detectPlatform(track.sourceUrl) == Platform.UNKNOWN) return false
            val stream = track.streamUrl
            return stream.isBlank() || stream.startsWith("http://") || stream.startsWith("https://")
        }

        /** A `backtune://stream?src=…&hint=…` URI; `hint` is a cached stream URL, if any. */
        fun lazyUri(sourceUrl: String, hintStreamUrl: String?, live: Boolean = false): Uri =
            Uri.Builder()
                .scheme(LAZY_SCHEME)
                .authority(LAZY_HOST)
                .appendQueryParameter(PARAM_SOURCE, sourceUrl)
                .apply { if (live) appendQueryParameter(PARAM_LIVE, "1") }
                .apply { if (!hintStreamUrl.isNullOrBlank()) appendQueryParameter(PARAM_HINT, hintStreamUrl) }
                .build()

        fun isLazyUri(uri: Uri): Boolean = uri.scheme == LAZY_SCHEME && uri.authority == LAZY_HOST

        fun isLiveUri(uri: Uri): Boolean = uri.getQueryParameter(PARAM_LIVE) == "1"

        fun sourceOf(uri: Uri): String? = uri.getQueryParameter(PARAM_SOURCE)

        fun hintOf(uri: Uri): String? = uri.getQueryParameter(PARAM_HINT)
    }
}
