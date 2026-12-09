package com.backtune.player

import android.content.Context
import android.net.Uri
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.backtune.R
import com.backtune.data.db.DownloadDao
import com.backtune.data.db.PlaylistDao
import com.backtune.data.db.TrackDao
import com.backtune.data.model.DownloadEntity
import com.backtune.data.model.TrackEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Browse tree for Android Auto and other media browsers:
 *
 *   root ─ Recent ─ tracks
 *        ├ Favorites ─ tracks
 *        ├ Playlists ─ playlist ─ tracks
 *        └ Downloads ─ tracks
 *
 * Browse ids carry their list (e.g. `pl:12:<trackId>`), so picking a track
 * queues the whole list and starts at that track.
 */
@Singleton
class LibraryBrowser @Inject constructor(
    @ApplicationContext private val context: Context,
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val downloadDao: DownloadDao,
) {

    fun rootItem(): MediaItem = folder(ROOT, context.getString(R.string.app_name))

    suspend fun children(parentId: String): List<MediaItem> = when {
        parentId == ROOT -> listOf(
            folder(RECENT, context.getString(R.string.library_recent)),
            folder(FAVORITES, context.getString(R.string.library_favorites)),
            folder(PLAYLISTS, context.getString(R.string.library_playlists)),
            folder(DOWNLOADS, context.getString(R.string.library_downloads)),
        )
        parentId == RECENT -> trackDao.getRecent(50).map { playable("recent:${it.id}", it.toSimple()) }
        parentId == FAVORITES -> trackDao.getSaved().map { playable("fav:${it.id}", it.toSimple()) }
        parentId == PLAYLISTS -> playlistDao.getAllPlaylists().map { folder("playlist:${it.id}", it.name) }
        parentId.startsWith("playlist:") -> {
            val pid = parentId.removePrefix("playlist:").toLongOrNull() ?: return emptyList()
            playlistDao.getTracksForPlaylist(pid).map { playable("pl:$pid:${it.id}", it.toSimple()) }
        }
        parentId == DOWNLOADS -> downloadDao.getCompletedAudio().mapNotNull { d ->
            d.toSimple()?.let { playable("off:${d.id}", it) }
        }
        else -> emptyList()
    }

    /**
     * Turns a browse id into the queue it belongs to plus the start index.
     * Returns null for ids that aren't browse ids (normal in-app queue items).
     */
    suspend fun expand(browseId: String): Pair<List<SimpleTrack>, Int>? {
        fun <T> startAt(list: List<T>, match: (T) -> Boolean) =
            list.indexOfFirst(match).coerceAtLeast(0)
        return when {
            browseId.startsWith("recent:") -> {
                val id = browseId.removePrefix("recent:")
                trackDao.getById(id)?.let { listOf(it.toSimple()) to 0 }
            }
            browseId.startsWith("fav:") -> {
                val id = browseId.removePrefix("fav:")
                val list = trackDao.getSaved().map { it.toSimple() }
                list to startAt(list) { it.id == id }
            }
            browseId.startsWith("pl:") -> {
                val rest = browseId.removePrefix("pl:")
                val pid = rest.substringBefore(':').toLongOrNull() ?: return null
                val id = rest.substringAfter(':')
                val list = playlistDao.getTracksForPlaylist(pid).map { it.toSimple() }
                list to startAt(list) { it.id == id }
            }
            browseId.startsWith("off:") -> {
                val id = "offline:" + browseId.removePrefix("off:")
                val list = downloadDao.getCompletedAudio().mapNotNull { it.toSimple() }
                list to startAt(list) { it.id == id }
            }
            else -> null
        }
    }

    /** Full playable item for a bare queue id (track id or offline:<id>). */
    suspend fun resolve(mediaId: String): SimpleTrack? =
        if (mediaId.startsWith("offline:")) {
            downloadDao.getById(mediaId.removePrefix("offline:"))?.toSimple()
        } else {
            trackDao.getById(mediaId)?.toSimple()
        }

    private fun folder(id: String, title: String) = MediaItem.Builder()
        .setMediaId(id)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setIsBrowsable(true)
                .setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                .build()
        )
        .build()

    private fun playable(browseId: String, track: SimpleTrack) = MediaItem.Builder()
        .setMediaId(browseId)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.author)
                .setArtworkUri(track.thumbnailUrl?.let(Uri::parse))
                .setIsBrowsable(false)
                .setIsPlayable(true)
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build()
        )
        .build()

    private fun TrackEntity.toSimple() = SimpleTrack(
        id = id,
        title = title,
        author = author,
        durationMs = durationMs,
        thumbnailUrl = thumbnailUrl,
        streamUrl = streamUrl,
        mimeType = mimeType,
        sourceUrl = sourceUrl,
        resumePositionMs = resumePositionMs,
    )

    private fun DownloadEntity.toSimple(): SimpleTrack? {
        val uri = fileUri ?: return null
        return SimpleTrack(
            id = "offline:$id",
            title = title,
            author = author,
            durationMs = 0L,
            thumbnailUrl = thumbnailUrl,
            streamUrl = uri,
            mimeType = mimeType,
            sourceUrl = sourceUrl,
        )
    }

    companion object {
        const val ROOT = "root"
        const val RECENT = "recent"
        const val FAVORITES = "favorites"
        const val PLAYLISTS = "playlists"
        const val DOWNLOADS = "downloads"
    }
}
