package com.backtune.data.subscriptions

import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.io.Reader
import java.time.OffsetDateTime

/** A channel found in an import file. */
data class ImportedChannel(val channelId: String, val name: String, val url: String)

/** A video entry from a channel's RSS feed. */
data class RssVideo(
    val videoId: String,
    val title: String,
    val channelName: String,
    val publishedAtMs: Long,
    val thumbnailUrl: String?,
)

/**
 * Parsers for subscription import files and channel feeds. Pure functions,
 * unit-tested without Android.
 */
object SubscriptionParsers {

    private val channelIdInUrl = Regex("""/channel/(UC[A-Za-z0-9_-]{22})""")
    private val channelId = Regex("""^UC[A-Za-z0-9_-]{22}$""")

    /** Detects the format: NewPipe JSON export or Google Takeout CSV. */
    fun parseAny(text: String): List<ImportedChannel> =
        if (text.trimStart().startsWith("{")) parseNewPipeJson(text) else parseTakeoutCsv(text)

    /**
     * Google Takeout `subscriptions.csv`:
     * `Channel Id,Channel Url,Channel Title`, one channel per line.
     */
    fun parseTakeoutCsv(text: String): List<ImportedChannel> =
        text.lineSequence()
            .map { it.trim().removePrefix("﻿") }
            .filter { it.isNotEmpty() }
            .map(::splitCsvLine)
            .mapNotNull { cols ->
                val id = cols.getOrNull(0)?.trim().orEmpty()
                if (!channelId.matches(id)) return@mapNotNull null // header or junk
                val url = cols.getOrNull(1)?.trim().orEmpty()
                    .ifBlank { "https://www.youtube.com/channel/$id" }
                ImportedChannel(id, cols.getOrNull(2)?.trim().orEmpty().ifBlank { id }, url)
            }
            .distinctBy { it.channelId }
            .toList()

    /** NewPipe's `subscriptions.json` export (YouTube entries only). */
    fun parseNewPipeJson(text: String): List<ImportedChannel> {
        val arr = JSONObject(text).optJSONArray("subscriptions") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.getJSONObject(i)
            if (o.optInt("service_id", 0) != 0) return@mapNotNull null
            val url = o.optString("url")
            val id = channelIdInUrl.find(url)?.groupValues?.get(1) ?: return@mapNotNull null
            ImportedChannel(id, o.optString("name").ifBlank { id }, url)
        }.distinctBy { it.channelId }
    }

    /** Splits one CSV line, honouring double-quoted fields with "" escapes. */
    fun splitCsvLine(line: String): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                inQuotes && c == '"' && i + 1 < line.length && line[i + 1] == '"' -> {
                    cur.append('"'); i++
                }
                c == '"' -> inQuotes = !inQuotes
                c == ',' && !inQuotes -> {
                    out += cur.toString(); cur.clear()
                }
                else -> cur.append(c)
            }
            i++
        }
        out += cur.toString()
        return out
    }

    /** Parses a YouTube channel Atom feed (`/feeds/videos.xml?channel_id=`). */
    fun parseRss(parser: XmlPullParser, reader: Reader): List<RssVideo> {
        parser.setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
        parser.setInput(reader)
        val videos = mutableListOf<RssVideo>()
        var channelName = ""
        var inEntry = false
        var inAuthor = false
        var videoId = ""
        var title = ""
        var published = ""
        var thumb: String? = null
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (parser.name) {
                    "entry" -> {
                        inEntry = true
                        videoId = ""; title = ""; published = ""; thumb = null
                    }
                    "author" -> inAuthor = true
                    "name" -> if (inAuthor && channelName.isEmpty()) channelName = parser.nextText().trim()
                    "yt:videoId" -> if (inEntry) videoId = parser.nextText().trim()
                    "title" -> if (inEntry && title.isEmpty()) title = parser.nextText().trim()
                    "published" -> if (inEntry) published = parser.nextText().trim()
                    "media:thumbnail" -> if (inEntry) thumb = parser.getAttributeValue(null, "url")
                }
                XmlPullParser.END_TAG -> when (parser.name) {
                    "author" -> inAuthor = false
                    "entry" -> {
                        inEntry = false
                        val time = runCatching { OffsetDateTime.parse(published).toInstant().toEpochMilli() }
                            .getOrNull()
                        if (videoId.isNotEmpty() && time != null) {
                            videos += RssVideo(videoId, title, channelName, time, thumb)
                        }
                    }
                }
            }
            event = parser.next()
        }
        return videos
    }
}
