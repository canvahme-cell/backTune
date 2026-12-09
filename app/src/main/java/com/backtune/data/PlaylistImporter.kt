package com.backtune.data

import com.backtune.core.AppResult
import com.backtune.extraction.StreamExtractor
import com.backtune.extraction.UrlNormalizer
import com.backtune.player.SimpleTrack
import javax.inject.Inject
import javax.inject.Singleton

data class PlaylistImportResult(
    val playlistId: Long,
    val title: String,
    val tracks: List<SimpleTrack>,
    /** Index of the video the link pointed at (`watch?v=…&list=…`), else 0. */
    val startIndex: Int,
)

/**
 * Turns a YouTube playlist link into a saved local playlist. Tracks are
 * stored without stream URLs; the player resolves each one lazily.
 */
@Singleton
class PlaylistImporter @Inject constructor(
    private val extractor: StreamExtractor,
    private val playlistRepository: PlaylistRepository,
) {

    suspend fun import(url: String): AppResult<PlaylistImportResult> =
        when (val res = extractor.extractPlaylist(url)) {
            is AppResult.Failure -> res
            is AppResult.Success -> {
                val imported = res.value
                val tracks = imported.items.map { item ->
                    SimpleTrack(
                        id = item.url,
                        title = item.title,
                        author = item.author,
                        durationMs = item.durationMs,
                        thumbnailUrl = item.thumbnailUrl,
                        streamUrl = "",
                        mimeType = "audio/mp4",
                        sourceUrl = item.url,
                    )
                }
                val playlistId = playlistRepository.createPlaylist(imported.title)
                playlistRepository.addSimpleTracks(playlistId, tracks)
                val startVideo = UrlNormalizer.videoIdOf(url)
                val startIndex = startVideo
                    ?.let { vid -> tracks.indexOfFirst { UrlNormalizer.videoIdOf(it.sourceUrl) == vid } }
                    ?.takeIf { it >= 0 }
                    ?: 0
                AppResult.Success(PlaylistImportResult(playlistId, imported.title, tracks, startIndex))
            }
        }
}
