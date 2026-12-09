package com.backtune.player

import com.backtune.core.DispatcherProvider
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

data class LyricLine(val timeMs: Long, val text: String)

sealed interface Lyrics {
    /** Time-stamped lines that follow playback. */
    data class Synced(val lines: List<LyricLine>) : Lyrics
    data class Plain(val text: String) : Lyrics
    data object NotFound : Lyrics
}

/**
 * Lyrics from LRCLIB (free, open, no key). Only the cleaned-up title and
 * artist are sent, and only when the user opens the lyrics view.
 */
@Singleton
class LyricsRepository @Inject constructor(
    private val dispatchers: DispatcherProvider,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .build()
    private val cache = ConcurrentHashMap<String, Lyrics>()

    /** Null means a network error (worth retrying); NotFound is final. */
    suspend fun find(title: String, artist: String, durationMs: Long): Lyrics? {
        val key = "$title|$artist"
        cache[key]?.let { return it }
        val songTitle = LyricsText.songTitle(title)
        // The uploader often isn't the artist, so try a few phrasings in turn.
        var sawNetworkError = false
        for (query in LyricsText.queries(title, artist)) {
            val found = withContext(dispatchers.io) {
                runCatching {
                    val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
                        .addQueryParameter("q", query)
                        .build()
                    val request = Request.Builder()
                        .url(url)
                        .header("User-Agent", "BackTune/${com.backtune.BuildConfig.VERSION_NAME} (Android music player)")
                        .build()
                    client.newCall(request).execute().use { response ->
                        if (!response.isSuccessful) return@runCatching null
                        pickBest(JSONArray(response.body?.string().orEmpty()), durationMs, songTitle)
                    }
                }.getOrNull()
            }
            when (found) {
                null -> sawNetworkError = true
                Lyrics.NotFound -> Unit
                else -> {
                    cache[key] = found
                    return found
                }
            }
        }
        if (sawNetworkError) return null
        cache[key] = Lyrics.NotFound
        return Lyrics.NotFound
    }

    private fun pickBest(results: JSONArray, durationMs: Long, songTitle: String): Lyrics {
        data class Candidate(val track: String, val synced: String?, val plain: String?, val durationSec: Double)
        val candidates = (0 until results.length()).map { i ->
            val o = results.getJSONObject(i)
            Candidate(
                track = o.optString("trackName"),
                synced = o.optString("syncedLyrics").takeIf { it.isNotBlank() && it != "null" },
                plain = o.optString("plainLyrics").takeIf { it.isNotBlank() && it != "null" },
                durationSec = o.optDouble("duration", 0.0),
            )
        }.filter { it.synced != null || it.plain != null }
        if (candidates.isEmpty()) return Lyrics.NotFound
        val targetSec = durationMs / 1000.0
        // Prefer the same song name, then a close duration (same recording), then synced.
        val best = candidates.minWith(
            compareBy<Candidate> { !LyricsText.sameSong(it.track, songTitle) }
                .thenBy { if (targetSec > 0) abs(it.durationSec - targetSec) > 8 else false }
                .thenBy { it.synced == null }
                .thenBy { if (targetSec > 0) abs(it.durationSec - targetSec) else 0.0 },
        )
        best.synced?.let { lrc ->
            val lines = LyricsText.parseLrc(lrc)
            if (lines.isNotEmpty()) return Lyrics.Synced(lines)
        }
        return best.plain?.let { Lyrics.Plain(it) } ?: Lyrics.NotFound
    }
}

/** Pure text helpers, kept separate so they can be unit-tested. */
object LyricsText {

    private val noise = Regex(
        """[(\[](?:[^)\]]*?(official|video|audio|lyrics?|lyric video|visuali[sz]er|hd|hq|4k|remaster(ed)?|mv|m/v|live|explicit|clean)[^)\]]*)[)\]]""",
        RegexOption.IGNORE_CASE,
    )
    private val feat = Regex("""\s+(ft\.?|feat\.?|featuring)\s+.*$""", RegexOption.IGNORE_CASE)
    private val channelNoise = Regex("""(VEVO|\s*-\s*Topic|\s*Official)$""", RegexOption.IGNORE_CASE)
    private val lrcTag = Regex("""\[(\d{1,2}):(\d{2})(?:[.:](\d{1,3}))?]""")

    /** "Artist - Song (Official Video) ft. X" -> "Artist Song". */
    fun cleanTitle(title: String, channel: String): String {
        var t = noise.replace(title, " ")
        t = t.replace(Regex("""\|.*$"""), " ")
        t = feat.replace(t, "")
        t = t.replace(Regex("""[\"“”]"""), "").replace(Regex("""\s+"""), " ").trim(' ', '-', '–')
        val artist = channelNoise.replace(channel, "").trim()
        // Titles usually include the artist already ("Artist - Song").
        return if (t.contains(" - ") || artist.isBlank() || t.contains(artist, ignoreCase = true)) {
            t.replace(" - ", " ")
        } else {
            "$artist $t"
        }
    }

    /** Just the song part of a video title ("Song | Artist | Film" -> "Song"). */
    fun songTitle(title: String): String {
        val base = noise.replace(title, " ").substringBefore('|')
        // "Artist - Song": the song is the part after the dash.
        val song = base.substringAfter(" - ", base)
        return feat.replace(song, "").replace(Regex("""[\"“”]"""), "").replace(Regex("""\s+"""), " ")
            .trim(' ', '-', '–')
    }

    /** Search phrasings to try, best guess first, without duplicates. */
    fun queries(title: String, channel: String): List<String> {
        val pipeParts = noise.replace(title, " ").split('|')
            .map { feat.replace(it, "").replace(Regex("""\s+"""), " ").trim(' ', '-', '–') }
            .filter { it.isNotBlank() && !it.startsWith("@") }
        return listOfNotNull(
            cleanTitle(title, channel),
            // "Song | Artist | Film": song and artist together.
            if (pipeParts.size >= 2) "${pipeParts[0]} ${pipeParts[1]}" else null,
            cleanTitle(title, ""),
        ).map { it.trim() }.filter { it.isNotBlank() }.distinct()
    }

    /** Loose title match, ignoring case and punctuation. */
    fun sameSong(a: String, b: String): Boolean {
        fun norm(s: String) = s.lowercase().replace(Regex("""[^\p{L}\p{N}]+"""), " ").trim()
        val x = norm(a)
        val y = norm(b)
        return x.isNotEmpty() && y.isNotEmpty() && (x == y || x.contains(y) || y.contains(x))
    }

    /** Parses LRC text; a line with several time tags appears once per tag. */
    fun parseLrc(lrc: String): List<LyricLine> =
        lrc.lineSequence().flatMap { raw ->
            val tags = lrcTag.findAll(raw).toList()
            if (tags.isEmpty()) return@flatMap emptySequence()
            val text = raw.substring(tags.last().range.last + 1).trim()
            tags.asSequence().map { m ->
                val min = m.groupValues[1].toLong()
                val sec = m.groupValues[2].toLong()
                val frac = m.groupValues[3]
                val ms = when (frac.length) {
                    0 -> 0L
                    1 -> frac.toLong() * 100
                    2 -> frac.toLong() * 10
                    else -> frac.take(3).toLong()
                }
                LyricLine(min * 60_000 + sec * 1000 + ms, text)
            }
        }.sortedBy { it.timeMs }.toList()

    /** Index of the line playing at [positionMs], or -1 before the first line. */
    fun activeIndex(lines: List<LyricLine>, positionMs: Long): Int =
        lines.indexOfLast { it.timeMs <= positionMs }
}
