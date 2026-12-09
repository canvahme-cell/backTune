package com.backtune.extraction

import com.backtune.core.AppResult

/**
 * Abstraction over platform-specific stream extraction.
 * Implementations must be safe to call from any thread and must not
 * cache results themselves (caching belongs above this interface).
 */
interface StreamExtractor {
    /**
     * Resolves a video URL to audio-only stream candidates plus metadata.
     * Never throws; all failures come back as AppResult.Failure.
     */
    suspend fun extract(url: String): AppResult<ExtractedAudio>

    /**
     * Resolves a video URL to both audio and video stream candidates for
     * Snaptube-style quality selection and downloading.
     */
    suspend fun extractMedia(url: String): AppResult<ExtractedMedia>

    suspend fun search(query: String): AppResult<List<SearchResultItem>>

    suspend fun extractPlaylist(url: String): AppResult<ImportedPlaylist>
}
