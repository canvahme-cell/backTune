package com.backtune.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

object DownloadStatus {
    const val QUEUED = "QUEUED"
    const val DOWNLOADING = "DOWNLOADING"
    const val MUXING = "MUXING"
    const val COMPLETED = "COMPLETED"
    const val FAILED = "FAILED"
}

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String,
    val thumbnailUrl: String?,
    val sourceUrl: String,
    val isVideo: Boolean,
    val qualityLabel: String,
    val mimeType: String,
    val status: String,
    val progressPercent: Int = 0,
    val totalBytes: Long = -1L,
    val downloadedBytes: Long = 0L,
    /** MediaStore content URI or local file URI once completed. */
    val fileUri: String? = null,
    val errorMessage: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
)
