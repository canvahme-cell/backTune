package com.backtune.data.model

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/** A channel followed locally (no YouTube account involved). */
@Entity(tableName = "subscriptions")
data class SubscriptionEntity(
    /** YouTube channel id, "UC…". */
    @PrimaryKey val channelId: String,
    val name: String,
    val url: String,
    val avatarUrl: String? = null,
    val subscribedAt: Long = System.currentTimeMillis(),
    /** Notify about new uploads from this channel. */
    val notify: Boolean = true,
    /** Feed group chosen by the user, e.g. "Islamic"; empty means none. */
    @ColumnInfo(defaultValue = "") val groupName: String = "",
    /** Auto-download uploads published after this time; 0 is off. */
    @ColumnInfo(defaultValue = "0") val autoDownloadSince: Long = 0L,
)

/** One upload in the Subscriptions feed, from the channel's RSS feed. */
@Entity(
    tableName = "feed_items",
    indices = [Index("channelId"), Index("publishedAt")],
)
data class FeedItemEntity(
    @PrimaryKey val videoUrl: String,
    val channelId: String,
    val channelName: String,
    val title: String,
    val thumbnailUrl: String?,
    val publishedAt: Long,
    val fetchedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "search_history")
data class SearchHistoryEntity(
    @PrimaryKey val query: String,
    val searchedAt: Long = System.currentTimeMillis(),
)
