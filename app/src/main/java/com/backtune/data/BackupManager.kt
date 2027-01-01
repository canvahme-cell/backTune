package com.backtune.data

import android.content.Context
import android.net.Uri
import com.backtune.core.DispatcherProvider
import com.backtune.data.db.PlaylistDao
import com.backtune.data.db.TrackDao
import com.backtune.data.db.ExtrasDao
import com.backtune.data.db.SubscriptionDao
import com.backtune.data.model.BlockedEntity
import com.backtune.data.model.BookmarkEntity
import com.backtune.data.model.ChannelSpeedEntity
import com.backtune.data.model.ListenEntity
import com.backtune.data.model.SubscriptionEntity
import com.backtune.data.model.PlaylistEntity
import com.backtune.data.model.TrackEntity
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import javax.inject.Inject
import javax.inject.Singleton

data class BackupImportStats(
    val tracksImported: Int,
    val playlistsImported: Int,
    val subscriptionsImported: Int = 0,
)

/**
 * Exports and imports everything the user has built up (history, favorites,
 * playlists, subscriptions, bookmarks, blocked items, channel speeds, Explore
 * keywords and the listening log) as portable JSON using Android's built-in org.json (no extra dependency).
 */
@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val subscriptionDao: SubscriptionDao,
    private val extrasDao: ExtrasDao,
    private val settingsManager: AppSettingsManager,
    private val dispatchers: DispatcherProvider,
) {
    suspend fun exportToUri(uri: Uri): Result<BackupImportStats> = withContext(dispatchers.io) {
        runCatching {
            val (text, stats) = buildJson()
            // "wt" truncates: overwriting a longer old file must not leave its tail behind.
            context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                out.write(text.toByteArray(Charsets.UTF_8))
            } ?: error("Could not open backup file for writing")
            stats
        }
    }

    /** The whole backup as JSON text, with what it holds. */
    suspend fun buildJson(): Pair<String, BackupImportStats> {
        val tracks = trackDao.getAll()
        val playlists = playlistDao.getAllPlaylists()
        val refs = playlistDao.getAllRefs()
        val refsByPlaylist = refs.groupBy { it.playlistId }

        val root = JSONObject().apply {
            put("version", 2)
            put("exportedAt", System.currentTimeMillis())
            put(
                "tracks",
                JSONArray().apply {
                    tracks.forEach { t ->
                        put(
                            JSONObject().apply {
                                put("id", t.id)
                                put("title", t.title)
                                put("author", t.author)
                                put("durationMs", t.durationMs)
                                put("thumbnailUrl", t.thumbnailUrl ?: JSONObject.NULL)
                                put("sourceUrl", t.sourceUrl)
                                put("streamUrl", t.streamUrl)
                                put("mimeType", t.mimeType)
                                put("lastPlayedAt", t.lastPlayedAt)
                                put("resumePositionMs", t.resumePositionMs)
                                put("saved", t.saved)
                            }
                        )
                    }
                }
            )
            put(
                "playlists",
                JSONArray().apply {
                    playlists.forEach { p ->
                        put(
                            JSONObject().apply {
                                put("name", p.name)
                                put("createdAt", p.createdAt)
                                put(
                                    "trackIds",
                                    JSONArray().apply {
                                        refsByPlaylist[p.id].orEmpty()
                                            .sortedBy { it.position }
                                            .forEach { put(it.trackId) }
                                    }
                                )
                            }
                        )
                    }
                }
            )
        }

        val subscriptions = subscriptionDao.getAll()
        root.put("subscriptions", subscriptions.toJson { s ->
            put("channelId", s.channelId)
            put("name", s.name)
            put("url", s.url)
            put("avatarUrl", s.avatarUrl ?: JSONObject.NULL)
            put("subscribedAt", s.subscribedAt)
            put("notify", s.notify)
            put("groupName", s.groupName)
            put("autoDownload", s.autoDownloadSince > 0)
        })
        root.put("bookmarks", extrasDao.getBookmarks().toJson { b ->
            put("trackId", b.trackId)
            put("title", b.title)
            put("author", b.author)
            put("thumbnailUrl", b.thumbnailUrl ?: JSONObject.NULL)
            put("sourceUrl", b.sourceUrl)
            put("positionMs", b.positionMs)
            put("note", b.note)
            put("createdAt", b.createdAt)
        })
        root.put("blocked", extrasDao.getBlocked().toJson { b ->
            put("key", b.key)
            put("label", b.label)
            put("createdAt", b.createdAt)
        })
        root.put("channelSpeeds", extrasDao.getChannelSpeeds().toJson { c ->
            put("channel", c.channel)
            put("label", c.label)
            put("speed", c.speed.toDouble())
        })
        root.put("listens", extrasDao.getListens(MAX_LISTENS).toJson { l ->
            put("trackId", l.trackId)
            put("title", l.title)
            put("author", l.author)
            put("thumbnailUrl", l.thumbnailUrl ?: JSONObject.NULL)
            put("sourceUrl", l.sourceUrl)
            put("durationMs", l.durationMs)
            put("startedAt", l.startedAt)
            put("listenedMs", l.listenedMs)
        })
        root.put("exploreKeywords", JSONArray(settingsManager.settings.value.exploreKeywords))
        return root.toString(2) to BackupImportStats(tracks.size, playlists.size, subscriptions.size)
    }

    private fun <T> List<T>.toJson(fill: JSONObject.(T) -> Unit): JSONArray =
        JSONArray().also { arr -> forEach { item -> arr.put(JSONObject().apply { fill(item) }) } }

    private suspend fun JSONObject.forEachIn(name: String, block: suspend (JSONObject) -> Unit) {
        val arr = optJSONArray(name) ?: return
        for (i in 0 until arr.length()) arr.optJSONObject(i)?.let { block(it) }
    }

    private fun JSONObject.textOrNull(name: String) =
        optString(name).takeIf { it.isNotBlank() && it != "null" }

    /** Parts added in version 2; older backups simply don't have them. */
    private suspend fun importExtras(root: JSONObject): Int {
        val channels = mutableListOf<SubscriptionEntity>()
        root.forEachIn("subscriptions") { o ->
            val id = o.optString("channelId")
            if (id.isBlank()) return@forEachIn
            channels += SubscriptionEntity(
                channelId = id,
                name = o.optString("name", id),
                url = o.optString("url"),
                avatarUrl = o.textOrNull("avatarUrl"),
                subscribedAt = o.optLong("subscribedAt", System.currentTimeMillis()),
                notify = o.optBoolean("notify", true),
                groupName = o.optString("groupName"),
                // From now on, not everything missed since the backup.
                autoDownloadSince = if (o.optBoolean("autoDownload")) System.currentTimeMillis() else 0L,
            )
        }
        subscriptionDao.insertAllIfMissing(channels)

        val knownBookmarks = extrasDao.getBookmarks().map { it.trackId to it.positionMs }.toMutableSet()
        root.forEachIn("bookmarks") { o ->
            val trackId = o.optString("trackId")
            val position = o.optLong("positionMs")
            if (trackId.isBlank() || !knownBookmarks.add(trackId to position)) return@forEachIn
            extrasDao.upsertBookmark(
                BookmarkEntity(
                    trackId = trackId,
                    title = o.optString("title"),
                    author = o.optString("author"),
                    thumbnailUrl = o.textOrNull("thumbnailUrl"),
                    sourceUrl = o.optString("sourceUrl"),
                    positionMs = position,
                    note = o.optString("note"),
                    createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                )
            )
        }
        root.forEachIn("blocked") { o ->
            val key = o.optString("key")
            if (key.isNotBlank()) {
                extrasDao.upsertBlocked(BlockedEntity(key, o.optString("label"), o.optLong("createdAt")))
            }
        }
        root.forEachIn("channelSpeeds") { o ->
            val channel = o.optString("channel")
            if (channel.isNotBlank()) {
                val speed = o.optDouble("speed", 1.0).toFloat().coerceIn(0.5f, 3f)
                extrasDao.upsertChannelSpeed(ChannelSpeedEntity(channel, o.optString("label"), speed))
            }
        }
        root.forEachIn("listens") { o ->
            val trackId = o.optString("trackId")
            val startedAt = o.optLong("startedAt")
            // Restoring twice must not double the statistics.
            if (trackId.isBlank() || extrasDao.countListen(trackId, startedAt) > 0) return@forEachIn
            extrasDao.insertListen(
                ListenEntity(
                    trackId = trackId,
                    title = o.optString("title"),
                    author = o.optString("author"),
                    thumbnailUrl = o.textOrNull("thumbnailUrl"),
                    sourceUrl = o.optString("sourceUrl"),
                    durationMs = o.optLong("durationMs"),
                    startedAt = startedAt,
                    listenedMs = o.optLong("listenedMs"),
                )
            )
        }
        root.optJSONArray("exploreKeywords")?.let { arr ->
            settingsManager.setExploreKeywords((0 until arr.length()).map { arr.optString(it) })
        }
        return channels.size
    }

    suspend fun importFromUri(uri: Uri): Result<BackupImportStats> = withContext(dispatchers.io) {
        runCatching {
            val jsonStr = context.contentResolver.openInputStream(uri)?.use { input ->
                input.bufferedReader(Charsets.UTF_8).readText()
            } ?: error("Could not read backup file")

            val root = JSONObject(jsonStr)
            val tracksArr = root.optJSONArray("tracks") ?: JSONArray()
            var importedTracks = 0
            for (i in 0 until tracksArr.length()) {
                val obj = tracksArr.getJSONObject(i)
                val id = obj.optString("id")
                val sourceUrl = obj.optString("sourceUrl")
                if (id.isBlank() || sourceUrl.isBlank()) continue

                val entity = TrackEntity(
                    id = id,
                    title = obj.optString("title", "Unknown"),
                    author = obj.optString("author", ""),
                    durationMs = obj.optLong("durationMs", 0L),
                    thumbnailUrl = obj.optString("thumbnailUrl").takeIf { it.isNotBlank() && it != "null" },
                    sourceUrl = sourceUrl,
                    streamUrl = obj.optString("streamUrl", ""),
                    mimeType = obj.optString("mimeType", "audio/mp4"),
                    lastPlayedAt = obj.optLong("lastPlayedAt", System.currentTimeMillis()),
                    resumePositionMs = obj.optLong("resumePositionMs", 0L),
                    saved = obj.optBoolean("saved", false),
                )
                trackDao.recordPlayPreservingState(entity)
                if (entity.saved) {
                    trackDao.setSaved(entity.id, true)
                }
                importedTracks++
            }

            val playlistsArr = root.optJSONArray("playlists") ?: JSONArray()
            val existingByName = playlistDao.getAllPlaylists().associateBy { it.name.lowercase() }
            var importedPlaylists = 0
            for (i in 0 until playlistsArr.length()) {
                val obj = playlistsArr.getJSONObject(i)
                val name = obj.optString("name").trim()
                if (name.isBlank()) continue
                val playlistId = existingByName[name.lowercase()]?.id
                    ?: playlistDao.insertPlaylist(
                        PlaylistEntity(
                            name = name,
                            createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                        )
                    )
                val trackIds = obj.optJSONArray("trackIds") ?: JSONArray()
                for (j in 0 until trackIds.length()) {
                    val tid = trackIds.optString(j)
                    if (tid.isNotBlank()) {
                        playlistDao.addTrackToEnd(playlistId, tid)
                    }
                }
                importedPlaylists++
            }

            BackupImportStats(importedTracks, importedPlaylists, importExtras(root))
        }
    }

    private companion object {
        /** Keeps the file to a few megabytes even after years of listening. */
        const val MAX_LISTENS = 10_000
    }
}
