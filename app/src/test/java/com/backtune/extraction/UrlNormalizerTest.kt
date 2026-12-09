package com.backtune.extraction

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlNormalizerTest {

    @Test
    fun `detects youtube watch urls`() {
        assertEquals(Platform.YOUTUBE, UrlNormalizer.detectPlatform("https://www.youtube.com/watch?v=abc123"))
        assertEquals(Platform.YOUTUBE, UrlNormalizer.detectPlatform("https://youtu.be/abc123"))
        assertEquals(Platform.YOUTUBE, UrlNormalizer.detectPlatform("https://m.youtube.com/watch?v=x"))
    }

    @Test
    fun `detects facebook urls`() {
        assertEquals(Platform.FACEBOOK, UrlNormalizer.detectPlatform("https://www.facebook.com/watch/?v=123"))
        assertEquals(Platform.FACEBOOK, UrlNormalizer.detectPlatform("https://fb.watch/abc/"))
    }

    @Test
    fun `unknown for other hosts`() {
        assertEquals(Platform.UNKNOWN, UrlNormalizer.detectPlatform("https://vimeo.com/12345"))
    }

    @Test
    fun `normalize extracts url from shared text`() {
        val shared = "Check this out https://youtu.be/abc123 great video"
        assertEquals("https://youtu.be/abc123", UrlNormalizer.normalize(shared))
    }

    @Test
    fun `normalize rejects non-urls`() {
        assertNull(UrlNormalizer.normalize("just some text"))
        assertNull(UrlNormalizer.normalize(""))
    }

    @Test
    fun `isHttpUrl`() {
        assertTrue(UrlNormalizer.isHttpUrl("http://example.com"))
        assertTrue(UrlNormalizer.isHttpUrl("HTTPS://EXAMPLE.COM"))
        assertFalse(UrlNormalizer.isHttpUrl("ftp://example.com"))
        assertFalse(UrlNormalizer.isHttpUrl("not a url"))
    }

    @Test
    fun `detects youtube playlist urls`() {
        assertTrue(UrlNormalizer.isYouTubePlaylistUrl("https://www.youtube.com/playlist?list=PL12345"))
        assertTrue(UrlNormalizer.isYouTubePlaylistUrl("https://m.youtube.com/playlist?feature=share&list=PL12345"))
        // A watch link inside a playlist now plays the playlist from that video.
        assertTrue(UrlNormalizer.isYouTubePlaylistUrl("https://www.youtube.com/watch?v=abc&list=PL123"))
        assertTrue(UrlNormalizer.isYouTubePlaylistUrl("https://youtu.be/dQw4w9WgXcQ?list=PL123"))
        assertTrue(UrlNormalizer.isYouTubePlaylistUrl("https://music.youtube.com/playlist?list=PL123"))
        assertFalse(UrlNormalizer.isYouTubePlaylistUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertFalse(UrlNormalizer.isYouTubePlaylistUrl("https://www.facebook.com/watch/?list=PL123"))
    }

    @Test
    fun `canonical playlist url for regular lists`() {
        assertEquals(
            "https://www.youtube.com/playlist?list=PLabc_-1",
            UrlNormalizer.canonicalPlaylistUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PLabc_-1&index=3"),
        )
        assertEquals(
            "https://www.youtube.com/playlist?list=PLabc",
            UrlNormalizer.canonicalPlaylistUrl("https://music.youtube.com/playlist?list=PLabc"),
        )
    }

    @Test
    fun `canonical playlist url keeps the seed video for mixes`() {
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=RDdQw4w9WgXcQ",
            UrlNormalizer.canonicalPlaylistUrl("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=RDdQw4w9WgXcQ&start_radio=1"),
        )
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=RDdQw4w9WgXcQ",
            UrlNormalizer.canonicalPlaylistUrl("https://www.youtube.com/playlist?list=RDdQw4w9WgXcQ"),
        )
    }

    @Test
    fun `video id from watch and short links`() {
        assertEquals("dQw4w9WgXcQ", UrlNormalizer.videoIdOf("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PL1"))
        assertEquals("dQw4w9WgXcQ", UrlNormalizer.videoIdOf("https://youtu.be/dQw4w9WgXcQ?list=PL1"))
        assertNull(UrlNormalizer.videoIdOf("https://www.youtube.com/playlist?list=PL1"))
    }

    @Test
    fun `music links are detected and rewritten to www`() {
        assertEquals(Platform.YOUTUBE, UrlNormalizer.detectPlatform("https://music.youtube.com/watch?v=dQw4w9WgXcQ"))
        assertEquals(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            UrlNormalizer.normalize("listen https://music.youtube.com/watch?v=dQw4w9WgXcQ"),
        )
    }
}
