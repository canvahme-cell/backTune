package com.backtune.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * A track the user has played or queued. Persisted for history, saved
 * items, and to restore the queue across process death.
 */
@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val title: String,
    val author: String,
    val durationMs: Long,
    val thumbnailUrl: String?,
    val sourceUrl: String,
    val streamUrl: String,
    val mimeType: String,
    /** Epoch ms of the most recent play/queue action, for ordering. */
    val lastPlayedAt: Long,
    /** Resume position in ms, updated as playback progresses. */
    val resumePositionMs: Long = 0,
    /** True if the user explicitly saved this item to their library. */
    val saved: Boolean = false,
)
