package com.backtune.extraction.newpipe

import android.util.Log
import com.backtune.core.AppError
import com.backtune.core.AppErrorKind
import com.backtune.core.AppResult
import com.backtune.core.DiagnosticsLog
import com.backtune.core.DispatcherProvider
import com.backtune.extraction.AudioStreamInfo
import com.backtune.extraction.ExtractedAudio
import com.backtune.extraction.ExtractedMedia
import com.backtune.extraction.ImportedPlaylist
import com.backtune.extraction.Platform
import com.backtune.extraction.SearchResultItem
import com.backtune.extraction.StreamExtractor
import com.backtune.extraction.UrlNormalizer
import com.backtune.extraction.VideoChapter
import com.backtune.extraction.VideoStreamInfo
import com.backtune.player.StreamResolver
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.Page
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.downloader.Downloader
import org.schabi.newpipe.extractor.downloader.Request
import org.schabi.newpipe.extractor.downloader.Response
import org.schabi.newpipe.extractor.exceptions.ExtractionException
import org.schabi.newpipe.extractor.localization.Localization
import org.schabi.newpipe.extractor.playlist.PlaylistInfo
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import java.io.IOException
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Minimal HTTP bridge NewPipe Extractor requires. Only used for small
 * metadata requests, never for media streaming.
 */
private class OkHttpDownloader : Downloader() {

    private val client = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    override fun execute(request: Request): Response {
        val builder = okhttp3.Request.Builder().url(request.url())
        request.headers().forEach { (name, values) ->
            values.forEach { builder.header(name, it) }
        }
        val body = request.dataToSend()
        if (body != null) {
            builder.method(
                request.httpMethod(),
                body.toRequestBody("application/json".toMediaType()),
            )
        } else {
            builder.method(request.httpMethod(), null)
        }
        client.newCall(builder.build()).execute().use { response ->
            return Response(
                response.code,
                response.message,
                response.headers.toMultimap(),
                response.body?.string(),
                response.request.url.toString(),
            )
        }
    }
}

@Singleton
class NewPipeStreamExtractor @Inject constructor(
    private val dispatchers: DispatcherProvider,
    private val diagnosticsLog: DiagnosticsLog,
) : StreamExtractor {

    private val initLock = Any()

    @Volatile
    private var initialized = false

    fun ensureInitialized() {
        if (initialized) return
        synchronized(initLock) {
            if (!initialized) {
                NewPipe.init(OkHttpDownloader(), Localization.fromLocale(Locale.getDefault()))
                initialized = true
            }
        }
    }

    override suspend fun extract(url: String): AppResult<ExtractedAudio> =
        when (val media = extractMedia(url)) {
            is AppResult.Success -> AppResult.Success(media.value.toExtractedAudio())
            is AppResult.Failure -> media
        }

    override suspend fun extractMedia(url: String): AppResult<ExtractedMedia> = try {
        val info = withContext(dispatchers.io) {
            ensureInitialized()
            StreamInfo.getInfo(ServiceList.YouTube, url)
        }
        val isLive = info.streamType.isLive()
        val durationSec = info.duration.coerceAtLeast(0L)
        // Live streams come only as an HLS playlist.
        val liveStreams = listOfNotNull(
            info.hlsUrl?.takeIf { isLive && it.isNotBlank() }?.let {
                AudioStreamInfo(url = it, mimeType = StreamResolver.LIVE_MIME, bitrate = 0, averageBitrate = 0, formatName = "HLS")
            }
        )
        val audioStreams = if (isLive) liveStreams else info.audioStreams
            .filter { !it.content.isNullOrBlank() }
            .map { stream ->
                val reportedBytes = stream.itagItem?.contentLength ?: -1L
                val bitrate = stream.averageBitrate.takeIf { it > 0 } ?: stream.bitrate
                val estimatedBytes = if (reportedBytes > 0) reportedBytes
                else if (durationSec > 0 && bitrate > 0) (bitrate.toLong() * durationSec) / 8L
                else -1L

                AudioStreamInfo(
                    url = stream.content,
                    mimeType = stream.format?.mimeType ?: "audio/mp4",
                    bitrate = stream.bitrate,
                    averageBitrate = stream.averageBitrate,
                    formatName = stream.format?.name ?: "M4A",
                    contentLengthBytes = estimatedBytes,
                )
            }
            .sortedByDescending { it.bitrate }

        val muxedVideos = info.videoStreams
            .filter { !it.content.isNullOrBlank() }
            .map { stream ->
                val reportedBytes = stream.itagItem?.contentLength ?: -1L
                VideoStreamInfo(
                    url = stream.content,
                    mimeType = stream.format?.mimeType ?: "video/mp4",
                    resolution = stream.getResolution(),
                    height = parseHeight(stream.getResolution()),
                    fps = stream.fps,
                    formatName = stream.format?.name ?: "MP4",
                    isVideoOnly = false,
                    contentLengthBytes = reportedBytes,
                )
            }

        val videoOnlyStreams = info.videoOnlyStreams
            .filter { !it.content.isNullOrBlank() }
            .filter { (it.format?.mimeType ?: "").contains("mp4", ignoreCase = true) }
            .map { stream ->
                val reportedBytes = stream.itagItem?.contentLength ?: -1L
                VideoStreamInfo(
                    url = stream.content,
                    mimeType = stream.format?.mimeType ?: "video/mp4",
                    resolution = stream.getResolution(),
                    height = parseHeight(stream.getResolution()),
                    fps = stream.fps,
                    formatName = stream.format?.name ?: "MP4",
                    isVideoOnly = true,
                    contentLengthBytes = reportedBytes,
                )
            }

        // Prefer muxed when same height exists; otherwise include MP4 video-only (720p/1080p) for MediaMuxer.
        val combinedVideos = if (isLive) emptyList() else (muxedVideos + videoOnlyStreams)
            .distinctBy { it.height to it.formatName }
            .sortedBy { it.height }

        val chapters = info.streamSegments.orEmpty().map { seg ->
            VideoChapter(
                title = seg.title.orEmpty(),
                startMs = (seg.startTimeSeconds * 1000L).coerceAtLeast(0L),
            )
        }

        if (audioStreams.isEmpty() && combinedVideos.isEmpty()) {
            AppResult.Failure(AppError(AppErrorKind.NO_AUDIO_STREAM, "No audio stream found"))
        } else {
            AppResult.Success(
                ExtractedMedia(
                    platform = Platform.YOUTUBE,
                    sourceUrl = url,
                    title = info.name,
                    author = info.uploaderName,
                    durationMs = (info.duration * 1000L).coerceAtLeast(0L),
                    thumbnailUrl = info.thumbnails.firstOrNull()?.url,
                    audioStreams = audioStreams,
                    videoStreams = combinedVideos,
                    chapters = chapters,
                    related = info.relatedItems
                        .filterIsInstance<StreamInfoItem>()
                        .filter { !it.isShortFormContent && !it.streamType.isLive() && !it.url.isNullOrBlank() }
                        .map { it.toSearchResult() },
                    uploaderUrl = info.uploaderUrl,
                    uploaderAvatarUrl = info.uploaderAvatars.maxByOrNull { it.height }?.url,
                    isLive = isLive,
                )
            )
        }
    } catch (e: IOException) {
        Log.e(TAG, "Network error extracting $url", e)
        val error = AppError(AppErrorKind.NETWORK, "Network error", e)
        diagnosticsLog.record(url, error)
        AppResult.Failure(error)
    } catch (e: ExtractionException) {
        Log.e(TAG, "Extraction failed for $url", e)
        val error = AppError(AppErrorKind.EXTRACTION_FAILED, e.message, e)
        diagnosticsLog.record(url, error)
        AppResult.Failure(error)
    } catch (e: Exception) {
        Log.e(TAG, "Unexpected error extracting $url", e)
        val error = AppError(AppErrorKind.UNKNOWN, e.message, e)
        diagnosticsLog.record(url, error)
        AppResult.Failure(error)
    }

    override suspend fun search(query: String): AppResult<List<SearchResultItem>> = try {
        val info = withContext(dispatchers.io) {
            ensureInitialized()
            val qh = ServiceList.YouTube.searchQHFactory.fromQuery(query)
            SearchInfo.getInfo(ServiceList.YouTube, qh)
        }
        val items = info.relatedItems
            .filterIsInstance<StreamInfoItem>()
            .map { item ->
                SearchResultItem(
                    title = item.name.orEmpty(),
                    author = item.uploaderName.orEmpty(),
                    url = item.url.orEmpty(),
                    thumbnailUrl = item.thumbnails.firstOrNull()?.url,
                    durationMs = (item.duration * 1000L).coerceAtLeast(0L),
                )
            }
            .filter { it.url.isNotBlank() && it.title.isNotBlank() }
        AppResult.Success(items)
    } catch (e: IOException) {
        AppResult.Failure(AppError(AppErrorKind.NETWORK, "Network error", e))
    } catch (e: Exception) {
        AppResult.Failure(AppError(AppErrorKind.EXTRACTION_FAILED, e.message, e))
    }

    override suspend fun extractPlaylist(url: String): AppResult<ImportedPlaylist> = try {
        val canonical = UrlNormalizer.canonicalPlaylistUrl(url) ?: url
        val isMix = UrlNormalizer.playlistIdOf(url)?.let(UrlNormalizer::isMixPlaylistId) == true
        val limit = if (isMix) MAX_MIX_ITEMS else MAX_PLAYLIST_ITEMS
        val (title, streams) = withContext(dispatchers.io) {
            ensureInitialized()
            val info = PlaylistInfo.getInfo(ServiceList.YouTube, canonical)
            val collected = LinkedHashMap<String, StreamInfoItem>()
            fun addAll(items: List<*>) {
                items.filterIsInstance<StreamInfoItem>()
                    .filter { !it.url.isNullOrBlank() }
                    .forEach { collected.putIfAbsent(it.url, it) }
            }
            addAll(info.relatedItems)
            var page = info.nextPage
            var pagesFetched = 0
            // Follow continuation pages until the list ends or hits the cap.
            // Mixes never really end, so they get a much lower cap.
            while (Page.isValid(page) && collected.size < limit && pagesFetched < MAX_PAGES) {
                val more = PlaylistInfo.getMoreItems(ServiceList.YouTube, canonical, page)
                val before = collected.size
                addAll(more.items)
                pagesFetched++
                if (collected.size == before) break
                page = more.nextPage
            }
            info.name.orEmpty() to collected.values.take(limit)
        }
        val items = streams.map { item ->
            SearchResultItem(
                title = item.name.orEmpty(),
                author = item.uploaderName.orEmpty(),
                url = item.url.orEmpty(),
                thumbnailUrl = item.thumbnails.firstOrNull()?.url,
                durationMs = (item.duration * 1000L).coerceAtLeast(0L),
            )
        }
        if (items.isEmpty()) {
            AppResult.Failure(AppError(AppErrorKind.EXTRACTION_FAILED, "Playlist is empty or private"))
        } else {
            AppResult.Success(
                ImportedPlaylist(
                    title = title.ifBlank { if (isMix) "YouTube Mix" else "YouTube Playlist" },
                    items = items,
                )
            )
        }
    } catch (e: IOException) {
        AppResult.Failure(AppError(AppErrorKind.NETWORK, "Network error", e))
    } catch (e: Exception) {
        Log.e(TAG, "Playlist extraction failed for $url", e)
        diagnosticsLog.record(url, AppError(AppErrorKind.EXTRACTION_FAILED, e.message, e))
        AppResult.Failure(AppError(AppErrorKind.EXTRACTION_FAILED, e.message, e))
    }

    private fun StreamInfoItem.toSearchResult() = SearchResultItem(
        title = name.orEmpty(),
        author = uploaderName.orEmpty(),
        url = url.orEmpty(),
        thumbnailUrl = thumbnails.maxByOrNull { it.height }?.url ?: thumbnails.firstOrNull()?.url,
        durationMs = (duration * 1000L).coerceAtLeast(0L),
    )

    private fun parseHeight(resolution: String): Int =
        Regex("""(\d+)""").find(resolution)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
}

private const val TAG = "BackTune/Extractor"

internal fun org.schabi.newpipe.extractor.stream.StreamType.isLive() =
    this == org.schabi.newpipe.extractor.stream.StreamType.LIVE_STREAM ||
        this == org.schabi.newpipe.extractor.stream.StreamType.AUDIO_LIVE_STREAM
private const val MAX_PLAYLIST_ITEMS = 2_000
private const val MAX_MIX_ITEMS = 100
private const val MAX_PAGES = 60
