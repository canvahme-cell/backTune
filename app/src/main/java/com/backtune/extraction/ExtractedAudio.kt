package com.backtune.extraction

data class AudioStreamInfo(
    val url: String,
    val mimeType: String,
    val bitrate: Int,
    val averageBitrate: Int,
    val formatName: String = "",
    val contentLengthBytes: Long = -1L,
)

data class VideoStreamInfo(
    val url: String,
    val mimeType: String,
    val resolution: String,
    val height: Int,
    val fps: Int = 30,
    val formatName: String = "MP4",
    val isVideoOnly: Boolean = false,
    val contentLengthBytes: Long = -1L,
)

data class VideoChapter(
    val title: String,
    val startMs: Long,
)

data class SearchResultItem(
    val title: String,
    val author: String,
    val url: String,
    val thumbnailUrl: String?,
    val durationMs: Long,
)

data class ImportedPlaylist(
    val title: String,
    val items: List<SearchResultItem>,
)

data class ExtractedAudio(
    val platform: Platform,
    val sourceUrl: String,
    val title: String,
    val author: String,
    val durationMs: Long,
    val thumbnailUrl: String?,
    val streams: List<AudioStreamInfo>,
)

data class ExtractedMedia(
    val platform: Platform,
    val sourceUrl: String,
    val title: String,
    val author: String,
    val durationMs: Long,
    val thumbnailUrl: String?,
    val audioStreams: List<AudioStreamInfo>,
    val videoStreams: List<VideoStreamInfo>,
    val chapters: List<VideoChapter> = emptyList(),
    /** "Up next" style suggestions; used for radio/autoplay and For you. */
    val related: List<SearchResultItem> = emptyList(),
    val uploaderUrl: String? = null,
    val uploaderAvatarUrl: String? = null,
    /** Live now: [audioStreams] holds one HLS playlist, and there is nothing to download. */
    val isLive: Boolean = false,
) {
    fun toExtractedAudio(): ExtractedAudio = ExtractedAudio(
        platform = platform,
        sourceUrl = sourceUrl,
        title = title,
        author = author,
        durationMs = durationMs,
        thumbnailUrl = thumbnailUrl,
        streams = audioStreams,
    )
}
