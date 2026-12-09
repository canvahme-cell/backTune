package com.backtune.extraction.facebook

import com.backtune.core.DiagnosticsLog
import com.backtune.core.DispatcherProvider
import com.backtune.extraction.Platform
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FacebookStreamExtractorTest {

    private val extractor = FacebookStreamExtractor(
        dispatchers = object : DispatcherProvider {
            override val main: CoroutineDispatcher = Dispatchers.Unconfined
            override val io: CoroutineDispatcher = Dispatchers.Unconfined
            override val default: CoroutineDispatcher = Dispatchers.Unconfined
        },
        diagnosticsLog = DiagnosticsLog(),
    )

    @Test
    fun `parses HD and SD urls and metadata from Facebook HTML`() {
        val html = """
            <html>
              <head>
                <meta property="og:title" content="Amazing Tech Talk &amp; Demo" />
                <meta property="og:image" content="https:\/\/scontent.xx.fbcdn.net\/thumb.jpg" />
              </head>
              <body>
                <script>
                  {"browser_native_hd_url":"https:\/\/video.xx.fbcdn.net\/hd.mp4?a=1\u0026b=2",
                   "browser_native_sd_url":"https:\/\/video.xx.fbcdn.net\/sd.mp4?a=1\u0026b=2",
                   "owner":{"name":"Tech Page"}}
                </script>
              </body>
            </html>
        """.trimIndent()

        val media = extractor.parseHtml("https://www.facebook.com/watch/?v=123", html)
        assertEquals(Platform.FACEBOOK, media.platform)
        assertEquals("Amazing Tech Talk & Demo", media.title)
        assertEquals("Tech Page", media.author)
        assertEquals("https://scontent.xx.fbcdn.net/thumb.jpg", media.thumbnailUrl)
        assertEquals(2, media.videoStreams.size)
        assertEquals("https://video.xx.fbcdn.net/hd.mp4?a=1&b=2", media.videoStreams[0].url)
        assertEquals("https://video.xx.fbcdn.net/sd.mp4?a=1&b=2", media.videoStreams[1].url)
        assertTrue(media.audioStreams.isNotEmpty())
        assertEquals("https://video.xx.fbcdn.net/sd.mp4?a=1&b=2", media.audioStreams.first().url)
    }

    @Test
    fun `decodes numeric hex and decimal HTML entities in Bengali Facebook titles`() {
        val html = """
            <html>
              <head>
                <meta property="og:title" content="99 reactions &#xb7; &#x9AC;&#x9BE;&#x982;&#x9B2;&#x9BE;" />
              </head>
              <body><script>{"browser_native_sd_url":"https://video.xx.fbcdn.net/sd.mp4"}</script></body>
            </html>
        """.trimIndent()

        val media = extractor.parseHtml("https://www.facebook.com/reel/123", html)
        assertEquals("99 reactions · বাংলা", media.title)
    }

    @Test
    fun `rejects non-facebook stream hosts`() {
        val html = """
            <html>
              <body>
                <script>
                  {"browser_native_sd_url":"https://evil.example.com/payload.mp4"}
                </script>
              </body>
            </html>
        """.trimIndent()

        val media = extractor.parseHtml("https://www.facebook.com/watch/?v=999", html)
        assertTrue(media.videoStreams.isEmpty())
        assertTrue(media.audioStreams.isEmpty())
    }
}
