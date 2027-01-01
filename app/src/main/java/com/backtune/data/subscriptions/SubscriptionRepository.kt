package com.backtune.data.subscriptions

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.backtune.core.AppResult
import com.backtune.core.DispatcherProvider
import com.backtune.data.db.SubscriptionDao
import com.backtune.data.model.FeedItemEntity
import com.backtune.data.model.SubscriptionEntity
import com.backtune.download.BatchDownloader
import com.backtune.extraction.newpipe.YouTubeBrowser
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import javax.inject.Inject
import javax.inject.Singleton

data class FeedRefreshResult(
    val newVideos: List<FeedItemEntity>,
    val failedChannels: Int,
)

/**
 * Local subscriptions (stored on the phone only) and the feed built from
 * each channel's public RSS feed. Nothing is linked to a YouTube account.
 */
@Singleton
class SubscriptionRepository @Inject constructor(
    @ApplicationContext private val context: Context,
    private val dao: SubscriptionDao,
    private val browser: YouTubeBrowser,
    private val dispatchers: DispatcherProvider,
    private val batchDownloader: BatchDownloader,
) {
    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    fun observeSubscriptions(): Flow<List<SubscriptionEntity>> = dao.observeAll()
    fun observeFeed(): Flow<List<FeedItemEntity>> = dao.observeFeed()
    fun observeIsSubscribed(channelId: String): Flow<Boolean> = dao.observeIsSubscribed(channelId)

    suspend fun count(): Int = dao.count()

    suspend fun notifyEnabledChannelIds(): Set<String> =
        dao.getAll().filter { it.notify }.map { it.channelId }.toSet()

    suspend fun subscribe(channelId: String, name: String, url: String, avatarUrl: String?) {
        val existing = dao.getAll().firstOrNull { it.channelId == channelId }
        dao.upsert(
            existing?.copy(name = name, url = url, avatarUrl = avatarUrl)
                ?: SubscriptionEntity(channelId, name, url, avatarUrl)
        )
        // Fill the feed for the new channel right away.
        refreshChannels(listOf(dao.getAll().first { it.channelId == channelId }))
    }

    suspend fun unsubscribe(channelId: String) {
        dao.delete(channelId)
        dao.deleteFeedForChannel(channelId)
    }

    suspend fun setNotify(channelId: String, notify: Boolean) = dao.setNotify(channelId, notify)

    suspend fun setGroup(channelId: String, groupName: String) = dao.setGroup(channelId, groupName.trim())

    /** Downloads uploads published from now on, over Wi-Fi only. */
    suspend fun setAutoDownload(channelId: String, enabled: Boolean) =
        dao.setAutoDownloadSince(channelId, if (enabled) System.currentTimeMillis() else 0L)

    suspend fun updateAvatar(channelId: String, avatarUrl: String?) = dao.updateAvatar(channelId, avatarUrl)

    /**
     * Adds a channel from a pasted link or @handle. Returns its name, or null
     * if it could not be found.
     */
    suspend fun addByLink(input: String): String? {
        val trimmed = input.trim()
        val url = when {
            trimmed.startsWith("@") -> "https://www.youtube.com/$trimmed"
            trimmed.startsWith("http") -> trimmed
            trimmed.startsWith("UC") -> "https://www.youtube.com/channel/$trimmed"
            else -> "https://www.youtube.com/@$trimmed"
        }
        val details = (browser.channel(url) as? AppResult.Success)?.value ?: return null
        subscribe(details.channelId, details.name, details.url, details.avatarUrl)
        return details.name
    }

    /** Imports a Takeout CSV or NewPipe JSON file. Returns how many were new. */
    suspend fun importFile(uri: Uri): Result<Int> = withContext(dispatchers.io) {
        runCatching {
            val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
                ?: error("Can't open file")
            val channels = SubscriptionParsers.parseAny(text)
            if (channels.isEmpty()) error("No channels found in this file")
            val inserted = dao.insertAllIfMissing(
                channels.map { SubscriptionEntity(it.channelId, it.name, it.url) }
            ).count { it != -1L }
            inserted
        }
    }

    /** Refreshes every channel's feed (4 at a time). */
    suspend fun refreshFeed(): FeedRefreshResult = refreshChannels(dao.getAll())

    private suspend fun refreshChannels(channels: List<SubscriptionEntity>): FeedRefreshResult =
        withContext(dispatchers.io) {
            val gate = Semaphore(4)
            val failed = AtomicInteger(0)
            val all = coroutineScope {
                channels.map { sub ->
                    async {
                        gate.withPermit {
                            fetchRss(sub).also { if (it == null) failed.incrementAndGet() }.orEmpty()
                        }
                    }
                }.awaitAll().flatten()
            }
            val known = all.map { it.videoUrl }.chunked(500).flatMap { dao.existingUrls(it) }.toSet()
            dao.upsertFeed(all)
            dao.pruneFeed(System.currentTimeMillis() - FEED_MAX_AGE_MS)
            val fresh = all.filter { it.videoUrl !in known }
            val autoSince = channels.filter { it.autoDownloadSince > 0 }.associate { it.channelId to it.autoDownloadSince }
            val toDownload = fresh.filter { item -> autoSince[item.channelId]?.let { item.publishedAt >= it } == true }
            if (toDownload.isNotEmpty()) {
                batchDownloader.enqueue(toDownload.map { it.videoUrl to it.title }, wifiOnly = true)
            }
            FeedRefreshResult(fresh, failed.get())
        }

    private fun fetchRss(sub: SubscriptionEntity): List<FeedItemEntity>? = runCatching {
        val request = Request.Builder()
            .url("https://www.youtube.com/feeds/videos.xml?channel_id=${sub.channelId}")
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) return@runCatching null
            val reader = response.body?.charStream() ?: return@runCatching null
            SubscriptionParsers.parseRss(Xml.newPullParser(), reader).map { v ->
                FeedItemEntity(
                    videoUrl = "https://www.youtube.com/watch?v=${v.videoId}",
                    channelId = sub.channelId,
                    channelName = v.channelName.ifBlank { sub.name },
                    title = v.title,
                    thumbnailUrl = v.thumbnailUrl,
                    publishedAt = v.publishedAtMs,
                )
            }
        }
    }.getOrNull()

    private companion object {
        const val FEED_MAX_AGE_MS = 60L * 24 * 60 * 60 * 1000
    }
}
