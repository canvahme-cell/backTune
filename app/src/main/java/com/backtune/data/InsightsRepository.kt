package com.backtune.data

import com.backtune.data.db.ExtrasDao
import com.backtune.data.db.TrackDao
import com.backtune.data.model.AuthorListenTotal
import com.backtune.data.model.ListenMoment
import com.backtune.data.model.TrackListenTotal
import com.backtune.player.SimpleTrack
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import javax.inject.Inject
import javax.inject.Singleton

enum class StatsPeriod(val days: Int?) { WEEK(7), MONTH(30), ALL(null) }

data class ListeningStats(
    val totalMs: Long = 0L,
    val sessions: Int = 0,
    val topTracks: List<TrackListenTotal> = emptyList(),
    val topAuthors: List<AuthorListenTotal> = emptyList(),
    /** Listening time for each of the last seven days, oldest first. */
    val lastWeek: List<Pair<LocalDate, Long>> = emptyList(),
)

enum class SmartList { MOST_PLAYED, NOT_HEARD_LATELY, LONG, UNFINISHED }

/** Statistics and self-updating playlists, worked out from the listening log. */
@Singleton
class InsightsRepository @Inject constructor(
    private val extras: ExtrasDao,
    private val tracks: TrackDao,
) {
    fun stats(period: StatsPeriod): Flow<ListeningStats> {
        val now = System.currentTimeMillis()
        val since = period.days?.let { startOfDay(LocalDate.now().minusDays(it - 1L)) } ?: 0L
        val weekStart = startOfDay(LocalDate.now().minusDays(6))
        return combine(
            extras.observeTrackTotals(since, 20),
            extras.observeAuthorTotals(since, 10),
            extras.observeMoments(minOf(since, weekStart)),
        ) { topTracks, topAuthors, moments ->
            val inPeriod = moments.filter { it.startedAt >= since }
            ListeningStats(
                totalMs = inPeriod.sumOf { it.listenedMs },
                sessions = inPeriod.size,
                topTracks = topTracks,
                topAuthors = topAuthors,
                lastWeek = perDay(moments, now, ZoneId.systemDefault()),
            )
        }
    }

    fun smartList(list: SmartList): Flow<List<SimpleTrack>> = when (list) {
        SmartList.MOST_PLAYED -> extras.observeTrackTotals(0L, 100)
            .map { rows -> rows.filter { it.plays >= 2 }.map { it.toTrack() } }
        SmartList.NOT_HEARD_LATELY -> extras.observeTrackTotals(0L, 1_000).map { rows ->
            val cutoff = System.currentTimeMillis() - NOT_LATELY_MS
            rows.filter { it.plays >= 2 && it.lastAt < cutoff }.sortedBy { it.lastAt }.take(100).map { it.toTrack() }
        }
        SmartList.LONG -> tracks.observeLong(LONG_MS).map { rows -> rows.map { it.toSimple() } }
        SmartList.UNFINISHED -> tracks.observeContinueListening(100).map { rows -> rows.map { it.toSimple() } }
    }

    suspend fun clearListens() = extras.clearListens()

    private fun startOfDay(date: LocalDate) =
        date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    companion object {
        private const val NOT_LATELY_MS = 30L * 24 * 60 * 60 * 1000
        private const val LONG_MS = 20L * 60 * 1000

        /** Sums sessions into the last seven calendar days, including empty ones. */
        fun perDay(moments: List<ListenMoment>, nowMs: Long, zone: ZoneId): List<Pair<LocalDate, Long>> {
            val today = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate()
            val byDay = moments.groupBy { Instant.ofEpochMilli(it.startedAt).atZone(zone).toLocalDate() }
            return (6L downTo 0L).map { back ->
                val day = today.minusDays(back)
                day to byDay[day].orEmpty().sumOf { it.listenedMs }
            }
        }
    }
}

private fun TrackListenTotal.toTrack() = SimpleTrack(
    id = trackId,
    title = title,
    author = author,
    durationMs = durationMs,
    thumbnailUrl = thumbnailUrl,
    // Songs stored on the phone have no web source; their id leads to the file.
    streamUrl = LocalMusicRepository.uriFor(trackId).orEmpty(),
    mimeType = "audio/mp4",
    sourceUrl = sourceUrl,
)

private fun com.backtune.data.model.TrackEntity.toSimple() = SimpleTrack(
    id = id,
    title = title,
    author = author,
    durationMs = durationMs,
    thumbnailUrl = thumbnailUrl,
    streamUrl = streamUrl,
    mimeType = mimeType,
    sourceUrl = sourceUrl,
    resumePositionMs = resumePositionMs,
)
