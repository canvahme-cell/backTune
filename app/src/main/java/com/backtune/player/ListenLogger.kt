package com.backtune.player

import com.backtune.data.LocalMusicRepository
import com.backtune.data.db.ExtrasDao
import com.backtune.data.model.ListenEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Turns playback into listening-log rows for statistics and smart lists.
 * Counts time actually played; a track skipped within ten seconds leaves no trace.
 */
class ListenLogger(private val dao: ExtrasDao, private val scope: CoroutineScope) {

    private class Session(val track: SimpleTrack, val startedAt: Long) {
        var listenedMs = 0L
        var savedMs = 0L
        var rowId = 0L
    }

    private val writes = Mutex()
    private var session: Session? = null

    /** Call regularly while playing, with the time since the last call. */
    fun onPlaying(track: SimpleTrack, elapsedMs: Long) {
        val current = session?.takeIf { it.track.id == track.id }
            ?: Session(track, System.currentTimeMillis()).also {
                finish()
                session = it
            }
        current.listenedMs += elapsedMs
        if (current.listenedMs >= MIN_LISTEN_MS && current.listenedMs - current.savedMs >= SAVE_EVERY_MS) save(current)
    }

    /** Ends the session (track changed or playback stopped). */
    fun finish() {
        session?.takeIf { it.listenedMs >= MIN_LISTEN_MS && it.listenedMs != it.savedMs }?.let(::save)
        session = null
    }

    private fun save(s: Session) {
        s.savedMs = s.listenedMs
        val listened = s.listenedMs
        scope.launch {
            writes.withLock {
                if (s.rowId == 0L) s.rowId = dao.insertListen(toRow(s.track, s.startedAt, listened))
                else dao.updateListened(s.rowId, listened)
            }
        }
    }

    companion object {
        private const val MIN_LISTEN_MS = 10_000L
        private const val SAVE_EVERY_MS = 15_000L

        /** A download counts as the same song as its online version. */
        fun logId(track: SimpleTrack): String =
            if (track.id.startsWith("offline:") && LocalMusicRepository.uriFor(track.id) == null && track.sourceUrl.isNotBlank()) {
                track.sourceUrl
            } else {
                track.id
            }

        private fun toRow(t: SimpleTrack, startedAt: Long, listenedMs: Long) = ListenEntity(
            trackId = logId(t),
            title = t.title,
            author = t.author,
            thumbnailUrl = t.thumbnailUrl,
            sourceUrl = t.sourceUrl,
            durationMs = t.durationMs,
            startedAt = startedAt,
            listenedMs = listenedMs,
        )
    }
}
