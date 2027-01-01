package com.backtune.ui.viewmodels

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.backtune.R
import com.backtune.core.AppResult
import com.backtune.data.ContentFilter
import com.backtune.data.PlaylistImporter
import com.backtune.data.RecommendationRepository
import com.backtune.download.BatchDownloader
import com.backtune.data.PlaylistRepository
import com.backtune.data.TrackRepository
import com.backtune.data.model.FeedItemEntity
import com.backtune.download.MediaDownloadManager
import com.backtune.extraction.AudioStreamInfo
import com.backtune.extraction.ExtractedMedia
import com.backtune.extraction.SearchResultItem
import com.backtune.extraction.VideoStreamInfo
import com.backtune.extraction.newpipe.BrowseItem
import com.backtune.player.SimpleTrack
import com.backtune.player.StreamResolver
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

/** What the app shell should do with the player after an action. */
sealed interface ActionEvent {
    data class PlayNow(val track: SimpleTrack) : ActionEvent
    data class PlayQueue(val tracks: List<SimpleTrack>, val startIndex: Int, val shuffle: Boolean) : ActionEvent
    data class PlayNext(val track: SimpleTrack) : ActionEvent
    data class AddToQueue(val track: SimpleTrack) : ActionEvent
    data class Message(val text: String) : ActionEvent
}

/**
 * Video actions shared by Explore, Channel, Subscriptions, Library and Home:
 * play, play next, queue, play all, download, add to playlist.
 *
 * Playback starts immediately: tracks go to the player without stream URLs
 * and PlaybackService resolves each one just before it plays.
 */
@HiltViewModel
class VideoActionsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val trackRepository: TrackRepository,
    private val playlistRepository: PlaylistRepository,
    private val playlistImporter: PlaylistImporter,
    private val streamResolver: StreamResolver,
    private val downloadManager: MediaDownloadManager,
    private val batchDownloader: BatchDownloader,
    private val contentFilter: ContentFilter,
    private val recommendations: RecommendationRepository,
) : ViewModel() {

    private val _events = Channel<ActionEvent>(Channel.BUFFERED)
    val events: Flow<ActionEvent> = _events.receiveAsFlow()

    private val _downloadTarget = MutableStateFlow<ExtractedMedia?>(null)
    val downloadTarget: StateFlow<ExtractedMedia?> = _downloadTarget.asStateFlow()

    /** URL being prepared (download options / playlist import), for spinners. */
    private val _busyUrl = MutableStateFlow<String?>(null)
    val busyUrl: StateFlow<String?> = _busyUrl.asStateFlow()

    private val _playlistTarget = MutableStateFlow<SimpleTrack?>(null)
    val playlistTarget: StateFlow<SimpleTrack?> = _playlistTarget.asStateFlow()

    val completedFormatsByUrl: StateFlow<Map<String, Set<String>>> =
        downloadManager.observeCompletedFormatsByUrl()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    fun play(track: SimpleTrack) {
        viewModelScope.launch {
            val withResume = track.copy(
                resumePositionMs = trackRepository.getById(track.id)?.resumePositionMs ?: 0L,
            )
            trackRepository.recordPlay(withResume)
            _events.send(ActionEvent.PlayNow(withResume))
        }
    }

    fun playNext(track: SimpleTrack) {
        viewModelScope.launch { _events.send(ActionEvent.PlayNext(track)) }
    }

    fun queue(track: SimpleTrack) {
        viewModelScope.launch { _events.send(ActionEvent.AddToQueue(track)) }
    }

    fun playAll(tracks: List<SimpleTrack>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            _events.send(ActionEvent.PlayQueue(tracks, startIndex.coerceIn(0, tracks.lastIndex), shuffle))
        }
    }

    /** Saves a YouTube playlist to the Library and starts playing it. */
    fun playPlaylist(url: String) {
        if (_busyUrl.value != null) return
        _busyUrl.value = url
        viewModelScope.launch {
            when (val res = playlistImporter.import(url)) {
                is AppResult.Success -> {
                    _events.send(
                        ActionEvent.Message(
                            context.getString(R.string.playlist_imported, res.value.tracks.size, res.value.title),
                        )
                    )
                    _events.send(ActionEvent.PlayQueue(res.value.tracks, res.value.startIndex, false))
                }
                is AppResult.Failure -> _events.send(
                    ActionEvent.Message(res.error.message ?: context.getString(R.string.playlist_import_failed)),
                )
            }
            _busyUrl.value = null
        }
    }

    fun requestDownload(url: String) {
        if (_busyUrl.value != null) return
        _busyUrl.value = url
        viewModelScope.launch {
            when (val res = streamResolver.getMedia(url)) {
                is AppResult.Success -> if (res.value.isLive) message(R.string.live_no_download) else _downloadTarget.value = res.value
                is AppResult.Failure -> _events.send(
                    ActionEvent.Message(res.error.message ?: context.getString(R.string.error_generic)),
                )
            }
            _busyUrl.value = null
        }
    }

    /** Tracks still waiting in the batch queue, for the progress line. */
    val batchPending: StateFlow<Int> = batchDownloader.pendingCount
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** Downloads every track as audio, one after another in the background. */
    fun downloadAll(tracks: List<SimpleTrack>) {
        viewModelScope.launch {
            val added = batchDownloader.enqueue(tracks.map { it.sourceUrl to it.title }, wifiOnly = false)
            _events.send(
                ActionEvent.Message(
                    if (added == 0) context.getString(R.string.batch_nothing_new)
                    else context.resources.getQuantityString(R.plurals.batch_added, added, added)
                )
            )
        }
    }

    fun cancelBatch() {
        viewModelScope.launch { batchDownloader.cancelAll() }
    }

    /** Links and channels to leave out of suggestions. */
    val blockedKeys: StateFlow<Set<String>> = contentFilter.keys

    fun notInterested(url: String, title: String) {
        viewModelScope.launch {
            contentFilter.hideVideo(url, title)
            recommendations.removeBlocked()
            _events.send(ActionEvent.Message(context.getString(R.string.not_interested_done)))
        }
    }

    fun blockChannel(name: String) {
        if (name.isBlank()) return
        viewModelScope.launch {
            contentFilter.blockChannel(name)
            recommendations.removeBlocked()
            _events.send(ActionEvent.Message(context.getString(R.string.channel_blocked, name)))
        }
    }

    fun startAudioDownload(media: ExtractedMedia, stream: AudioStreamInfo) {
        downloadManager.enqueueAudio(media, stream)
        _downloadTarget.value = null
        message(R.string.download_started)
    }

    fun startVideoDownload(media: ExtractedMedia, videoStream: VideoStreamInfo) {
        val companionAudio = media.audioStreams
            .firstOrNull { it.mimeType.contains("mp4", ignoreCase = true) }
            ?: media.audioStreams.firstOrNull()
        downloadManager.enqueueVideo(media, videoStream, companionAudio)
        _downloadTarget.value = null
        message(R.string.download_started)
    }

    fun dismissDownload() {
        _downloadTarget.value = null
    }

    fun askAddToPlaylist(track: SimpleTrack) {
        _playlistTarget.value = track
    }

    fun dismissAddToPlaylist() {
        _playlistTarget.value = null
    }

    fun addToPlaylist(playlistId: Long, playlistName: String) {
        val track = _playlistTarget.value ?: return
        _playlistTarget.value = null
        viewModelScope.launch {
            playlistRepository.addSimpleTrack(playlistId, track)
            _events.send(ActionEvent.Message(context.getString(R.string.added_to_playlist, playlistName)))
        }
    }

    fun createPlaylistAndAdd(name: String) {
        val track = _playlistTarget.value ?: return
        _playlistTarget.value = null
        viewModelScope.launch {
            val id = playlistRepository.createPlaylist(name)
            playlistRepository.addSimpleTrack(id, track)
            _events.send(ActionEvent.Message(context.getString(R.string.added_to_playlist, name)))
        }
    }

    private fun message(res: Int) {
        viewModelScope.launch { _events.send(ActionEvent.Message(context.getString(res))) }
    }
}

/** A queue-ready track that streams lazily (no stream URL yet). */
fun lazyTrack(url: String, title: String, author: String, thumbnailUrl: String?, durationMs: Long) =
    SimpleTrack(
        id = url,
        title = title,
        author = author,
        durationMs = durationMs,
        thumbnailUrl = thumbnailUrl,
        streamUrl = "",
        mimeType = "audio/mp4",
        sourceUrl = url,
    )

fun BrowseItem.toTrack() = lazyTrack(url, title, author, thumbnailUrl, durationMs)
    .let { if (isLive) it.copy(mimeType = StreamResolver.LIVE_MIME) else it }
fun SearchResultItem.toTrack() = lazyTrack(url, title, author, thumbnailUrl, durationMs)
fun FeedItemEntity.toTrack() = lazyTrack(videoUrl, title, channelName, thumbnailUrl, 0L)
