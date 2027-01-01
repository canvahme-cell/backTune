package com.backtune.player

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import javax.inject.Inject
import javax.inject.Singleton

/** A section being repeated. [endMs] is null until the second point is set. */
data class AbSection(val mediaId: String, val startMs: Long, val endMs: Long?)

/** Repeats one section of the current track, for memorising or practising. */
@Singleton
class AbRepeat @Inject constructor() {

    private val _section = MutableStateFlow<AbSection?>(null)
    val section: StateFlow<AbSection?> = _section.asStateFlow()

    /** First call sets the start, the second the end, the third clears. */
    fun mark(mediaId: String, positionMs: Long) {
        _section.value = next(_section.value, mediaId, positionMs)
    }

    fun clear() {
        _section.value = null
    }

    fun onTrackChanged(mediaId: String?) {
        if (_section.value?.mediaId != mediaId) _section.value = null
    }

    /** Where to jump back to, or null while inside the section. */
    fun jumpTarget(positionMs: Long): Long? = _section.value?.let { s ->
        s.startMs.takeIf { s.endMs != null && positionMs >= s.endMs }
    }

    companion object {
        /** Shorter loops are almost certainly a double tap. */
        const val MIN_LENGTH_MS = 1_000L

        fun next(current: AbSection?, mediaId: String, positionMs: Long): AbSection? = when {
            current == null || current.mediaId != mediaId -> AbSection(mediaId, positionMs, null)
            current.endMs != null -> null
            positionMs - current.startMs < MIN_LENGTH_MS -> AbSection(mediaId, positionMs, null)
            else -> current.copy(endMs = positionMs)
        }
    }
}
