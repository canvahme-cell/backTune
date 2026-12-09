package com.backtune.extraction

object UrlNormalizer {

    private val youtubePatterns = listOf(
        Regex("""^(https?://)?(www\.|m\.|music\.)?(youtube\.com|youtu\.be)/\S+$""", RegexOption.IGNORE_CASE),
    )

    private val facebookPatterns = listOf(
        Regex("""^(https?://)?(www\.|m\.|web\.|fb\.watch)?(facebook\.com|fb\.watch)/\S+$""", RegexOption.IGNORE_CASE),
    )

    /** Returns the platform for the given URL, or UNKNOWN. */
    fun detectPlatform(url: String): Platform {
        val cleaned = url.trim()
        return when {
            youtubePatterns.any { it.matches(cleaned) } -> Platform.YOUTUBE
            facebookPatterns.any { it.matches(cleaned) } -> Platform.FACEBOOK
            else -> Platform.UNKNOWN
        }
    }

    /**
     * Returns true if the URL carries a YouTube playlist: a playlist page, a
     * watch/youtu.be link with `list=`, or a YouTube Music link.
     */
    fun isYouTubePlaylistUrl(url: String): Boolean =
        detectPlatform(url) == Platform.YOUTUBE && playlistIdOf(url) != null

    /** The `list=` id of a YouTube URL, or null. */
    fun playlistIdOf(url: String): String? =
        queryParam(url, "list")?.takeIf { PLAYLIST_ID.matches(it) }

    /** The video id of a YouTube watch or youtu.be URL, or null. */
    fun videoIdOf(url: String): String? {
        queryParam(url, "v")?.takeIf { VIDEO_ID.matches(it) }?.let { return it }
        val match = Regex("""^(?:https?://)?youtu\.be/([A-Za-z0-9_-]{11})""", RegexOption.IGNORE_CASE)
            .find(url.trim())
        return match?.groupValues?.get(1)
    }

    /** True for auto-generated, effectively endless YouTube Mix lists. */
    fun isMixPlaylistId(id: String): Boolean = id.startsWith("RD")

    /**
     * Rewrites any YouTube playlist link to the form NewPipe handles best:
     * a playlist page for normal lists, or a watch URL for Mixes (which are
     * seeded by a video).
     */
    fun canonicalPlaylistUrl(url: String): String? {
        val id = playlistIdOf(url) ?: return null
        if (!isMixPlaylistId(id)) return "https://www.youtube.com/playlist?list=$id"
        val seed = videoIdOf(url) ?: id.removePrefix("RD").takeIf { VIDEO_ID.matches(it) } ?: return null
        return "https://www.youtube.com/watch?v=$seed&list=$id"
    }

    private fun queryParam(url: String, key: String): String? {
        val query = url.trim().substringAfter('?', "").substringBefore('#')
        if (query.isEmpty()) return null
        return query.split('&')
            .firstOrNull { it.substringBefore('=') == key }
            ?.substringAfter('=', "")
            ?.takeIf { it.isNotBlank() }
    }

    private val PLAYLIST_ID = Regex("""^[A-Za-z0-9_-]{2,}$""")
    private val VIDEO_ID = Regex("""^[A-Za-z0-9_-]{11}$""")

    /** Returns true if the string looks like an http(s) URL at all. */
    fun isHttpUrl(text: String): Boolean =
        Regex("""^https?://\S+$""", RegexOption.IGNORE_CASE).matches(text.trim())

    /**
     * Cleans a raw shared/pasted URL: trims junk, strips query params that
     * don't affect the video id (keeps `v` on watch URLs and `si` untouched
     * since removal is unnecessary).
     */
    fun normalize(raw: String): String? {
        val trimmed = raw.trim().removeSurrounding("\"")
        // Extract the first URL from arbitrary shared/pasted text.
        // Trailing punctuation like '.', ')' or quotes is stripped since it's
        // almost always sentence punctuation, not part of the URL.
        val match = Regex("""https?://\S+""", RegexOption.IGNORE_CASE).find(trimmed)
        return match?.value
            ?.trimEnd('.', ',', ')', ']', '}', '"', '\'')
            // NewPipe resolves regular YouTube hosts more reliably than YT Music.
            ?.replaceFirst(MUSIC_HOST, "$1www.youtube.com/")
    }

    private val MUSIC_HOST = Regex("""^(https?://)music\.youtube\.com/""", RegexOption.IGNORE_CASE)
}
