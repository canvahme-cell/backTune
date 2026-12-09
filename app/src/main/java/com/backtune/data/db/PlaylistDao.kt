package com.backtune.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.backtune.data.model.PlaylistEntity
import com.backtune.data.model.PlaylistSummary
import com.backtune.data.model.PlaylistTrackCrossRef
import com.backtune.data.model.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface PlaylistDao {

    @Query(
        """
        SELECT p.id, p.name, p.createdAt,
               COUNT(pt.trackId) AS trackCount,
               (SELECT t.thumbnailUrl FROM playlist_tracks pt2
                INNER JOIN tracks t ON t.id = pt2.trackId
                WHERE pt2.playlistId = p.id
                ORDER BY pt2.position ASC LIMIT 1) AS coverUrl
        FROM playlists p
        LEFT JOIN playlist_tracks pt ON pt.playlistId = p.id
        GROUP BY p.id
        ORDER BY p.createdAt DESC
        """
    )
    fun observeSummaries(): Flow<List<PlaylistSummary>>

    @Query("SELECT * FROM playlists ORDER BY createdAt DESC")
    suspend fun getAllPlaylists(): List<PlaylistEntity>

    @Query("SELECT * FROM playlist_tracks ORDER BY playlistId ASC, position ASC")
    suspend fun getAllRefs(): List<PlaylistTrackCrossRef>

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN playlist_tracks pt ON pt.trackId = t.id
        WHERE pt.playlistId = :playlistId
        ORDER BY pt.position ASC
        """
    )
    fun observeTracksForPlaylist(playlistId: Long): Flow<List<TrackEntity>>

    @Query(
        """
        SELECT t.* FROM tracks t
        INNER JOIN playlist_tracks pt ON pt.trackId = t.id
        WHERE pt.playlistId = :playlistId
        ORDER BY pt.position ASC
        """
    )
    suspend fun getTracksForPlaylist(playlistId: Long): List<TrackEntity>

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun maxPosition(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertCrossRef(ref: PlaylistTrackCrossRef): Long

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrack(playlistId: Long, trackId: String)

    @Query("UPDATE playlist_tracks SET position = :position WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun updatePosition(playlistId: Long, trackId: String, position: Int)

    @Transaction
    suspend fun addTrackToEnd(playlistId: Long, trackId: String) {
        val nextPos = maxPosition(playlistId) + 1
        insertCrossRef(PlaylistTrackCrossRef(playlistId = playlistId, trackId = trackId, position = nextPos))
    }

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertTracksIfMissing(tracks: List<TrackEntity>)

    @Transaction
    suspend fun addTracksToEnd(playlistId: Long, tracks: List<TrackEntity>) {
        insertTracksIfMissing(tracks)
        var nextPos = maxPosition(playlistId) + 1
        tracks.forEach { track ->
            if (insertCrossRef(PlaylistTrackCrossRef(playlistId, track.id, nextPos)) != -1L) nextPos++
        }
    }

    @Transaction
    suspend fun reorderTracks(playlistId: Long, orderedTrackIds: List<String>) {
        orderedTrackIds.forEachIndexed { index, trackId ->
            updatePosition(playlistId, trackId, index)
        }
    }
}
