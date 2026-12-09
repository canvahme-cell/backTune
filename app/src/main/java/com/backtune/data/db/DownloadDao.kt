package com.backtune.data.db

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.backtune.data.model.DownloadEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface DownloadDao {

    @Query("SELECT * FROM downloads ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE status = 'COMPLETED' AND isVideo = 0 AND fileUri IS NOT NULL ORDER BY createdAt DESC")
    suspend fun getCompletedAudio(): List<DownloadEntity>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun getById(id: String): DownloadEntity?

    @Upsert
    suspend fun upsert(item: DownloadEntity)

    @Query("UPDATE downloads SET status = :status, progressPercent = :progress, downloadedBytes = :downloaded, totalBytes = :total WHERE id = :id")
    suspend fun updateProgress(id: String, status: String, progress: Int, downloaded: Long, total: Long)

    @Query("UPDATE downloads SET status = :status, progressPercent = 100, fileUri = :fileUri, errorMessage = NULL WHERE id = :id")
    suspend fun markCompleted(id: String, status: String, fileUri: String)

    @Query("UPDATE downloads SET status = :status, errorMessage = :error WHERE id = :id")
    suspend fun markFailed(id: String, status: String, error: String?)

    @Query("UPDATE downloads SET status = 'FAILED', errorMessage = :error WHERE status IN ('QUEUED', 'DOWNLOADING', 'MUXING')")
    suspend fun markInterruptedAsFailed(error: String)

    @Query("DELETE FROM downloads WHERE id = :id")
    suspend fun delete(id: String)
}
