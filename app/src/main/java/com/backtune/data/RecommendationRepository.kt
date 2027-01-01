package com.backtune.data

import com.backtune.core.AppResult
import com.backtune.data.db.TrackDao
import com.backtune.extraction.Platform
import com.backtune.extraction.SearchResultItem
import com.backtune.extraction.UrlNormalizer
import com.backtune.player.StreamResolver
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Endless "For you", built on the phone from what you played recently.
 *
 * The first page mixes the related videos of your last few tracks. Each
 * further page expands picks from earlier pages the same way (breadth
 * first), so the list keeps going while staying close to your taste.
 * No account, no server-side profile.
 */
@Singleton
class RecommendationRepository @Inject constructor(
    private val trackDao: TrackDao,
    private val streamResolver: StreamResolver,
    private val browser: com.backtune.extraction.newpipe.YouTubeBrowser,
    private val settingsManager: AppSettingsManager,
    private val contentFilter: ContentFilter,
) {
    private val _items = MutableStateFlow<List<SearchResultItem>>(emptyList())
    val items: StateFlow<List<SearchResultItem>> = _items.asStateFlow()

    private val _hasMore = MutableStateFlow(true)
    val hasMore: StateFlow<Boolean> = _hasMore.asStateFlow()

    private val mutex = Mutex()
    private val seen = mutableSetOf<String>()
    private val frontier = ArrayDeque<String>()
    private var builtAtMs = 0L
    private var builtFromSeeds: List<String> = emptyList()

    /** Builds the first page; reuses it for an hour unless forced or history changed. */
    suspend fun refresh(force: Boolean = false) = mutex.withLock {
        val recent = trackDao.getRecent(40)
        val seeds = recent.map { it.sourceUrl }
            .filter { UrlNormalizer.detectPlatform(it) == Platform.YOUTUBE }
            .distinct()
            .take(SEED_COUNT)
        val fresh = System.currentTimeMillis() - builtAtMs < TTL_MS
        if (!force && fresh && seeds == builtFromSeeds && _items.value.isNotEmpty()) return@withLock
        seen.clear()
        frontier.clear()
        seen += recent.map { it.sourceUrl }
        builtFromSeeds = seeds
        builtAtMs = System.currentTimeMillis()
        val related = if (seeds.isNotEmpty()) expand(seeds) else emptyList()
        // Little history yet (new install, mostly Facebook): start from the
        // Explore keywords so "For you" is never empty.
        val starters = if (seeds.size < MIN_SEEDS) keywordStarters() else emptyList()
        _items.value = interleave(listOf(related, starters))
        _hasMore.value = frontier.isNotEmpty()
    }

    /** Appends another page. Returns false when nothing new could be found. */
    suspend fun loadMore(): Boolean = mutex.withLock {
        repeat(MAX_ATTEMPTS) {
            val batch = generateSequence { frontier.removeFirstOrNull() }.take(EXPAND_PER_PAGE).toList()
            if (batch.isEmpty()) {
                _hasMore.value = false
                return@withLock false
            }
            val added = expand(batch)
            if (added.isNotEmpty()) {
                _items.value = _items.value + added
                return@withLock true
            }
        }
        _hasMore.value = frontier.isNotEmpty()
        false
    }

    /** Drops newly blocked items from the list already on screen. */
    suspend fun removeBlocked() {
        val blocked = contentFilter.currentKeys()
        mutex.withLock { _items.value = _items.value.filter { ContentFilter.allows(blocked, it.url, it.author) } }
    }

    /** A few top results for the user's Explore keywords. */
    private suspend fun keywordStarters(): List<SearchResultItem> {
        val keywords = settingsManager.settings.value.exploreKeywords.take(3)
        val lists = coroutineScope {
            keywords.map { kw ->
                async {
                    (browser.search(kw, com.backtune.extraction.newpipe.SearchFilter.VIDEOS) as? AppResult.Success)
                        ?.value?.items.orEmpty()
                        .take(10)
                        .map { SearchResultItem(it.title, it.author, it.url, it.thumbnailUrl, it.durationMs) }
                }
            }.awaitAll()
        }
        val blocked = contentFilter.currentKeys()
        val added = interleave(lists).filter { ContentFilter.allows(blocked, it.url, it.author) && seen.add(it.url) }
        frontier.addAll(added.map { it.url })
        return added
    }

    /** Related videos of [urls], new ones only; queues them for later expansion. */
    private suspend fun expand(urls: List<String>): List<SearchResultItem> {
        val perSeed = coroutineScope {
            urls.map { url ->
                async { (streamResolver.getMedia(url) as? AppResult.Success)?.value?.related.orEmpty() }
            }.awaitAll()
        }
        val blocked = contentFilter.currentKeys()
        val added = interleave(perSeed).filter { ContentFilter.allows(blocked, it.url, it.author) && seen.add(it.url) }
        frontier.addAll(added.map { it.url })
        return added
    }

    companion object {
        private const val SEED_COUNT = 5
        private const val MIN_SEEDS = 3
        private const val EXPAND_PER_PAGE = 4
        private const val MAX_ATTEMPTS = 3
        private const val TTL_MS = 60L * 60 * 1000

        /** Round-robin merge so one seed doesn't dominate the list. */
        fun <T> interleave(lists: List<List<T>>): List<T> {
            val out = mutableListOf<T>()
            val longest = lists.maxOfOrNull { it.size } ?: 0
            for (i in 0 until longest) lists.forEach { l -> l.getOrNull(i)?.let(out::add) }
            return out
        }
    }
}
