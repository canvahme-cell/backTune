package com.backtune.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.backtune.data.model.TrackEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface TrackDao {

    @Query("SELECT * FROM tracks WHERE saved = 1 ORDER BY lastPlayedAt DESC")
    fun observeSaved(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE saved = 0 AND lastPlayedAt > 0 ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun observeHistory(limit: Int = 100): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE lastPlayedAt > 0 OR saved = 1 ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun observeAll(limit: Int = 150): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks ORDER BY lastPlayedAt DESC")
    suspend fun getAll(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE saved = 1 ORDER BY lastPlayedAt DESC")
    suspend fun getSaved(): List<TrackEntity>

    @Query("SELECT * FROM tracks WHERE lastPlayedAt > 0 ORDER BY lastPlayedAt DESC LIMIT :limit")
    suspend fun getRecent(limit: Int): List<TrackEntity>

    /** Started but not finished, most recent first ("Continue listening"). */
    @Query(
        """SELECT * FROM tracks WHERE lastPlayedAt > 0 AND resumePositionMs > 15000
           AND (durationMs = 0 OR resumePositionMs < durationMs - 20000)
           ORDER BY lastPlayedAt DESC LIMIT :limit"""
    )
    fun observeContinueListening(limit: Int = 12): Flow<List<TrackEntity>>

    /** Long recordings (lectures, albums), newest first. */
    @Query("SELECT * FROM tracks WHERE lastPlayedAt > 0 AND durationMs >= :minMs ORDER BY lastPlayedAt DESC LIMIT :limit")
    fun observeLong(minMs: Long, limit: Int = 100): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE id = :id")
    suspend fun getById(id: String): TrackEntity?

    @Upsert
    suspend fun upsert(track: TrackEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(tracks: List<TrackEntity>)

    /** Imported-but-never-played tracks have lastPlayedAt = 0 and stay out of history. */
    @Query("UPDATE tracks SET lastPlayedAt = :now WHERE id = :id")
    suspend fun touchLastPlayed(id: String, now: Long)

    @Transaction
    suspend fun recordPlayPreservingState(track: TrackEntity) {
        val existing = getById(track.id)
        upsert(
            track.copy(
                saved = existing?.saved ?: track.saved,
                resumePositionMs = existing?.resumePositionMs ?: track.resumePositionMs,
            )
        )
    }

    @Transaction
    suspend fun updateStreamInfo(id: String, streamUrl: String, mimeType: String, lastPlayedAt: Long) {
        val existing = getById(id) ?: return
        upsert(
            existing.copy(
                streamUrl = streamUrl,
                mimeType = mimeType,
                lastPlayedAt = lastPlayedAt,
            )
        )
    }

    @Query("UPDATE tracks SET resumePositionMs = :positionMs WHERE id = :id")
    suspend fun updateResumePosition(id: String, positionMs: Long)

    @Query("UPDATE tracks SET saved = :saved WHERE id = :id")
    suspend fun setSaved(id: String, saved: Boolean)

    @Query("DELETE FROM tracks WHERE id = :id")
    suspend fun delete(id: String)
}
