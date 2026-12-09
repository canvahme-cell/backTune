package com.backtune.player

import android.content.Context
import dagger.hilt.android.qualifiers.ApplicationContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

data class SavedQueue(
    val tracks: List<SimpleTrack>,
    val index: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeatMode: Int,
)

/**
 * Persists the play queue so it comes back after the app or phone restarts.
 * Remote tracks are saved without stream URLs; they resolve lazily on play.
 */
@Singleton
class QueueStore @Inject constructor(
    @ApplicationContext context: Context,
) {
    private val file = File(context.filesDir, "queue.json")

    fun save(queue: SavedQueue) {
        runCatching {
            val tmp = File(file.parentFile, file.name + ".tmp")
            tmp.writeText(encode(queue))
            tmp.renameTo(file)
        }
    }

    fun load(): SavedQueue? = runCatching {
        file.takeIf { it.exists() }?.readText()?.let(::decode)
    }.getOrNull()

    fun clear() {
        file.delete()
    }

    companion object {
        fun encode(queue: SavedQueue): String = JSONObject().apply {
            put("index", queue.index)
            put("position", queue.positionMs)
            put("shuffle", queue.shuffle)
            put("repeat", queue.repeatMode)
            put("tracks", JSONArray().apply {
                queue.tracks.forEach { t ->
                    put(JSONObject().apply {
                        put("id", t.id)
                        put("title", t.title)
                        put("author", t.author)
                        put("duration", t.durationMs)
                        put("thumb", t.thumbnailUrl ?: "")
                        put("stream", t.streamUrl)
                        put("mime", t.mimeType)
                        put("source", t.sourceUrl)
                    })
                }
            })
        }.toString()

        fun decode(text: String): SavedQueue? {
            val json = JSONObject(text)
            val arr = json.optJSONArray("tracks") ?: return null
            val tracks = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                SimpleTrack(
                    id = o.getString("id"),
                    title = o.optString("title"),
                    author = o.optString("author"),
                    durationMs = o.optLong("duration"),
                    thumbnailUrl = o.optString("thumb").ifBlank { null },
                    streamUrl = o.optString("stream"),
                    mimeType = o.optString("mime", "audio/mp4"),
                    sourceUrl = o.optString("source"),
                )
            }
            if (tracks.isEmpty()) return null
            return SavedQueue(
                tracks = tracks,
                index = json.optInt("index").coerceIn(0, tracks.lastIndex),
                positionMs = json.optLong("position").coerceAtLeast(0L),
                shuffle = json.optBoolean("shuffle"),
                repeatMode = json.optInt("repeat"),
            )
        }
    }
}
