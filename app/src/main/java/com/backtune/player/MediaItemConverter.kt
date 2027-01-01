package com.backtune.player

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata

object MediaItemConverter {

    private const val KEY_SOURCE_URL = "backtune_source_url"
    private const val KEY_DURATION = "backtune_duration_ms"

    fun toMediaItem(track: SimpleTrack): MediaItem =
        MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(playbackUri(track))
            .setMimeType(track.mimeType)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.author)
                    .setArtworkUri(track.thumbnailUrl?.let(Uri::parse))
                    .setExtras(
                        Bundle().apply {
                            putString(KEY_SOURCE_URL, track.sourceUrl)
                            putLong(KEY_DURATION, track.durationMs)
                        }
                    )
                    .build()
            )
            .build()

    /**
     * Remote tracks get a lazy URI that PlaybackService resolves right before
     * loading, so long queues start instantly and expired URLs self-heal.
     */
    private fun playbackUri(track: SimpleTrack): Uri =
        if (StreamResolver.shouldResolveLazily(track)) {
            StreamResolver.lazyUri(
                track.sourceUrl,
                track.streamUrl,
                live = track.mimeType == StreamResolver.LIVE_MIME,
            )
        } else {
            Uri.parse(track.streamUrl)
        }

    fun sourceUrlOf(item: MediaItem): String? =
        item.mediaMetadata.extras?.getString(KEY_SOURCE_URL)

    /**
     * Rebuilds a track from a queue item (for saving the queue). Remote items
     * keep only a still-useful cached URL; everything else resolves lazily.
     */
    fun toSimpleTrack(item: MediaItem): SimpleTrack {
        val uri = item.localConfiguration?.uri
        val stream = when {
            uri == null -> ""
            StreamResolver.isLazyUri(uri) -> StreamResolver.hintOf(uri).orEmpty()
            uri.scheme == "content" || uri.scheme == "file" -> uri.toString()
            else -> ""
        }
        val meta = item.mediaMetadata
        return SimpleTrack(
            id = item.mediaId,
            title = meta.title?.toString().orEmpty(),
            author = meta.artist?.toString().orEmpty(),
            durationMs = meta.extras?.getLong(KEY_DURATION) ?: 0L,
            thumbnailUrl = meta.artworkUri?.toString(),
            streamUrl = stream,
            mimeType = item.localConfiguration?.mimeType ?: "audio/mp4",
            sourceUrl = sourceUrlOf(item).orEmpty(),
        )
    }
}
