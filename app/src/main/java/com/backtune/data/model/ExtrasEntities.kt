package com.backtune.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A marked moment in a track, with an optional note. */
@Entity(tableName = "bookmarks", indices = [Index("trackId")])
data class BookmarkEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val trackId: String,
    val title: String,
    val author: String,
    val thumbnailUrl: String?,
    val sourceUrl: String,
    val positionMs: Long,
    val note: String,
    val createdAt: Long = System.currentTimeMillis(),
)

/** One listening session of a track; the basis for statistics and smart lists. */
@Entity(tableName = "listens", indices = [Index("startedAt"), Index("trackId")])
data class ListenEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val trackId: String,
    val title: String,
    val author: String,
    val thumbnailUrl: String?,
    val sourceUrl: String,
    val durationMs: Long,
    val startedAt: Long,
    /** Time actually spent playing, not counting pauses. */
    val listenedMs: Long,
)

/** A channel or single video kept out of suggestions. */
@Entity(tableName = "blocked")
data class BlockedEntity(
    /** "channel:<normalised name>" or "video:<url>". */
    @PrimaryKey val key: String,
    val label: String,
    val createdAt: Long = System.currentTimeMillis(),
)

/** Playback speed remembered for one channel. */
@Entity(tableName = "channel_speeds")
data class ChannelSpeedEntity(
    @PrimaryKey val channel: String,
    val label: String,
    val speed: Float,
)

/** A track waiting to be downloaded by the batch worker. */
@Entity(tableName = "batch_downloads")
data class BatchDownloadEntity(
    @PrimaryKey val url: String,
    val title: String,
    val wifiOnly: Boolean,
    val addedAt: Long = System.currentTimeMillis(),
    val attempts: Int = 0,
)

/** Totals for one track over a period. */
data class TrackListenTotal(
    val trackId: String,
    val title: String,
    val author: String,
    val thumbnailUrl: String?,
    val sourceUrl: String,
    val durationMs: Long,
    val plays: Int,
    val totalMs: Long,
    val lastAt: Long,
)

data class AuthorListenTotal(val author: String, val plays: Int, val totalMs: Long)

data class ListenMoment(val startedAt: Long, val listenedMs: Long)
