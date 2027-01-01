package com.backtune.data

import com.backtune.data.db.TrackDao
import com.backtune.data.model.TrackEntity
import com.backtune.extraction.ExtractedAudio
import com.backtune.player.SimpleTrack
import kotlinx.coroutines.flow.Flow
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class TrackRepository @Inject constructor(
    private val dao: TrackDao,
) {
    fun observeSaved(): Flow<List<TrackEntity>> = dao.observeSaved()
    fun observeHistory(): Flow<List<TrackEntity>> = dao.observeHistory()
    fun observeAll(): Flow<List<TrackEntity>> = dao.observeAll()

    /** Tracks offered as alarm sounds: favorites, then recent ones. */
    suspend fun alarmChoices(): List<SimpleTrack> =
        (dao.getSaved() + dao.getRecent(30)).distinctBy { it.id }.map { it.toSimpleTrack() }

    suspend fun getById(id: String): TrackEntity? = dao.getById(id)

    suspend fun recordPlay(track: SimpleTrack) {
        dao.recordPlayPreservingState(
            track.toEntity(
                saved = false,
                lastPlayedAt = System.currentTimeMillis(),
                resumePositionMs = track.resumePositionMs,
            )
        )
    }

    suspend fun updateStreamUrl(id: String, streamUrl: String, mimeType: String) {
        dao.updateStreamInfo(
            id = id,
            streamUrl = streamUrl,
            mimeType = mimeType,
            lastPlayedAt = System.currentTimeMillis(),
        )
    }

    suspend fun markPlayed(id: String) = dao.touchLastPlayed(id, System.currentTimeMillis())

    suspend fun setSaved(id: String, saved: Boolean) = dao.setSaved(id, saved)

    suspend fun updateResumePosition(id: String, positionMs: Long) =
        dao.updateResumePosition(id, positionMs)

    suspend fun delete(id: String) = dao.delete(id)

    suspend fun restore(entity: TrackEntity) = dao.upsert(entity)

    fun SimpleTrack.toEntity(
        saved: Boolean,
        lastPlayedAt: Long,
        resumePositionMs: Long = 0L,
    ): TrackEntity = TrackEntity(
        id = id,
        title = title,
        author = author,
        durationMs = durationMs,
        thumbnailUrl = thumbnailUrl,
        sourceUrl = sourceUrl,
        streamUrl = streamUrl,
        mimeType = mimeType,
        lastPlayedAt = lastPlayedAt,
        resumePositionMs = resumePositionMs,
        saved = saved,
    )

    fun TrackEntity.toSimpleTrack(): SimpleTrack = SimpleTrack(
        id = id,
        title = title,
        author = author,
        durationMs = durationMs,
        thumbnailUrl = thumbnailUrl,
        streamUrl = streamUrl,
        mimeType = mimeType,
        sourceUrl = sourceUrl,
        resumePositionMs = resumePositionMs,
    )

    fun ExtractedAudio.toBestTrack(): SimpleTrack {
        val best = streams.maxByOrNull { it.bitrate } ?: streams.first()
        return SimpleTrack(
            id = sourceUrl,
            title = title,
            author = author,
            durationMs = durationMs,
            thumbnailUrl = thumbnailUrl,
            streamUrl = best.url,
            mimeType = best.mimeType,
            sourceUrl = sourceUrl,
        )
    }
}
