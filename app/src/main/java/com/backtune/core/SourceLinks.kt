package com.backtune.core

/**
 * The original web link of an item, wherever it came from (search, a pasted or
 * shared link, a channel, a playlist, radio, a download). TrackEntity,
 * DownloadEntity and every queue item keep it as `sourceUrl`; the UI offers
 * Copy link / Share link through [com.backtune.ui.components.SourceLinkMenuItems].
 */
object SourceLinks {

    /** The link if a browser can open it (http/https with a host), else null. */
    fun shareable(url: String?): String? {
        val link = url?.trim().orEmpty()
        val lower = link.lowercase()
        if (!lower.startsWith("https://") && !lower.startsWith("http://")) return null
        return link.takeIf { host(it) != null }
    }

    /**
     * Short host to show beside "Copy link", e.g. "youtube.com", "music.youtube.com"
     * or "fb.watch". Null when the link has no host.
     */
    fun host(url: String): String? =
        url.trim()
            .substringAfter("://", missingDelimiterValue = "")
            .substringBefore('/')
            .substringBefore('?')
            .substringBefore('#')
            .substringAfterLast('@')
            .substringBefore(':')
            .lowercase()
            .removePrefix("www.")
            .removePrefix("m.")
            .takeIf { it.isNotBlank() }
}
