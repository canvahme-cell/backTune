package com.backtune

import com.backtune.core.UpdateChecker
import com.backtune.data.RecommendationRepository
import com.backtune.data.subscriptions.SubscriptionParsers
import com.backtune.player.LyricsText
import com.backtune.player.QueueStore
import com.backtune.player.SavedQueue
import com.backtune.player.SimpleTrack
import com.backtune.player.SponsorBlockClient
import com.backtune.player.StreamCache
import com.backtune.service.PlaybackService
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.kxml2.io.KXmlParser
import java.io.StringReader

class UpdateCheckerTest {
    @Test
    fun `newer versions compare numerically`() {
        assertTrue(UpdateChecker.isNewer("v0.3.0", "0.2.0"))
        assertTrue(UpdateChecker.isNewer("0.2.10", "0.2.9"))
        assertTrue(UpdateChecker.isNewer("1.0", "0.9.9"))
        assertFalse(UpdateChecker.isNewer("0.2.0", "0.2.0"))
        assertFalse(UpdateChecker.isNewer("v0.1.9", "0.2.0"))
        assertFalse(UpdateChecker.isNewer("0.2.0-beta", "0.2.0"))
    }
}

class StreamCacheKeyTest {
    @Test
    fun `key ignores changing url parts but keeps format`() {
        val src = "https://www.youtube.com/watch?v=abc"
        val a = StreamCache.keyFor(src, "https://rr1.googlevideo.com/videoplayback?expire=1&itag=251&sig=x")
        val b = StreamCache.keyFor(src, "https://rr5.googlevideo.com/videoplayback?itag=251&expire=9&sig=y")
        val c = StreamCache.keyFor(src, "https://rr5.googlevideo.com/videoplayback?itag=140")
        assertEquals(a, b)
        assertTrue(a != c)
    }
}

class QueueStoreTest {
    @Test
    fun `queue round trips through json`() {
        val track = SimpleTrack("id1", "Title \"quoted\"", "Artist", 1234, null, "", "audio/mp4", "https://youtu.be/x")
        val queue = SavedQueue(listOf(track, track.copy(id = "id2", thumbnailUrl = "https://img")), 1, 5_000, true, 2)
        val decoded = QueueStore.decode(QueueStore.encode(queue))
        assertNotNull(decoded)
        assertEquals(queue, decoded)
    }

    @Test
    fun `index is clamped to the queue`() {
        val track = SimpleTrack("id1", "T", "A", 0, null, "", "audio/mp4", "u")
        val text = QueueStore.encode(SavedQueue(listOf(track), 7, 0, false, 0))
        assertEquals(0, QueueStore.decode(text)!!.index)
    }
}

class SponsorBlockTest {
    @Test
    fun `parses only the matching video`() {
        val body = """
            [{"videoID":"other","segments":[{"segment":[1,2],"category":"sponsor"}]},
             {"videoID":"abc","segments":[
                {"segment":[30.5,45.0],"category":"sponsor"},
                {"segment":[5,4],"category":"intro"},
                {"segment":[100,130],"category":"music_offtopic"}]}]
        """.trimIndent()
        val segs = SponsorBlockClient.parse(body, "abc")
        assertEquals(2, segs.size)
        assertEquals(30_500L, segs[0].startMs)
        assertEquals(45_000L, segs[0].endMs)
        assertEquals("music_offtopic", segs[1].category)
    }

    @Test
    fun `sha256 prefix is stable`() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            SponsorBlockClient.sha256Hex("abc"),
        )
    }
}

class LyricsTextTest {
    @Test
    fun `cleans noisy youtube titles`() {
        assertEquals(
            "Luis Fonsi Despacito",
            LyricsText.cleanTitle("Luis Fonsi - Despacito ft. Daddy Yankee", "LuisFonsiVEVO"),
        )
        assertEquals(
            "Rick Astley Never Gonna Give You Up",
            LyricsText.cleanTitle("Rick Astley - Never Gonna Give You Up (Official Video) (4K Remaster)", "Rick Astley"),
        )
        assertEquals("Adele Hello", LyricsText.cleanTitle("Hello [Official Music Video]", "Adele - Topic"))
    }

    @Test
    fun `builds fallback queries when uploader is not the artist`() {
        val title = "Tum Hi Ho (Lyrics)|Arijit Singh|Aashiqui 2|@tseries"
        val queries = LyricsText.queries(title, "Sankalp")
        assertEquals(listOf("Sankalp Tum Hi Ho", "Tum Hi Ho Arijit Singh", "Tum Hi Ho"), queries)
        assertEquals("Tum Hi Ho", LyricsText.songTitle(title))
        assertEquals("Despacito", LyricsText.songTitle("Luis Fonsi - Despacito ft. Daddy Yankee"))
        assertTrue(LyricsText.sameSong("Tum Hi Ho", "tum hi ho!"))
        assertFalse(LyricsText.sameSong("Tum Hi Tum Ho", "Tum Hi Ho"))
    }

    @Test
    fun `parses lrc including multi-tag lines`() {
        val lrc = """
            [ar: Someone]
            [00:12.50]First line
            [00:05.00][00:20.00]Chorus
            [01:02.123]Last
        """.trimIndent()
        val lines = LyricsText.parseLrc(lrc)
        assertEquals(listOf(5_000L, 12_500L, 20_000L, 62_123L), lines.map { it.timeMs })
        assertEquals("Chorus", lines.first().text)
        assertEquals(-1, LyricsText.activeIndex(lines, 1_000))
        assertEquals(1, LyricsText.activeIndex(lines, 15_000))
        assertEquals(3, LyricsText.activeIndex(lines, 99_000))
    }
}

class SubscriptionParsersTest {
    private val id1 = "UC" + "a".repeat(22)
    private val id2 = "UC" + "b".repeat(22)

    @Test
    fun `parses takeout csv with header and quotes`() {
        val csv = "﻿Channel Id,Channel Url,Channel Title\n" +
            "$id1,http://www.youtube.com/channel/$id1,Simple\n" +
            "$id2,http://www.youtube.com/channel/$id2,\"Name, with \"\"comma\"\"\"\n" +
            "$id1,http://www.youtube.com/channel/$id1,Duplicate\n"
        val channels = SubscriptionParsers.parseAny(csv)
        assertEquals(2, channels.size)
        assertEquals("Name, with \"comma\"", channels[1].name)
    }

    @Test
    fun `parses newpipe json and skips other services`() {
        val json = """{"app_version":"0.27","subscriptions":[
            {"service_id":0,"url":"https://www.youtube.com/channel/$id1","name":"One"},
            {"service_id":1,"url":"https://soundcloud.com/x","name":"SC"}]}"""
        val channels = SubscriptionParsers.parseAny(json)
        assertEquals(1, channels.size)
        assertEquals(id1, channels[0].channelId)
    }

    @Test
    fun `parses channel rss feed`() {
        val xml = """<?xml version="1.0" encoding="UTF-8"?>
            <feed xmlns:yt="http://www.youtube.com/xml/schemas/2015" xmlns:media="http://search.yahoo.com/mrss/" xmlns="http://www.w3.org/2005/Atom">
             <title>Chan</title>
             <author><name>Channel Name</name></author>
             <entry>
              <yt:videoId>vid00000001</yt:videoId>
              <title>First video</title>
              <author><name>Channel Name</name></author>
              <published>2026-11-20T10:00:00+00:00</published>
              <media:group><media:thumbnail url="https://i.ytimg.com/1.jpg" width="480" height="360"/></media:group>
             </entry>
             <entry>
              <yt:videoId>vid00000002</yt:videoId>
              <title>Second</title>
              <published>2026-11-21T10:00:00+00:00</published>
             </entry>
            </feed>"""
        val videos = SubscriptionParsers.parseRss(KXmlParser(), StringReader(xml))
        assertEquals(2, videos.size)
        assertEquals("vid00000001", videos[0].videoId)
        assertEquals("First video", videos[0].title)
        assertEquals("Channel Name", videos[0].channelName)
        assertEquals("https://i.ytimg.com/1.jpg", videos[0].thumbnailUrl)
        assertEquals(1_795_168_800_000L, videos[0].publishedAtMs)
    }
}

class SmallHelpersTest {
    @Test
    fun `interleave mixes lists round robin`() {
        assertEquals(
            listOf(1, 10, 2, 20, 3),
            RecommendationRepository.interleave(listOf(listOf(1, 2, 3), listOf(10, 20))),
        )
    }

    @Test
    fun `transition gain fades in and out`() {
        assertEquals(0.15f, PlaybackService.transitionGain(0, 200_000, true), 0.001f)
        assertEquals(1f, PlaybackService.transitionGain(60_000, 200_000, true), 0.001f)
        assertEquals(0.5f, PlaybackService.transitionGain(198_750, 200_000, true), 0.01f)
        // Last track: no fade-out.
        assertEquals(1f, PlaybackService.transitionGain(199_900, 200_000, false), 0.001f)
    }
}
