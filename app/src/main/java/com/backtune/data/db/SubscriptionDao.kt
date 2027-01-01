package com.backtune.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import com.backtune.data.model.FeedItemEntity
import com.backtune.data.model.SearchHistoryEntity
import com.backtune.data.model.SubscriptionEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SubscriptionDao {

    @Query("SELECT * FROM subscriptions ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<SubscriptionEntity>>

    @Query("SELECT * FROM subscriptions")
    suspend fun getAll(): List<SubscriptionEntity>

    @Query("SELECT COUNT(*) FROM subscriptions")
    suspend fun count(): Int

    @Query("SELECT EXISTS(SELECT 1 FROM subscriptions WHERE channelId = :channelId)")
    fun observeIsSubscribed(channelId: String): Flow<Boolean>

    @Upsert
    suspend fun upsert(subscription: SubscriptionEntity)

    /** Imports never overwrite an existing row (keeps its notify choice). */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIfMissing(subscriptions: List<SubscriptionEntity>): List<Long>

    @Query("UPDATE subscriptions SET avatarUrl = :avatarUrl WHERE channelId = :channelId")
    suspend fun updateAvatar(channelId: String, avatarUrl: String?)

    @Query("UPDATE subscriptions SET notify = :notify WHERE channelId = :channelId")
    suspend fun setNotify(channelId: String, notify: Boolean)

    @Query("UPDATE subscriptions SET groupName = :groupName WHERE channelId = :channelId")
    suspend fun setGroup(channelId: String, groupName: String)

    @Query("UPDATE subscriptions SET autoDownloadSince = :since WHERE channelId = :channelId")
    suspend fun setAutoDownloadSince(channelId: String, since: Long)

    @Query("DELETE FROM subscriptions WHERE channelId = :channelId")
    suspend fun delete(channelId: String)

    @Query("DELETE FROM feed_items WHERE channelId = :channelId")
    suspend fun deleteFeedForChannel(channelId: String)

    // ---- Feed ----

    @Query("SELECT * FROM feed_items ORDER BY publishedAt DESC LIMIT :limit")
    fun observeFeed(limit: Int = 300): Flow<List<FeedItemEntity>>

    @Query("SELECT videoUrl FROM feed_items WHERE videoUrl IN (:urls)")
    suspend fun existingUrls(urls: List<String>): List<String>

    @Upsert
    suspend fun upsertFeed(items: List<FeedItemEntity>)

    @Query("DELETE FROM feed_items WHERE publishedAt < :olderThan")
    suspend fun pruneFeed(olderThan: Long)

    // ---- Search history ----

    @Query("SELECT * FROM search_history ORDER BY searchedAt DESC LIMIT :limit")
    fun observeSearchHistory(limit: Int = 20): Flow<List<SearchHistoryEntity>>

    @Upsert
    suspend fun upsertSearch(entry: SearchHistoryEntity)

    @Query("DELETE FROM search_history WHERE `query` = :query")
    suspend fun deleteSearch(query: String)

    @Query("DELETE FROM search_history")
    suspend fun clearSearchHistory()
}
