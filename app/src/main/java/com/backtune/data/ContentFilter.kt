package com.backtune.data

import com.backtune.data.db.ExtrasDao
import com.backtune.data.model.BlockedEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/**
 * "Not interested" and blocked channels. Applies to suggestions only (For you,
 * radio, Explore chips); anything the user searches for still shows up.
 */
@Singleton
class ContentFilter @Inject constructor(private val dao: ExtrasDao) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val blocked: Flow<List<BlockedEntity>> = dao.observeBlocked()

    /** Blocked keys, for filtering lists as they are shown. */
    val keys: StateFlow<Set<String>> = blocked.map { list -> list.map { it.key }.toSet() }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    /** Keys straight from the database, for callers that can't race the flow's first load. */
    suspend fun currentKeys(): Set<String> = dao.getBlocked().map { it.key }.toSet()

    suspend fun hideVideo(url: String, title: String) = dao.upsertBlocked(BlockedEntity(videoKey(url), title))

    suspend fun blockChannel(name: String) = dao.upsertBlocked(BlockedEntity(channelKey(name), name.trim()))

    suspend fun unblock(key: String) = dao.unblock(key)

    companion object {
        fun videoKey(url: String) = "video:$url"
        fun channelKey(name: String) = "channel:${normalise(name)}"

        /** The same channel can appear as "X", "x " or "X - Topic". */
        fun normalise(name: String) = name.trim().lowercase().removeSuffix("- topic").trim()

        fun allows(keys: Set<String>, url: String, author: String): Boolean =
            videoKey(url) !in keys && (author.isBlank() || channelKey(author) !in keys)
    }
}
