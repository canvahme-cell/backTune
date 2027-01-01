package com.backtune.player

import com.backtune.data.ContentFilter
import com.backtune.data.db.ExtrasDao
import com.backtune.data.model.ChannelSpeedEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject
import javax.inject.Singleton

/** Remembers a playback speed per channel, e.g. lectures at 1.5x and songs at 1x. */
@Singleton
class ChannelSpeeds @Inject constructor(private val dao: ExtrasDao) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Normalised channel name to speed. */
    val speeds: StateFlow<Map<String, Float>> = dao.observeChannelSpeeds()
        .map { list -> list.associate { it.channel to it.speed } }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    fun speedFor(author: String): Float? =
        author.takeIf { it.isNotBlank() }?.let { speeds.value[ContentFilter.normalise(it)] }

    suspend fun remember(author: String, speed: Float) {
        if (author.isNotBlank()) dao.upsertChannelSpeed(ChannelSpeedEntity(ContentFilter.normalise(author), author, speed))
    }

    suspend fun forget(author: String) = dao.deleteChannelSpeed(ContentFilter.normalise(author))
}
