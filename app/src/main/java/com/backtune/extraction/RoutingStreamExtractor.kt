package com.backtune.extraction

import com.backtune.core.AppError
import com.backtune.core.AppErrorKind
import com.backtune.core.AppResult
import com.backtune.extraction.facebook.FacebookStreamExtractor
import com.backtune.extraction.newpipe.NewPipeStreamExtractor
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Routes extraction requests to the appropriate platform extractor
 * while keeping callers decoupled behind [StreamExtractor].
 */
@Singleton
class RoutingStreamExtractor @Inject constructor(
    private val youtube: NewPipeStreamExtractor,
    private val facebook: FacebookStreamExtractor,
) : StreamExtractor {

    override suspend fun extract(url: String): AppResult<ExtractedAudio> =
        when (UrlNormalizer.detectPlatform(url)) {
            Platform.YOUTUBE -> youtube.extract(url)
            Platform.FACEBOOK -> facebook.extract(url)
            Platform.UNKNOWN -> AppResult.Failure(AppError(AppErrorKind.UNSUPPORTED_URL))
        }

    override suspend fun extractMedia(url: String): AppResult<ExtractedMedia> =
        when (UrlNormalizer.detectPlatform(url)) {
            Platform.YOUTUBE -> youtube.extractMedia(url)
            Platform.FACEBOOK -> facebook.extractMedia(url)
            Platform.UNKNOWN -> AppResult.Failure(AppError(AppErrorKind.UNSUPPORTED_URL))
        }

    override suspend fun search(query: String): AppResult<List<SearchResultItem>> =
        youtube.search(query)

    override suspend fun extractPlaylist(url: String): AppResult<ImportedPlaylist> =
        if (UrlNormalizer.isYouTubePlaylistUrl(url)) {
            youtube.extractPlaylist(url)
        } else {
            AppResult.Failure(AppError(AppErrorKind.UNSUPPORTED_URL))
        }
}
