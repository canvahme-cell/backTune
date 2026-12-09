package com.backtune.extraction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StreamUrlValidatorTest {

    @Test
    fun `extracts expire param from YouTube stream url`() {
        val url = "https://rr3---sn-abc.googlevideo.com/videoplayback?expire=1800000000&itag=251"
        assertEquals(1800000000L, StreamUrlValidator.extractExpireEpochSeconds(url))
    }

    @Test
    fun `returns null when expire param is absent`() {
        assertNull(StreamUrlValidator.extractExpireEpochSeconds("https://example.com/audio.m4a"))
    }

    @Test
    fun `detects expired url using expire query param`() {
        val url = "https://rr3---sn-abc.googlevideo.com/videoplayback?expire=1000000"
        assertTrue(
            StreamUrlValidator.isExpiredOrStale(
                streamUrl = url,
                lastPlayedAtMs = 999_000_000L,
                nowMs = 1_000_000_000L,
            )
        )
    }

    @Test
    fun `fresh expire param is not expired`() {
        val nowSec = 1_700_000_000L
        val url = "https://rr3---sn-abc.googlevideo.com/videoplayback?expire=${nowSec + 3600}"
        assertFalse(
            StreamUrlValidator.isExpiredOrStale(
                streamUrl = url,
                lastPlayedAtMs = nowSec * 1000L,
                nowMs = nowSec * 1000L,
            )
        )
    }

    @Test
    fun `falls back to age when expire param is missing`() {
        val nowMs = 10_000_000_000L
        val fiveHoursAgo = nowMs - 5 * 60 * 60 * 1000L
        assertTrue(
            StreamUrlValidator.isExpiredOrStale(
                streamUrl = "https://example.com/audio.m4a",
                lastPlayedAtMs = fiveHoursAgo,
                nowMs = nowMs,
            )
        )
    }
}
