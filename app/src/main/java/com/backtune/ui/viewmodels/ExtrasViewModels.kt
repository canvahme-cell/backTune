package com.backtune.ui.viewmodels

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.backtune.alarm.AlarmClock
import com.backtune.alarm.AlarmConfig
import com.backtune.data.InsightsRepository
import com.backtune.data.ListeningStats
import com.backtune.data.LocalMusicRepository
import com.backtune.data.SmartList
import com.backtune.data.StatsPeriod
import com.backtune.data.TrackRepository
import com.backtune.data.db.ExtrasDao
import com.backtune.data.model.BookmarkEntity
import com.backtune.data.model.DownloadEntity
import com.backtune.data.model.DownloadStatus
import com.backtune.download.MediaDownloadManager
import com.backtune.player.LibraryBrowser
import com.backtune.player.SimpleTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** All bookmarks, across tracks. */
@HiltViewModel
class BookmarksViewModel @Inject constructor(
    private val dao: ExtrasDao,
    private val libraryBrowser: LibraryBrowser,
) : ViewModel() {
    val bookmarks: StateFlow<List<BookmarkEntity>> = dao.observeBookmarks()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun delete(id: Long) {
        viewModelScope.launch { dao.deleteBookmark(id) }
    }

    fun updateNote(bookmark: BookmarkEntity, note: String) {
        viewModelScope.launch { dao.upsertBookmark(bookmark.copy(note = note.trim())) }
    }

    /** Finds the track again: from history or downloads, the phone, or its web link. */
    fun open(bookmark: BookmarkEntity, onReady: (SimpleTrack) -> Unit) {
        viewModelScope.launch {
            val onPhone = LocalMusicRepository.uriFor(bookmark.trackId)
            val rebuilt = lazyTrack(
                bookmark.sourceUrl, bookmark.title, bookmark.author, bookmark.thumbnailUrl, 0L,
            ).copy(id = bookmark.trackId, streamUrl = onPhone.orEmpty())
            val track = if (onPhone != null) rebuilt else libraryBrowser.resolve(bookmark.trackId) ?: rebuilt
            if (track.streamUrl.isNotBlank() || track.sourceUrl.isNotBlank()) onReady(track)
        }
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class StatsViewModel @Inject constructor(private val insights: InsightsRepository) : ViewModel() {
    private val _period = MutableStateFlow(StatsPeriod.WEEK)
    val period: StateFlow<StatsPeriod> = _period.asStateFlow()

    val stats: StateFlow<ListeningStats> = _period.flatMapLatest(insights::stats)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), ListeningStats())

    fun setPeriod(period: StatsPeriod) {
        _period.value = period
    }

    fun clear() {
        viewModelScope.launch { insights.clearListens() }
    }
}

@HiltViewModel
class SmartListViewModel @Inject constructor(
    savedState: SavedStateHandle,
    insights: InsightsRepository,
) : ViewModel() {
    val list: SmartList = SmartList.entries.firstOrNull { it.name == savedState.get<String>("list") } ?: SmartList.MOST_PLAYED

    /** Null until the first answer, so the empty message doesn't flash. */
    val tracks: StateFlow<List<SimpleTrack>?> = insights.smartList(list)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)
}

@HiltViewModel
class LocalMusicViewModel @Inject constructor(private val repository: LocalMusicRepository) : ViewModel() {
    private val all = MutableStateFlow<List<SimpleTrack>?>(null)
    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    val tracks: StateFlow<List<SimpleTrack>?> = combine(all, _query) { list, q ->
        val words = q.trim().lowercase()
        if (words.isEmpty()) list
        else list?.filter { words in it.title.lowercase() || words in it.author.lowercase() }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val _hasPermission = MutableStateFlow(repository.hasPermission())
    val hasPermission: StateFlow<Boolean> = _hasPermission.asStateFlow()

    fun load() {
        _hasPermission.value = repository.hasPermission()
        if (_hasPermission.value) viewModelScope.launch { all.value = repository.load() }
    }

    fun setQuery(text: String) {
        _query.value = text
    }
}

data class StorageItem(val download: DownloadEntity, val lastPlayedAt: Long?, val suggested: Boolean)

/** Finished downloads with their size, and which ones are probably no longer needed. */
@HiltViewModel
class StorageViewModel @Inject constructor(
    private val downloads: MediaDownloadManager,
    dao: ExtrasDao,
) : ViewModel() {
    val items: StateFlow<List<StorageItem>?> = combine(
        downloads.observeDownloads(),
        dao.observeTrackTotals(0L, Int.MAX_VALUE),
    ) { list, totals ->
        val lastPlayed = totals.associate { it.trackId to it.lastAt }
        val now = System.currentTimeMillis()
        list.filter { it.status == DownloadStatus.COMPLETED }
            .map { d ->
                val played = lastPlayed[d.sourceUrl] ?: lastPlayed["offline:" + d.id]
                StorageItem(d, played, suggestRemoval(d.createdAt, played, now))
            }
            .sortedWith(compareByDescending<StorageItem> { it.suggested }.thenByDescending { it.download.totalBytes })
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun delete(items: List<DownloadEntity>) = items.forEach(downloads::delete)

    companion object {
        private const val DAY_MS = 24L * 60 * 60 * 1000

        /** Heard, then left alone for two weeks; or never opened in two months. */
        fun suggestRemoval(createdAt: Long, lastPlayedAt: Long?, nowMs: Long): Boolean =
            if (lastPlayedAt != null) nowMs - lastPlayedAt > 14 * DAY_MS else nowMs - createdAt > 60 * DAY_MS
    }
}

@HiltViewModel
class AlarmViewModel @Inject constructor(
    private val alarmClock: AlarmClock,
    private val tracks: TrackRepository,
) : ViewModel() {
    val config: StateFlow<AlarmConfig> = alarmClock.config

    private val _choices = MutableStateFlow<List<SimpleTrack>>(emptyList())
    /** Favorites first, then what was played recently. */
    val choices: StateFlow<List<SimpleTrack>> = _choices.asStateFlow()

    fun canSchedule(): Boolean = alarmClock.canSchedule()

    fun update(change: (AlarmConfig) -> AlarmConfig) = alarmClock.update(change(alarmClock.config.value))

    fun loadChoices() {
        viewModelScope.launch { _choices.value = tracks.alarmChoices() }
    }
}
