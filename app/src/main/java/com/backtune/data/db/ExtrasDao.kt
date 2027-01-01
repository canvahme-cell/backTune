package com.backtune.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.backtune.data.model.AuthorListenTotal
import com.backtune.data.model.BatchDownloadEntity
import com.backtune.data.model.BlockedEntity
import com.backtune.data.model.BookmarkEntity
import com.backtune.data.model.ChannelSpeedEntity
import com.backtune.data.model.ListenEntity
import com.backtune.data.model.ListenMoment
import com.backtune.data.model.TrackListenTotal
import kotlinx.coroutines.flow.Flow

/** Bookmarks, listening log, blocked items, channel speeds and the batch download queue. */
@Dao
interface ExtrasDao {

    // ---- Bookmarks ----

    @Query("SELECT * FROM bookmarks ORDER BY createdAt DESC")
    fun observeBookmarks(): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks WHERE trackId = :trackId ORDER BY positionMs ASC")
    fun observeBookmarksFor(trackId: String): Flow<List<BookmarkEntity>>

    @Query("SELECT * FROM bookmarks")
    suspend fun getBookmarks(): List<BookmarkEntity>

    @Upsert
    suspend fun upsertBookmark(bookmark: BookmarkEntity)

    @Query("DELETE FROM bookmarks WHERE id = :id")
    suspend fun deleteBookmark(id: Long)

    // ---- Listening log ----

    @Insert
    suspend fun insertListen(listen: ListenEntity): Long

    @Query("UPDATE listens SET listenedMs = :listenedMs WHERE id = :id")
    suspend fun updateListened(id: Long, listenedMs: Long)

    @Query("SELECT * FROM listens ORDER BY startedAt DESC LIMIT :limit")
    suspend fun getListens(limit: Int): List<ListenEntity>

    @Query("SELECT COUNT(*) FROM listens WHERE trackId = :trackId AND startedAt = :startedAt")
    suspend fun countListen(trackId: String, startedAt: Long): Int

    /** Bare columns come from the row holding MAX(startedAt) (SQLite guarantee). */
    @Query(
        """SELECT trackId, title, author, thumbnailUrl, sourceUrl, durationMs,
                  COUNT(*) AS plays, SUM(listenedMs) AS totalMs, MAX(startedAt) AS lastAt
           FROM listens WHERE startedAt >= :since
           GROUP BY trackId ORDER BY plays DESC, totalMs DESC LIMIT :limit"""
    )
    fun observeTrackTotals(since: Long, limit: Int): Flow<List<TrackListenTotal>>

    @Query(
        """SELECT author, COUNT(*) AS plays, SUM(listenedMs) AS totalMs
           FROM listens WHERE startedAt >= :since AND author != ''
           GROUP BY author ORDER BY totalMs DESC LIMIT :limit"""
    )
    fun observeAuthorTotals(since: Long, limit: Int): Flow<List<AuthorListenTotal>>

    @Query("SELECT startedAt, listenedMs FROM listens WHERE startedAt >= :since")
    fun observeMoments(since: Long): Flow<List<ListenMoment>>

    @Query("DELETE FROM listens")
    suspend fun clearListens()

    // ---- Blocked ----

    @Query("SELECT * FROM blocked ORDER BY createdAt DESC")
    fun observeBlocked(): Flow<List<BlockedEntity>>

    @Query("SELECT * FROM blocked")
    suspend fun getBlocked(): List<BlockedEntity>

    @Upsert
    suspend fun upsertBlocked(item: BlockedEntity)

    @Query("DELETE FROM blocked WHERE `key` = :key")
    suspend fun unblock(key: String)

    // ---- Channel speeds ----

    @Query("SELECT * FROM channel_speeds")
    fun observeChannelSpeeds(): Flow<List<ChannelSpeedEntity>>

    @Query("SELECT * FROM channel_speeds")
    suspend fun getChannelSpeeds(): List<ChannelSpeedEntity>

    @Upsert
    suspend fun upsertChannelSpeed(item: ChannelSpeedEntity)

    @Query("DELETE FROM channel_speeds WHERE channel = :channel")
    suspend fun deleteChannelSpeed(channel: String)

    // ---- Batch downloads ----

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun enqueueBatch(items: List<BatchDownloadEntity>): List<Long>

    /** With [includeWifiOnly] false, leaves automatic Wi-Fi items for the Wi-Fi worker. */
    @Query(
        """SELECT * FROM batch_downloads WHERE wifiOnly = 0 OR :includeWifiOnly
           ORDER BY attempts ASC, addedAt ASC LIMIT 1"""
    )
    suspend fun nextBatch(includeWifiOnly: Boolean): BatchDownloadEntity?

    @Query("SELECT COUNT(*) FROM batch_downloads")
    fun observeBatchCount(): Flow<Int>

    @Query("UPDATE batch_downloads SET attempts = attempts + 1 WHERE url = :url")
    suspend fun bumpBatchAttempts(url: String)

    @Query("DELETE FROM batch_downloads WHERE url = :url")
    suspend fun removeBatch(url: String)

    @Query("DELETE FROM batch_downloads")
    suspend fun clearBatch()
}
