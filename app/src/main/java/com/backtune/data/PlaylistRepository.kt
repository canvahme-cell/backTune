package com.backtune.data

import com.backtune.data.db.PlaylistDao
import com.backtune.data.db.TrackDao
import com.backtune.data.model.PlaylistEntity
import com.backtune.data.model.PlaylistSummary
import com.backtune.data.model.TrackEntity
import com.backtune.player.SimpleTrack
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class PlaylistRepository @Inject constructor(
    private val playlistDao: PlaylistDao,
    private val trackDao: TrackDao,
    private val trackRepository: TrackRepository,
) {
    fun observePlaylists(): Flow<List<PlaylistSummary>> = playlistDao.observeSummaries()

    fun observePlaylistTracks(playlistId: Long): Flow<List<TrackEntity>> =
        playlistDao.observeTracksForPlaylist(playlistId)

    suspend fun createPlaylist(name: String): Long {
        val trimmed = name.trim().ifBlank { "Untitled Playlist" }
        return playlistDao.insertPlaylist(PlaylistEntity(name = trimmed))
    }

    suspend fun renamePlaylist(playlistId: Long, name: String) {
        val trimmed = name.trim()
        if (trimmed.isNotBlank()) {
            playlistDao.renamePlaylist(playlistId, trimmed)
        }
    }

    suspend fun deletePlaylist(playlistId: Long) = playlistDao.deletePlaylist(playlistId)

    suspend fun addTrack(playlistId: Long, track: TrackEntity) {
        if (trackDao.getById(track.id) == null) {
            trackDao.upsert(track)
        }
        playlistDao.addTrackToEnd(playlistId, track.id)
    }

    suspend fun addSimpleTrack(playlistId: Long, track: SimpleTrack) {
        val entity = trackRepository.run {
            track.toEntity(saved = false, lastPlayedAt = System.currentTimeMillis())
        }
        if (trackDao.getById(track.id) == null) {
            trackDao.upsert(entity)
        }
        playlistDao.addTrackToEnd(playlistId, track.id)
    }

    /** Adds many tracks in one transaction, keeping any existing track rows. */
    suspend fun addSimpleTracks(playlistId: Long, tracks: List<SimpleTrack>) {
        // lastPlayedAt = 0: imported tracks only enter history once actually played.
        val entities = trackRepository.run {
            tracks.map { it.toEntity(saved = false, lastPlayedAt = 0L) }
        }
        playlistDao.addTracksToEnd(playlistId, entities)
    }

    suspend fun removeTrack(playlistId: Long, trackId: String) =
        playlistDao.removeTrack(playlistId, trackId)

    suspend fun moveTrack(playlistId: Long, currentIds: List<String>, fromIndex: Int, toIndex: Int) {
        if (fromIndex !in currentIds.indices || toIndex !in currentIds.indices) return
        val mutable = currentIds.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        playlistDao.reorderTracks(playlistId, mutable)
    }
}
