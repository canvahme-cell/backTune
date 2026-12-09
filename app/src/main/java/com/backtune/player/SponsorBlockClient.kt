package com.backtune.player

import com.backtune.core.DispatcherProvider
import com.backtune.extraction.UrlNormalizer
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

data class SkipSegment(val startMs: Long, val endMs: Long, val category: String)

/**
 * Community-submitted skip segments from SponsorBlock (sponsor reads,
 * self-promotion, non-music parts of music videos).
 *
 * Privacy: only the first 4 hex chars of the video id's SHA-256 are sent, and
 * the matching video is picked locally from the returned batch.
 */
@Singleton
class SponsorBlockClient @Inject constructor(
    private val dispatchers: DispatcherProvider,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .build()
    private val cache = ConcurrentHashMap<String, List<SkipSegment>>()

    suspend fun segmentsFor(sourceUrl: String): List<SkipSegment> {
        val videoId = UrlNormalizer.videoIdOf(sourceUrl) ?: return emptyList()
        cache[videoId]?.let { return it }
        val result = withContext(dispatchers.io) {
            runCatching {
                val prefix = sha256Hex(videoId).take(4)
                val categories = CATEGORIES.joinToString(",", "[", "]") { "\"$it\"" }
                val request = Request.Builder()
                    .url("https://sponsor.ajay.app/api/skipSegments/$prefix?categories=$categories")
                    .header("User-Agent", "BackTune")
                    .build()
                client.newCall(request).execute().use { response ->
                    // 404 simply means no segments for any video with this prefix.
                    if (!response.isSuccessful) return@runCatching emptyList()
                    parse(response.body?.string().orEmpty(), videoId)
                }
            }.getOrDefault(emptyList())
        }
        cache[videoId] = result
        return result
    }

    companion object {
        val CATEGORIES = listOf("sponsor", "selfpromo", "interaction", "music_offtopic")

        fun parse(body: String, videoId: String): List<SkipSegment> {
            val arr = JSONArray(body)
            for (i in 0 until arr.length()) {
                val video = arr.getJSONObject(i)
                if (video.optString("videoID") != videoId) continue
                val segments = video.optJSONArray("segments") ?: return emptyList()
                return (0 until segments.length()).mapNotNull { j ->
                    val seg = segments.getJSONObject(j)
                    val range = seg.optJSONArray("segment") ?: return@mapNotNull null
                    val start = (range.optDouble(0) * 1000).toLong()
                    val end = (range.optDouble(1) * 1000).toLong()
                    if (end <= start) null else SkipSegment(start, end, seg.optString("category"))
                }.sortedBy { it.startMs }
            }
            return emptyList()
        }

        fun sha256Hex(text: String): String =
            MessageDigest.getInstance("SHA-256").digest(text.toByteArray())
                .joinToString("") { "%02x".format(it) }
    }
}
