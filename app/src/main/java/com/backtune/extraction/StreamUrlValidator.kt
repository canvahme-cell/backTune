package com.backtune.extraction

import java.net.URI

/**
 * Checks whether a cached audio stream URL has expired (e.g. YouTube `expire=` param)
 * or is stale enough that re-extraction is safer.
 */
object StreamUrlValidator {

    private const val SAFETY_BUFFER_SECONDS = 300L
    private const val FALLBACK_MAX_AGE_MS = 4 * 60 * 60 * 1000L

    fun isExpiredOrStale(
        streamUrl: String,
        lastPlayedAtMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (streamUrl.isBlank()) return true
        val expireSec = extractExpireEpochSeconds(streamUrl)
        if (expireSec != null) {
            val nowSec = nowMs / 1000L
            return nowSec >= (expireSec - SAFETY_BUFFER_SECONDS)
        }
        return (nowMs - lastPlayedAtMs) >= FALLBACK_MAX_AGE_MS
    }

    internal fun extractExpireEpochSeconds(url: String): Long? {
        return try {
            val query = URI(url).rawQuery ?: return null
            query.split('&')
                .asSequence()
                .mapNotNull { param ->
                    val idx = param.indexOf('=')
                    if (idx <= 0) null else param.substring(0, idx) to param.substring(idx + 1)
                }
                .firstOrNull { (key, _) -> key == "expire" }
                ?.second
                ?.toLongOrNull()
        } catch (_: Exception) {
            null
        }
    }
}
