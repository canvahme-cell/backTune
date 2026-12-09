package com.backtune.ui.viewmodels

import android.content.Context
import com.backtune.R
import com.backtune.data.PlaylistImporter
import dagger.hilt.android.qualifiers.ApplicationContext

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.backtune.core.AppResult
import com.backtune.data.PlaylistRepository
import com.backtune.data.TrackRepository
import com.backtune.data.model.PlaylistSummary
import com.backtune.data.model.TrackEntity
import com.backtune.extraction.StreamExtractor
import com.backtune.extraction.StreamUrlValidator
import com.backtune.extraction.UrlNormalizer
import com.backtune.player.SimpleTrack
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class PlaylistsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val playlistRepository: PlaylistRepository,
    private val trackRepository: TrackRepository,
    private val playlistImporter: PlaylistImporter,
) : ViewModel() {

    val playlists: StateFlow<List<PlaylistSummary>> = playlistRepository.observePlaylists()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _selectedPlaylistId = MutableStateFlow<Long?>(null)
    val selectedPlaylistId: StateFlow<Long?> = _selectedPlaylistId.asStateFlow()

    val selectedTracks: StateFlow<List<TrackEntity>> = _selectedPlaylistId
        .flatMapLatest { id ->
            if (id == null) flowOf(emptyList())
            else playlistRepository.observePlaylistTracks(id)
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    fun selectPlaylist(id: Long?) {
        _selectedPlaylistId.value = id
    }

    fun createPlaylist(name: String) {
        viewModelScope.launch {
            playlistRepository.createPlaylist(name)
        }
    }

    fun createAndAddTrack(name: String, track: TrackEntity) {
        viewModelScope.launch {
            val id = playlistRepository.createPlaylist(name)
            playlistRepository.addTrack(id, track)
            _statusMessage.value = context.getString(R.string.added_to_playlist, name)
        }
    }

    fun addTrackToPlaylist(playlistId: Long, track: TrackEntity, playlistName: String) {
        viewModelScope.launch {
            playlistRepository.addTrack(playlistId, track)
            _statusMessage.value = context.getString(R.string.added_to_playlist, playlistName)
        }
    }

    fun renamePlaylist(playlistId: Long, newName: String) {
        viewModelScope.launch { playlistRepository.renamePlaylist(playlistId, newName) }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch {
            if (_selectedPlaylistId.value == playlistId) _selectedPlaylistId.value = null
            playlistRepository.deletePlaylist(playlistId)
        }
    }

    fun removeTrackFromSelected(trackId: String) {
        val pid = _selectedPlaylistId.value ?: return
        viewModelScope.launch { playlistRepository.removeTrack(pid, trackId) }
    }

    fun moveTrack(fromIndex: Int, toIndex: Int) {
        val pid = _selectedPlaylistId.value ?: return
        val ids = selectedTracks.value.map { it.id }
        viewModelScope.launch { playlistRepository.moveTrack(pid, ids, fromIndex, toIndex) }
    }

    fun importYouTubePlaylist(url: String) {
        val normalized = UrlNormalizer.normalize(url)
        if (normalized == null || !UrlNormalizer.isYouTubePlaylistUrl(normalized)) {
            _statusMessage.value = context.getString(R.string.playlist_invalid_link)
            return
        }
        if (_isBusy.value) return
        _isBusy.value = true
        viewModelScope.launch {
            _statusMessage.value = when (val res = playlistImporter.import(normalized)) {
                is AppResult.Success -> context.getString(
                    R.string.playlist_imported, res.value.tracks.size, res.value.title,
                )
                is AppResult.Failure ->
                    res.error.message ?: context.getString(R.string.playlist_import_failed)
            }
            _isBusy.value = false
        }
    }

    /**
     * Playlist tracks go straight to the queue: the player resolves each
     * stream lazily right before it plays, so nothing is fetched up front.
     */
    fun tracksForPlayback(tracks: List<TrackEntity>): List<SimpleTrack> =
        trackRepository.run { tracks.map { it.toSimpleTrack() } }

    fun clearStatus() {
        _statusMessage.value = null
    }
}
