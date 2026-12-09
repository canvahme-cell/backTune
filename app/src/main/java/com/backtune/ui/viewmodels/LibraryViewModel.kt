package com.backtune.ui.viewmodels

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.backtune.data.PlaylistRepository
import com.backtune.data.TrackRepository
import com.backtune.data.model.DownloadStatus
import com.backtune.data.model.PlaylistSummary
import com.backtune.data.model.SubscriptionEntity
import com.backtune.data.model.TrackEntity
import com.backtune.data.subscriptions.SubscriptionRepository
import com.backtune.download.MediaDownloadManager
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class LibraryViewModel @Inject constructor(
    private val trackRepository: TrackRepository,
    playlistRepository: PlaylistRepository,
    subscriptionRepository: SubscriptionRepository,
    downloadManager: MediaDownloadManager,
) : ViewModel() {

    val favorites: StateFlow<List<TrackEntity>> = trackRepository.observeSaved()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val playlists: StateFlow<List<PlaylistSummary>> = playlistRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val channels: StateFlow<List<SubscriptionEntity>> = subscriptionRepository.observeSubscriptions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val downloadCount: StateFlow<Int> = downloadManager.observeDownloads()
        .map { list -> list.count { it.status == DownloadStatus.COMPLETED } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    fun unfavorite(id: String) {
        viewModelScope.launch { trackRepository.setSaved(id, false) }
    }

    fun favoritesAsTracks() = trackRepository.run { favorites.value.map { it.toSimpleTrack() } }
}
