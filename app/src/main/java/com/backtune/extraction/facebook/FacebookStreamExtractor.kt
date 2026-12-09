package com.backtune.extraction.facebook

import android.util.Log
import com.backtune.core.AppError
import com.backtune.core.AppErrorKind
import com.backtune.core.AppResult
import com.backtune.core.DiagnosticsLog
import com.backtune.core.DispatcherProvider
import com.backtune.core.NetworkConstants
import com.backtune.extraction.AudioStreamInfo
import com.backtune.extraction.ExtractedAudio
import com.backtune.extraction.ExtractedMedia
import com.backtune.extraction.Platform
import com.backtune.extraction.StreamExtractor
import com.backtune.extraction.VideoStreamInfo
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Best-effort Facebook public video/reel stream extractor.
 * Parses embedded JSON/HTML video URLs (HD/SD) using desktop browser headers.
 */
@Singleton
class FacebookStreamExtractor @Inject constructor(
    private val dispatchers: DispatcherProvider,
    private val diagnosticsLog: DiagnosticsLog,
) : StreamExtractor {

    private val client = OkHttpClient.Builder()
        .followRedirects(true)
        .followSslRedirects(true)
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(20, TimeUnit.SECONDS)
        .build()

    override suspend fun extract(url: String): AppResult<ExtractedAudio> =
        when (val media = extractMedia(url)) {
            is AppResult.Success -> AppResult.Success(media.value.toExtractedAudio())
            is AppResult.Failure -> media
        }

    override suspend fun search(query: String): AppResult<List<com.backtune.extraction.SearchResultItem>> =
        AppResult.Failure(AppError(AppErrorKind.UNSUPPORTED_URL))

    override suspend fun extractPlaylist(url: String): AppResult<com.backtune.extraction.ImportedPlaylist> =
        AppResult.Failure(AppError(AppErrorKind.UNSUPPORTED_URL))

    override suspend fun extractMedia(url: String): AppResult<ExtractedMedia> = try {
        val normalizedUrl = normalizeFacebookUrl(url)
        val html = withContext(dispatchers.io) {
            val req = Request.Builder()
                .url(normalizedUrl)
                .header("User-Agent", NetworkConstants.DESKTOP_USER_AGENT)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8")
                .header("Accept-Language", "en-US,en;q=0.9")
                .header("Sec-Fetch-Dest", "document")
                .header("Sec-Fetch-Mode", "navigate")
                .header("Sec-Fetch-Site", "none")
                .build()
            client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("HTTP ${resp.code} fetching Facebook page")
                }
                resp.body?.string().orEmpty()
            }
        }

        val parsed = parseHtml(normalizedUrl, html)
        if (parsed.videoStreams.isEmpty() && parsed.audioStreams.isEmpty()) {
            val err = AppError(
                AppErrorKind.NO_AUDIO_STREAM,
                "Could not find a playable stream. The Facebook video may be private or login-protected.",
            )
            diagnosticsLog.record(url, err)
            AppResult.Failure(err)
        } else {
            AppResult.Success(parsed)
        }
    } catch (e: IOException) {
        Log.e(TAG, "Network error extracting Facebook $url", e)
        val err = AppError(AppErrorKind.NETWORK, e.message, e)
        diagnosticsLog.record(url, err)
        AppResult.Failure(err)
    } catch (e: Exception) {
        Log.e(TAG, "Error extracting Facebook $url", e)
        val err = AppError(AppErrorKind.EXTRACTION_FAILED, e.message, e)
        diagnosticsLog.record(url, err)
        AppResult.Failure(err)
    }

    internal fun parseHtml(sourceUrl: String, html: String): ExtractedMedia {
        val hdUrl = firstMatch(html, HD_PATTERNS)?.let(::unescapeJsonUrl)?.takeIf(::isAllowedFacebookMediaUrl)
        val sdUrl = firstMatch(html, SD_PATTERNS)?.let(::unescapeJsonUrl)?.takeIf(::isAllowedFacebookMediaUrl)

        val videoStreams = buildList {
            if (!hdUrl.isNullOrBlank()) {
                add(
                    VideoStreamInfo(
                        url = hdUrl,
                        mimeType = "video/mp4",
                        resolution = "720p HD",
                        height = 720,
                        formatName = "MP4",
                        isVideoOnly = false,
                    )
                )
            }
            if (!sdUrl.isNullOrBlank() && sdUrl != hdUrl) {
                add(
                    VideoStreamInfo(
                        url = sdUrl,
                        mimeType = "video/mp4",
                        resolution = "360p SD",
                        height = 360,
                        formatName = "MP4",
                        isVideoOnly = false,
                    )
                )
            }
        }

        // ExoPlayer plays MP4 audio tracks natively; prefer SD for lower bandwidth in audio-only mode.
        val audioCandidateUrl = sdUrl ?: hdUrl
        val audioStreams = if (!audioCandidateUrl.isNullOrBlank()) {
            listOf(
                AudioStreamInfo(
                    url = audioCandidateUrl,
                    mimeType = "video/mp4",
                    bitrate = if (audioCandidateUrl == hdUrl) 192_000 else 128_000,
                    averageBitrate = 128_000,
                    formatName = "MP4 Audio",
                )
            )
        } else {
            emptyList()
        }

        val rawTitle = firstMatch(html, TITLE_PATTERNS)?.let(::unescapeHtmlText)
            ?.takeIf { it.isNotBlank() && !it.equals("Facebook", ignoreCase = true) }
            ?: "Facebook Video"
        val author = firstMatch(html, AUTHOR_PATTERNS)?.let(::unescapeHtmlText) ?: "Facebook"
        val thumbnail = firstMatch(html, THUMB_PATTERNS)?.let(::unescapeJsonUrl)

        return ExtractedMedia(
            platform = Platform.FACEBOOK,
            sourceUrl = sourceUrl,
            title = rawTitle,
            author = author,
            durationMs = 0L,
            thumbnailUrl = thumbnail,
            audioStreams = audioStreams,
            videoStreams = videoStreams,
        )
    }

    private fun normalizeFacebookUrl(url: String): String {
        val trimmed = url.trim()
        val withScheme = if (trimmed.startsWith("http", ignoreCase = true)) trimmed else "https://$trimmed"
        return withScheme
            .replace("://m.facebook.com", "://www.facebook.com", ignoreCase = true)
            .replace("://mbasic.facebook.com", "://www.facebook.com", ignoreCase = true)
    }

    private fun firstMatch(text: String, patterns: List<Regex>): String? {
        for (regex in patterns) {
            val match = regex.find(text)
            val group = match?.groupValues?.getOrNull(1)
            if (!group.isNullOrBlank()) return group
        }
        return null
    }

    private fun isAllowedFacebookMediaUrl(url: String): Boolean {
        val uri = runCatching { java.net.URI(url) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "https" && scheme != "http") return false
        val host = uri.host?.lowercase() ?: return false
        return host == "fbcdn.net" || host.endsWith(".fbcdn.net") ||
            host == "facebook.com" || host.endsWith(".facebook.com") ||
            host == "fbsbx.com" || host.endsWith(".fbsbx.com")
    }

    private fun unescapeJsonUrl(raw: String): String {
        val slashesUnescaped = raw.replace("\\/", "/").replace("&amp;", "&")
        return UNICODE_ESCAPE_REGEX.replace(slashesUnescaped) { match ->
            val code = match.groupValues[1].toIntOrNull(16)
            if (code != null) code.toChar().toString() else match.value
        }
    }

    private fun unescapeHtmlText(raw: String): String {
        val named = raw
            .replace("&amp;", "&")
            .replace("&quot;", "\"")
            .replace("&#039;", "'")
            .replace("&apos;", "'")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("\\n", " ")
        val hexDecoded = HEX_ENTITY_REGEX.replace(named) { match ->
            val code = match.groupValues[1].toIntOrNull(16)
            if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else match.value
        }
        val decDecoded = DEC_ENTITY_REGEX.replace(hexDecoded) { match ->
            val code = match.groupValues[1].toIntOrNull(10)
            if (code != null && Character.isValidCodePoint(code)) String(Character.toChars(code)) else match.value
        }
        return decDecoded.trim()
    }

    private companion object {
        const val TAG = "BackTune/FbExtractor"

        val HD_PATTERNS = listOf(
            Regex(""""browser_native_hd_url"\s*:\s*"([^"]+)""""),
            Regex(""""playable_url_quality_hd"\s*:\s*"([^"]+)""""),
            Regex(""""hd_src"\s*:\s*"([^"]+)""""),
        )
        val SD_PATTERNS = listOf(
            Regex(""""browser_native_sd_url"\s*:\s*"([^"]+)""""),
            Regex(""""playable_url"\s*:\s*"([^"]+)""""),
            Regex(""""sd_src"\s*:\s*"([^"]+)""""),
        )
        val TITLE_PATTERNS = listOf(
            Regex("""<meta\s+property="og:title"\s+content="([^"]+)""""),
            Regex("""<title>([^<]+)</title>"""),
        )
        val AUTHOR_PATTERNS = listOf(
            Regex(""""owner"\s*:\s*\{[^}]*"name"\s*:\s*"([^"]+)""""),
            Regex(""""owning_profile"\s*:\s*\{[^}]*"name"\s*:\s*"([^"]+)""""),
        )
        val THUMB_PATTERNS = listOf(
            Regex("""<meta\s+property="og:image"\s+content="([^"]+)""""),
            Regex(""""preferred_thumbnail"\s*:\s*\{[^}]*"image"\s*:\s*\{[^}]*"uri"\s*:\s*"([^"]+)""""),
        )
        val HEX_ENTITY_REGEX = Regex("""&#x([0-9a-fA-F]+);""")
        val DEC_ENTITY_REGEX = Regex("""&#(\d+);""")
        val UNICODE_ESCAPE_REGEX = Regex("""\\u([0-9a-fA-F]{4})""")
    }
}
