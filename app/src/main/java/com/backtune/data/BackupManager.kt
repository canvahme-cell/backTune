package com.backtune.data

import android.content.Context
import android.net.Uri
import com.backtune.core.DispatcherProvider
import com.backtune.data.db.PlaylistDao
import com.backtune.data.db.TrackDao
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
)

/**
 * Exports and imports BackTune tracks, favorites, and custom playlists as
 * portable JSON using Android's built-in org.json (no extra dependency).
 */
@Singleton
class BackupManager @Inject constructor(
    @ApplicationContext private val context: Context,
    private val trackDao: TrackDao,
    private val playlistDao: PlaylistDao,
    private val dispatchers: DispatcherProvider,
) {
    suspend fun exportToUri(uri: Uri): Result<BackupImportStats> = withContext(dispatchers.io) {
        runCatching {
            val tracks = trackDao.getAll()
            val playlists = playlistDao.getAllPlaylists()
            val refs = playlistDao.getAllRefs()
            val refsByPlaylist = refs.groupBy { it.playlistId }

            val root = JSONObject().apply {
                put("version", 1)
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

            context.contentResolver.openOutputStream(uri)?.use { out ->
                out.write(root.toString(2).toByteArray(Charsets.UTF_8))
            } ?: error("Could not open backup file for writing")

            BackupImportStats(tracks.size, playlists.size)
        }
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

            BackupImportStats(importedTracks, importedPlaylists)
        }
    }
}
