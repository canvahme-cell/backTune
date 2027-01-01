package com.backtune.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SourceLinksTest {

    @Test
    fun `web links from every source are shareable as stored`() {
        listOf(
            "https://www.youtube.com/watch?v=dQw4w9WgXcQ",
            "https://music.youtube.com/watch?v=abc&list=RD1",
            "https://youtu.be/abc?si=xyz",
            "https://www.facebook.com/watch/?v=123",
            "https://fb.watch/abcDEF/",
            "http://m.youtube.com/watch?v=abc",
        ).forEach { assertEquals(it, SourceLinks.shareable(it)) }
    }

    @Test
    fun `surrounding spaces are trimmed`() {
        assertEquals("https://youtu.be/abc", SourceLinks.shareable("  https://youtu.be/abc \n"))
    }

    @Test
    fun `non web or empty links are not shareable`() {
        listOf(
            null,
            "",
            "   ",
            "offline:42",
            "content://media/external/audio/media/7",
            "file:///sdcard/Music/a.m4a",
            "https://",
            "youtube.com/watch?v=abc",
        ).forEach { assertNull("for $it", SourceLinks.shareable(it)) }
    }

    @Test
    fun `host drops www and m but keeps other subdomains`() {
        assertEquals("youtube.com", SourceLinks.host("https://www.youtube.com/watch?v=a"))
        assertEquals("youtube.com", SourceLinks.host("https://m.youtube.com/watch?v=a"))
        assertEquals("music.youtube.com", SourceLinks.host("https://music.youtube.com/watch?v=a"))
        assertEquals("youtu.be", SourceLinks.host("https://youtu.be/a"))
        assertEquals("fb.watch", SourceLinks.host("https://fb.watch/x/"))
        assertEquals("example.com", SourceLinks.host("https://user@Example.com:8443/p?q#f"))
        assertEquals("example.com", SourceLinks.host("https://example.com?q=1"))
        assertNull(SourceLinks.host("https://"))
        assertNull(SourceLinks.host("not a link"))
    }
}
